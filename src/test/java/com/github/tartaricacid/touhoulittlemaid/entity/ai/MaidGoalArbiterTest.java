package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.MaidGoalArbiter;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MaidGoalArbiterTest {

    @Test
    void higherPriorityGoalPreemptsAndLifecycleRunsInOrder() {
        Fixture f = new Fixture();
        Goal follow = new Goal("follow", 3, true);
        follow.usable = true;
        Goal danger = new Goal("danger", 0, false);
        f.arbiter = new MaidGoalArbiter<>(List.of(follow, danger), f);

        f.arbiter.tick(f, () -> true);
        assertSame(follow, f.arbiter.running());
        f.events.clear();
        danger.usable = true;
        f.arbiter.tick(f, () -> true);

        assertSame(danger, f.arbiter.running());
        assertEquals(List.of("stop:follow", "start:danger", "tick:danger"), f.events);
    }

    @Test
    void failedStartIsRejectedOnceAndFallsBackWithinSameTick() {
        Fixture f = new Fixture();
        Goal rejected = new Goal("rejected", 0, true);
        rejected.usable = true;
        rejected.continuable = false;
        Goal fallback = new Goal("fallback", 1, true);
        fallback.usable = true;
        f.arbiter = new MaidGoalArbiter<>(List.of(rejected, fallback), f);

        f.arbiter.tick(f, () -> true);

        assertSame(fallback, f.arbiter.running());
        assertEquals(1, rejected.useChecks);
        assertEquals(1, rejected.starts);
        assertEquals(1, rejected.stops);
        assertEquals(1, fallback.useChecks);
        assertEquals(1, fallback.starts);
        assertEquals(List.of("start:rejected", "stop:rejected", "start:fallback",
                "tick:fallback"), f.events);
    }

    @Test
    void movementGateSkipsMovingGoalButAllowsStationaryBehavior() {
        Fixture f = new Fixture();
        Goal moving = new Goal("moving", 0, true);
        moving.usable = true;
        Goal stationary = new Goal("stationary", 5, false);
        stationary.usable = true;
        f.arbiter = new MaidGoalArbiter<>(List.of(moving, stationary), f);

        f.arbiter.tick(f, () -> false);

        assertSame(stationary, f.arbiter.running());
        assertEquals(0, moving.useChecks);
        assertTrue(f.events.contains("tick:stationary"));
        assertFalse(f.arbiter.wantsMovement(f));
    }

    @Test
    void suspendStopsOnceAndNextTickCanResume() {
        Fixture f = new Fixture();
        Goal goal = new Goal("work", 7, true);
        goal.usable = true;
        f.arbiter = new MaidGoalArbiter<>(List.of(goal), f);
        f.arbiter.tick(f, () -> true);

        f.events.clear();
        f.arbiter.suspend(f);
        f.arbiter.suspend(f);
        assertNull(f.arbiter.running());
        assertSame(goal, f.arbiter.lastRunning());
        assertEquals(List.of("stop:work"), f.events);

        f.arbiter.tick(f, () -> true);
        assertSame(goal, f.arbiter.running());
        assertEquals(List.of("stop:work", "start:work", "tick:work"), f.events);
    }

    @Test
    void continuouslyInvalidCandidatesCannotSpinForever() {
        Fixture f = new Fixture();
        Goal first = new Goal("first", 0, true);
        first.usable = true;
        first.continuable = false;
        Goal second = new Goal("second", 1, true);
        second.usable = true;
        second.continuable = false;
        f.arbiter = new MaidGoalArbiter<>(List.of(first, second), f);

        assertTimeoutPreemptively(java.time.Duration.ofSeconds(1),
                () -> f.arbiter.tick(f, () -> true));
        assertNull(f.arbiter.running());
        assertEquals(1, first.useChecks);
        assertEquals(1, second.useChecks);
        assertEquals(2, first.stops + second.stops);
    }

    private static final class Fixture implements MaidGoalArbiter.Lifecycle<Goal> {
        private final List<String> events = new ArrayList<>();
        private MaidGoalArbiter<Goal> arbiter;

        @Override public int priority(Goal goal) { return goal.priority; }
        @Override public boolean requiresMovement(Goal goal) { return goal.moving; }
        @Override public boolean canUse(Goal goal) {
            goal.useChecks++;
            return goal.usable;
        }
        @Override public boolean canContinue(Goal goal) { return goal.continuable; }
        @Override public void start(Goal goal) {
            goal.starts++;
            events.add("start:" + goal.name);
        }
        @Override public void tick(Goal goal) { events.add("tick:" + goal.name); }
        @Override public void stop(Goal goal) {
            goal.stops++;
            events.add("stop:" + goal.name);
        }
        @Override public boolean canPreempt(Goal candidate, Goal runningGoal) {
            return candidate.allowPreempt;
        }
    }

    private static final class Goal {
        private final String name;
        private final int priority;
        private final boolean moving;
        private boolean usable;
        private boolean continuable = true;
        private boolean allowPreempt = true;
        private int useChecks;
        private int starts;
        private int stops;

        private Goal(String name, int priority, boolean moving) {
            this.name = name;
            this.priority = priority;
            this.moving = moving;
        }
    }

    @Test
    void deferredProbeLetsRunningGoalFinishWithoutRestart() {
        Fixture f = new Fixture();
        Goal probe = new Goal("work-probe", 7, true);
        probe.usable = true;
        probe.allowPreempt = false;
        Goal walker = new Goal("pickup", 10, true);
        walker.usable = true;
        f.arbiter = new MaidGoalArbiter<>(List.of(probe, walker), f);

        // t=1：walker 先成为 running（通过让 probe 暂不可用以模拟其退避中）
        probe.usable = false;
        f.arbiter.tick(f, () -> true);
        assertSame(walker, f.arbiter.running());
        f.events.clear();

        // t=2：probe 退避到期（usable=true），但 canPreempt=false → 不抢占 walker，walker 不重复 start
        probe.usable = true;
        f.arbiter.tick(f, () -> true);
        assertSame(walker, f.arbiter.running());
        assertEquals(List.of("tick:pickup"), f.events);
        assertEquals(1, walker.starts);
        assertEquals(0, walker.stops);
    }

    @Test
    void nonContinuableCandidatesNeverTicked() {
        Fixture f = new Fixture();
        Goal a = new Goal("a", 7, true); a.usable = true; a.continuable = false;
        Goal b = new Goal("b", 8, true); b.usable = true; b.continuable = false;
        f.arbiter = new MaidGoalArbiter<>(List.of(a, b), f);
        f.arbiter.tick(f, () -> true);
        assertNull(f.arbiter.running());
        assertFalse(f.events.stream().anyMatch(e -> e.startsWith("tick:")));
    }
}
