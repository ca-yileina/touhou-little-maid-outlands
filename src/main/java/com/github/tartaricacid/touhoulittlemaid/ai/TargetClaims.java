package com.github.tartaricacid.touhoulittlemaid.ai;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** 单世界、服务端主线程使用。每只女仆只能预约一个目标，续期按时间排序。 */
public final class TargetClaims<K> {
    // 娱乐行为每 10 至 19 tick 执行一次，超时应覆盖其正常更新间隔。
    private static final int LIFETIME = 25;
    private final Map<K, UUID> owners = new HashMap<>();
    private final LinkedHashMap<UUID, Claim<K>> claims = new LinkedHashMap<>(16, 0.75F, true);
    private long lastTick = Long.MIN_VALUE;

    private static final class Claim<K> {
        K key;
        long tick;
    }

    private void advance(long now) {
        if (now == lastTick) return;
        if (now < lastTick) {
            owners.clear();
            claims.clear();
        }
        lastTick = now;
        while (!claims.isEmpty() && now - claims.firstEntry().getValue().tick >= LIFETIME) {
            owners.remove(claims.pollFirstEntry().getValue().key);
        }
    }

    public boolean available(UUID maid, K key, long now) {
        advance(now);
        UUID owner = owners.get(key);
        return owner == null || owner.equals(maid);
    }

    public boolean take(UUID maid, K key, long now) {
        Objects.requireNonNull(maid);
        Objects.requireNonNull(key);
        if (!available(maid, key, now)) return false;
        Claim<K> claim = claims.computeIfAbsent(maid, ignored -> new Claim<>());
        if (!key.equals(claim.key)) {
            if (claim.key != null) owners.remove(claim.key);
            owners.put(key, maid);
            claim.key = key;
        }
        claim.tick = now;
        return true;
    }

    public void release(UUID maid) {
        Claim<K> claim = claims.remove(maid);
        if (claim != null) owners.remove(claim.key);
    }
}
