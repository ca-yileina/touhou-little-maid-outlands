package com.github.tartaricacid.touhoulittlemaid.ai;

import java.util.LinkedHashMap;
import java.util.Objects;

/** 按实际追踪帧数判断进展。目标键使用不可变坐标或 UUID，不持有世界和实体。 */
public final class ApproachMemory<T> {
    private static final int MAX_BLOCKED = 8;
    private static final int STALL_TICKS = 60;
    private static final int RETRY_TICKS = 100;
    private final LinkedHashMap<T, Long> failures = new LinkedHashMap<>();
    private T target;
    private double best;
    private int stalled;
    private long lastTick = Long.MIN_VALUE;
    private long lastObservation = Long.MIN_VALUE;

    private void advance(long now) {
        if (now == lastTick) return;
        if (now < lastTick) clear();
        lastTick = now;
        while (!failures.isEmpty() && now - failures.firstEntry().getValue() >= RETRY_TICKS) {
            failures.pollFirstEntry();
        }
    }

    public boolean observe(T candidate, double distance, long now) {
        Objects.requireNonNull(candidate);
        if (blocked(candidate, now)) return false;
        if (!candidate.equals(target) || distance <= best - 0.25D) {
            target = candidate;
            best = distance;
            stalled = 0;
        } else if (lastObservation != now && ++stalled >= STALL_TICKS) {
            reject(candidate, now);
            return false;
        }
        lastObservation = now;
        return true;
    }

    /** 导航器明确拒绝路径，或持续追踪却没有靠近。 */
    public void reject(T candidate, long now) {
        Objects.requireNonNull(candidate);
        advance(now);
        failures.remove(candidate);
        failures.put(candidate, now);
        if (failures.size() > MAX_BLOCKED) failures.pollFirstEntry();
        if (candidate.equals(target)) resetProgress();
    }

    public boolean blocked(T candidate, long now) {
        advance(now);
        return candidate != null && failures.containsKey(candidate);
    }

    public void resetProgress() {
        target = null;
        stalled = 0;
        lastObservation = Long.MIN_VALUE;
    }

    public void clear() {
        resetProgress();
        failures.clear();
        lastTick = Long.MIN_VALUE;
    }
}
