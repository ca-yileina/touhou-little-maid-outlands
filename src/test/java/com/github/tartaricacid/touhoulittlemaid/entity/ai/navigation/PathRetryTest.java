package com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PathRetryTest {
    @Test void repeatedFailureDoesNotExtendDelay() {
        var retry = new PathRetry();
        int attempts = 0;
        for (int tick = 0; tick < 100; tick++) {
            if (!retry.waiting(1, 2, 3, tick)) {
                attempts++;
                retry.record(1, 2, 3, tick);
            }
        }
        assertEquals(20, attempts);
    }

    @Test void changedPositionTargetOrGoalRetriesImmediately() {
        var retry = new PathRetry();
        retry.record(10, 20, 3, 60);
        assertTrue(retry.waiting(10, 20, 3, 64));
        assertFalse(retry.waiting(11, 20, 3, 61));
        assertFalse(retry.waiting(10, 21, 3, 61));
        assertFalse(retry.waiting(10, 20, 4, 61));
        assertFalse(retry.waiting(10, 20, 3, 65));
        retry.clear();
        assertFalse(retry.waiting(10, 20, 3, 61));
    }
}
