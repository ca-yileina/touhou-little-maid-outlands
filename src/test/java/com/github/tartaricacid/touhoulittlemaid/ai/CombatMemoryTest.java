package com.github.tartaricacid.touhoulittlemaid.ai;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CombatMemoryTest {
    private final CombatMemory pursuit = new CombatMemory();

    @Test void actorLocalEventTimeExpiresAtOneHundred() {
        assertEquals(0, CombatMemory.age(12000, 12000));
        assertEquals(99, CombatMemory.age(12099, 12000));
        assertEquals(Integer.MAX_VALUE, CombatMemory.age(12100, 12000));
        assertEquals(Integer.MAX_VALUE, CombatMemory.age(20, 12000));
    }

    @Test void recentOwnerHitBeatsOldRetaliation() {
        assertEquals("skeleton", CombatMemory.defend("zombie", "zombie", 42, "skeleton", 1));
    }

    @Test void freshSelfThreatBeatsOlderOwnerThreat() {
        assertEquals("zombie", CombatMemory.defend("skeleton", "zombie", 1, "skeleton", 7));
    }

    @Test void nearSimultaneousEventsPreserveLock() {
        assertEquals("a", CombatMemory.defend("a", "a", 5, "b", 0));
        assertEquals("b", CombatMemory.defend("b", "a", 0, "b", 5));
    }

    @Test void expiredOrFilteredThreatsDoNotWin() {
        assertNull(CombatMemory.defend("a", "a", 100, null, 0));
        assertNull(CombatMemory.defend(null, null, 0, "b", 101));
        assertEquals("b", CombatMemory.defend(null, null, 0, "b", 10));
    }

    @Test void movingBehindWallCannotRenewSightForever() {
        for (int i = 0; i < 79; i++) assertFalse(pursuit.exhausted(false, false, 50 - i * 0.4));
        assertTrue(pursuit.exhausted(false, false, 18));
    }

    @Test void regainedSightResetsBlindCounter() {
        for (int i = 0; i < 79; i++) assertFalse(pursuit.exhausted(false, false, 10));
        assertFalse(pursuit.exhausted(true, false, 9));
        for (int i = 0; i < 79; i++) assertFalse(pursuit.exhausted(false, false, 8));
    }

    @Test void circlingWithoutClosingEventuallyGivesUp() {
        for (int i = 0; i < 160; i++) assertFalse(pursuit.exhausted(true, false, 10 + i % 4));
        assertTrue(pursuit.exhausted(true, false, 10));
    }

    @Test void longApproachWithRealProgressIsAllowed() {
        for (int i = 0; i < 600; i++) assertFalse(pursuit.exhausted(true, false, 30 - 0.02 * i));
    }

    @Test void changingTargetAndReachingTargetResetPursuit() {
        for (int i = 0; i < 79; i++) pursuit.exhausted(false, false, 8);
        pursuit.reset();
        for (int i = 0; i < 79; i++) assertFalse(pursuit.exhausted(false, false, 8));
        assertFalse(pursuit.exhausted(true, true, 1));
        assertFalse(pursuit.exhausted(false, false, 8));
    }
}
