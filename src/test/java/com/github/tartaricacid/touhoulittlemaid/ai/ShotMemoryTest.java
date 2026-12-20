package com.github.tartaricacid.touhoulittlemaid.ai;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ShotMemoryTest {
    private final ShotMemory memory = new ShotMemory();

    @Test void brieflyBlocked() {
        assertFalse(memory.waiting());
        for (int i = 0; i < 12; i++) assertFalse(memory.obstructed(i));
        assertTrue(memory.waiting());
        memory.clear();
        assertFalse(memory.waiting());
        assertFalse(memory.obstructed(90));
    }

    @Test void sustainedBlockThrottlesRetargeting() {
        for (int i = 0; i <= 100; i += ShotMemory.RETRY_TICKS)
            assertEquals(i >= 12 && (i - 12) % 20 == 0, memory.obstructed(i));
    }

    @Test void changingTargetRestartsGracePeriod() {
        memory.obstructed(1);
        memory.clear();
        assertFalse(memory.obstructed(12));
        assertFalse(memory.obstructed(13));
        assertTrue(memory.obstructed(24));
    }

    @Test void deadlineSurvivesTickOverflow() {
        int t = Integer.MAX_VALUE - 5;
        assertFalse(memory.obstructed(t));
        assertTrue(memory.obstructed(t + 12));
    }
}
