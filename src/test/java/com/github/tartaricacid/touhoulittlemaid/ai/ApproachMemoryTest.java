package com.github.tartaricacid.touhoulittlemaid.ai;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ApproachMemoryTest {
    private record Position(int x, int y, int z) {}
    private final ApproachMemory<Position> memory = new ApproachMemory<>();
    private final Position crop = new Position(3, 64, 8);

    @Test void sameCoordinatesFromDifferentScansShareFailures() {
        memory.reject(crop, 40);
        assertTrue(memory.blocked(new Position(3, 64, 8), 41));
        assertFalse(memory.blocked(new Position(3, 65, 8), 41));
    }

    @Test void twoFailedTargetsLeaveThirdAvailableAndExpireIndependently() {
        var second = new Position(4, 64, 8);
        var third = new Position(5, 64, 8);
        memory.reject(crop, 10);
        memory.reject(second, 30);
        assertEquals(List.of(third), List.of(crop, second, third).stream()
                .filter(pos -> !memory.blocked(pos, 50)).toList());
        assertFalse(memory.blocked(crop, 110));
        assertTrue(memory.blocked(second, 110));
        assertFalse(memory.blocked(second, 130));
    }

    @Test void repeatedObservationInSameTickDoesNotAdvanceTimer() {
        for (int tick = 0; tick < 60; tick++) {
            for (int i = 0; i < 4; i++) assertTrue(memory.observe(new Position(3, 64, 8), 3, tick));
        }
        assertFalse(memory.observe(crop, 3, 60));
    }

    @Test void preemptionAndDetourDoNotUseElapsedWorldTime() {
        for (int i = 0; i < 50; i++) assertTrue(memory.observe(crop, 6, i));
        assertTrue(memory.observe(crop, 7, 900));
        assertTrue(memory.observe(crop, 5.75, 901));
        for (int i = 0; i < 59; i++) assertTrue(memory.observe(crop, 5.75, 902 + i));
    }

    @Test void retryRefreshesOnlyOneDeadline() {
        var second = new Position(4, 64, 8);
        memory.reject(crop, 1);
        memory.reject(second, 3);
        memory.reject(new Position(3, 64, 8), 10);
        assertFalse(memory.blocked(second, 103));
        assertTrue(memory.blocked(crop, 103));
        assertFalse(memory.blocked(crop, 110));
    }

    @Test void evictsOldestOfNineAndResetsOnClockRollback() {
        for (int i = 0; i < 9; i++) memory.reject(new Position(i, 64, 8), i);
        assertFalse(memory.blocked(new Position(0, 64, 8), 9));
        assertTrue(memory.blocked(crop, 9));
        assertFalse(memory.blocked(crop, 0));
    }

    @Test void tasksHaveIndependentFailures() {
        var other = new ApproachMemory<Position>();
        memory.reject(crop, 7);
        assertTrue(other.observe(crop, 3, 8));
        assertFalse(memory.observe(crop, 3, 8));
        memory.clear();
        assertTrue(memory.observe(crop, 3, 9));
    }
}
