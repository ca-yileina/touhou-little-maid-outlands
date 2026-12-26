package com.github.tartaricacid.touhoulittlemaid.entity.ai;

/** 空闲时让出仲裁，切换任务不继承前一个执行器的等待时间。 */
final class WorkRetry<T> {
    private T idle;
    private long retryAt;

    void clear() {
        idle = null;
        retryAt = 0;
    }

    boolean ready(T executor, long now) {
        return idle != executor || now >= retryAt;
    }

    void record(T executor, long now, boolean busy, int delay) {
        recordAt(executor, now, busy, now + delay);
    }

    /** r41：直接传入执行器给出的绝对下次可运行 tick（含内部 scanCooldown/nextMilkTick 对齐）。 */
    void recordAt(T executor, long now, boolean busy, long retryAtTick) {
        idle = busy ? null : executor;
        retryAt = busy ? 0L : retryAtTick;
    }
}
