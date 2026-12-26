package com.github.tartaricacid.touhoulittlemaid.ai;

import com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DailyBrainPolicyTest {

    @Test
    void speculativeWorkProbeRespectsCommitmentWindow() {
        // 无锁目标、非紧急：前 59 tick 不抢占正在跑的低优先级目标，满 60 tick 才允许探一次
        assertFalse(DailyBrainPolicy.workProbeMayPreempt(false, false, 0));
        assertFalse(DailyBrainPolicy.workProbeMayPreempt(false, false, 59));
        assertTrue(DailyBrainPolicy.workProbeMayPreempt(false, false, 60));
        // 已锁目标的工作与紧急灭火随时可按优先级抢占
        assertTrue(DailyBrainPolicy.workProbeMayPreempt(true, false, 2));
        assertTrue(DailyBrainPolicy.workProbeMayPreempt(false, true, 0));
    }

    @Test
    void stalledAndHoldHelpersRespectClockRollback() {
        assertFalse(DailyBrainPolicy.approachStalled(100, 50, 80));
        assertTrue(DailyBrainPolicy.approachStalled(130, 50, 80));
        assertFalse(DailyBrainPolicy.approachStalled(40, 50, 80)); // 时钟回拨不误判

        assertTrue(DailyBrainPolicy.panicHoldActive(119, 120));
        assertFalse(DailyBrainPolicy.panicHoldActive(120, 120));
        assertFalse(DailyBrainPolicy.panicHoldActive(500, 120)); // 回拨/跳变差值过大不保持
    }

    @Test
    void brainEnginePanicExitHysteresisAndPanicToggle() {
        var engine = new MaidBrainEngine();
        var s = MaidSchedule26.ALL;
        BrainContext enter = new BrainContext(100, true, s, false, false, true, false, true, 6000);
        assertEquals(MaidActivity.PANIC, engine.tick(enter).activity());
        assertTrue(engine.lastDecision().panicking());

        // t=101 威胁消失（rawPanic=false），20 tick 保持窗内仍处于 PANIC
        for (long t = 101; t < 120; t++) {
            var d = engine.tick(new BrainContext(t, true, s, false, false, true, false, false, 6000));
            assertEquals(MaidActivity.PANIC, d.activity(), "hold window tick=" + t);
            assertTrue(d.panicking());
        }
        // t=120 保持窗结束 → 回落 WORK
        var exited = engine.tick(new BrainContext(120, true, s, false, false, true, false, false, 6000));
        assertFalse(exited.panicking());
        assertEquals(MaidActivity.WORK, exited.activity());

        // panicEnabled=false 时立即退出，不延续保持窗
        engine.tick(new BrainContext(200, true, s, false, false, true, false, true, 6000));
        var off = engine.tick(new BrainContext(201, true, s, false, false, false, false, false, 6000));
        assertFalse(off.panicking());
        assertEquals(MaidActivity.WORK, off.activity());
    }

    @Test
    void homeBackoffAndWanderRetryRules() {
        assertFalse(DailyBrainPolicy.homeShouldBackOff(100, 30));
        assertTrue(DailyBrainPolicy.homeShouldBackOff(110, 30));
        assertEquals(80, DailyBrainPolicy.HOME_RETRY_BACKOFF_TICKS);
        assertEquals(5, DailyBrainPolicy.HOME_REPATH_INTERVAL);

        assertFalse(DailyBrainPolicy.wanderSpotFarEnough(4.0));
        assertTrue(DailyBrainPolicy.wanderSpotFarEnough(9.0));
        assertFalse(DailyBrainPolicy.wanderCountsAsWalk(15, 10, 0.1)); // 刚起步未位移
        assertTrue(DailyBrainPolicy.wanderCountsAsWalk(35, 10, 0.1));  // 运行满 20 tick
        assertTrue(DailyBrainPolicy.wanderCountsAsWalk(12, 10, 1.0));  // 已位移 ≥0.8 格
        assertEquals(15, DailyBrainPolicy.WANDER_FAILED_RETRY_TICKS);
    }

    @Test
    void idleJoySeatRetainsNearOwnerOnly() {
        double release = Math.max(DailyBrainPolicy.IDLE_SEAT_OWNER_RELEASE_MIN, 6.0 + 4.0); // 10
        assertTrue(DailyBrainPolicy.idleJoySeatAllowed(5.0, release));
        assertTrue(DailyBrainPolicy.idleJoySeatAllowed(9.9, release));
        assertFalse(DailyBrainPolicy.idleJoySeatAllowed(10.0, release));
        assertFalse(DailyBrainPolicy.idleJoySeatAllowed(20.0, release));
        assertFalse(DailyBrainPolicy.idleJoySeatAllowed(Double.NaN, release));
    }
}
