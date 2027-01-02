#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r39 门禁：修复 r38 把战斗做差的回归。

r38 的 ensureTaskWeapon 要求「主手正拿本任务理想武器」，否则停战，导致
拿剑的远程女仆、弓/御币用坏的远程女仆全部站桩不动（用户反馈「战斗变差」）。
r39 保留「空手不攻击」契约，但恢复 r37 的进攻性，分三层：
  1) 主手已是本任务理想武器 → 开战（专属弹道）；
  2) 背包有理想武器 → 自动换装开战；
  3) 主手拿着任意物品 → 开战，执行器按 canShoot=false 退回近战（r37 行为）；
  4) 真正空手（手里+背包都摸不到武器）→ 不索敌、不攻击。
苦力怕补刀 / 护主这类不经过执行器换装的旁路改用只读 canEngage（手里/背包
有武器即可），不再误用过严的 hasTaskWeapon。
自检新增 case 54 ranged_sword_falls_back_to_melee 直接回归该场景。
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

PASS = FAIL = 0


def check(label: str, ok: bool) -> None:
    global PASS, FAIL
    if ok:
        PASS += 1
        print(f"  PASS {label}")
    else:
        FAIL += 1
        print(f"  FAIL {label}")


def read(p: Path) -> str:
    return p.read_text(encoding="utf-8")


def main() -> int:
    logic = read(JAVA / "entity/ai/MaidCombatLogic.java")

    print("[A] ensureTaskWeapon 三层门控（修 r38 过严，恢复 r37 进攻性）")
    esp = logic.find("public static boolean ensureTaskWeapon(EntityMaid maid)")
    ebody = logic[esp:esp + 1800]
    check("ensureTaskWeapon 先看 hasTaskWeapon（理想武器在手直接开战）",
          "if (hasTaskWeapon(maid))" in ebody)
    check("ensureTaskWeapon 背包有理想武器则 equipFromBackpack 换装",
          "equipFromBackpack" in ebody and "isTaskWeapon(taskId, stack)" in ebody)
    check("ensureTaskWeapon 主手有任意物品即允许开战（r37 近战退路，修 r38 站桩）",
          "!maid.getHeldItemMainhand().isEmpty()" in ebody)
    check("ensureTaskWeapon 真空手才返回 false：末尾仍尝试从背包补武器再兜底",
          "return maid.equipFromBackpack(" in ebody and "|| MaidCombatLogic.isAssaultWeapon(stack)" in ebody)

    print("[B] canEngage 只读旁路（苦力怕补刀 / 护主锁定）")
    csp = logic.find("public static boolean canEngage(EntityMaid maid)")
    cbody = logic[csp:csp + 1200]
    check("canEngage 只读判定：主手非空或背包有武器即可战",
          "public static boolean canEngage(EntityMaid maid)" in logic
          and "!maid.getHeldItemMainhand().isEmpty()" in cbody
          and "getMaidInventory()" in cbody)
    check("canEngage 不产生装备副作用（只读，无 equipFromBackpack）",
          "equipFromBackpack" not in cbody)

    cdef = read(JAVA / "entity/ai/MaidCreeperDefense.java")
    cf = cdef.find("public static boolean canFinish(EntityMaid maid, EntityCreeper creeper)")
    check("MaidCreeperDefense.canFinish 用 canEngage（不再误用 hasTaskWeapon）",
          "MaidCombatLogic.canEngage(maid)" in cdef[cf:cf + 700]
          and "MaidCombatLogic.hasTaskWeapon(maid)" not in cdef[cf:cf + 700])
    brain = read(JAVA / "entity/MaidBrainAi.java")
    ot = brain.find("MaidCreeperDefense.ownerThreat(maid)")
    check("MaidBrainAi 苦力怕护主锁定用 canEngage",
          "MaidCombatLogic.canEngage(maid)" in brain[ot:ot + 420])

    print("[C] 空手不攻击契约仍在（r38 需求未被回退）")
    exe = read(JAVA / "entity/task/AttackTaskExecutor.java")
    tick = exe[exe.find("public boolean tick(EntityMaid maid)"):
               exe.find("public boolean tick(EntityMaid maid)") + 1600]
    check("AttackTaskExecutor.tick 仍以 ensureTaskWeapon 为开头门控（空手直接退出）",
          "if (!MaidCombatLogic.ensureTaskWeapon(maid))" in tick and "return false;" in tick)
    ref = logic[logic.find("public static void refreshAttackTarget(EntityMaid maid)"):
                logic.find("public static void refreshAttackTarget(EntityMaid maid)") + 1200]
    check("refreshAttackTarget 空手时清目标（active && !ensureTaskWeapon）",
          "if (active && !ensureTaskWeapon(maid))" in ref and "setAttackTarget(null)" in ref)
    fa = logic.find("public static EntityLivingBase findAttackTarget(EntityMaid maid)")
    check("findAttackTarget 空手直接返回 null",
          "if (!ensureTaskWeapon(maid)) return null;" in logic[fa:fa + 400])
    maid = read(JAVA / "entity/EntityMaid.java")
    tr = maid.find("public boolean tryRefreshAttackTarget()")
    check("EntityMaid.tryRefreshAttackTarget 入口仍门控空手",
          "ensureTaskWeapon(this)" in maid[tr:tr + 1800])

    print("[D] 自检回归用例 case 54")
    st = read(ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/runtime/MaidAiSelfTest.java")
    check("新增 case 54 ranged_sword_falls_back_to_melee",
          '"ranged_sword_falls_back_to_melee"' in st
          and "case 54 -> setupRangedWithSwordMelee();" in st
          and "private void setupRangedWithSwordMelee()" in st)
    ssp = st.find("private void setupRangedWithSwordMelee()")
    sbody = st[ssp:ssp + 900]
    check("case 54 场景：远程任务 + 主手剑 + 背包无弓（强制走近战退路）",
          'maid.setTaskId("ranged_attack")' in sbody
          and "getMaidInventory().clear()" in sbody
          and "giveTestSword()" in sbody)
    check("自检总数扩展到 70（caseIndex >= 70）",
          "caseIndex > lastCase" in st)
    check("case 53 空手不攻击用例保留",
          '"empty_hand_no_attack"' in st and "setupEmptyHandNoAttack()" in st)

    print(f"\nRESULT: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
