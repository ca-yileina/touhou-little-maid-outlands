package com.github.tartaricacid.touhoulittlemaid.ai;

import com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26;

/**
 * <b>每个 tick 喂给 {@link MaidBrainEngine} 的世界快照</b>（v49 精简版）。
 *
 * <p>v48 的上下文有 16 个字段，其中 {@code hostileNear / pickupNear} 是每 tick
 * 两次 {@code getEntitiesWithinAABB} 扫出来的，写进引擎后又原样变成布尔返回 ——
 * 扫描成本付了，信息却没用上。现在实体扫描统一由
 * {@code entity.ai.MaidPerception} 缓存，上下文只保留<b>日程决策真正需要的</b>
 * 那几项，全部是 O(1) 读取。
 *
 * @param gameTick     世界总 tick（20 tick 日程节流 + 记忆 TTL，对齐上游 {@code getGameTime()}）
 * @param isDay        {@code World.isDaytime()}，仅离线退化路径使用
 * @param schedule     26.1 的 DAY/NIGHT/ALL
 * @param sitting      是否坐下（切 RIDE_* 活动）
 * @param riding       是否骑乘
 * @param panicEnabled 任务是否允许恐慌（26.1 {@code IMaidTask.enablePanic}）
 * @param hurtPanic    是否有「受伤恐慌」计时（{@code EntityMaid.panicTicks > 0}）
 * @param threatNear   附近是否有即时威胁（苦力怕贴身 / 刚被攻击）
 * @param dayTime      <b>v100</b> 世界当日时间 {@code World.getWorldTime()}（对齐上游
 *                     {@code getDayTime()} / timeline 的 24000 tick 关键帧）。
 *                     传 {@code -1} 表示「未采集到精确时间」，退回 v49 的昼夜二分；
 *                     真机 {@code EntityMaid.buildBrainContext} 一律传真实值。
 */
public record BrainContext(
        long gameTick,
        boolean isDay,
        MaidSchedule26 schedule,
        boolean sitting,
        boolean riding,
        boolean panicEnabled,
        boolean hurtPanic,
        boolean threatNear,
        long dayTime
) {
    /** 未提供精确世界时间时的哨兵值。 */
    public static final long NO_DAY_TIME = -1L;

    /**
     * <b>v49 的 8 参数构造，v100 保留</b>：离线自测 / 冷启动 / 旧调用点用它时
     * {@code dayTime = -1}，{@code MaidBrainEngine} 会退回昼夜二分日程，
     * 保证 {@code MaidBrainEngineSelfTest} 的全部既有断言零改动通过。
     */
    public BrainContext(long gameTick, boolean isDay, MaidSchedule26 schedule,
                        boolean sitting, boolean riding, boolean panicEnabled,
                        boolean hurtPanic, boolean threatNear) {
        this(gameTick, isDay, schedule, sitting, riding, panicEnabled,
                hurtPanic, threatNear, NO_DAY_TIME);
    }

    /** 自测/冷启动用的默认上下文（白天、ALL 日程、空闲、无精确时间）。 */
    public static BrainContext defaults() {
        return new BrainContext(0L, true, MaidSchedule26.ALL, false, false, true, false, false);
    }

    public BrainContext withTick(long tick) {
        return new BrainContext(tick, isDay, schedule, sitting, riding,
                panicEnabled, hurtPanic, threatNear, dayTime);
    }

    /** 是否走 v100 的三态时间轴（真机为 true，离线自测为 false）。 */
    public boolean hasDayTime() { return dayTime >= 0L; }
}
