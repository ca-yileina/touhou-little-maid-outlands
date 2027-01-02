package com.github.tartaricacid.touhoulittlemaid.playbook;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MaidSchedulePosPolicyTest {

    @Test
    void defaultRadiiAndClampRanges() {
        assertEquals(12, MaidSchedulePosPolicy.defaultRadius(MaidSchedulePosPolicy.Slot.WORK));
        assertEquals(6, MaidSchedulePosPolicyIdle());
        assertEquals(6, MaidSchedulePosPolicy.defaultRadius(MaidSchedulePosPolicy.Slot.REST));
        assertEquals(3, MaidSchedulePosPolicy.clampRadius(MaidSchedulePosPolicy.Slot.WORK, 1));
        assertEquals(64, MaidSchedulePosPolicy.clampRadius(MaidSchedulePosPolicy.Slot.WORK, 99));
        assertEquals(32, MaidSchedulePosPolicy.clampRadius(MaidSchedulePosPolicy.Slot.IDLE, 100));
    }

    private int MaidSchedulePosPolicyIdle() {
        return MaidSchedulePosPolicy.defaultRadius(MaidSchedulePosPolicy.Slot.IDLE);
    }

    @Test
    void phaseMappingRespectsScheduleTimeline() {
        assertEquals(MaidSchedulePosPolicy.Slot.WORK,
                MaidSchedulePosPolicy.slotForDayTime(MaidSchedule26.ALL, 20000L));
        assertEquals(MaidSchedulePosPolicy.Slot.IDLE,
                MaidSchedulePosPolicy.slotForDayTime(MaidSchedule26.DAY, 13000L));
        assertEquals(MaidSchedulePosPolicy.Slot.REST,
                MaidSchedulePosPolicy.slotForDayTime(MaidSchedule26.DAY, 18000L));
        assertEquals(MaidSchedulePosPolicy.Slot.WORK,
                MaidSchedulePosPolicy.slotForDayTime(MaidSchedule26.NIGHT, 16000L));
    }

    @Test
    void fallbackOrderMatchesUpstreamGetPoint() {
        int[] w = {10, 64, 10};
        int[] i = {30, 64, 30};
        int[] r = {50, 64, 50};
        MaidSchedulePosPolicy.Target rest = MaidSchedulePosPolicy.resolve(
                MaidSchedulePosPolicy.Slot.REST, w, i, r, 12, 6, 6);
        assertEquals(50, rest.x());
        assertEquals(6, rest.radius());
        assertTrue(rest.exact());

        // 缺 REST 回退 IDLE
        MaidSchedulePosPolicy.Target restFallback = MaidSchedulePosPolicy.resolve(
                MaidSchedulePosPolicy.Slot.REST, w, i, null, 12, 6, 6);
        assertEquals(30, restFallback.x());
        assertFalse(restFallback.exact());

        // 缺 IDLE 回退 WORK
        MaidSchedulePosPolicy.Target idleFallback = MaidSchedulePosPolicy.resolve(
                MaidSchedulePosPolicy.Slot.IDLE, w, null, r, 12, 6, 6);
        assertEquals(10, idleFallback.x());

        // 上游 WORK 缺失只回退 IDLE，不回退 REST
        MaidSchedulePosPolicy.Target workFallback = MaidSchedulePosPolicy.resolve(
                MaidSchedulePosPolicy.Slot.WORK, null, i, r, 12, 6, 6);
        assertEquals(30, workFallback.x());
        assertNull(MaidSchedulePosPolicy.resolve(
                MaidSchedulePosPolicy.Slot.WORK, null, null, r, 12, 6, 6));
    }

    @Test
    void returnAndTeleportThresholds() {
        assertFalse(MaidSchedulePosPolicy.needsReturn(16 * 16, 12));
        assertTrue(MaidSchedulePosPolicy.needsReturn(17 * 17, 12));
        assertEquals(64.0D, MaidSchedulePosPolicy.teleportThreshold(12));
        assertEquals(96.0D, MaidSchedulePosPolicy.teleportThreshold(24));
    }
}
