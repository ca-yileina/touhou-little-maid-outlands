package com.github.tartaricacid.touhoulittlemaid.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** r44 CombatFeel 纯策略测试（零 MC 依赖）。 */
class CombatFeelTest {

    @Test
    void normalMobsKeepStandardReachWhileWideSpiderGetsBodyAllowance() {
        // 僵尸/苦力怕半宽 0.3 → 中心距与旧值完全一致（case 22 / case 50 不受影响）
        assertEquals(2.0D, CombatFeel.effectiveCenterReach(2.0D, 0.3D), 1e-9);
        assertEquals(3.0D, CombatFeel.effectiveCenterReach(3.0D, 0.3D), 1e-9);
        // 蜘蛛半宽 0.7 → 中心距从 2.0 放宽到 2.4（壳边距 2.4 - 0.7 = 1.7m）
        assertEquals(2.4D, CombatFeel.effectiveCenterReach(2.0D, 0.7D), 1e-9);
        // 好感度提高时基础触及仍叠加
        assertEquals(5.4D, CombatFeel.effectiveCenterReach(5.0D, 0.7D), 1e-9);
    }

    @Test
    void meleeStrikeAllowsSpiderBodyEdgeAndJumpTolerance() {
        // 中心水平距 2.3m 的蜘蛛（dx²+dz² = 5.29）够得着，2.6m 够不着
        assertTrue(CombatFeel.meleeStrikeAllowed(2.3D * 2.3D, 0.0D, 2.0D, 0.7D, 0.9D));
        assertFalse(CombatFeel.meleeStrikeAllowed(2.6D * 2.6D, 0.0D, 2.0D, 0.7D, 0.9D));
        // 同样 2.3m 的僵尸（窄体）不够得着（保持 2.0 标准触及）
        assertFalse(CombatFeel.meleeStrikeAllowed(2.3D * 2.3D, 0.0D, 2.0D, 0.3D, 1.95D));
        // 蜘蛛跳起 dy=1.2 容差内仍可命中，跳到极高处 1.9 则不可
        assertTrue(CombatFeel.meleeStrikeAllowed(1.5D * 1.5D, 1.2D, 2.0D, 0.7D, 0.9D));
        assertFalse(CombatFeel.meleeStrikeAllowed(1.5D * 1.5D, 1.9D, 2.0D, 0.7D, 0.9D));
    }

    @Test
    void knockbackNeverShovesCreepersAndReducesSpiderTreadmill() {
        assertEquals(0.0F, CombatFeel.knockbackStrength(true, false, 2), 1e-6);
        assertEquals(0.14F, CombatFeel.knockbackStrength(false, true, 0), 1e-6);
        assertEquals(0.22F, CombatFeel.knockbackStrength(false, false, 0), 1e-6);
        assertTrue(CombatFeel.knockbackStrength(false, true, 1) > CombatFeel.knockbackStrength(false, true, 0));
    }

    @Test
    void closerBiterSwitchAvoidsPingPongButSwitchesToRealBiter() {
        // 候选不是正在咬我们的怪 → 不切
        assertFalse(CombatFeel.shouldSwitchToCloserBiter(5.0D, 1.3D, false, 50L));
        // 持有不足 4 tick → 不切
        assertFalse(CombatFeel.shouldSwitchToCloserBiter(5.0D, 1.3D, true, 3L));
        // 5m 锁着的怪 vs 1.3m 正咬我们的蜘蛛 → 立即切
        assertTrue(CombatFeel.shouldSwitchToCloserBiter(5.0D, 1.3D, true, 4L));
        // 2m vs 3m 同时咬我们的两只怪（距离差 1m）→ 不切（保住 case 60 粘滞）
        assertFalse(CombatFeel.shouldSwitchToCloserBiter(3.0D, 2.0D, true, 10L));
        // 当前无目标（currentDist < 0）→ 切
        assertTrue(CombatFeel.shouldSwitchToCloserBiter(-1.0D, 3.0D, true, 4L));
    }

    @Test
    void wallClimberDetectedOnlyWhenUnsupportedAndHigh() {
        assertTrue(CombatFeel.wallClimberUnreachableForMelee(maidY() + 3.0D, maidY(), false));
        assertFalse(CombatFeel.wallClimberUnreachableForMelee(maidY() + 3.0D, maidY(), true));
        assertFalse(CombatFeel.wallClimberUnreachableForMelee(maidY() + 0.5D, maidY(), false));
        assertFalse(CombatFeel.wallClimberUnreachableForMelee(maidY() - 2.0D, maidY(), false));
    }

    private static double maidY() { return 64.0D; }

    @Test
    void followYieldsOnlyForCloseMeleeTargetsNeverForRanged() {
        assertTrue(CombatFeel.followYieldForCloseMelee(false, 3.5D, true));
        assertFalse(CombatFeel.followYieldForCloseMelee(false, 3.5D, false));
        assertFalse(CombatFeel.followYieldForCloseMelee(false, 6.5D, true));
        assertFalse(CombatFeel.followYieldForCloseMelee(true, 3.5D, true));
    }

    @Test
    void microStepOnlyDuringCooldownWhenTargetDriftsOutward() {
        // 近战冷却未好、可见、目标漂到 2.2m（中心半宽 0.7 → 边距 1.5 触发）→ 微步
        assertTrue(CombatFeel.microStepDuringCooldown(2.2D, 0.7D, 2.0D, true, false));
        // 冷却已好 → 交给挥击分支，不微步
        assertFalse(CombatFeel.microStepDuringCooldown(2.2D, 0.7D, 2.0D, true, true));
        // 不可见 → 不盲走
        assertFalse(CombatFeel.microStepDuringCooldown(2.2D, 0.7D, 2.0D, false, false));
    }
}
