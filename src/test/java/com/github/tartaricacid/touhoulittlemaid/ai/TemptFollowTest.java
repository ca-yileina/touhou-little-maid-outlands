package com.github.tartaricacid.touhoulittlemaid.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** r17：动物跟随女仆（MaidTemptGoal）的纯数值规则。 */
class TemptFollowTest {
    @Test
    void nearestPicksClosestTemptingMaidWithinTenBlocks() {
        double[] dist = {25.0, 4.0, 9.0, 100.0, 1.0};
        boolean[] tempting = {true, true, true, true, false};
        // 下标 4 最近但手里没东西；下标 1（4.0）是最近的持有者。
        assertEquals(1, TemptFollow.nearest(dist, tempting, TemptFollow.FOLLOW_RANGE_SQ));
        // 100.0 == 10² 仍算在 10 格内（原版 closerThan / getClosestPlayer 用 <=）。
        assertEquals(1, TemptFollow.nearest(new double[]{121.0, 100.0}, new boolean[]{true, true},
                TemptFollow.FOLLOW_RANGE_SQ));
        // 超出 10 格或没人拿诱饵 → -1。
        assertEquals(-1, TemptFollow.nearest(new double[]{121.0}, new boolean[]{true}, TemptFollow.FOLLOW_RANGE_SQ));
        assertEquals(-1, TemptFollow.nearest(new double[]{1.0}, new boolean[]{false}, TemptFollow.FOLLOW_RANGE_SQ));
        assertEquals(-1, TemptFollow.nearest(new double[0], new boolean[0], TemptFollow.FOLLOW_RANGE_SQ));
    }

    @Test
    void scaredAwayMirrorsVanillaTemptGoalMovementAndRotationChecks() {
        // 6 格内（< 36）目标不动不转头 → 继续跟。
        assertFalse(TemptFollow.scaredAway(25.0, 0.0, 0.0, 0.0));
        // 移动超过 0.1 格（平方 > 0.01）→ 放弃。
        assertTrue(TemptFollow.scaredAway(25.0, 0.02, 0.0, 0.0));
        // 刚好 0.01 不算（原版用 >）。
        assertFalse(TemptFollow.scaredAway(25.0, 0.01, 0.0, 0.0));
        // 转头超过 5° → 放弃；正好 5° 不算。
        assertTrue(TemptFollow.scaredAway(25.0, 0.0, 6.0, 0.0));
        assertTrue(TemptFollow.scaredAway(25.0, 0.0, 0.0, -6.0));
        assertFalse(TemptFollow.scaredAway(25.0, 0.0, 5.0, 5.0));
        // 6 格及以上：只记录新位置，不因移动/转头放弃。
        assertFalse(TemptFollow.scaredAway(36.0, 1.0, 90.0, 90.0));
        assertFalse(TemptFollow.scaredAway(100.0, 0.5, -45.0, 45.0));
    }

    @Test
    void yawAcrossTheSeamUsesTheShortestTurn() {
        assertFalse(TemptFollow.scaredAway(9, 0, 0, -179 - 179));
        assertFalse(TemptFollow.scaredAway(9, 0, 0, 179 - (-179)));
        assertFalse(TemptFollow.scaredAway(9, 0, 0, 355));
        assertTrue(TemptFollow.scaredAway(9, 0, 0, -354));
    }

    @Test
    void followRangeAndStopDistanceMatchVanillaConstants() {
        assertEquals(100.0, TemptFollow.FOLLOW_RANGE_SQ, 1e-9);
        assertEquals(6.25, TemptFollow.STOP_DISTANCE_SQ, 1e-9);
        assertEquals(2.5 * 2.5, TemptFollow.STOP_DISTANCE_SQ, 1e-9);
        assertEquals(36.0, TemptFollow.SCARE_DISTANCE_SQ, 1e-9);
        assertEquals(0.01, TemptFollow.SCARE_MOVE_SQ, 1e-9);
        assertEquals(5.0, TemptFollow.SCARE_ANGLE, 1e-9);
    }
}
