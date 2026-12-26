package com.github.tartaricacid.touhoulittlemaid.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CombatPositioningTest {

    @Test
    void bowHoldsBandWithoutPushingTowardTarget() {
        // 弓在 12 格（理想 15 附近）纯横移：forward 必须 = 0，不能再前进贴脸
        var hold = CombatPositioning.rangedMove("ranged_attack", 12.0, 48.0, true, 0.0, true, true, true);
        assertFalse(hold.pathApproach());
        assertFalse(hold.retreating());
        assertEquals(0.0F, hold.forward(), 1.0e-6F);
        assertTrue(hold.strafe() != 0.0F);
    }

    @Test
    void closeBowRetreatsAndNeverApproachesInsideRetreatLine() {
        var back = CombatPositioning.rangedMove("ranged_attack", 3.0, 48.0, true, 0.0, true, true, true);
        assertTrue(back.retreating());
        assertTrue(back.forward() < 0.0F);
        // 超过 holdAbove（18）且仍在射程内 → 寻路接近而非 strafe 慢蹭
        var far = CombatPositioning.rangedMove("ranged_attack", 35.0, 48.0, true, 0.0, true, true, true);
        assertTrue(far.pathApproach());
        // 超出武器射程（49 > 48）→ 寻路接近
        var out = CombatPositioning.rangedMove("ranged_attack", 49.0, 48.0, true, 0.0, true, true, true);
        assertTrue(out.pathApproach());
    }

    @Test
    void crossbowDoesNotWalkToPointBlank() {
        // 弩旧逻辑在 >4 格一直往前冲；新逻辑在 8 格保持，在 3 格后撤
        var at8 = CombatPositioning.rangedMove("crossbow_attack", 8.0, 64.0, true, 0.0, false, true, true);
        assertEquals(0.0F, at8.forward(), 1.0e-6F);
        assertFalse(at8.pathApproach());
        var at3 = CombatPositioning.rangedMove("crossbow_attack", 3.0, 64.0, true, 0.0, false, true, true);
        assertTrue(at3.retreating());
        assertTrue(at3.forward() < 0.0F);
    }

    @Test
    void creeperAndChannelingKeepDistancesOverrideBand() {
        // 苦力怕底线 9：8 格也要退，尽管仍在普通 7.5~18 保持带内
        var creep = CombatPositioning.rangedMove("ranged_attack", 8.0, 48.0, true, 9.0, true, true, true);
        assertTrue(creep.retreating());
        // 高压苦力怕底线 15：13 格也要退
        var charged = CombatPositioning.rangedMove("ranged_attack", 13.0, 48.0, true, 15.0, true, true, true);
        assertTrue(charged.retreating());
        // 引雷三叉戟底线 6：5 格后退
        var tri = CombatPositioning.rangedMove("trident_attack", 5.0, 48.0, true, 6.0, true, true, true);
        assertTrue(tri.retreating());
    }

    @Test
    void briefSightLossKeepsDrawAndHoldsPosition() {
        assertFalse(CombatPositioning.shouldAbortBowDraw(12.0, 48.0, 1));
        assertFalse(CombatPositioning.shouldAbortBowDraw(12.0, 48.0, CombatPositioning.BOW_SIGHT_GRACE - 1));
        assertTrue(CombatPositioning.shouldAbortBowDraw(12.0, 48.0, CombatPositioning.BOW_SIGHT_GRACE));
        assertTrue(CombatPositioning.shouldAbortBowDraw(49.0, 48.0, 0));

        var peek = CombatPositioning.rangedMove("ranged_attack", 12.0, 48.0, false, 0.0, true, true, true);
        assertFalse(peek.pathApproach());
        assertEquals(0.0F, peek.forward(), 1.0e-6F);
    }

    @Test
    void sideSafetyPicksOpenSideOrStopsStrafe() {
        assertEquals(CombatPositioning.LATERAL_STRAFE,
                CombatPositioning.chooseSideStrafe(true, true, true), 1.0e-6F);
        assertEquals(-CombatPositioning.LATERAL_STRAFE,
                CombatPositioning.chooseSideStrafe(true, false, true), 1.0e-6F);
        assertEquals(0.0F, CombatPositioning.chooseSideStrafe(true, false, false), 1.0e-6F);
        assertEquals(CombatPositioning.LATERAL_STRAFE,
                CombatPositioning.chooseSideStrafe(false, true, false), 1.0e-6F);
        assertTrue(CombatPositioning.shouldFlipStrafeDirection(true, false, true));
        assertFalse(CombatPositioning.shouldFlipStrafeDirection(true, false, false));

        var back = CombatPositioning.rangedMove("ranged_attack", 2.0, 48.0, true, 0.0, true, true, true);
        var clamped = CombatPositioning.clampBackSafety(back, false);
        assertEquals(0.0F, clamped.forward(), 1.0e-6F);
        assertTrue(clamped.strafe() != 0.0F); // 不退下悬崖，但仍横移
        assertEquals(back, CombatPositioning.clampBackSafety(back, true));
        assertEquals(new CombatPositioning.Lead(0.0D, 0.0D),
                CombatPositioning.linearLead(0.0D, 0.0D, 20.0, 2.0));

        // 侧移世界方向向量：yaw=0（面朝 +Z）时正 strafe 往 +X、正 forward 往 +Z
        assertEquals(1.0D, CombatPositioning.strafeVectorX(0.0F, 0.0F, 1.0F), 1.0e-6D);
        assertEquals(0.0D, CombatPositioning.strafeVectorZ(0.0F, 0.0F, 1.0F), 1.0e-6D);
        assertEquals(0.0D, CombatPositioning.strafeVectorX(0.0F, 1.0F, 0.0F), 1.0e-6D);
        assertEquals(1.0D, CombatPositioning.strafeVectorZ(0.0F, 1.0F, 0.0F), 1.0e-6D);
    }

    @Test
    void weaponCadenceCrossbowAndWand() {
        assertEquals(0, WeaponCadence.crossbowLoadedReadyDelay());
        assertEquals(1, WeaponCadence.crossbowLoadingStep());
        assertEquals(14, WeaponCadence.crossbowShotInterval(0));
        assertTrue(WeaponCadence.crossbowShotInterval(5) >= 6);

        // 不支持法术立即近战；蓝量不足短暂等待后兜底
        assertTrue(WeaponCadence.wandShouldMeleeFallback(WeaponCadence.WAND_UNSUPPORTED, 0));
        assertFalse(WeaponCadence.wandShouldMeleeFallback(WeaponCadence.WAND_NO_MANA, 5));
        assertTrue(WeaponCadence.wandShouldMeleeFallback(WeaponCadence.WAND_NO_MANA,
                WeaponCadence.WAND_FALLBACK_AFTER_TICKS));
        assertFalse(WeaponCadence.wandShouldMeleeFallback(25, 100));
        assertTrue(WeaponCadence.wandShouldRetry(true, 200L, 100L));
        assertFalse(WeaponCadence.wandShouldRetry(true, 150L, 100L));
        assertFalse(WeaponCadence.wandShouldRetry(false, 500L, 100L));
    }
}
