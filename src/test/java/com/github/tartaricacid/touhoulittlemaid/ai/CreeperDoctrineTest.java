package com.github.tartaricacid.touhoulittlemaid.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** r35 苦力怕条令的纯决策契约：杀伤圈、引信、多刀补死、近战 standoff。 */
class CreeperDoctrineTest {

    private static final double R = CreeperDoctrine.blastRadius(false);
    private static final double RP = CreeperDoctrine.blastRadius(true);

    @Test void radiiMatchVanillaCreeperBlastPlusMargin() {
        assertEquals(7.0D, R, 1.0E-9D, "普通苦力怕：威力 3 → 半径 6，加 1 格余量");
        assertEquals(13.0D, RP, 1.0E-9D, "高压苦力怕：威力 6 → 半径 12，加 1 格余量");
    }

    @Test void unlitCreeperNeverTriggersBlastResponse() {
        assertFalse(CreeperDoctrine.insideBlast(0.25D, false, false));
        assertFalse(CreeperDoctrine.insideBlast(0.25D, false, true));
        assertTrue(CreeperDoctrine.proactiveThreat(0.25D, false));
        assertTrue(CreeperDoctrine.proactiveThreat(144.0D, false));
        assertFalse(CreeperDoctrine.proactiveThreat(144.01D, false));
        assertFalse(CreeperDoctrine.proactiveThreat(4.0D, true), "已点燃走补刀/撤离，不算先手");
    }

    @Test void swellingCreeperInsideBlastTriggers() {
        assertTrue(CreeperDoctrine.insideBlast(2.25D, true, false), "贴脸 1.5 格：必须躲");
        assertTrue(CreeperDoctrine.insideBlast(36.0D, true, false), "6 格：恰在爆炸半径上，仍在余量圈内");
        assertTrue(CreeperDoctrine.insideBlast(100.0D, true, true), "10 格：普通苦力怕打不到，高压的能");
    }

    @Test void boundaryIsStrictAndClearIsTheComplement() {
        double edge = R * R;
        assertFalse(CreeperDoctrine.insideBlast(edge, true, false), "恰在圈边不算圈内（严格 <）");
        assertTrue(CreeperDoctrine.clear(edge, false));
        assertTrue(CreeperDoctrine.clear(edge + 1.0E-6D, false));
        assertFalse(CreeperDoctrine.clear(edge - 1.0E-6D, false));
        assertFalse(CreeperDoctrine.insideBlast(RP * RP, true, true));
        assertTrue(CreeperDoctrine.clear(RP * RP, true));
        assertFalse(CreeperDoctrine.insideBlast(-1.0D, true, false), "负距离平方不触发");
    }

    @Test void nearestSwellingCreeperIsTheEscapeReference() {
        double[] dist = {1.0D, 4.0D, 0.5D, 9.0D};
        boolean[] swelling = {true, false, true, true};
        boolean[] powered = {false, false, true, false};
        assertEquals(2, CreeperDoctrine.mostUrgent(dist, swelling, powered));
        assertEquals(-1, CreeperDoctrine.mostUrgent(
                new double[]{0.1D, 0.2D}, new boolean[]{false, false}, new boolean[]{false, false}));
        assertEquals(-1, CreeperDoctrine.mostUrgent(new double[0], new boolean[0], new boolean[0]));
    }

    @Test void mostUrgentIgnoresMismatchedThreatSnapshots() {
        assertEquals(0, CreeperDoctrine.mostUrgent(
                new double[]{1.0D, 4.0D}, new boolean[]{true}, new boolean[]{false, false}));
        assertEquals(-1, CreeperDoctrine.mostUrgent(
                new double[]{1.0D}, new boolean[0], new boolean[]{false}));
    }

    @Test void escapeCandidateMustClearEveryArmedBlast() {
        double[] x = {0.0D, 10.0D};
        double[] y = {0.0D, 0.0D};
        double[] z = {0.0D, 0.0D};
        boolean[] swelling = {true, true};
        boolean[] powered = {false, true};
        assertFalse(CreeperDoctrine.clearOfAllBlasts(7.5D, 0.0D, 0.0D, x, y, z, swelling, powered),
                "离开近处普通圈不代表离开远处高压圈");
        assertTrue(CreeperDoctrine.clearOfAllBlasts(24.0D, 0.0D, 0.0D, x, y, z, swelling, powered));
        assertTrue(CreeperDoctrine.clearOfAllBlasts(7.0D, 0.0D, 0.0D,
                x, y, z, new boolean[]{false, false}, powered), "未点燃目标不产生爆炸圈");
        assertFalse(CreeperDoctrine.clearOfAllBlasts(24.0D, 0.0D, 0.0D,
                new double[]{0.0D, 10.0D}, new double[]{0.0D}, z, swelling, powered),
                "快照数组不匹配时失败关闭");
    }

    @Test void escapeRouteRejectsAnUnsafeIntermediateSegment() {
        double[] threatX = {0.0D};
        double[] threatY = {0.0D};
        double[] threatZ = {0.0D};
        boolean[] armed = {true};
        boolean[] powered = {false};
        assertTrue(CreeperDoctrine.clearOfAllBlasts(8.0D, 0.0D, 0.0D,
                threatX, threatY, threatZ, armed, powered), "终点在圈外");
        assertFalse(CreeperDoctrine.escapeRouteSafe(-8.0D, 0.0D, 0.0D,
                new double[]{8.0D}, new double[]{0.0D}, new double[]{0.0D},
                threatX, threatY, threatZ, armed, powered), "中途横穿爆炸球不能因终点安全而放行");
    }

    @Test void escapeRouteLeavesStartingBlastAndRejectsReentry() {
        double[] threatX = {0.0D};
        double[] threatY = {0.0D};
        double[] threatZ = {0.0D};
        boolean[] armed = {true};
        boolean[] powered = {false};
        assertTrue(CreeperDoctrine.escapeRouteSafe(2.0D, 0.0D, 0.0D,
                new double[]{4.0D, 8.0D}, new double[]{0.0D, 0.0D}, new double[]{0.0D, 0.0D},
                threatX, threatY, threatZ, armed, powered), "从圈内沿径向逐段撤出");
        assertFalse(CreeperDoctrine.escapeRouteSafe(2.0D, 0.0D, 0.0D,
                new double[]{-8.0D}, new double[]{0.0D}, new double[]{0.0D},
                threatX, threatY, threatZ, armed, powered), "朝爆心反方向越过不允许");
        assertFalse(CreeperDoctrine.escapeRouteSafe(2.0D, 0.0D, 0.0D,
                new double[]{1.5D, 8.0D}, new double[]{0.0D, 0.0D}, new double[]{0.0D, 0.0D},
                threatX, threatY, threatZ, armed, powered), "圈内继续深入不能放行");
        assertFalse(CreeperDoctrine.escapeRouteSafe(2.0D, 0.0D, 0.0D,
                new double[]{8.0D, 2.0D, 9.0D}, new double[]{0.0D, 0.0D, 0.0D}, new double[]{0.0D, 0.0D, 0.0D},
                threatX, threatY, threatZ, armed, powered), "离圈后重入不能放行");
    }

    @Test void escapeRouteRejectsPartialPathsAndAcceptsStationaryStartNode() {
        double[] threatX = {-5.0D, 11.0D};
        double[] threatY = {0.0D, 0.0D};
        double[] threatZ = {0.0D, 0.0D};
        boolean[] armed = {true, true};
        boolean[] powered = {false, true};
        assertFalse(CreeperDoctrine.escapeRouteSafe(0.0D, 0.0D, 0.0D,
                new double[]{0.0D}, new double[]{0.0D}, new double[]{5.0D},
                threatX, threatY, threatZ, armed, powered), "终点只脱离了普通爆炸圈，不算撤离完成");
        assertTrue(CreeperDoctrine.escapeRouteSafe(0.0D, 0.0D, 0.0D,
                new double[]{0.0D, 0.0D}, new double[]{0.0D, 0.0D}, new double[]{0.0D, 7.0D},
                threatX, threatY, threatZ, armed, powered), "原版路径可包含当前位置作为首节点");
    }

    @Test void escapeRouteChecksThreeDimensionalNormalAndPoweredBlasts() {
        double[] threatX = {0.0D, 20.0D};
        double[] threatY = {0.0D, 0.0D};
        double[] threatZ = {0.0D, 0.0D};
        boolean[] armed = {true, true};
        boolean[] powered = {false, true};
        assertFalse(CreeperDoctrine.escapeRouteSafe(-8.0D, 0.0D, 0.0D,
                new double[]{8.0D}, new double[]{0.0D}, new double[]{0.0D},
                threatX, threatY, threatZ, armed, powered), "路线穿过任一普通或高压爆炸球均拒绝");
        assertTrue(CreeperDoctrine.escapeRouteSafe(-20.0D, 40.0D, 20.0D,
                new double[]{-20.0D, 24.0D}, new double[]{40.0D, 40.0D}, new double[]{24.0D, 24.0D},
                threatX, threatY, threatZ, new boolean[]{false, false}, powered), "未点燃不产生爆炸球");
    }

    @Test void poweredCreeperFartherAwayStillCountsWhileNormalWouldNot() {
        double[] dist = {100.0D, 64.0D};
        boolean[] swelling = {true, true};
        boolean[] powered = {true, false};
        assertEquals(0, CreeperDoctrine.mostUrgent(dist, swelling, powered));
    }

    @Test void fuseRemainingClampsToFuseWindow() {
        assertEquals(30, CreeperDoctrine.remainingFuse(30, 0));
        assertEquals(26, CreeperDoctrine.remainingFuse(30, 4));
        assertEquals(0, CreeperDoctrine.remainingFuse(30, 30));
        assertEquals(0, CreeperDoctrine.remainingFuse(30, 99));
        assertEquals(30, CreeperDoctrine.remainingFuse(30, -5));
        assertEquals(1, CreeperDoctrine.remainingFuse(0, 0), "非法引信时长至少按 1 tick");
        assertEquals(30, CreeperDoctrine.FUSE_TICKS, "1.12.2 EntityCreeper.fuseTime = 30");
    }

    // ---------- 多刀补死 ----------

    @Test void hitsNeededUsesCeilingAndRejectsBadNumbers() {
        assertEquals(3, CreeperDoctrine.hitsNeeded(20.0F, 8.0F));
        assertEquals(2, CreeperDoctrine.hitsNeeded(12.0F, 8.0F));
        assertEquals(1, CreeperDoctrine.hitsNeeded(8.0F, 8.0F));
        assertEquals(1, CreeperDoctrine.hitsNeeded(1.0F, 99.0F));
        assertEquals(-1, CreeperDoctrine.hitsNeeded(20.0F, 0.0F));
        assertEquals(-1, CreeperDoctrine.hitsNeeded(0.0F, 8.0F));
        assertEquals(-1, CreeperDoctrine.hitsNeeded(Float.NaN, 8.0F));
    }

    @Test void ironSwordThreeHitsFitInThirtyTickFuse() {
        // 铁剑 8 伤害、攻速 1.6 → 12 tick 冷却；20 血苦力怕需要 3 刀，最后一刀在 24 tick。
        assertEquals(24, CreeperDoctrine.ticksToKill(4.0D, 3.0D, 8.0F, 20.0F, 0, 12));
        assertTrue(CreeperDoctrine.canFinish(4.0D, 3.0D, 8.0F, 20.0F, 0, 12, 30),
                "t=0 起手：24 + 3 余量 ≤ 30");
        assertTrue(CreeperDoctrine.canFinish(4.0D, 3.0D, 8.0F, 20.0F, 0, 12, 29),
                "晚 1 tick 起手仍来得及");
        assertTrue(CreeperDoctrine.canFinish(4.0D, 3.0D, 8.0F, 20.0F, 0, 12, 27),
                "恰好在余量边界：24 + 3 = 27");
        assertFalse(CreeperDoctrine.canFinish(4.0D, 3.0D, 8.0F, 20.0F, 0, 12, 26),
                "晚 4 tick 起手：24 + 3 > 26，不赌");
    }

    @Test void cooldownTravelAndNonLethalWeaponAreAccounted() {
        // 冷却还剩 12：需要 12 + 24 = 36 tick，30 tick 引信内算不完
        assertEquals(36, CreeperDoctrine.ticksToKill(4.0D, 3.0D, 8.0F, 20.0F, 12, 12));
        assertFalse(CreeperDoctrine.canFinish(4.0D, 3.0D, 8.0F, 20.0F, 12, 12, 30));
        // 空手 2 伤害需要 10 刀：108 tick，不可能
        assertEquals(108, CreeperDoctrine.ticksToKill(4.0D, 3.0D, 2.0F, 20.0F, 0, 12));
        assertFalse(CreeperDoctrine.canFinish(4.0D, 3.0D, 2.0F, 20.0F, 0, 12, 30));
        // 在触及外 1 格（4 格 vs 3 格触及）按 0.2/tick 估 5 tick 路程
        assertEquals(29, CreeperDoctrine.ticksToKill(16.0D, 3.0D, 8.0F, 20.0F, 0, 12));
    }

    @Test void finishNeverFiresOnDegenerateNumbers() {
        double nan = Double.NaN;
        assertFalse(CreeperDoctrine.canFinish(nan, 3.0D, 8.0F, 20.0F, 0, 12, 30));
        assertFalse(CreeperDoctrine.canFinish(4.0D, nan, 8.0F, 20.0F, 0, 12, 30));
        assertFalse(CreeperDoctrine.canFinish(4.0D, 3.0D, Float.NaN, 20.0F, 0, 12, 30));
        assertFalse(CreeperDoctrine.canFinish(4.0D, 3.0D, 8.0F, Float.NaN, 0, 12, 30));
        assertFalse(CreeperDoctrine.canFinish(-1.0D, 3.0D, 8.0F, 20.0F, 0, 12, 30), "负距离平方");
        assertFalse(CreeperDoctrine.canFinish(4.0D, 3.0D, 8.0F, 20.0F, 0, 12, 0), "引信读不到");
    }

    @Test void meleeReachForCreeperIsAtLeastThree() {
        assertEquals(3.0D, CreeperDoctrine.CREEPER_MELEE_REACH, 1.0E-9D);
    }

    // ---------- 近战 standoff ----------

    @Test void meleeStandoffOnlyAppliesToLitUnfinishableCreepers() {
        double keepNormal = R + CreeperDoctrine.STANDOFF_BUFFER;
        double keepPowered = RP + CreeperDoctrine.STANDOFF_BUFFER;
        assertEquals(9.0D, keepNormal, 1.0E-9D);
        assertEquals(15.0D, keepPowered, 1.0E-9D);
        assertTrue(CreeperDoctrine.keepStandoff(8.0D * 8.0D, true, false, false));
        assertFalse(CreeperDoctrine.keepStandoff(keepNormal * keepNormal, true, false, false), "边界外不触发");
        assertFalse(CreeperDoctrine.keepStandoff(4.0D, true, false, true), "算得完就不保持距离");
        assertFalse(CreeperDoctrine.keepStandoff(4.0D, false, false, false), "未点燃正常接近");
        assertTrue(CreeperDoctrine.keepStandoff(14.0D * 14.0D, true, true, false), "高压苦力怕圈更大");
    }
}
