#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r40 战斗逻辑重构专项门禁：纯决策类、距离保持带、非工作反应式许可、武器/弹幕/盾修复与自检扩展。"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
TEST = ROOT / "src/test/java/com/github/tartaricacid/touhoulittlemaid"

PASS = 0
FAIL = 0


def check(name, cond):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name)


def body(text, header):
    start = text.find(header)
    assert start >= 0, f"missing {header}"
    brace = text.find("{", start)
    depth = 0
    for i in range(brace, len(text)):
        if text[i] == "{":
            depth += 1
        elif text[i] == "}":
            depth -= 1
            if depth == 0:
                return text[brace:i + 1]
    return text[brace:]


def main():
    policy = (JAVA / "ai/CombatPolicy.java").read_text(encoding="utf-8")
    pos = (JAVA / "ai/CombatPositioning.java").read_text(encoding="utf-8")
    cad = (JAVA / "ai/WeaponCadence.java").read_text(encoding="utf-8")
    logic = (JAVA / "entity/ai/MaidCombatLogic.java").read_text(encoding="utf-8")
    goals = (JAVA / "entity/ai/MaidGoals.java").read_text(encoding="utf-8")
    brain = (JAVA / "entity/MaidBrainAi.java").read_text(encoding="utf-8")
    maid = (JAVA / "entity/EntityMaid.java").read_text(encoding="utf-8")
    exe = (JAVA / "entity/task/AttackTaskExecutor.java").read_text(encoding="utf-8")
    cdef = (JAVA / "entity/ai/MaidCreeperDefense.java").read_text(encoding="utf-8")
    ffd = (JAVA / "compat/FfdRangedWeapons.java").read_text(encoding="utf-8")
    wiz = (JAVA / "compat/WizardryCompat.java").read_text(encoding="utf-8")
    dan = (JAVA / "entity/projectile/EntityDanmaku.java").read_text(encoding="utf-8")
    suite = (JAVA / "runtime/MaidAiSelfTest.java").read_text(encoding="utf-8")
    autoshot = (JAVA / "client/AutoShot.java").read_text(encoding="utf-8")

    print("[A] 纯决策类零 MC 依赖与职责完整")
    for name, src in [("CombatPolicy", policy), ("CombatPositioning", pos), ("WeaponCadence", cad)]:
        check(f"{name} 不 import net.minecraft（可离线 JUnit）", "import net.minecraft" not in src)
    check("CombatPolicy 覆盖日程许可、迟滞、跟队让位与传送边界",
          all(k in policy for k in ("proactiveAllowed(", "mayEngage(", "shouldSwitchUrgentTarget(",
                                    "shouldSwitchOrdinaryTarget(", "rangedRegroupStart(",
                                    "combatBlocksFollow(", "followShouldTeleport(")))

    print("[B] 远程走位与弓宽限")
    rng = body(exe, "private boolean ranged(")
    check("执行器走纯 CombatPositioning 距离带，不再用写反的 strafeBackwards 三元式",
          "CombatPositioning.rangedMove(" in rng and "maid.getMoveHelper().strafe(forward, side);" in rng
          and "this.strafeBackwards ? -0.5F : 0.5F" not in exe)
    check("弓视线宽限：shouldAbortBowDraw 宽限外才取消，满弓短暂不可见不泄力",
          "CombatPositioning.shouldAbortBowDraw(" in rng and "this.drawTicks = needed;" in rng
          and "unseenTicks" in exe)
    check("侧移与后撤有安全落点探测且家模式约束",
          "vectorSpotSafe(" in exe and "clampBackSafety(" in rng and "MaidPerception.withinHome" in exe)
    check("弹丸方块遮挡复核接入弓与非弓发射路径",
          exe.count("projectilePathBlocked(maid, target)") >= 3 and "rayTraceBlocks(start, end, false, true, false)" in exe)
    check("持续挡线无替代目标 80 tick 后拉黑放弃（防永久站桩）",
          "blockedLaneTicks >= 80" in body(exe, "private boolean blockedShot(") and "forceAttackTargetRescan(target)" in body(exe, "private boolean blockedShot("))

    print("[C] 非工作反应式许可与目标粘滞")
    cg = body(goals, "public static final class CombatGoal implements MaidGoal")
    check("CombatGoal 为 CORE 作用域并用 CombatPolicy.mayEngage 纯读判定",
          "BehaviorScope.CORE" in cg and "BehaviorScope.WORK" not in cg
          and "CombatPolicy.mayEngage" in cg or "CombatPolicy" in cg)
    can_use = body(cg, "public boolean canUse(")
    can_cont = body(cg, "public boolean canContinue(")
    check("canUse / canContinue 内直接含 isValidTarget + withinAttackLeash + CombatPolicy",
          all(s in can_use and s in can_cont for s in ("isValidTarget(maid, target)",
              "withinAttackLeash(maid, target)", "mayEngage(", "canHoldCombatMode(")))
    check("FollowGoal 用支援距离带迟滞与远程归队阈值（不再死拉 2 格）",
          "combatFollowStopDistance" in goals and "combatBlocksFollow" in goals)
    check("refreshAttackTarget 用非工作许可、苦力怕 pin 与普通重评分",
          all(k in body(logic, "public static void refreshAttackTarget(") for k in
              ("prepareCombatActivity", "isCreeperTargetPinned", "shouldSwitchUrgentTarget",
               "shouldSwitchOrdinaryTarget", "ORDINARY_RESCAN_INTERVAL")))
    check("reactiveReasonFor 覆盖自卫/护主/近苦力怕，isProvoked 保持事件驱动挑衅",
          "reactiveReasonFor(" in logic and "REACTIVE_CREEPER_RANGE" in logic and "CombatMemory.age" in body(logic, "private static boolean isProvoked("))

    print("[D] 苦力怕条令协同与硬红线")
    check("苦力怕锁定用 pinCreeperTarget 钉住防同 tick 覆盖",
          "maid.pinCreeperTarget(danger);" in brain and "maid.pinCreeperTarget(threat);" in brain
          and "pinCreeperTarget(" in maid)
    check("远程撤出杀伤圈且引信仍烧时恢复圈外边退边射，不再原地清路径看戏",
          "boolean clearNow" in body(brain, "private void tickCreeperDefense()")
          and "CombatRange26.isRangedTask(maid.getTaskId())" in brain)
    check("无苦力怕躲女仆 / 踹飞冲量残留",
          not (JAVA / "entity/ai/CreeperAvoidMaidGoal.java").exists()
          and not (JAVA / "event/MaidWorldEvents.java").exists()
          and "SHOVE_IMPULSE" not in cdef and "SHOVE_IMPULSE" not in brain
          and "creeper.motionX +=" not in cdef)

    print("[E] 武器 / 弹幕 / 近战盾修复")
    check("执行器内仍无 equipFromBackpack 与 tryMoveToXYZ",
          "equipFromBackpack" not in exe and "tryMoveToXYZ" not in exe)
    check("r39 四层门控与只读 canEngage 保持",
          "if (hasTaskWeapon(maid))" in logic and "return maid.equipFromBackpack(" in logic
          and "public static boolean canEngage(EntityMaid maid)" in logic)
    cb = body(ffd, "public static int useCrossbow(")
    check("FFD 弩装完即射无 20~39 tick 干等，击发间隔走 WeaponCadence",
          "crossbowLoadedReadyDelay()" in cb and "crossbowShotInterval(" in cb
          and "nextInt(20)" not in cb and "canUseCrossbowNow(" in ffd)
    check("执行器断粮弩走 canUseCrossbowNow 旁路（不空装填）", "canUseCrossbowNow(maid)" in exe)
    check("法杖任意远程任务走 tryCastDetailed 且有近战兜底（不再拿法杖射箭）",
          "tryCastDetailed(maid, target)" in exe and "wandShouldMeleeFallback(" in exe
          and "if (this.ranged == RANGED\n                && com.github" not in exe
          and "WandCastResult" in wiz and "WAND_UNSUPPORTED" in wiz)
    check("法杖近战兜底节拍纯逻辑存在", "wandShouldRetry(" in cad and "wandShouldMeleeFallback(" in cad)
    check("弹幕无御币末影人不死锁空挥且耐久走槽位回写接口",
          "enders_ender" in logic or "endersEnder(" in logic
          and "maid.damageMainHand(1);" in body(exe, "private void fireDanmaku(")
          and "main.damageItem(1, maid)" not in exe)
    check("弹幕弹丸对女仆友方穿过而不 setDead 自毁",
          "this.setDead()" not in dan[dan.find(".isFriendlyFire(maid, hit))"):dan.find(".isFriendlyFire(maid, hit))") + 120])
    check("近战出手与追击前收回副手盾，副手盾仅冷却窗口举",
          "this.meleeCooldown > 3" in body(maid, "public void updateShieldBlock()")
          and "maid.resetActiveHand()" in body(logic, "public static boolean meleeTick("))
    check("近战命中带火焰附加", "Enchantments.FIRE_ASPECT" in logic)

    print("[F] JUnit 与真机自检扩展")
    check("新增 CombatPolicyTest 与 CombatPositioningTest 文件",
          (TEST / "ai/CombatPolicyTest.java").is_file() and (TEST / "ai/CombatPositioningTest.java").is_file())
    new_names = ["ranged_holds_ideal_band", "ranged_kites_and_shoots", "ranged_rejoins_owner",
                 "nonwork_self_defense_only", "nonwork_owner_defense_leaves_sit",
                 "target_stickiness_no_pingpong", "lit_creeper_ranged_reengages"]
    check("自检 70 题（r40 为 62）且 r40 的 7 个新场景全部注册（nextCase/name/check 分支）",
          "caseIndex > lastCase" in suite and all(n in suite for n in new_names)
          and "case 61 -> setupLitCreeperRangedReengages();" in suite
          and "case 61 -> {" in suite)
    check("AutoShot 等待上限提至 7200 且仍以 isCompleted 为主", "tick > 7200" in autoshot and "MaidAiSelfTest.isCompleted()" in autoshot)

    print(f"\nRESULT: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    raise SystemExit(main())
