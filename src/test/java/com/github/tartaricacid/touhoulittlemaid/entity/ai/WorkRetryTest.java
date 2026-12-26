package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.BrainContext;
import com.github.tartaricacid.touhoulittlemaid.ai.MaidActivity;
import com.github.tartaricacid.touhoulittlemaid.ai.MaidBrainEngine;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WorkRetryTest {
    @Test void returningToSameTaskClearsBackoff() {
        var retry = new WorkRetry<String>();
        retry.record("milk", 30, false, 10);
        assertFalse(retry.ready("milk", 31));
        retry.clear();
        assertTrue(retry.ready("milk", 31));
    }

    @Test void idleWorkerYieldsNineOfTenTicks() {
        var retry = new WorkRetry<String>();
        int runs = 0;
        for (int i = 0; i < 200; i++) {
            if (retry.ready("farm", i)) {
                retry.record("farm", i, false, 10);
                runs++;
            }
        }
        assertEquals(20, runs);
    }

    @Test void interruptedWorkUsesElapsedTicks() {
        var retry = new WorkRetry<String>();
        retry.record("farm", 45, false, 10);
        assertFalse(retry.ready("farm", 54));
        assertTrue(retry.ready("farm", 55));
        assertTrue(retry.ready("farm", 1000));
    }

    @Test void switchingOrStartingWorkDoesNotWait() {
        var retry = new WorkRetry<String>();
        retry.record("farm", 45, false, 10);
        assertTrue(retry.ready("torch", 46));
        retry.record("torch", 46, true, 5);
        assertTrue(retry.ready("torch", 47));
    }

    private static BrainContext context(long tick, long time, boolean riding, boolean threat) {
        return new BrainContext(tick, time < 12000, MaidSchedule26.DAY, false, riding, true, false, threat, time);
    }

    @Test void passengerFollowsDayScheduleAndDismounts() {
        var brain = new MaidBrainEngine();
        assertEquals(MaidActivity.RIDE_WORK, brain.tick(context(100, 2000, true, false)).activity());
        assertEquals(MaidActivity.RIDE_IDLE, brain.tick(context(12100, 14000, true, false)).activity());
        assertEquals(MaidActivity.RIDE_REST, brain.tick(context(16100, 18000, true, false)).activity());
        assertEquals(MaidActivity.REST, brain.tick(context(16101, 18001, false, false)).activity());
    }

    @Test void dangerInterruptsRideWorkAndRestoresIt() {
        var brain = new MaidBrainEngine();
        brain.tick(context(100, 2000, true, false));
        assertEquals(MaidActivity.PANIC, brain.tick(context(101, 2001, true, true)).activity());
        // r41：恐慌退出有 20 tick 保持窗，保持窗内仍处 PANIC，窗满后回到骑乘工作
        assertEquals(MaidActivity.PANIC, brain.tick(context(102, 2002, true, false)).activity());
        assertEquals(MaidActivity.PANIC, brain.tick(context(120, 2020, true, false)).activity());
        assertEquals(MaidActivity.RIDE_WORK, brain.tick(context(121, 2021, true, false)).activity());
    }
}
