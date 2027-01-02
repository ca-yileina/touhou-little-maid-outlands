package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.List;

/**
 * 无线 IO 过滤 / 黑白名单 / 槽位禁用纯规则（零 MC 依赖，供 JUnit 直测）。
 *
 * <p>对齐上游 26.1 {@code WirelessIOBauble}：
 * <ul>
 *   <li>过滤列表 9 格，<=0 数量视为空，&gt;0 一律截成 1；</li>
 *   <li>物品匹配按物品 id + metadata，忽略 NBT（对应 1.21 {@code ItemStack.isSameItem}）；</li>
 *   <li>白名单只允许命中过滤列表的物品，黑名单只阻止命中的物品；</li>
 *   <li>未配置过过滤器的老物品保持升级前“全部放行”行为；</li>
 *   <li>槽位禁用表覆盖本地女仆背包 36 格（6/12/24/36 动态容量）；true = 不参与搬运。</li>
 * </ul>
 */
public final class WirelessIOFilterPolicy {

    public static final int FILTER_SLOTS = 9;
    public static final int MAX_BACKPACK_SLOTS = 36;

    public record FilterKey(String itemId, int meta) {
    }

    private WirelessIOFilterPolicy() {
    }

    public static int normalizeFilterCount(int count) {
        return count > 0 ? 1 : 0;
    }

    public static boolean matches(String sourceItemId, int sourceMeta, List<FilterKey> filters) {
        if (sourceItemId == null || sourceItemId.isEmpty() || filters == null) return false;
        for (FilterKey f : filters) {
            if (f != null && sourceItemId.equals(f.itemId()) && sourceMeta == f.meta()) {
                return true;
            }
        }
        return false;
    }

    public static boolean allowMove(boolean configured, boolean blacklist,
                                    String sourceItemId, int sourceMeta, List<FilterKey> filters) {
        if (!configured) return true;
        boolean matched = matches(sourceItemId, sourceMeta, filters);
        return blacklist ? !matched : matched;
    }

    public static boolean isSlotDisabled(boolean[] slotDisabled, int slot) {
        return slotDisabled != null && slot >= 0
                && slot < MAX_BACKPACK_SLOTS && slot < slotDisabled.length
                && slotDisabled[slot];
    }

    public static boolean[] padSlotConfig(boolean[] raw) {
        boolean[] out = new boolean[MAX_BACKPACK_SLOTS];
        if (raw != null) {
            int n = Math.min(raw.length, MAX_BACKPACK_SLOTS);
            System.arraycopy(raw, 0, out, 0, n);
        }
        return out;
    }

    public static byte[] encodeSlotConfig(boolean[] raw) {
        boolean[] padded = padSlotConfig(raw);
        byte[] out = new byte[MAX_BACKPACK_SLOTS];
        for (int i = 0; i < out.length; i++) out[i] = (byte) (padded[i] ? 1 : 0);
        return out;
    }

    public static boolean[] decodeSlotConfig(byte[] raw) {
        boolean[] out = new boolean[MAX_BACKPACK_SLOTS];
        if (raw != null) {
            int n = Math.min(raw.length, MAX_BACKPACK_SLOTS);
            for (int i = 0; i < n; i++) out[i] = raw[i] != 0;
        }
        return out;
    }

    public static boolean[] toggleSlot(boolean[] raw, int slot) {
        boolean[] out = padSlotConfig(raw);
        if (slot >= 0 && slot < MAX_BACKPACK_SLOTS) out[slot] = !out[slot];
        return out;
    }
}
