package com.github.tartaricacid.touhoulittlemaid.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** r42 共享可达性缓存纯策略测试（不依赖 Minecraft）。 */
class ReachabilityPolicyTest {

    @Test
    void cellOfAndNeighborhoodAreMonotonic() {
        assertEquals(0, ReachabilityPolicy.cellOf(0.0D));
        assertEquals(0, ReachabilityPolicy.cellOf(3.9D));
        assertEquals(1, ReachabilityPolicy.cellOf(4.0D));
        assertEquals(-1, ReachabilityPolicy.cellOf(-0.1D));
        assertEquals(-1, ReachabilityPolicy.cellOf(-4.0D));
        assertTrue(ReachabilityPolicy.sameNeighborhood(2, 2, 1, 3));
        assertFalse(ReachabilityPolicy.sameNeighborhood(2, 2, 0, 2));
    }

    @Test
    void positiveAndNegativeEntriesHaveDifferentTtl() {
        long now = 1000L;
        assertTrue(ReachabilityPolicy.entryValid(now, now, true, 1, 1, 1, 1, false, false));
        assertTrue(ReachabilityPolicy.entryValid(now + 79L, now, false, 1, 1, 1, 1, false, false));
        assertFalse(ReachabilityPolicy.entryValid(now + 80L, now, false, 1, 1, 1, 1, false, false));
        assertTrue(ReachabilityPolicy.entryValid(now + 119L, now, true, 1, 1, 1, 1, false, false));
        assertFalse(ReachabilityPolicy.entryValid(now + 120L, now, true, 1, 1, 1, 1, false, false));
    }

    @Test
    void clockRollbackHomeModeAndMoveInvalidate() {
        long now = 500L;
        assertFalse(ReachabilityPolicy.entryValid(now - 1L, now, true, 1, 1, 1, 1, false, false));
        assertFalse(ReachabilityPolicy.entryValid(now, now, true, 1, 1, 1, 1, true, false));
        assertFalse(ReachabilityPolicy.entryValid(now, now, true, 3, 1, 1, 1, false, false));
    }

    @Test
    void cacheStoresAndExpiresResults() {
        ReachabilityPolicy.Cache cache = new ReachabilityPolicy.Cache();
        assertNull(cache.get(42L, 100L, 0, 0, false));
        cache.record(42L, false, 100L, 0, 0, false);
        assertEquals(Boolean.FALSE, cache.get(42L, 150L, 0, 0, false));
        assertNull(cache.get(42L, 180L, 0, 0, false));
        cache.record(42L, true, 200L, 0, 0, false);
        assertEquals(Boolean.TRUE, cache.get(42L, 300L, 0, 0, false));
        cache.forget(42L);
        assertEquals(0, cache.size());
    }

    @Test
    void cacheRejectsAndClears() {
        ReachabilityPolicy.Cache cache = new ReachabilityPolicy.Cache();
        cache.reject(7L, 10L, 0, 0, true);
        assertEquals(1, cache.size());
        assertEquals(Boolean.FALSE, cache.get(7L, 20L, 0, 0, true));
        assertNull(cache.get(7L, 20L, 0, 0, false));
        cache.clear();
        assertEquals(0, cache.size());
    }

    @Test
    void cacheIsBounded() {
        ReachabilityPolicy.Cache cache = new ReachabilityPolicy.Cache();
        for (long i = 0; i < ReachabilityPolicy.MAX_ENTRIES + 20; i++) {
            cache.record(i, i % 2 == 0, 10L + i, 0, 0, false);
        }
        assertTrue(cache.size() <= ReachabilityPolicy.MAX_ENTRIES);
        assertEquals(Boolean.TRUE, cache.get(ReachabilityPolicy.MAX_ENTRIES + 18L, 100L, 0, 0, false));
    }
}
