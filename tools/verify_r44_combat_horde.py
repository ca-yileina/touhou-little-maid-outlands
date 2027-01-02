#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r44 战斗手感与群战/蜘蛛专项门禁：删 P 点占位 HUD、CombatFeel 纯决策、近战有效触及/微步/击退/反咬/爬墙/让位、性能缓存与寻路计数。"""
import re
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


def block(text, start_idx):
    b = text.find("{", start_idx)
    depth = 0
    for i in range(b, len(text)):
        if text[i] == "{":
            depth += 1
        elif text[i] == "}":
            depth -= 1
            if depth == 0:
                return text[b:i + 1]
    raise ValueError("unmatched brace")


def method(text, header):
    i = text.find(header)
    if i < 0:
        raise AssertionError(f"missing: {header}")
    return block(text, i)


def strip_comments(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def main():
    feel = (JAVA / "ai/CombatFeel.java").read_text(encoding="utf-8")
    logic = (JAVA / "entity/ai/MaidCombatLogic.java").read_text(encoding="utf-8")
    exe = (JAVA / "entity/task/AttackTaskExecutor.java").read_text(encoding="utf-8")
    goals = (JAVA / "entity/ai/MaidGoals.java").read_text(encoding="utf-8")
    perc = (JAVA / "entity/ai/MaidPerception.java").read_text(encoding="utf-8")
    pickup = (JAVA / "entity/task/MaidItemPickup.java").read_text(encoding="utf-8")
    cdef = (JAVA / "entity/ai/MaidCreeperDefense.java").read_text(encoding="utf-8")
    nav = (JAVA / "entity/ai/navigation/MaidPathNavigate.java").read_text(encoding="utf-8")
    proxy = (JAVA / "client/ClientProxy.java").read_text(encoding="utf-8")
    suite = (JAVA / "runtime/MaidAiSelfTest.java").read_text(encoding="utf-8")
    maid = (JAVA / "entity/EntityMaid.java").read_text(encoding="utf-8")
    brain = (JAVA / "entity/MaidBrainAi.java").read_text(encoding="utf-8")

    print("[A] P 点占位 HUD 已删且 P 点数据/同步/神龛链路未动")
    check("PowerOverlay.java 不存在（git 与归档一致由 verify_all 工作目录保证）",
          not (JAVA / "client/PowerOverlay.java").exists())
    check("ClientProxy 不再注册 new PowerOverlay()",
          "new PowerOverlay" not in proxy and "PowerOverlay" not in strip_comments(proxy))
    power = (JAVA / "data/MaidPower.java").read_text(encoding="utf-8")
    check("MaidPower 数据与 public syncToClient 保留（神龛消耗/登录同步不破）",
          "public static void syncToClient(EntityPlayer player)" in power
          and "MaidPower.syncToClient" in (JAVA / "event/MaidPlayerEvents.java").read_text(encoding="utf-8"))

    print("[B] CombatFeel 纯策略类（零 MC 依赖）与 JUnit")
    check("CombatFeel 零 net.minecraft 导入",
          "import net.minecraft" not in feel)
    check("覆盖宽体有效触及、击退分级、反咬切换、爬墙判定、近战让位与微步纯函数",
          all(k in feel for k in ("effectiveCenterReach(", "meleeStrikeAllowed(", "knockbackStrength(",
                                  "shouldSwitchToCloserBiter(", "wallClimberUnreachableForMelee(",
                                  "followYieldForCloseMelee(", "microStepDuringCooldown(")))
    ft = (TEST / "ai/CombatFeelTest.java").read_text(encoding="utf-8") if (TEST / "ai/CombatFeelTest.java").exists() else ""
    check("CombatFeelTest 存在且覆盖关键方法（含僵尸 2.0 与苦力怕 3.0 保持原值断言）",
          "meleeStrikeAllowsSpiderBodyEdgeAndJumpTolerance" in ft
          and "closerBiterSwitchAvoidsPingPongButSwitchesToRealBiter" in ft)

    print("[C] 近战微操 / 有效触及 / 击退 / 换目标接线")
    mt = method(logic, "public static boolean meleeTick(")
    check("近战用 meleeInStrikeRange + canSeeCached，且隔墙不挥击（!inStrike || !visible 进靠近分支）",
          "meleeInStrikeRange(maid, target)" in mt and "canSeeCached(maid, target)" in mt
          and "if (!inStrike || !visible)" in mt)
    check("近战清除每 tick clearPath 旧写法：只有 !meleeHolding 迁移时才 clearPath + 停 MoveHelper",
          "if (!m.meleeHolding)" in mt and "maid.getNavigator().clearPath();" in mt
          and "maid.getMoveHelper().setMoveTo(" in mt
          and "ticksExisted % 5" not in mt and "m.nextMeleePathTick" in mt)
    check("冷却窗口微推进接入 CombatFeel.microStepDuringCooldown",
          "CombatFeel.microStepDuringCooldown(" in mt and "1.05D" in mt)
    check("meleeTick 保留 r40 挥击前/追击前收回副手盾锚点与拒绝命中冷却契约",
          "maid.resetActiveHand()" in mt
          and mt.index("maid.setMeleeCooldown(") < mt.index("target.attackEntityFrom(")
          and "if (hit) {" in mt)
    kb = method(logic, "private static void applyMeleeKnockback(")
    check("苦力怕零击退保留且蜘蛛/普通怪走 CombatFeel 击退分级",
          "if (target instanceof EntityCreeper) return;" in kb and "CombatFeel.knockbackStrength(" in kb)
    check("meleeReach 保留好感度成长与苦力怕 CREEPER_MELEE_REACH 3.0 特判（未破坏 case 50）",
          "FavorabilityTiers26.tierFor(maid.getFavorability()).attackDistancePlus()" in logic
          and "CreeperDoctrine.CREEPER_MELEE_REACH" in method(logic, "public static double meleeReach(EntityMaid maid, EntityLivingBase target)"))

    ref = method(logic, "public static void refreshAttackTarget(")
    check("refreshAttackTarget 保留 r40 门禁锚点（shouldSwitchUrgent/Ordinary + ORDINARY_RESCAN_INTERVAL）",
          all(k in ref for k in ("prepareCombatActivity", "isCreeperTargetPinned", "shouldSwitchUrgentTarget",
                                 "shouldSwitchOrdinaryTarget", "ORDINARY_RESCAN_INTERVAL")))
    check("refreshAttackTarget 接入 closerBiterCandidate（贴身反咬）与非工作反应式周期重扫（无主动索敌）",
          "closerBiterCandidate(maid, target)" in ref
          and "reactiveReasonFor" in logic
          and "else {" in ref and "scanNearestVisible(maid)" in ref)
    check("每 tick 先判 ORDINARY_RESCAN_INTERVAL 整数冷却再打视线（canSeeCached）",
          ref.index("now - maid.getLastOrdinaryTargetScanTick() >= CombatPolicy.ORDINARY_RESCAN_INTERVAL")
          < ref.rindex("canSeeCached(maid, target)"))
    ew = method(logic, "public static boolean ensureTaskWeapon(")
    check("ensureTaskWeapon 有每 tick 记忆且内层保留 r39 四层字面量",
          "m.weaponComputed" in ew and "ensureTaskWeaponInner(maid)" in ew
          and "if (hasTaskWeapon(maid))" in logic and "return maid.equipFromBackpack(" in logic)
    cs = method(logic, "public static boolean canSeeCached(")
    check("canSeeCached 真实委托 maid.canEntityBeSeen 并做 tick 缓存（不是假可见）",
          "maid.canEntityBeSeen(target)" in cs and "m.losCache" in cs and "m.tick != maid.ticksExisted" in method(logic, "private static TickMemo memo("))

    print("[D] 爬墙过滤 / 扫描限数 / 失明节流 / FOLLOW 贴身让位")
    sv = method(logic, "private static EntityLivingBase scanVisible(")
    check("近战扫描过滤 isWallClimberOutOfMelee，远程不套近战爬墙限制",
          "isWallClimberOutOfMelee(maid, candidate)" in sv and "rangedScan" in sv
          and "CombatFeel.wallClimberUnreachableForMelee(" in logic)
    check("扫描先预筛再对前 SCAN_LOS_CAP 只打 LOS，保留一次 BFS 与 fallback 字面量",
          "pre.subList(0, SCAN_LOS_CAP)" in sv and "if (!canSeeCached(maid, candidate)) continue;" in sv
          and "MaidReachability.around(maid, (int) Math.ceil(range), SCAN_Y_RANGE)" in sv
          and "reach.canReach(MaidReachability.probePos(maid, s.entity))" in sv)
    check("AttackTaskExecutor 失明扫描加 lastUnseenScanTick 下限节流且近战 needsRepath 同口径",
          "lastUnseenScanTick" in method(exe, "public boolean tick(")
          and "MaidCombatLogic.meleeInStrikeRange(maid, target)" in method(exe, "public boolean tick("))
    fg = method(goals, "public boolean canContinue(", )
    fg_cls = block(goals, goals.index("public static final class FollowGoal"))
    check("FollowGoal.canContinue 接入 CombatFeel.followYieldForCloseMelee 且保留 combatFollowStopDistance",
          "followYieldForCloseMelee(" in fg_cls and "combatFollowStopDistance" in fg_cls)

    print("[E] 性能减负（苦力怕 AABB 缓存 / 拾取节流 / 战斗不跑拾取 BFS / 寻路计数）")
    st = method(cdef, "public static EntityCreeper selfThreat(")
    ot = method(cdef, "public static EntityCreeper ownerThreat(")
    r53_test = (ROOT / "src/test/java/com/github/tartaricacid/touhoulittlemaid/ai/CreeperDoctrineTest.java").read_text(encoding="utf-8")
    r53_move = (JAVA / "entity/ai/MaidMovement.java").read_text(encoding="utf-8")
    check("撤离候选同时避开所有点燃苦力怕爆炸球并检查整条路径",
          "escapeRouteSafe" in (JAVA / "ai/CreeperDoctrine.java").read_text(encoding="utf-8")
          and "escapePathSafe(maid, path)" in r53_move
          and "getPathPointFromIndex(i)" in r53_move
          and "fallbackBlasts.routeSafe" in r53_move
          and "escapeRouteRejectsAnUnsafeIntermediateSegment" in r53_test)
    check("苦力怕 selfThreat/ownerThreat 有 2~3 tick 缓存且保留 mostUrgent/armed 原逻辑",
          "SELF_SLOTS.get(maid)" in st and "CreeperDoctrine.mostUrgent" in st and "swelling[i] = armed(creeper)" in st
          and "OWNER_SLOTS.get(maid)" in ot and "CreeperDoctrine.mostUrgent" in ot)
    check("MaidBrainAi 仍调用 MaidCreeperDefense.selfThreat(maid)（旧苦力怕门禁契约不变）",
          "MaidCreeperDefense.selfThreat(maid)" in brain)
    ab = method(pickup, "public static int absorbNearby(")
    check("absorbNearby 2 tick 节流且四类拾取辅助方法仍在文件中",
          "LAST_ABSORB_TICK" in ab
          and all(n in pickup for n in ("absorbItems", "absorbArrows", "absorbXp", "absorbPowerPoints")))
    check("交战期间 refreshActivities 跳过 findPickup BFS",
          "isCombatTask(maid)" in method(perc, "public void refreshActivities(")
          and "findPickup(maid)" in perc)
    check("MaidPathNavigate 暴露 pathSearchCount / pathClearCount 计数器并接入 getPathToPos 与 clearPath",
          "public static long pathSearchCount()" in nav and "public static long pathClearCount()" in nav
          and "super.getPathToPos(pos)" in nav and "pathClearCalls++;" in nav)

    print("[F] 硬红线与自检扩到 86 题")
    check("仍 16 个 Goal、恰好 5 个 requiresMovement=false、canUse 纯读",
          len(re.findall(r"boolean canUse\(EntityMaid maid, MaidPerception p\)", goals)) == 16
          and len(re.findall(r"requiresMovement\(\)\s*\{\s*return false;\s*\}", goals)) == 5)
    can_use_bodies = []
    pos = 0
    while True:
        i = goals.find("boolean canUse(EntityMaid maid, MaidPerception p)", pos)
        if i < 0:
            break
        can_use_bodies.append(block(goals, i))
        pos = i + 30
    dirty = [b for b in can_use_bodies if re.search(r"--|\+\+|this\.\w+\s*=(?!=)", strip_comments(b))]
    check("16 个 canUse 方法体无自增减/字段赋值", not dirty)
    move_entries = re.findall(r"\b(?:moveTo|moveToEscape)\s*\(\s*maid\s*,",
                              (JAVA / "entity/ai/MaidMovement.java").read_text(encoding="utf-8"))
    check("MaidGoals 内 MaidMovement.moveTo 仍 5 处、MaidMovement 内统一移动入口 5 处 + 2 个直走兜底",
          len(re.findall(r"MaidMovement\.moveTo\s*\(", goals)) == 5
          and len(move_entries) == 5
          and "walkDirectlyTowards(maid, candidateX" in r53_move
          and "walkDirectlyTowards(maid, maid.posX + away.x" in r53_move)
    check("EntityMaid 非注释 panicAllowed 恰好 2 处；无苦力怕躲女仆/踹飞冲量",
          strip_comments(maid).count("MaidCombatLogic.panicAllowed") == 2
          and not (JAVA / "entity/ai/CreeperAvoidMaidGoal.java").exists()
          and not (JAVA / "event/MaidWorldEvents.java").exists()
          and "SHOVE_IMPULSE" not in logic)
    new_cases = ["spider_wide_low_reach_hit", "spider_knockback_no_treadmill",
                 "spider_wall_climber_not_chased_forever", "closer_spider_biter_switch",
                 "nonwork_reactive_new_attacker_no_decoy", "melee_horde_clearpath_and_astar_bounded",
                 "melee_close_horde_yields_over_follow", "nonwork_biter_not_tunnel_vision"]
    check("自检扩至 86 题（caseIndex >= 86）且 8 个新用例名称/分支齐全",
          "caseIndex > lastCase" in suite and all(n in suite for n in new_cases)
          and "case 85 -> {" in suite and "setupR44CombatCase(caseIndex)" in suite)
    check("群战自检直接统计 pathClearCount / pathSearchCount 与伤害指标",
          "horde_metrics:" in suite and "pathClearCount()" in suite and "pathSearchCount()" in suite)

    print(f"\nRESULT: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    raise SystemExit(main())
