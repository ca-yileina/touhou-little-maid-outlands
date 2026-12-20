package com.github.tartaricacid.touhoulittlemaid.ai;

import com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26;

/**
 * <b>26.1 {@code MaidBrain.getActivities()} 的 8 个活动。</b>
 *
 * <p>上游注册顺序：CORE → PANIC → RIDE_IDLE → RIDE_WORK → RIDE_REST
 * → IDLE → WORK → REST（见 {@code BrainWiring26} 生成表）。
 * CORE 永远活跃；其余由 {@code MaidSchedule} 的 DAY/NIGHT/ALL 通过
 * {@code EnvironmentAttribute<Activity>} 按世界时间切换，或由
 * {@code MaidUpdateActivityFromSchedule} 在坐姿/骑乘时切到 RIDE_* 分支。
 *
 * <p>1.12.2 没有 {@code Activity} 注册表，这里用枚举把「活动」固化为
 * 决策状态，由 {@link MaidBrainEngine} 在 tick 中仲裁。
 */
public enum MaidActivity {

    CORE(true, "核心：游泳/攀爬/视线/跟随/治疗/拾取，始终运行"),
    PANIC(false, "慌乱：受伤后逃跑，抢占 WORK/REST"),
    IDLE(false, "待命：祈求/工作餐/偷吃/随机走动"),
    WORK(false, "工作：由当前 IMaidTask.createBrainTasks 注入行为"),
    REST(false, "休息：找床/随机走动"),
    RIDE_IDLE(false, "骑乘-待命：站桩，不移动"),
    RIDE_WORK(false, "骑乘-工作：站桩执行任务"),
    RIDE_REST(false, "骑乘-休息：站桩");

    private final boolean alwaysActive;
    private final String note;

    MaidActivity(boolean alwaysActive, String note) {
        this.alwaysActive = alwaysActive;
        this.note = note;
    }

    public boolean alwaysActive() { return alwaysActive; }

    public String note() { return note; }

    public boolean isRide() {
        return switch (this) {
            case RIDE_IDLE, RIDE_WORK, RIDE_REST -> true;
            default -> false;
        };
    }

    /** 日程活动的「基础态」→ 骑乘态映射，对齐 26.1 的 RIDE_* 转换。 */
    public MaidActivity toRideVariant() {
        return switch (this) {
            case WORK -> RIDE_WORK;
            case REST -> RIDE_REST;
            case PANIC -> PANIC;
            default -> RIDE_IDLE;
        };
    }

    /**
     * <b>26.1 三态时间轴 → 活动</b>（v100 真机路径）。
     *
     * <p>上游 {@code MaidUpdateActivityFromSchedule} 调
     * {@code brain.updateActivityFromSchedule(environmentAttributes, gameTime, pos)}，
     * 由 {@code EnvironmentAttribute<Activity>} 按 24000 tick 关键帧在
     * WORK / IDLE / REST 三个互斥活动间切换。1.12.2 没有这套注册表，
     * 这里把 {@link MaidSchedule26#phaseAt(long)} 的结果直接映射成活动。
     */
    public static MaidActivity forSchedule(MaidSchedule26 schedule, long dayTime) {
        return switch (schedule.phaseAt(dayTime)) {
            case WORK -> WORK;
            case IDLE -> IDLE;
            case REST -> REST;
        };
    }

    /**
     * <b>v49 的昼夜二分日程</b>（v100 起仅作退化路径）。
     *
     * <p>只有 {@link BrainContext#hasDayTime()} 为 false 时（离线自测、冷启动、
     * 世界尚未就绪）才会走到这里。真机一律用上面的三态时间轴，
     * 否则 IDLE 活动在 DAY 日程下永远不可达。
     */
    public static MaidActivity forSchedule(boolean isDay, boolean dayShift, boolean nightShift,
                                            boolean allDay) {
        if (allDay) return WORK;
        boolean workNow = (dayShift && isDay) || (nightShift && !isDay);
        return workNow ? WORK : (isDay ? IDLE : REST);
    }
}
