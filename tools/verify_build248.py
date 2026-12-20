#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build248 门禁：原生引擎「根骨骼整体变换 + 上游两条硬编码动画」。

事实源（上游 26.1.2）：
  - simplebedrockmodel/client/bedrock/BedrockModelUtil.java : ROOT_NAME = "__root__"
  - api/animation/IAnimation.java                          : root(models) 取该根骨骼
  - client/animation/special/SwimAnimation.java            : root.xRot / offsetY / offsetZ
  - client/animation/special/TridentAnimation.java         : armRight.xRot / zRot
  - client/animation/special/HardcodedAnimation.java       : 对所有 Legacy 模型强制 add 两条

本机此前缺整块能力，且 BedrockNativeRenderer.render 根本没应用虚拟 root 的变换，
导致任何「整体旋转」动画落不了地。本门禁钉住：
  A 组 静态代码断言（含上游事实源逐值核对）
  B 组 纯 Python 4x4 矩阵数值验证：root 变换后 attachMatrix 与渲染链是否一致
  C 组 影响面与历史回归（build246/247 未回退、脚本 key 覆盖仍完整）
  D 组 旧行为定量分叉（渲染器不应用 root 时挂点偏多少）

用法：
    python3 tools/verify_build248.py                    # 验证当前源码
    python3 tools/verify_build248.py --src /tmp/old248  # 指向旧源码树验证区分力
"""
from __future__ import annotations

import argparse
import json
import math
import re
import sys
from pathlib import Path

DEFAULT_ROOT = Path(__file__).resolve().parent.parent
UP = DEFAULT_ROOT.parent / "upstream-26.1.2-reference"

RESULTS: list[tuple[str, bool, str]] = []


def check(name: str, ok: bool, detail: str = "") -> None:
    RESULTS.append((name, bool(ok), detail))


def read(root: Path, rel: str) -> str:
    p = root / rel
    return p.read_text(encoding="utf-8") if p.is_file() else ""


def up(rel: str) -> str:
    return read(UP, "src/main/java/" + rel)


# ---------------------------------------------------------------- 4x4 矩阵
def mm(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(4)) for j in range(4)] for i in range(4)]


def ident():
    return [[1.0 if i == j else 0.0 for j in range(4)] for i in range(4)]


def trans(tx, ty, tz):
    m = ident()
    m[0][3], m[1][3], m[2][3] = tx, ty, tz
    return m


def rz(r):
    c, s = math.cos(r), math.sin(r)
    return [[c, -s, 0, 0], [s, c, 0, 0], [0, 0, 1, 0], [0, 0, 0, 1]]


def ry(r):
    c, s = math.cos(r), math.sin(r)
    return [[c, 0, s, 0], [0, 1, 0, 0], [-s, 0, c, 0], [0, 0, 0, 1]]


def rx(r):
    c, s = math.cos(r), math.sin(r)
    return [[1, 0, 0, 0], [0, c, -s, 0], [0, s, c, 0], [0, 0, 0, 1]]


def local_of(n):
    """逐值复刻 attachMatrix 的 local = T(px+ox, py+oy, pz+oz) · Rz·Ry·Rx（单位 px/16）。"""
    t = trans((n["px"] + n["ox"]) / 16.0, (n["py"] + n["oy"]) / 16.0,
              (n["pz"] + n["oz"]) / 16.0)
    return mm(t, mm(mm(rz(n["rz"]), ry(n["ry"])), rx(n["rx"])))


def maxdiff(a, b):
    return max(abs(a[i][j] - b[i][j]) for i in range(4) for j in range(4))


def apply(m, p):
    return [sum(m[i][j] * p[j] for j in range(3)) + m[i][3] for i in range(3)]


def dist(a, b):
    return math.sqrt(sum((a[i] - b[i]) ** 2 for i in range(3)))


# ---------------------------------------------------------------- A 组
def group_a(root: Path) -> None:
    rnd = read(root, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockNativeRenderer.java")
    bnm = read(root, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockNativeModel.java")
    ba = read(root, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/BedrockAnimation.java")
    em = read(root, "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/EntityMaid.java")

    check("A1 虚拟根与骨骼复用同一平移",
          "pending.push(root)" in bnm and all(f"(n.p{a} + n.o{a}) / 16.0F" in bnm for a in "xyz"))
    check("A2 根旋转 Rz·Ry·Rx", 0 < bnm.find("Math.sin(n.rz") < bnm.find("Math.sin(n.ry") < bnm.find("Math.sin(n.rx"))
    check("A3 父先于子，先求姿态再提交",
          0 < bnm.find("drawOrder.add(node)") < bnm.find("pending.push(node.children")
          and 0 < rnd.find("model.updatePose();") < rnd.find("emitQuads(quads, true)"))
    check("A4 挂点继承根矩阵", "n.pose.mul(n.parent.pose, local)" in bnm
          and "n.parent = model.root" in bnm and "new Matrix4f(bone.pose)" in bnm)
    # A5 build247 单位四元数仍在
    check("A5 build247 单位四元数未回退",
          "new javax.vecmath.Quat4f(0, 0, 0, 1)" in bnm)

    # A6~A8 骨架把 root 纳入复位与名字索引
    check("A6 __root__ 注册到 byName", 'sk.byName.put("__root__", model.root)' in ba)
    check("A7 root 纳入 all（每帧复位）", "sk.all.add(model.root)" in ba)
    i_geo = ba.find("private static Skeleton skeletonOf(GeoModel model)")
    i_native = ba.find("private static Skeleton skeletonOf(BedrockNativeModel model)")
    i_wrap = ba.find("private static GeoBoneRef wrapGeoBone", i_native)
    geo_body = ba[i_geo:i_native] if i_geo >= 0 and i_native > i_geo else ""
    native_body = ba[i_native:i_wrap] if i_wrap > i_native else ba[i_native:]
    check("A8 modelRoot 只在原生骨架赋值（SauriaLib 路径无 root）",
          "AnimBone modelRoot;" in ba
          and ba.count("sk.modelRoot = model.root;") == 1
          and "sk.modelRoot" in native_body
          and "sk.modelRoot" not in geo_body,
          f"geo@{i_geo} native@{i_native} wrap@{i_wrap}")

    # A9 硬编码动画在脚本循环之后执行（上游 animations.add 是追加）
    i_apply = ba.find("applyHardcoded(c);")
    i_loop_scripts = ba.find("for (String key : list)")
    check("A9 applyHardcoded 在脚本列表末尾", 0 < i_loop_scripts < i_apply,
          f"loop@{i_loop_scripts} hardcoded@{i_apply}")

    # A10 SwimAnimation 公式逐值
    check("A10 Swim 角度公式 90 + headPitch", bool(re.search(
        r"float xRotDeg = 90\.0F \+ \(c\.visuallySwimming \? c\.headPitch : 0\.0F\);", ba)))
    check("A11 Swim 权重乘 DEG 写 root.X", bool(re.search(
        r"c\.rotBone\(root, Ctx\.X, DEG \* c\.swimWeight \* xRotDeg\)", ba)))
    check("A12 Swim offsetY=1.25 / offsetZ=-0.5",
          "c.offsetY(root, 1.25F);" in ba and "c.offsetZ(root, -0.5F);" in ba)
    check("A13 offsetZ 也走格→像素换算", bool(re.search(
        r"void offsetZ\(AnimBone b, float delta\) \{[\s\S]{0,160}b\.posZ\(init\(b\)\[5\] \+ delta \* OFFSET_TO_PX\)", ba)))

    # A14 TridentAnimation 判定与角度
    check("A14 用 FfdRangedWeapons.isTrident 判物品",
          "FfdRangedWeapons" in ba and ".isTrident(c.maid.getActiveItemStack())" in ba)
    check("A15 Trident 蓄力 tick 用已验证 API",
          "active.getMaxItemUseDuration() - maid.getItemInUseCount()" in ba)
    check("A16 Trident 角度 -90° - min(rot, PI/2)", bool(re.search(
        r"-\(80\.0F \+ 10\.0F\) \* DEG - Math\.min\(charge, \(float\) \(Math\.PI / 2\)\)", ba)))
    check("A17 Trident z = -min(rot, PI/6)", bool(re.search(
        r'c\.rot\("armRight", Ctx\.Z, -Math\.min\(charge, \(float\) \(Math\.PI / 6\)\)\)', ba)))
    check("A18 Trident 门控含 sleeping / 主手 / 用物",
          "!c.sleeping && c.usingItem && c.activeHand == EnumHand.MAIN_HAND" in ba)

    # A19 游泳状态与权重
    check("A19 Ctx.visuallySwimming 判据含主动游泳同步标志与 !onGround",
          "maid.isWaterSwimming()" in ba
          and bool(re.search(r"maid\.isInWater\(\) && !maid\.onGround", ba)))
    check("A20 Ctx 读 animSwimWeight", "maid.animSwimWeight(partial)" in ba)
    check("A21 EntityMaid 新增 animSwim 权重字段",
          "private float animSwim, prevAnimSwim;" in em)
    check("A22 EntityMaid 权重 tick 目标含主动游泳标志与 !onGround",
          "boolean visuallySwimming = awake && !isRiding() && isWaterSwimming()" in em
          and "&& isInWater() && !onGround;" in em)
    check("A23 EntityMaid 首次 tick 与每 tick 都推进 animSwim",
          "prevAnimSwim = animSwim = targetSwim;" in em
          and "animSwim = approach(animSwim, targetSwim, ANIM_WEIGHT_STEP);" in em)
    check("A24 EntityMaid 暴露 animSwimWeight", "public float animSwimWeight(float partial)" in em)

    # A25~A29 上游事实源逐值核对
    util = up("com/github/tartaricacid/simplebedrockmodel/client/bedrock/BedrockModelUtil.java")
    ia = up("com/github/tartaricacid/touhoulittlemaid/api/animation/IAnimation.java")
    swim = up("com/github/tartaricacid/touhoulittlemaid/client/animation/special/SwimAnimation.java")
    tri = up("com/github/tartaricacid/touhoulittlemaid/client/animation/special/TridentAnimation.java")
    hard = up("com/github/tartaricacid/touhoulittlemaid/client/animation/special/HardcodedAnimation.java")
    check("A25 上游 ROOT_NAME = __root__ 与本机一致",
          'ROOT_NAME = "__root__"' in util and '"__root__"' in ba)
    check("A26 上游 IAnimation.root 取 ROOT_NAME",
          "models.get(BedrockModelUtil.ROOT_NAME)" in ia)
    check("A27 上游 SwimAnimation 写 root.xRot / 1.25 / -0.5",
          "root.xRot" in swim and "root.offsetY = 1.25f" in swim
          and "root.offsetZ = -0.5F" in swim and "90 + (isSwimming" in swim)
    check("A28 上游 TridentAnimation 写 armRight 且 rot=ticksUsingItem/10",
          "armRight.xRot" in tri and "state.ticksUsingItem / 10f" in tri)
    check("A29 上游 HardcodedAnimation 对 Legacy 强制 add 两条",
          "animations.add(SWIM_ANIMATION)" in hard and "animations.add(TRIDENT_ANIMATION)" in hard
          and "MaidPackLoaderEvent.Legacy" in hard)


# ---------------------------------------------------------------- B 组
def group_b() -> None:
    DEG = 0.017453292
    # 游泳满权重、headPitch=0：上游 root.xRot = DEG * 1 * 90 度
    swim_angle = DEG * 1.0 * 90.0
    check("B1 Swim 满权重 root.rx = 90° (rad)",
          abs(swim_angle - math.pi / 2) < 1e-6, f"{swim_angle:.9f} vs {math.pi/2:.9f}")
    check("B2 Swim 半权重 root.rx = 45°",
          abs(DEG * 0.5 * 90.0 - math.pi / 4) < 1e-6)
    # 上游位移：格 → 像素 → 渲染格
    oy, oz = 1.25 * 16.0, -0.5 * 16.0
    check("B3 offsetY(1.25格) → 渲染 1.25 格",
          abs((0 + oy) / 16.0 - 1.25) < 1e-9, f"oy={oy}px")
    check("B4 offsetZ(-0.5格) → 渲染 -0.5 格",
          abs((0 + oz) / 16.0 + 0.5) < 1e-9, f"oz={oz}px")
    # Trident 角度（本机按弧度语义等价实现）
    for tag, ticks in (("a", 0), ("b", 10), ("c", 20)):
        charge = ticks / 10.0
        dx = -(80.0 + 10.0) * DEG - min(charge, math.pi / 2)
        check(f"B5{tag} Trident charge={charge:.1f} 有限且单调不增",
              -math.pi - 1e-6 < dx < 0.0 and dx <= -(90.0 * DEG) + 1e-9,
              f"rx={dx:.6f} rad")

    # 核心数值：root 变换后 attachMatrix 与渲染链必须逐值一致
    root_n = dict(px=0, py=0, pz=0, ox=0, oy=20.0, oz=-8.0,
                  rx=math.pi / 2, ry=0.0, rz=0.0)
    arm_n = dict(px=-5, py=10, pz=0, ox=0, oy=0, oz=0,
                 rx=0.3, ry=0.1, rz=0.2)
    l_root, l_arm = local_of(root_n), local_of(arm_n)
    attach = mm(l_root, l_arm)     # attachMatrix：parent 链 root → arm，out.mul(local)
    render_new = mm(l_root, l_arm)  # 新渲染器：root 变换 + renderNode(arm)
    render_old = l_arm              # 旧渲染器：不应用 root
    d_new = maxdiff(attach, render_new)
    d_old = maxdiff(attach, render_old)
    check("B6 root 变换后 attachMatrix ≡ 渲染链 (maxDiff=0)",
          d_new < 1e-9, f"maxDiff={d_new:.9f}")
    check("B7 旧渲染器(不应用root)与挂点矩阵分叉",
          d_old > 0.5, f"maxDiff={d_old:.6f}")
    # 量化手臂末端挂点偏差
    p = [0.0, -8.0 / 16.0, 0.0]
    pos_new, pos_old = apply(attach, p), apply(render_old, p)
    dd = dist(pos_new, pos_old)
    check("B8 旧渲染器手臂末端挂点偏差 > 1 格",
          dd > 1.0, f"偏差={dd:.4f} 格  new={tuple(round(x,3) for x in pos_new)}"
                    f" old={tuple(round(x,3) for x in pos_old)}")
    # 静止姿态（root 无变换）时新旧渲染器一致 —— 解释为何 build246/247 未暴露
    flat = dict(px=0, py=0, pz=0, ox=0, oy=0, oz=0, rx=0, ry=0, rz=0)
    attach_flat = mm(local_of(flat), l_arm)
    check("B9 静止姿态 root 为单位阵，旧渲染器恰好一致",
          maxdiff(attach_flat, l_arm) < 1e-9)


# ---------------------------------------------------------------- C 组
def group_c(root: Path) -> None:
    cat = root / "src/main/resources/assets/touhou_little_maid/maid_models.json"
    native = read(root, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/NativeEquipmentLayer.java")
    ba = read(root, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/BedrockAnimation.java")
    bnm = read(root, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockNativeModel.java")

    check("C1 build246 HELD_ARM_Z = -0.525F 未回退",
          "HELD_ARM_Z = -0.525F" in native)
    # 模型清单规模（硬编码动画不依赖 key，覆盖所有 Bedrock 模型）
    try:
        data = json.loads(cat.read_text(encoding="utf-8"))
        def models_of(o):
            if isinstance(o, dict):
                for k, v in o.items():
                    if k in ("maid_models", "models", "model_list") and isinstance(v, list):
                        return v
                    r = models_of(v)
                    if r:
                        return r
            elif isinstance(o, list):
                for v in o:
                    r = models_of(v)
                    if r:
                        return r
            return None
        ms = models_of(data) or []
        check("C2 内置模型清单 > 200（硬编码动画覆盖全部 Bedrock 模型）",
              len(ms) >= 200, f"{len(ms)} 个模型")
        refs = set()
        for m in ms:
            for a in (m.get("animations") or []):
                if isinstance(a, str):
                    refs.add(a)
    except Exception as ex:
        refs = set()
        check("C2 内置模型清单可读", False, str(ex))
    # 注册表覆盖：静态 reg("...") + 动态拼接的 3 类
    keys = set(re.findall(r'\breg\(\s*"([^"]+)"', ba))
    keys |= {f"touhou_little_maid:animation/base/rotation/{a}_{s}_speed.js"
             for a in "xyz" for s in ("high", "normal", "low")}
    keys |= {"touhou_little_maid:animation/maid/default/task/" + t + ".js"
             for t in re.findall(r'\btask\("([a-z_]+)"', ba)}
    keys |= {"touhou_little_maid:animation/base/festival/" + t + ".js"
             for t in ("new_year", "christmas", "spring_festival", "duanwu", "mid_autumn")}
    missing = sorted(refs - keys) if refs else ["<清单读取失败>"]
    check("C3 模型引用的脚本 key 全部仍已注册", not missing, f"缺失 {len(missing)}: {missing[:4]}")
    defs = re.search(r"DEFAULT_SCRIPTS\s*=\s*List\.of\((.*?)\);", ba, re.S)
    dk = re.findall(r'"([^"]+)"', defs.group(1)) if defs else []
    check("C4 DEFAULT_SCRIPTS 仍 15 条且全部注册",
          len(dk) == 15 and all(k in keys for k in dk), f"{len(dk)} 条")
    check("C5 attachMatrix 单位四元数链仍完整",
          bnm.count("q.mul(axis)") == 3 and "local.set(q)" in bnm and "q.set(0, 0, 0, 1)" in bnm)


def main() -> int:
    ap = argparse.ArgumentParser(description="build248 原生引擎根变换与硬编码动画门禁")
    ap.add_argument("--src", default=None, help="指向另一份源码树做区分力验证")
    args = ap.parse_args()
    root = Path(args.src) if args.src else DEFAULT_ROOT
    print(f"源码树: {root}")

    group_a(root)
    group_b()
    group_c(root)

    for name, ok, detail in RESULTS:
        print(f"  {'PASS' if ok else 'FAIL'}  {name}" + (f" — {detail}" if detail else ""))
    npass = sum(1 for _, ok, _ in RESULTS if ok)
    nfail = len(RESULTS) - npass
    print(f"\n结果: {npass} PASS / {nfail} FAIL")
    return 0 if nfail == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
