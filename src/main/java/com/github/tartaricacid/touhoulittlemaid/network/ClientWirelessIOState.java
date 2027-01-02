package com.github.tartaricacid.touhoulittlemaid.network;

import com.github.tartaricacid.touhoulittlemaid.item.ItemWirelessIO;
import com.github.tartaricacid.touhoulittlemaid.playbook.WirelessIOFilterPolicy;
import net.minecraft.item.ItemStack;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 客户端缓存的无线 IO 过滤/槽位配置（由 S→C 全量状态包推送）。 */
public final class ClientWirelessIOState {

    private static final Map<UUID, Snapshot> CACHE = new ConcurrentHashMap<>();

    public static final class Snapshot {
        public final boolean maidToChest;
        public final boolean blacklist;
        public final boolean filterConfigured;
        public final ItemStack[] filters;
        public final boolean[] slotDisabled;

        public Snapshot(boolean maidToChest, boolean blacklist, boolean filterConfigured,
                        ItemStack[] filters, boolean[] slotDisabled) {
            this.maidToChest = maidToChest;
            this.blacklist = blacklist;
            this.filterConfigured = filterConfigured;
            this.filters = new ItemStack[WirelessIOFilterPolicy.FILTER_SLOTS];
            for (int i = 0; i < this.filters.length; i++) {
                ItemStack s = filters != null && i < filters.length ? filters[i] : ItemStack.EMPTY;
                if (s == null || s.isEmpty()) {
                    this.filters[i] = ItemStack.EMPTY;
                } else {
                    ItemStack one = s.copy();
                    one.setCount(1);
                    this.filters[i] = one;
                }
            }
            this.slotDisabled = WirelessIOFilterPolicy.padSlotConfig(slotDisabled);
        }

        public Snapshot copy() {
            return new Snapshot(maidToChest, blacklist, filterConfigured, filters, slotDisabled);
        }
    }

    private ClientWirelessIOState() {
    }

    public static Snapshot fromHeld(ItemStack held) {
        if (held == null || held.isEmpty() || !(held.getItem() instanceof ItemWirelessIO)) return null;
        return new Snapshot(ItemWirelessIO.isMaidToChest(held), ItemWirelessIO.isBlacklist(held),
                ItemWirelessIO.isFilterConfigured(held), ItemWirelessIO.getFilters(held),
                ItemWirelessIO.getSlotConfig(held));
    }

    public static void put(UUID playerId, Snapshot snapshot) {
        if (playerId != null && snapshot != null) CACHE.put(playerId, snapshot.copy());
    }

    public static Snapshot get(UUID playerId) {
        return playerId == null ? null : CACHE.get(playerId);
    }

    public static void clear(UUID playerId) {
        if (playerId != null) CACHE.remove(playerId);
    }
}
