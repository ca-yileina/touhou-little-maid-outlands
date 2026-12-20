package com.github.tartaricacid.touhoulittlemaid.ai;

import com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BrainRuntimeTest {
    @Test void negativeResultExpiresEvenWhenSensorWasPaused() {
        var memory = new BrainMemory<String>();
        memory.remember(null, 10, 20);
        assertFalse(memory.due(29));
        assertTrue(memory.due(50));
    }

    @Test void cachedBedIsEvictedWhenOccupied() {
        var bed = new BrainMemory<String>();
        bed.remember("bed", 100, 20);
        assertEquals("bed", bed.read(103));
        bed.remember(null, 104, 5);
        assertNull(bed.read(105));
        assertFalse(bed.due(108));
        assertTrue(bed.due(109));
    }

    @Test void rollbackAndInvalidLifetime() {
        var memory = new BrainMemory<String>();
        memory.remember("threat", 200, 5);
        assertNull(memory.read(199));
        assertNull(memory.read(201));
        assertThrows(IllegalArgumentException.class, () -> memory.remember("bad", 1, 0));
    }

    @Test void forgettingPickupCannotEvictHostiles() {
        var item = new BrainMemory<String>();
        var threat = new BrainMemory<String>();
        item.remember("arrow", 8, 5);
        threat.remember("creeper", 8, 5);
        item.forget();
        assertTrue(item.due(9));
        assertEquals("creeper", threat.read(12));
        assertNull(threat.read(13));
    }

    @Test void blockedItemExpiresWithoutExcludingOtherTargets() {
        var approach = new ApproachMemory<String>();
        for (int tick = 0; tick < 60; tick++) assertTrue(approach.observe("A", 4, tick));
        assertFalse(approach.observe("A", 4, 60));
        assertTrue(approach.observe("B", 4, 61));
        assertTrue(approach.blocked("A", 159));
        assertFalse(approach.blocked("A", 160));
    }

    @Test void interruptionsDoNotCountAsStalledFrames() {
        var approach = new ApproachMemory<String>();
        for (int i = 0; i < 59; i++) assertTrue(approach.observe("A", 5, i));
        assertTrue(approach.observe("A", 5, 500));
        assertTrue(approach.observe("A", 4.75, 501));
        for (int i = 1; i < 60; i++) assertTrue(approach.observe("A", 4.75, 501 + i));
    }

    @Test void resetClearsApproachState() {
        var approach = new ApproachMemory<String>();
        for (int i = 0; i <= 60; i++) approach.observe("A", 5, i);
        assertTrue(approach.blocked("A", 61));
        approach.clear();
        assertTrue(approach.observe("A", 5, 62));
    }

    @Test void fullDayOnlyAllowsMealsDuringWorkAndIdle() {
        var engine = new MaidBrainEngine();
        int meals = 0, joy = 0, rest = 0;
        for (int tick = 0; tick < 24000; tick++) {
            var decision = engine.tick(new BrainContext(tick, tick < 12000, MaidSchedule26.DAY,
                    false, false, true, false, false, tick));
            if (BehaviorScope.MEAL.allows(decision.activity())) meals++;
            if (BehaviorScope.IDLE.allows(decision.activity())) joy++;
            if (BehaviorScope.REST.allows(decision.activity())) rest++;
        }
        assertEquals(16000, meals);
        assertEquals(4000, joy);
        assertEquals(8000, rest);
    }

    @Test void panicInterruptsEveryNonCoreActivity() {
        for (var scope : BehaviorScope.values())
            assertEquals(scope == BehaviorScope.CORE, scope.allows(MaidActivity.PANIC));
    }

    @Test void passengersUseTheirOwnBeggingAndRestRules() {
        assertFalse(BehaviorScope.MEAL.allows(MaidActivity.RIDE_WORK));
        assertFalse(BehaviorScope.LEISURE.allows(MaidActivity.RIDE_REST));
        assertTrue(BehaviorScope.WORK.allows(MaidActivity.RIDE_WORK));
    }
}
