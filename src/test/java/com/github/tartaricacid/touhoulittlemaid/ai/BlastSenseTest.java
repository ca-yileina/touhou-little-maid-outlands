package com.github.tartaricacid.touhoulittlemaid.ai;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** r16 引爆规避的纯决策契约：多近算危险、先躲哪一只、躲到哪算安全。 */
class BlastSenseTest {

    private static final double R = BlastSense.dangerRadius(false);
    private static final double RP = BlastSense.dangerRadius(true);

    @Test void radiiMatchVanillaCreeperBlastPlusMargin() {
        assertEquals(7.0D, R, 1.0E-9D, "普通苦力怕：威力 3 → 半径 6，加 1 格余量");
        assertEquals(13.0D, RP, 1.0E-9D, "高压苦力怕：威力 6 → 半径 12，加 1 格余量");
    }

    @Test void idleCreeperNeverTriggersEvenPointBlank() {
        assertFalse(BlastSense.mustDodge(0.25D, false, false));
        assertFalse(BlastSense.mustDodge(0.25D, false, true));
        // 没引信的苦力怕交给正常战斗 / 恐慌逻辑，不能在这里抢
        assertFalse(BlastSense.isUntouchable(false));
    }

    @Test void swellingCreeperInsideBlastTriggers() {
        assertTrue(BlastSense.mustDodge(2.25D, true, false), "贴脸 1.5 格：必须躲");
        assertTrue(BlastSense.mustDodge(36.0D, true, false), "6 格：恰在爆炸半径上，仍在余量圈内");
        assertTrue(BlastSense.mustDodge(100.0D, true, true), "10 格：普通苦力怕打不到，高压的能");
        assertTrue(BlastSense.isUntouchable(true), "引信点燃期间不作为追击目标");
    }

    @Test void boundaryIsStrictAndClearIsTheComplement() {
        double edge = R * R;
        assertFalse(BlastSense.mustDodge(edge, true, false), "恰在圈边不算圈内（严格 <）");
        assertTrue(BlastSense.isClear(edge, false));
        assertTrue(BlastSense.isClear(edge + 1.0E-6D, false));
        assertFalse(BlastSense.isClear(edge - 1.0E-6D, false));
        assertFalse(BlastSense.mustDodge(RP * RP, true, true));
        assertTrue(BlastSense.isClear(RP * RP, true));
    }

    @Test void outsideBlastIsLeftToNormalCombat() {
        assertFalse(BlastSense.mustDodge(49.0D, true, false), "7 格外：普通苦力怕炸不到");
        assertFalse(BlastSense.mustDodge(169.0D, true, true), "13 格外：高压也炸不到");
    }

    @Test void nearestSwellingCreeperIsTheEscapeReference() {
        double[] dist = {1.0D, 4.0D, 0.5D, 9.0D};
        boolean[] swelling = {true, false, true, true};
        boolean[] powered = {false, false, true, false};
        // 下标 2 最近（0.7 格，高压）；下标 1 更近但没引信，不参与
        assertEquals(2, BlastSense.mostUrgent(dist, swelling, powered));
    }

    @Test void noSwellingCandidateMeansNoDodge() {
        assertEquals(-1, BlastSense.mostUrgent(
                new double[]{0.1D, 0.2D}, new boolean[]{false, false}, new boolean[]{false, false}));
        assertEquals(-1, BlastSense.mostUrgent(new double[0], new boolean[0], new boolean[0]));
        // 在引信但远在杀伤圈外：也不躲
        assertEquals(-1, BlastSense.mostUrgent(
                new double[]{400.0D}, new boolean[]{true}, new boolean[]{false}));
    }

    @Test void poweredCreeperFartherAwayStillCountsWhileNormalWouldNot() {
        double[] dist = {100.0D, 64.0D};
        boolean[] swelling = {true, true};
        boolean[] powered = {true, false};
        // 8 格的普通苦力怕（64）不在圈内，10 格的高压（100）在圈内 —— 只躲高压那只
        assertEquals(0, BlastSense.mostUrgent(dist, swelling, powered));
    }

    // ---------- 能秒杀就不跑 ----------

    private static final double REACH_SQ = 1.99D * 1.99D;

    @Test void finishRequiresReachLethalityReadyCooldownAndTime() {
        // 四个条件都满足：够得着、一刀死、冷却就绪、引信还早 → 不跑，砍死它
        assertTrue(BlastSense.canFinish(REACH_SQ, 2.0D, 9.0F, 9.0F, 3, 0));
        assertTrue(BlastSense.canFinish(1.2D, 2.0D, 12.0F, 2.0F, 0, 0));
    }

    @Test void finishRefusedWhenOutOfReachOrNotLethal() {
        assertFalse(BlastSense.canFinish(4.0D, 2.0D, 99.0F, 1.0F, 0, 0), "恰好在边界也打不到");
        assertFalse(BlastSense.canFinish(4.41D, 2.0D, 99.0F, 1.0F, 0, 0), "2.1 格：够不着");
        assertFalse(BlastSense.canFinish(REACH_SQ, 2.0D, 8.9F, 9.0F, 0, 0), "差 0.1 血砍不死");
        assertFalse(BlastSense.canFinish(REACH_SQ, 2.0D, 0.0F, 0.0F, 0, 0), "没伤害不算");
    }

    @Test void finishRefusedWhileCooldownIsRunning() {
        // 引信期间苦力怕会边胀边逃，不为「等冷却」赌几 tick —— 耽误的恰好是撤离窗口
        assertFalse(BlastSense.canFinish(REACH_SQ, 2.0D, 99.0F, 1.0F, 0, 1));
        assertFalse(BlastSense.canFinish(REACH_SQ, 2.0D, 99.0F, 1.0F, 0, 12));
    }

    @Test void finishRefusedWhenFuseIsNearlyDone() {
        int lastSafe = BlastSense.FUSE_TICKS - BlastSense.FINISH_MARGIN;
        assertTrue(BlastSense.canFinish(REACH_SQ, 2.0D, 99.0F, 1.0F, lastSafe, 0));
        assertFalse(BlastSense.canFinish(REACH_SQ, 2.0D, 99.0F, 1.0F, lastSafe + 1, 0));
        assertFalse(BlastSense.canFinish(REACH_SQ, 2.0D, 99.0F, 1.0F, BlastSense.FUSE_TICKS, 0));
    }

    @Test void fuseConstantsMatchVanillaCreeper() {
        assertEquals(30, BlastSense.FUSE_TICKS, "1.12.2 EntityCreeper.fuseTime = 30");
        assertTrue(BlastSense.FINISH_MARGIN >= 2 && BlastSense.FINISH_MARGIN <= 10);
    }

    @Test void finishNeverFiresOnDegenerateNumbers() {
        double nan = Double.NaN;
        assertFalse(BlastSense.canFinish(nan, 2.0D, 99.0F, 1.0F, 0, 0));
        assertFalse(BlastSense.canFinish(REACH_SQ, nan, 99.0F, 1.0F, 0, 0));
        assertFalse(BlastSense.canFinish(REACH_SQ, 2.0D, Float.NaN, 1.0F, 0, 0));
        assertFalse(BlastSense.canFinish(REACH_SQ, 2.0D, 99.0F, Float.NaN, 0, 0));
        assertFalse(BlastSense.canFinish(-1.0D, 2.0D, 99.0F, 1.0F, 0, 0), "负距离平方");
    }

    // r32 护主拦截：以受保护者为中心的判定与自保撤离共用 dangerRadius
    @Test void interceptUsesSameRadiusAsSelfDodge() {
        assertTrue(BlastSense.interceptForOwner(2.25D, true, false), "主人被贴脸引爆苦力怕：拦截");
        assertTrue(BlastSense.interceptForOwner(36.0D, true, false), "6 格内仍值得推");
        assertFalse(BlastSense.interceptForOwner(36.0D, false, false), "没点燃不拦截");
        assertFalse(BlastSense.interceptForOwner(100.0D, true, false), "普通苦力怕打不到 10 格外主人");
        assertTrue(BlastSense.interceptForOwner(100.0D, true, true), "高压苦力怕 10 格外主人仍受威胁");
        // 与 mustDodge 完全同判据（防两处逻辑漂移）
        for (double[] d : new double[][]{{0.0, 1, 4, 9, 36, 49, 64, 100, 144, 169}}) {
            for (boolean powered : new boolean[]{false, true}) {
                assertEquals(BlastSense.mustDodge(d[0], true, powered),
                        BlastSense.interceptForOwner(d[0], true, powered), "dist=" + d[0]);
            }
        }
    }

    @Test void pushMustMoveCreeperBeyondOwnerBlast() {
        double cur = 4.0D; // 苦力怕距主人 2 格
        double pushed = R * R + 1.0D; // 推到杀伤圈外一点
        assertTrue(BlastSense.pushClearsOwner(cur, pushed, false));
        assertFalse(BlastSense.pushClearsOwner(cur, cur, false), "没推开不算达标");
        assertFalse(BlastSense.pushClearsOwner(cur, cur - 1.0D, false), "更近了不算达标");
        assertFalse(BlastSense.pushClearsOwner(cur, 9.0D, false), "仍在圈内不算达标");
    }
}
