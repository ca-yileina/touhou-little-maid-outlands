package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import java.util.EnumMap;
import java.util.random.RandomGenerator;

/** 每种可见实体只保留最近一个，避免群聚的动物占用额外权重。 */
final class IdleLookChoices<T> {
    enum Kind { PLAYER, MAID, WOLF, CAT, PARROT }
    static final double RANGE = 5.0D;
    private record Candidate<T>(T target, double distanceSq) {}
    private final EnumMap<Kind, Candidate<T>> nearest = new EnumMap<>(Kind.class);

    static boolean inRange(double distanceSq) {
        return distanceSq <= RANGE * RANGE;
    }

    void offer(Kind kind, T target, double distanceSq) {
        if (!inRange(distanceSq)) return;
        Candidate<T> previous = nearest.get(kind);
        if (previous == null || distanceSq < previous.distanceSq()) {
            nearest.put(kind, new Candidate<>(target, distanceSq));
        }
    }

    T choose(RandomGenerator random) {
        // 上游 getLook 中每类权重 1，DoNothing 权重 2。
        int index = random.nextInt(nearest.size() + 2);
        for (Candidate<T> candidate : nearest.values()) {
            if (index-- == 0) return candidate.target();
        }
        return null;
    }
}
