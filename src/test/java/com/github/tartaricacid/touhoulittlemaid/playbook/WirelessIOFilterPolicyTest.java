package com.github.tartaricacid.touhoulittlemaid.playbook;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WirelessIOFilterPolicyTest {

    private static final WirelessIOFilterPolicy.FilterKey BREAD =
            new WirelessIOFilterPolicy.FilterKey("minecraft:bread", 0);

    @Test
    void whitelistOnlyAllowsMatchedItem() {
        List<WirelessIOFilterPolicy.FilterKey> filters = List.of(BREAD);
        assertTrue(WirelessIOFilterPolicy.allowMove(true, false, "minecraft:bread", 0, filters));
        assertFalse(WirelessIOFilterPolicy.allowMove(true, false, "minecraft:apple", 0, filters));
        assertFalse(WirelessIOFilterPolicy.allowMove(true, false, "minecraft:bread", 1, filters));
    }

    @Test
    void blacklistBlocksMatchedItemOnly() {
        List<WirelessIOFilterPolicy.FilterKey> filters = List.of(BREAD);
        assertFalse(WirelessIOFilterPolicy.allowMove(true, true, "minecraft:bread", 0, filters));
        assertTrue(WirelessIOFilterPolicy.allowMove(true, true, "minecraft:apple", 0, filters));
    }

    @Test
    void emptyWhitelistBlocksWhenConfiguredButLegacyPassesAll() {
        assertFalse(WirelessIOFilterPolicy.allowMove(true, false, "minecraft:bread", 0, List.of()));
        assertTrue(WirelessIOFilterPolicy.allowMove(false, false, "minecraft:bread", 0, List.of()));
        assertTrue(WirelessIOFilterPolicy.allowMove(false, true, "minecraft:bread", 0, List.of(BREAD)));
    }

    @Test
    void slotConfigRoundTripsAndIgnoresOutOfRange() {
        boolean[] raw = new boolean[3];
        raw[2] = true;
        byte[] encoded = WirelessIOFilterPolicy.encodeSlotConfig(raw);
        assertEquals(WirelessIOFilterPolicy.MAX_BACKPACK_SLOTS, encoded.length);
        boolean[] decoded = WirelessIOFilterPolicy.decodeSlotConfig(encoded);
        assertEquals(WirelessIOFilterPolicy.MAX_BACKPACK_SLOTS, decoded.length);
        assertFalse(decoded[0]);
        assertFalse(decoded[1]);
        assertTrue(decoded[2]);
        assertTrue(WirelessIOFilterPolicy.isSlotDisabled(decoded, 2));
        assertFalse(WirelessIOFilterPolicy.isSlotDisabled(decoded, -1));
        assertFalse(WirelessIOFilterPolicy.isSlotDisabled(decoded, 36));
        assertFalse(WirelessIOFilterPolicy.isSlotDisabled(null, 2));
    }

    @Test
    void toggleAndNormalizeRespectBounds() {
        boolean[] start = WirelessIOFilterPolicy.padSlotConfig(null);
        boolean[] toggled = WirelessIOFilterPolicy.toggleSlot(start, 35);
        assertTrue(toggled[35]);
        assertFalse(start[35], "toggle 不能修改原数组");
        boolean[] again = WirelessIOFilterPolicy.toggleSlot(toggled, 35);
        assertFalse(again[35]);
        assertArrayEquals(WirelessIOFilterPolicy.padSlotConfig(null), again);
        assertEquals(1, WirelessIOFilterPolicy.normalizeFilterCount(64));
        assertEquals(0, WirelessIOFilterPolicy.normalizeFilterCount(0));
        assertEquals(0, WirelessIOFilterPolicy.normalizeFilterCount(-3));
        boolean[] unchanged = WirelessIOFilterPolicy.toggleSlot(start, 99);
        assertFalse(unchanged[0]);
    }
}
