package com.github.tartaricacid.touhoulittlemaid.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CombatPolicyTest {

    @Test
    void workAllowsProactiveButIdleRestOnlyReactive() {
        assertTrue(CombatPolicy.mayEngage(MaidActivity.WORK, false));
        assertTrue(CombatPolicy.mayEngage(MaidActivity.RIDE_WORK, false));
        assertFalse(CombatPolicy.mayEngage(MaidActivity.IDLE, false));
        assertFalse(CombatPolicy.mayEngage(MaidActivity.REST, false));
        assertTrue(CombatPolicy.mayEngage(MaidActivity.IDLE, true));
        assertTrue(CombatPolicy.mayEngage(MaidActivity.REST, true));
        assertTrue(CombatPolicy.mayEngage(MaidActivity.RIDE_REST, true));
        assertFalse(CombatPolicy.mayEngage(MaidActivity.PANIC, true));
        assertFalse(CombatPolicy.mayEngage(null, true));
    }

    @Test
    void reactiveReasonAndWakeRules() {
        assertTrue(CombatPolicy.hasReactiveReason(true, false, false, false));
        assertTrue(CombatPolicy.hasReactiveReason(false, true, false, false));
        assertTrue(CombatPolicy.hasReactiveReason(false, false, true, false));
        assertTrue(CombatPolicy.hasReactiveReason(false, false, false, true));
        assertFalse(CombatPolicy.hasReactiveReason(false, false, false, false));
        assertTrue(CombatPolicy.shouldWakeForDefense(true));
        assertFalse(CombatPolicy.shouldWakeForDefense(false));
    }

    @Test
    void urgentSwitchPrioritizesOwnerThreatAndStopsCrossfireFlip() {
        // 普通目标被护主事件即时替换（兼容自检 case 14）
        assertTrue(CombatPolicy.shouldSwitchUrgentTarget(true, false, true, 2, -5.0));
        // 两个骷髅轮流射女仆：当前目标也是自卫事件时，不因后开的一箭立刻换目标
        assertFalse(CombatPolicy.shouldSwitchUrgentTarget(true, false, false, 50, 0.5));
        assertFalse(CombatPolicy.shouldSwitchUrgentTarget(true, false, false, 3, 1.5));
        // 显著更近且已持有足够时间才换
        assertTrue(CombatPolicy.shouldSwitchUrgentTarget(true, false, false, 30, 5.0));
        // 主人遇袭优先级高于贴身自卫：新目标是打主人的，当前不是 → 立即换
        assertTrue(CombatPolicy.shouldSwitchUrgentTarget(true, false, true, 1, -2.0));
        // 当前目标失效/不可见随时换
        assertTrue(CombatPolicy.shouldSwitchUrgentTarget(false, true, false, 1, -10.0));
    }

    @Test
    void ordinaryTargetSwitchUsesUtilityMargin() {
        double cur = TargetScore.combatUtility(8.0, true, false, false, false);
        double slightlyBetter = TargetScore.combatUtility(6.5, true, false, false, false);
        double muchBetter = TargetScore.combatUtility(3.0, true, false, false, false);
        assertFalse(CombatPolicy.shouldSwitchOrdinaryTarget(cur, slightlyBetter));
        assertTrue(CombatPolicy.shouldSwitchOrdinaryTarget(cur, muchBetter));

        double creeper = TargetScore.combatUtility(9.0, true, false, false, true);
        double farZombie = TargetScore.combatUtility(12.0, true, false, false, false);
        assertTrue(CombatPolicy.shouldSwitchOrdinaryTarget(farZombie, creeper));
    }

    @Test
    void meleeLeashMatchesCase27AndCase36() {
        // case 27：ownerDist 20 > leash 16 且 >= teleport 10 → 不阻挡 FOLLOW（去传送归队）
        assertFalse(CombatPolicy.combatBlocksFollow(false, false, 20.0, 16.0, 10.0, 6.0));
        // case 36：ownerDist 12 <= leash 16 → 继续 COMBAT，不触发传送
        assertTrue(CombatPolicy.combatBlocksFollow(false, false, 12.0, 16.0, 10.0, 6.0));
        assertTrue(CombatPolicy.followShouldTeleport(20.0, 10.0, 16.0, true));
        assertFalse(CombatPolicy.followShouldTeleport(12.0, 10.0, 16.0, true));
    }

    @Test
    void closeDefenseProbeOnlyRunsBeforeAnEligibleMeleeFollowTeleport() {
        assertTrue(CombatPolicy.shouldProbeCloseDefense(MaidActivity.WORK, false, true, 10, 10, 16));
        assertTrue(CombatPolicy.shouldProbeCloseDefense(MaidActivity.IDLE, false, true, 16, 10, 16));
        assertFalse(CombatPolicy.shouldProbeCloseDefense(MaidActivity.WORK, false, true, 9.9, 10, 16));
        assertFalse(CombatPolicy.shouldProbeCloseDefense(MaidActivity.WORK, false, true, 16.1, 10, 16));
        assertFalse(CombatPolicy.shouldProbeCloseDefense(MaidActivity.WORK, true, true, 12, 10, 16));
        assertFalse(CombatPolicy.shouldProbeCloseDefense(MaidActivity.WORK, false, false, 12, 10, 16));
        assertFalse(CombatPolicy.shouldProbeCloseDefense(MaidActivity.PANIC, false, true, 12, 10, 16));
        assertTrue(CombatPolicy.followShouldTeleport(12, 10, 16, false));
        assertFalse(CombatPolicy.followShouldTeleport(12, 10, 16, true));
    }

    @Test
    void closeDefenseRejectsInvalidOutOfLeashAndAbandonedThreats() {
        assertTrue(CombatPolicy.isCloseDefenseCandidate(20.25, true, true, false));
        assertFalse(CombatPolicy.isCloseDefenseCandidate(20.26, true, true, false));
        assertFalse(CombatPolicy.isCloseDefenseCandidate(4, false, true, false));
        assertFalse(CombatPolicy.isCloseDefenseCandidate(4, true, false, false));
        assertFalse(CombatPolicy.isCloseDefenseCandidate(4, true, true, true));
    }

    @Test
    void rangedRegroupsWithoutTeleportThrashingOrCloseDragToTwo() {
        double startDist = 6.0;
        double regroupAt = CombatPolicy.rangedRegroupStart(startDist); // 14
        assertEquals(14.0, regroupAt, 1.0e-9);
        assertTrue(CombatPolicy.combatBlocksFollow(true, false, 10.0, 48.0, 10.0, startDist));
        assertFalse(CombatPolicy.combatBlocksFollow(true, false, 15.0, 48.0, 10.0, startDist));
        // 贴脸正在打自己的怪不因跟队归位抛下
        assertTrue(CombatPolicy.combatBlocksFollow(true, true, 15.0, 48.0, 10.0, startDist));
        // 远程归队段内不传送（14 < leash 48），走回去
        assertFalse(CombatPolicy.followShouldTeleport(15.0, 10.0, 48.0, true));
        // 停在支援距离带（startDist+2 = 8）而不是死拉到 2
        double stop = CombatPolicy.combatFollowStopDistance(startDist);
        assertEquals(8.0, stop, 1.0e-9);
        assertFalse(CombatPolicy.followShouldContinue(7.5, stop));
        assertTrue(CombatPolicy.followShouldContinue(9.0, stop));
        // 回到 11（介于 8 和 14 之间）且目标有效时继续战斗，不立刻又触发归队
        assertTrue(CombatPolicy.combatBlocksFollow(true, false, 11.0, 48.0, 10.0, startDist));
    }
}
