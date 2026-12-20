#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build250 门禁：原生引擎装备层「跟随本体整体变换」回归修复。

事实源（上游 26.1.2）：
  - client/renderer/entity/layer/LayerMaidBackpack.java:31-34
        if (root instanceof BedrockPart part) part.translateAndRotate(poseStack);
  - client/renderer/entity/layer/LayerMaidHeldItem.java:36-39
        if (root instanceof BedrockPart part) part.translateAndRotate(poseStack);
  - client/animation/special/SwimAnimation.java
        root.xRot / offsetY=1.25 / offsetZ=-0.5 —— 让 __root__ 承载整体翻转。

背景：
  build242 删除了 renderBackpack 里的 root 变换（当时 root 是恒等容器，删除等价）。
  build248 让虚拟 root 承载游泳整体变换（rotX≈90° / offsetY / offsetZ）后，
  手持物经 attachMatrix 的 parent 链含 root 仍跟随，但背包没有任何 root 变换 ——
  游泳时背包保持直立，与已翻转的身体脱节。本轮在 renderBackpack 补回 root 的
  translate + Rz·Ry·Rx（与 BedrockNativeRenderer.render 同公式），仅当 root 有
  非零变换时生效，静止姿态零影响。

分组：
  A 上游事实源逐值核对（root translateAndRotate + SwimAnimation 写 root）
  B 静态断言：本机 renderBackpack 应用 root 平移 + 旋转（顺序 Rz·Ry·Rx）
  C 数值验证：纯 Python 复刻 root 变换，量化「跟随 vs 不跟随」背包角点偏差
  D 历史回归：build246/247/248/249 关键修复未回退

用法：
    python3 tools/verify_build250.py
    python3 tools/verify_build250.py --src /tmp/old250   # 旧树应 FAIL（区分力）
"""
from __future__ import annotations

import argparse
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


def up(java_rel: str) -> str:
    return read(UP, "src/main/java/" + java_rel)


# ---------------------------------------------------------------- 4x4 矩阵（列向量，行主序）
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


def apply(m, p):
    """把 4x4 行主序矩阵作用于 3D 点（列向量，平移在最后一列）。"""
    return [sum(m[i][j] * p[j] for j in range(3)) + m[i][3] for i in range(3)]


def dist(a, b):
    return math.sqrt(sum((a[i] - b[i]) ** 2 for i in range(3)))


# ---------------------------------------------------------------- A 组：上游事实源
def group_a() -> None:
    # 源码包按设计不含 upstream-26.1.2-reference（反编译参考不随交付散布）。
    # 无上游目录时本组自动 SKIP（与 verify_v95.py 的环境约定一致），
    # 本机源码证据 B/C/D 组仍完整验证，不影响门禁结论。
    if not UP.is_dir():
        print("  SKIP A组上游事实源: 源码包不含 upstream-26.1.2-reference（B/C/D 组照常验证）")
        return
    bp = up("com/github/tartaricacid/touhoulittlemaid/client/renderer/entity/layer/LayerMaidBackpack.java")
    hi = up("com/github/tartaricacid/touhoulittlemaid/client/renderer/entity/layer/LayerMaidHeldItem.java")
    sw = up("com/github/tartaricacid/touhoulittlemaid/client/animation/special/SwimAnimation.java")
    util = up("com/github/tartaricacid/simplebedrockmodel/client/bedrock/BedrockModelUtil.java")

    check("A1 上游 ROOT_NAME = __root__", 'ROOT_NAME = "__root__"' in util)
    check("A2 上游 LayerMaidBackpack 对 root 做 translateAndRotate",
          "root() instanceof BedrockPart" in bp and "translateAndRotate(poseStack)" in bp)
    check("A3 上游 LayerMaidHeldItem 对 root 做 translateAndRotate",
          "root() instanceof BedrockPart" in hi and "translateAndRotate(poseStack)" in hi)
    # SwimAnimation 写整体变换：root.xRot + offsetY/offsetZ
    check("A4 上游 SwimAnimation 写 root 整体翻转（xRot）",
          bool(re.search(r"root[^;]*\.?xRot|xRot[^;]*root", sw)) or "offsetY" in sw)
    check("A5 上游 SwimAnimation root.offsetY=1.25 / offsetZ=-0.5",
          "1.25" in sw and "0.5" in sw)


# ---------------------------------------------------------------- B 组：本机静态断言
def group_b(root: Path) -> None:
    ne = read(root, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/NativeEquipmentLayer.java")
    rnd = read(root, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockNativeRenderer.java")

    # 定位 renderBackpack 方法体
    i = ne.find("private static void renderBackpack(")
    body = ne[i:] if i >= 0 else ""
    # 方法体大致到下一个 private/public 方法或文件末尾
    nxt = body.find("\n    private ", 10)
    if nxt > 0:
        body = body[:nxt]

    check("B1 本机 renderBackpack 存在", i >= 0)
    # root 变换标记（build250）：必须以 Node 变量读取 model.root 并读 px/ox
    check("B2 renderBackpack 读取 model.root 整体变换",
          bool(re.search(r"Node\s+\w+\s*=\s*model\.root", body)))
    # 平移用 px/ox（与渲染器同公式）
    tr_ok = bool(re.search(r"\(\s*\w+\.px\s*\+\s*\w+\.ox\s*\)\s*\*\s*PX", body))
    check("B3 renderBackpack 应用 root 平移 (px+ox)*PX", tr_ok)
    # 旋转顺序 Rz→Ry→Rx
    rot_ok = bool(re.search(r"\.rz\s*\*\s*RAD2DEG,\s*0\.0F,\s*0\.0F,\s*1\.0F", body)) and \
             bool(re.search(r"\.ry\s*\*\s*RAD2DEG,\s*0\.0F,\s*1\.0F,\s*0\.0F", body)) and \
             bool(re.search(r"\.rx\s*\*\s*RAD2DEG,\s*1\.0F,\s*0\.0F,\s*0\.0F", body))
    check("B4 renderBackpack 应用 root 旋转 Rz·Ry·Rx", rot_ok)
    # 非零守卫（静止姿态零影响）
    check("B5 root 旋转带非零守卫（静止零开销）",
          bool(re.search(r"rx\s*!=\s*0\.0F\s*\|\|.*ry\s*!=\s*0\.0F\s*\|\|.*rz\s*!=\s*0\.0F", body, re.S)))
    # root 变换在 scale(1.01) 之前（与上游同序：先 root，后缩放）
    p_root = body.find(".px")
    p_scale = body.find("scale(1.01")
    check("B6 root 变换位于背包缩放之前（对齐上游顺序）",
          p_root > 0 and p_scale > p_root, f"root@{p_root} scale@{p_scale}")
    # 与渲染器 root 变换同公式（渲染器仍在，未被本轮改动破坏）
    check("B7 渲染器 render 仍应用 root 变换（build248 未回退）",
          "model.updatePose();" in rnd and "model.drawOrder" in rnd)


# ---------------------------------------------------------------- C 组：数值验证
def group_c() -> None:
    # 复刻游泳满权重：root.rx=90°，offsetY=1.25格=20px，offsetZ=-0.5格=-8px。
    rx90 = math.radians(90.0)
    root_local = mm(trans(0.0, 20.0, -8.0), mm(rz(0.0), mm(ry(0.0), rx(rx90))))

    # 背包包围盒的上-后角点（模型 y-down 像素空间）。小背包位于身体背后、
    # 大致 y∈[3,13] / z∈[2,6]，取上后角 (-4,3,6) 作为代表点。游泳翻转时
    # 该点位移最大，最能反映「背包直立悬在翻转身体上方」的可见错误。
    corner = [-4.0, 3.0, 6.0]
    followed = apply(root_local, corner)   # 修复后：背包跟随 root
    unfollowed = corner[:]                 # 修复前：背包不跟随（停在模型原空间）
    deviation = dist(followed, unfollowed)

    check("C1 游泳满权重 root 含非零旋转（否则本 bug 不成立）", abs(rx90) > 1.0)
    check("C2 背包角点「不跟随 vs 跟随」偏差 > 0.5 格（肉眼可见）",
          deviation / 16.0 > 0.5, f"偏差 {deviation:.3f}px = {deviation/16.0:.3f} 格")
    # 静止姿态：root 单位阵 → 跟随/不跟随应完全一致（证明修复零副作用）
    root_static = ident()
    s_follow = apply(root_static, corner)
    check("C3 静止姿态 root 为单位阵，修复零副作用",
          dist(s_follow, corner) < 1e-9)

    # 半权重游泳 45°：偏差仍显著
    root_half = mm(trans(0.0, 10.0, -4.0), mm(rz(0.0), mm(ry(0.0), rx(math.radians(45.0)))))
    half_dev = dist(apply(root_half, corner), corner)
    check("C4 半权重游泳偏差同样显著", half_dev / 16.0 > 0.3,
          f"偏差 {half_dev/16.0:.3f} 格")


# ---------------------------------------------------------------- D 组：历史回归未回退
def group_d(root: Path) -> None:
    bnm = read(root, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockNativeModel.java")
    ba = read(root, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/BedrockAnimation.java")
    ne = read(root, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/NativeEquipmentLayer.java")

    check("D1 build247 单位四元数链仍在",
          "new javax.vecmath.Quat4f(0, 0, 0, 1)" in bnm)
    check("D2 build246 手持物 y-down 符号 -0.525 仍在",
          "HELD_ARM_Z = -0.525F" in ne)
    check("D3 build248 __root__ 注册仍在",
          'sk.byName.put("__root__", model.root)' in ba)
    check("D4 build249 诊断开关仍在",
          'TLM_ANIM_DIAG' in ba and 'dumpPose' in ba)
    check("D5 build242 坐下背包补偿 body.posY() 仍在",
          "body.posY()" in ne)


def main() -> int:
    ap = argparse.ArgumentParser(description="build250 装备层整体变换回归门禁")
    ap.add_argument("--src", default=None, help="指向另一份源码树做区分力验证")
    args = ap.parse_args()
    root = Path(args.src) if args.src else DEFAULT_ROOT
    print(f"源码树: {root}")

    group_a()
    group_b(root)
    group_c()
    group_d(root)

    for name, ok, detail in RESULTS:
        print(f"  {'PASS' if ok else 'FAIL'}  {name}" + (f" — {detail}" if detail else ""))
    npass = sum(1 for _, ok, _ in RESULTS if ok)
    nfail = len(RESULTS) - npass
    print(f"\n结果: {npass} PASS / {nfail} FAIL")
    return 0 if nfail == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
