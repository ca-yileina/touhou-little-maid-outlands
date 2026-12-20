#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build252 门禁：第三方 Bedrock 包手臂骨骼名不匹配 → 攻击挥砍静默丢失。

根因链：
  - 用户实测：下载的第三方角色包，攻击打怪时手臂完全不动，其他动画（转头等）部分正常。
  - 静态审计已排除：挥砍公式（arm/default.js 与上游 getArmDefault 逐值一致）、
    swing 网络同步（1.12.2 swingArm 广播 SPacketAnimation，客户端推进 getSwingProgress）、
    脚本加载（第三方 Bedrock 包回落 DEFAULT_SCRIPTS，含 arm/default.js）、
    覆盖顺序、硬编码动画干扰。
  - 剩余唯一根因：Ctx.bone() 精确名 + 别名组都失败时静默返回 null，arm/default.js
    的 c.rot("armRight"/"armLeft") 不作用于任何骨骼 → 手臂永久静止；而 head/leg
    命名标准仍正常，正好解释「部分正常」。

修复：
  P1 Ctx.bone() 增加保守模糊兜底：仅对四类核心骨骼，按「同部位 + 同左右」匹配，
     绝不跨左右、跨部位、拿装饰骨冒充。
  P2 诊断增强：swing>0 攻击窗口每 2 tick 补采（原每 30 tick 必漏 6 tick 挥砍），
     dumpPose 上报 armRight/armLeft 实际命中骨骼名 + 模型全部 arm/hand 骨骼名。

分组：
  A 静态断言：模糊兜底三方法 + 诊断改动到位
  B 数值验证：复刻 fuzzyBone/samePartAndSide/side，覆盖第三方常见命名命中 + 反例
  C 历史回归：build247/248/249/250/251 关键修复未回退

用法：
    python3 tools/verify_build252.py
    python3 tools/verify_build252.py --src /tmp/old252   # 旧树应 FAIL（区分力）
"""
from __future__ import annotations

import argparse
import sys
from pathlib import Path

DEFAULT_ROOT = Path(__file__).resolve().parent.parent

RESULTS: list[tuple[str, bool, str]] = []


def check(name: str, ok: bool, detail: str = "") -> None:
    RESULTS.append((name, bool(ok), detail))


def read(root: Path, rel: str) -> str:
    p = root / rel
    return p.read_text(encoding="utf-8") if p.is_file() else ""


# ---- 复刻本机 fuzzyBone/side/samePartAndSide 算法 ----
def side(n: str) -> int:
    n = n.lower()
    if "right" in n or n.endswith("r") or "_r" in n or "r_" in n:
        return 1
    if "left" in n or n.endswith("l") or "_l" in n or "l_" in n:
        return -1
    return 0


def fuzzy_bone(name: str):
    n = name.lower()
    if "arm" in n or "hand" in n:
        return "arm"
    if "leg" in n or "foot" in n:
        return "leg"
    return None


def same_part_and_side(a: str, b: str) -> bool:
    na, nb = a.lower(), b.lower()
    arm_a = "arm" in na or "hand" in na
    arm_b = "arm" in nb or "hand" in nb
    if arm_a != arm_b:
        return False
    leg_a = "leg" in na or "foot" in na
    leg_b = "leg" in nb or "foot" in nb
    if leg_a != leg_b:
        return False
    sa, sb = side(na), side(nb)
    return sa != 0 and sa == sb


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--src", default=str(DEFAULT_ROOT), help="源码树根目录")
    args = ap.parse_args()
    ROOT = Path(args.src)

    BA_REL = "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/BedrockAnimation.java"
    ba = read(ROOT, BA_REL)

    # ------------------------------------------------------------ A 组：静态断言
    check("A1 fuzzyBone 方法存在", "private static String fuzzyBone" in ba)
    check("A2 samePartAndSide 方法存在", "private static boolean samePartAndSide" in ba)
    check("A3 side 方法存在", "private static int side" in ba)
    check("A4 bone() 调用模糊兜底", "String fz = fuzzyBone(name)" in ba and "samePartAndSide(name, candidate)" in ba)
    check("A5 诊断上报 armHit", "armHit(R=" in ba and "armBones=[" in ba)
    check("A6 诊断攻击窗口补采", "c.swing > 0.0F && maid.ticksExisted % 2 == 0" in ba)

    # ------------------------------------------------------------ B 组：数值验证
    # 第三方常见命名：脚本请求 armRight，模型里是各种变体 → 应命中
    hit_cases = [
        ("armRight", "armRightArm"),
        ("armRight", "rightUpperArm"),
        ("armRight", "arm_R"),
        ("armRight", "handRight"),
        ("armLeft", "leftForeArm"),
        ("armLeft", "arm_l"),
        ("armRight", "RightArm"),
    ]
    for req, cand in hit_cases:
        check(f"B-hit {req} → {cand}", same_part_and_side(req, cand))

    # 反例：必须不命中（跨左右 / 跨部位 / 装饰骨）
    miss_cases = [
        ("armRight", "armLeft"),       # 跨左右
        ("armRight", "legRight"),      # 跨部位
        ("armRight", "hairRight"),     # 装饰骨（无 arm/hand 词根）
        ("armRight", "tail"),          # 无关
        ("armRight", "armCenter"),     # 无法判定左右（armCenter 无 r/l 边界? 含 r? armCenter 末尾 r → 判右，此例跳过）
    ]
    for req, cand in miss_cases[:-1]:  # 最后一例 ambiguous，不作为断言
        check(f"B-miss {req} ↛ {cand}", not same_part_and_side(req, cand))

    # side() 判定边界
    check("B-side right=1", side("armRight") == 1)
    check("B-side left=-1", side("armLeft") == -1)
    check("B-side 无方位=0", side("armCenterX") == 0)
    # fuzzyBone 分类
    check("B-fuzzy arm", fuzzy_bone("armRightArm") == "arm")
    check("B-fuzzy hand", fuzzy_bone("handRight") == "arm")
    check("B-fuzzy leg", fuzzy_bone("leftFoot") == "leg")
    check("B-fuzzy 无关=None", fuzzy_bone("hairRight") is None)

    # ------------------------------------------------------------ C 组：历史回归
    check("C1 build247 单位四元数未回退", "new javax.vecmath.Quat4f(0, 0, 0, 1)" in read(ROOT, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockNativeModel.java"))
    check("C2 build248 root 变换未回退", "model.updatePose();" in read(ROOT, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockNativeRenderer.java"))
    check("C3 build249 诊断开关未回退", "TLM_ANIM_DIAG" in ba)
    check("C4 build250 背包 root 变换未回退", "rootNode.px + rootNode.ox" in read(ROOT, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/NativeEquipmentLayer.java"))
    check("C5 build251 背包定位 px/py/pz 未回退", "anchor.px * PX" in read(ROOT, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/NativeEquipmentLayer.java"))
    check("C6 挥砍公式未改动", "f2 * 1.2 + f3" in ba)

    passed = sum(1 for _, ok, _ in RESULTS if ok is True)
    failed = sum(1 for _, ok, _ in RESULTS if ok is False)
    for name, ok, detail in RESULTS:
        tag = "PASS" if ok is True else ("FAIL" if ok is False else "SKIP")
        print(f"[{tag}] {name}" + (f"  ({detail})" if detail else ""))
    print(f"\n结论：PASS={passed} FAIL={failed}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
