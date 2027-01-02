package com.github.tartaricacid.touhoulittlemaid.playbook;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PicnicAndGaragePolicyTest {

    @Test
    void picnicMatCoversExact25CellsWithoutDuplicates() {
        int[][] offsets = PicnicSeatPolicy.cellOffsets();
        assertEquals(25, offsets.length);
        Set<String> set = new HashSet<>();
        for (int[] o : offsets) {
            assertTrue(Math.abs(o[0]) <= 2 && Math.abs(o[1]) <= 2);
            set.add(o[0] + ":" + o[1]);
        }
        assertEquals(25, set.size());
    }

    @Test
    void fourSeatsFillSequentiallyAndSkipAliveOccupants() {
        UUID[] ids = new UUID[4];
        boolean[] alive = new boolean[4];
        assertEquals(0, PicnicSeatPolicy.findFreeSeatIndex(ids, alive));
        ids[0] = UUID.randomUUID();
        alive[0] = true;
        assertEquals(1, PicnicSeatPolicy.findFreeSeatIndex(ids, alive));
        ids[1] = UUID.randomUUID();
        alive[1] = false;
        assertEquals(1, PicnicSeatPolicy.findFreeSeatIndex(ids, alive));
        for (int i = 0; i < 4; i++) {
            ids[i] = UUID.randomUUID();
            alive[i] = true;
        }
        assertEquals(-1, PicnicSeatPolicy.findFreeSeatIndex(ids, alive));
        assertTrue(PicnicSeatPolicy.shouldAutoDismount(PicnicSeatPolicy.MAX_SIT_TICKS, true, false));
        assertTrue(PicnicSeatPolicy.shouldAutoDismount(5, false, false));
        assertTrue(PicnicSeatPolicy.shouldAutoDismount(5, true, true));
        assertFalse(PicnicSeatPolicy.shouldAutoDismount(10, true, false));
        assertTrue(PicnicSeatPolicy.withinHomeRadius(3, 4, 5));
        assertFalse(PicnicSeatPolicy.withinHomeRadius(6, 0, 5));
    }

}
