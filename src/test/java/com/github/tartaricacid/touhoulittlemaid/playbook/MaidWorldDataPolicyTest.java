package com.github.tartaricacid.touhoulittlemaid.playbook;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MaidWorldDataPolicyTest {

    @Test
    void mergeDeduplicatesAndLiveOverridesArchived() {
        UUID a = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID b = UUID.fromString("00000000-0000-0000-0000-000000000002");
        List<MaidWorldDataPolicy.Entry> live = List.of(
                new MaidWorldDataPolicy.Entry(a, 0, 10, 70, 20, "LiveMaid", 20L, true));
        List<MaidWorldDataPolicy.Entry> archived = List.of(
                new MaidWorldDataPolicy.Entry(a, 0, 500, 70, 500, "OldPos", 10L, false),
                new MaidWorldDataPolicy.Entry(b, -1, 30, 70, 40, "NetherMaid", 11L, false));

        List<MaidWorldDataPolicy.Entry> merged = MaidWorldDataPolicy.merge(live, archived, 0, 0);
        assertEquals(2, merged.size());
        // 维度 -1 排在 0 前
        assertEquals(b, merged.get(0).uuid());
        assertEquals(a, merged.get(1).uuid());
        assertEquals(10, merged.get(1).x(), "已加载实体的实时坐标覆盖档案坐标");
        assertTrue(merged.get(1).live());
    }

    @Test
    void sanitizeAndLimitEntries() {
        String longName = "A".repeat(100);
        MaidWorldDataPolicy.Entry e = new MaidWorldDataPolicy.Entry(
                UUID.randomUUID(), 0, 0, 0, 0, longName, 0L, false);
        assertEquals(MaidWorldDataPolicy.MAX_NAME_LEN, e.name().length());

        java.util.List<MaidWorldDataPolicy.Entry> many = new java.util.ArrayList<>();
        for (int i = 0; i < 600; i++) {
            many.add(new MaidWorldDataPolicy.Entry(UUID.randomUUID(), 0, i, 64, 0, "m" + i, 0L, true));
        }
        assertEquals(MaidWorldDataPolicy.MAX_SCROLL_ENTRIES,
                MaidWorldDataPolicy.merge(many, List.of(), 0, 0).size());
    }

    @Test
    void sameDimensionSortedByDistanceToPlayer() {
        UUID near = UUID.randomUUID();
        UUID far = UUID.randomUUID();
        List<MaidWorldDataPolicy.Entry> archived = List.of(
                new MaidWorldDataPolicy.Entry(far, 0, 200, 70, 0, "Far", 1L, false),
                new MaidWorldDataPolicy.Entry(near, 0, 15, 70, 0, "Near", 1L, false));
        List<MaidWorldDataPolicy.Entry> merged = MaidWorldDataPolicy.merge(null, archived, 0, 0);
        assertEquals(near, merged.get(0).uuid());
    }
}
