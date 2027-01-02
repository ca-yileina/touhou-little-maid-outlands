package com.github.tartaricacid.touhoulittlemaid.network;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 客户端缓存的女仆三槽岗位摘要（由服务端在打开主界面时推送）。
 * 只存纯 Java 基本类型，服务端加载本类也不会触碰 net.minecraft.client.*。
 */
public final class ClientSchedulePosCache {

    public static final class Snapshot {
        public final UUID maidUuid;
        public final boolean configured;
        public final int dimension;
        public final int[] work;  // null 或 [x,y,z]
        public final int[] idle;
        public final int[] rest;
        public final int workRadius;
        public final int idleRadius;
        public final int restRadius;

        public Snapshot(UUID maidUuid, boolean configured, int dimension,
                        int[] work, int[] idle, int[] rest,
                        int workRadius, int idleRadius, int restRadius) {
            this.maidUuid = maidUuid;
            this.configured = configured;
            this.dimension = dimension;
            this.work = work;
            this.idle = idle;
            this.rest = rest;
            this.workRadius = workRadius;
            this.idleRadius = idleRadius;
            this.restRadius = restRadius;
        }
    }

    private static final Map<UUID, Snapshot> CACHE = new ConcurrentHashMap<>();

    private ClientSchedulePosCache() {
    }

    public static void put(Snapshot snapshot) {
        if (snapshot != null && snapshot.maidUuid != null) CACHE.put(snapshot.maidUuid, snapshot);
    }

    public static Snapshot get(UUID uuid) {
        return uuid == null ? null : CACHE.get(uuid);
    }
}
