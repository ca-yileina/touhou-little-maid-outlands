package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 跨维女仆/墓碑档案的合并去重纯逻辑（零 MC 依赖）。 */
public final class MaidWorldDataPolicy {

    public static final int MAX_SCROLL_ENTRIES = 500;
    public static final int MAX_NAME_LEN = 64;

    public record Entry(UUID uuid, int dim, int x, int y, int z, String name,
                        long timestamp, boolean live) {
        public Entry {
            name = sanitizeName(name);
        }
    }

    private MaidWorldDataPolicy() {
    }

    public static String sanitizeName(String raw) {
        if (raw == null || raw.isBlank()) return "";
        return raw.length() > MAX_NAME_LEN ? raw.substring(0, MAX_NAME_LEN) : raw;
    }

    public static List<Entry> merge(List<Entry> live, List<Entry> archived, double refX, double refZ) {
        Map<UUID, Entry> byId = new LinkedHashMap<>();
        if (archived != null) {
            for (Entry e : archived) {
                if (e != null && e.uuid() != null) byId.put(e.uuid(), e);
            }
        }
        if (live != null) {
            for (Entry e : live) {
                if (e != null && e.uuid() != null) {
                    Entry old = byId.get(e.uuid());
                    String name = e.name().isEmpty() && old != null ? old.name() : e.name();
                    byId.put(e.uuid(), new Entry(e.uuid(), e.dim(), e.x(), e.y(), e.z(), name,
                            e.timestamp(), true));
                }
            }
        }
        List<Entry> out = new ArrayList<>(byId.values());
        out.sort(Comparator.<Entry>comparingInt(Entry::dim)
                .thenComparingLong(e -> distanceSq(e, refX, refZ))
                .thenComparing(Entry::name));
        return out.size() <= MAX_SCROLL_ENTRIES ? out : new ArrayList<>(out.subList(0, MAX_SCROLL_ENTRIES));
    }

    public static long distanceSq(Entry e, double refX, double refZ) {
        double dx = e.x() - refX;
        double dz = e.z() - refZ;
        return (long) (dx * dx + dz * dz);
    }
}
