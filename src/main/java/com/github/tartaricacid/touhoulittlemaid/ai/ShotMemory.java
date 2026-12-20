package com.github.tartaricacid.touhoulittlemaid.ai;

/** 当前追击目标的射线状态。首次被挡后才定期复查，不在正常蓄力期间扫描。 */
public final class ShotMemory {
    public static final int RETRY_TICKS = 4;
    public static final int DEFER_TICKS = 40;
    private boolean blocked;
    private int nextScan;

    public boolean waiting() { return blocked; }

    /** 首次给路过的友方留 12 tick，此后最多每秒搜索一次替代目标。 */
    public boolean obstructed(int now) {
        if (!blocked) {
            blocked = true;
            nextScan = now + 12;
        }
        if (now - nextScan < 0) return false;
        nextScan = now + 20;
        return true;
    }

    public void clear() { blocked = false; }
}
