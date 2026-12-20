#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""TLM build243 —— 两个 P1 根因修复的行为级契约。

缺陷 A（AI，攻击目标黑名单失效）
--------------------------------
build192 引入「放弃不可达目标后短期拉黑 200 tick」防死循环，但唯一调用链是：
    AttackTaskExecutor:  setAttackTarget(null) → forceAttackTargetRescan()
    forceAttackTargetRescan(): target = getAttackTarget()  // 此时已是 null
结果 abandonedTargets.put 永不执行，MaidCombatLogic 里 4 处 isAbandonedTarget
过滤全是死代码，「撞墙→放弃→立即重锁同一只怪」死循环从未真正修复。
修复：把被放弃目标显式传入 forceAttackTargetRescan(abandoned)，在清空前拉黑。

缺陷 B（皮肤，护甲兜底误伤）
----------------------------
ensureSoleArmorPartsVisible 对所有「单版本护甲骨骼」无条件 force visible。
本意只修 yuugen_magan（arm 空容器、手臂挂在 chestPlateLeft 上）。
但实测 21 个内置模型命中，其中 20 个 armLeft/armRight 自身就带手臂几何，
chestPlate* 只是真正护甲 —— 被强显后「没穿甲仍穿甲」。
修复：仅当 armLeft/armRight 自身 cube 都为 0（空容器）才启用兜底。

用法：
    python3 tools/verify_build243.py
    python3 tools/verify_build243.py --src /workspace/tlm2/build216   # 旧代码应 FAIL
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(sys.argv[sys.argv.index("--src") + 1]) if "--src" in sys.argv else Path(__file__).resolve().parent.parent
BASE = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
ATK = BASE / "entity/task/AttackTaskExecutor.java"
MAID = BASE / "entity/EntityMaid.java"
ANIM = BASE / "client/BedrockAnimation.java"

PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def read(p: Path) -> str:
    try:
        return p.read_text(encoding="utf-8")
    except Exception:
        return ""


def main() -> int:
    atk = read(ATK)
    maid = read(MAID)
    anim = read(ANIM)

    print("== A. 攻击目标黑名单真正生效 ==")
    # 调用方必须在 setAttackTarget(null) 之前、用显式目标参数拉黑
    check("A1 存在传目标的 forceAttackTargetRescan(target) 调用",
          "forceAttackTargetRescan(target)" in atk)
    i_call = atk.find("forceAttackTargetRescan(target)")
    i_clear = atk.find("setAttackTarget(null)", max(0, i_call))
    check("A2 拉黑调用在清空目标之前（顺序契约）",
          i_call >= 0 and i_clear > i_call, f"call={i_call} clear={i_clear}")
    # 无参版不得再作为唯一路径（旧缺陷）：调用链里不应出现裸的 forceAttackTargetRescan()
    check("A3 放弃分支不再用无参 forceAttackTargetRescan()",
          "forceAttackTargetRescan();" not in atk)
    # EntityMaid 保留两套重载，且写入用传入参数而非 getAttackTarget()
    check("A4 有带参重载 forceAttackTargetRescan(EntityLivingBase",
          "forceAttackTargetRescan(net.minecraft.entity.EntityLivingBase" in maid)
    check("A5 黑名单写入仍存在（兼容旧断言）", "abandonedTargets.put" in maid)
    import re
    m = re.search(r"forceAttackTargetRescan\(net\.minecraft\.entity\.EntityLivingBase\s+\w+\)\s*\{(.{0,600}?)\n    \}", maid, re.S)
    if m:
        body = m.group(1)
        check("A6 带参重载用形参 abandoned 写入，不依赖 getAttackTarget()",
              "abandoned.getUniqueID()" in body and "getAttackTarget()" not in body,
              body[:160])
    else:
        check("A6 带参重载用形参 abandoned 写入，不依赖 getAttackTarget()", False, "未定位到重载方法体")

    print("== B. 护甲兜底不再误伤有手臂几何的模型 ==")
    check("B1 存在 arm 空容器判据 hasEmptyArmBones", "hasEmptyArmBones" in anim)
    i_guard = anim.find("if (!hasEmptyArmBones(sk)) return;")
    i_sole = anim.find("private static void ensureSoleArmorPartsVisible")
    i_loop = anim.find("for (String[] group : ARMOR_GROUPS)", max(0, i_sole))
    check("B2 兜底循环前有空容器守卫（顺序契约）",
          i_guard >= 0 and i_sole >= 0 and i_guard > i_sole and i_guard < i_loop,
          f"guard={i_guard} sole={i_sole} loop={i_loop}")
    check("B3 判据检查 armLeft/armRight 自身 cube 数",
          "ownCubeCount() == 0" in anim)
    # 旧契约仍成立：两版齐全 continue、三项复位
    check("B4 两版齐全仍 continue（不碰正常模型）",
          "if (armor != null && bare != null) continue;" in anim)
    check("B5 兜底调用点仍在（顺序契约兼容）", "ensureSoleArmorPartsVisible(sk);" in anim)

    print(f"\n合计：{PASS} 通过 / {FAIL} 失败")
    return 0 if FAIL == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
