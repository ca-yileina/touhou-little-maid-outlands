package com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation;

/** 只记住最后一次失败的地面搜索，不持有世界或实体。 */
final class PathRetry {
    private static final int INTERVAL = 5;
    private long from, to;
    private int targetId, failedAt;
    private boolean failed;

    boolean waiting(long start, long goal, int id, int tick) {
        int elapsed = tick - failedAt;
        return failed && from == start && to == goal && targetId == id
                && elapsed >= 0 && elapsed < INTERVAL;
    }

    void record(long start, long goal, int id, int tick) {
        from = start;
        to = goal;
        targetId = id;
        failedAt = tick;
        failed = true;
    }

    void clear() {
        failed = false;
    }
}
