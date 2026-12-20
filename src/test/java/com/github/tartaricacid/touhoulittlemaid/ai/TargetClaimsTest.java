package com.github.tartaricacid.touhoulittlemaid.ai;

import org.junit.jupiter.api.Test;
import java.util.Random;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class TargetClaimsTest {
    private final UUID a = new UUID(0, 1);
    private final UUID b = new UUID(0, 2);
    private final TargetClaims<String> claims = new TargetClaims<>();

    @Test void twoWorkersCannotTakeSameTargetEvenAfterBothScannedIt() {
        assertTrue(claims.available(a, "crop", 1));
        assertTrue(claims.available(b, "crop", 1));
        assertTrue(claims.take(a, "crop", 1));
        assertFalse(claims.take(b, new String("crop"), 1));
        assertTrue(claims.take(b, "other", 1));
    }

    @Test void failedSwitchKeepsPreviousClaimUntilReleased() {
        claims.take(a, "A", 5);
        claims.take(b, "B", 5);
        assertFalse(claims.take(b, "A", 6));
        assertFalse(claims.available(a, "B", 6));
        claims.release(b);
        assertTrue(claims.available(a, "B", 6));
        assertFalse(claims.available(b, "A", 6));
    }

    @Test void switchingTargetReleasesOldClaim() {
        claims.take(a, "first", 1);
        claims.take(a, "second", 2);
        assertTrue(claims.take(b, "first", 2));
        assertFalse(claims.available(b, "second", 2));
    }

    @Test void observingDoesNotExtendExpiryAndRenewalReordersTimeouts() {
        claims.take(a, "seat", 0);
        claims.take(b, "board", 1);
        assertTrue(claims.take(a, "seat", 19));
        assertFalse(claims.available(a, "board", 25));
        assertTrue(claims.available(a, "board", 26));
        assertFalse(claims.available(b, "seat", 43));
        assertTrue(claims.take(b, "seat", 44));
        claims.release(a);
        assertFalse(claims.available(a, "seat", 44));
    }

    @Test void worldResetAndIndependentWorlds() {
        claims.take(a, "bed", 100);
        assertTrue(new TargetClaims<String>().take(b, "bed", 100));
        assertTrue(claims.take(b, "bed", 80));
    }

    @Test void randomCrowdMatchesIndependentAssignmentModel() {
        var rng = new Random(1200);
        var table = new TargetClaims<Integer>();
        int[] goals = new int[32];
        int[] expires = new int[32];
        for (int tick = 1; tick <= 24000; tick++) {
            int actor = rng.nextInt(goals.length);
            UUID id = new UUID(1, actor);
            int goal = rng.nextInt(12);
            if (rng.nextInt(5) == 0) {
                table.release(id);
                expires[actor] = tick;
                continue;
            }
            boolean free = true;
            for (int j = 0; j < goals.length; j++) {
                if (j != actor && goals[j] == goal && expires[j] > tick) free = false;
            }
            assertEquals(free, table.available(id, goal, tick));
            assertEquals(free, table.take(id, goal, tick));
            if (free) {
                goals[actor] = goal;
                expires[actor] = tick + 25;
            }
        }
    }
}
