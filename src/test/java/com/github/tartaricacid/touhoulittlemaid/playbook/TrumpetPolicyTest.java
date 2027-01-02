package com.github.tartaricacid.touhoulittlemaid.playbook;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrumpetPolicyTest {

    @Test
    void timingConstantsAlignUpstream() {
        assertEquals(20, TrumpetPolicy.CHARGE_TICKS);
        assertEquals(200, TrumpetPolicy.COOLDOWN_TICKS);
    }

    @Test
    void offsetsAreWithinSafeRingAndNonDuplicate() {
        assertTrue(TrumpetPolicy.OFFSETS.length >= 12);
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (int[] off : TrumpetPolicy.OFFSETS) {
            assertEquals(2, off.length);
            assertTrue(Math.abs(off[0]) <= 3 && Math.abs(off[1]) <= 3);
            assertTrue(keys.add(off[0] + ":" + off[1]), "偏移坐标不能重复");
        }
        assertEquals(6, TrumpetPolicy.DY_ORDER.length);
    }
}
