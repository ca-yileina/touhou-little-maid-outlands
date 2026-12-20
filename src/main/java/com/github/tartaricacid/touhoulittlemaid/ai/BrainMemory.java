package com.github.tartaricacid.touhoulittlemaid.ai;

/**
 * 单只女仆的短期记忆。空结果也有期限，避免附近没有候选时每帧重新搜索。
 * 时间以实体 tick 计，读取过期、时间倒退或主动遗忘都释放引用。
 */
public final class BrainMemory<T> {
    private long written;
    private int lifetime;
    private T value;

    public void remember(T value, long now, int ticks) {
        if (ticks <= 0) throw new IllegalArgumentException("ticks must be positive");
        this.value = value;
        written = now;
        lifetime = ticks;
    }

    public boolean due(long now) {
        if (lifetime != 0 && now >= written && now - written < lifetime) return false;
        forget();
        return true;
    }

    public T read(long now) {
        return due(now) ? null : value;
    }

    public void forget() {
        value = null;
        lifetime = 0;
    }
}
