package com.github.tartaricacid.touhoulittlemaid.ai;

/**
 * <b>Brain 每个 tick 的状态输出</b>（v49）。
 *
 * <p>v48 有 11 个字段：{@code runningBehaviors} 是 41 个上游类名的字符串列表、
 * {@code wander / swim / expiredMemories} 等等，全部<b>无人读取</b>。每 tick
 * 一次 {@code ArrayList} + {@code sort} + {@code stream} + {@code toList}
 * 只为打印一行日志 —— 这是实打实的逐帧垃圾。
 *
 * <p>现在只保留真正被消费的两项：当前活动（决定工作/休息/骑乘门控）与
 * 慌乱位（驱动模型姿态 + 客户端渲染）。行为是否执行由
 * {@code entity.ai.MaidGoalScheduler} 里的目标自己负责，不再需要「行为名清单」。
 *
 * @param activity  当前活动
 * @param panicking 是否慌乱
 */
public record BrainDecision(MaidActivity activity, boolean panicking) {

    /** 渲染层姿态名，对齐 {@code model/MaidModelSpec.Pose}。 */
    public String poseName() {
        if (panicking) return "PANIC";
        return switch (activity) {
            case WORK -> "WORK";
            case REST -> "REST";
            case RIDE_IDLE, RIDE_WORK, RIDE_REST -> "RIDE";
            case CORE, PANIC, IDLE -> "IDLE";
        };
    }

    /** 当前活动是否属于「工作态」。 */
    public boolean work() {
        return activity == MaidActivity.WORK || activity == MaidActivity.RIDE_WORK;
    }

    /** 当前活动是否属于「休息态」。 */
    public boolean rest() {
        return activity == MaidActivity.REST || activity == MaidActivity.RIDE_REST;
    }

    public String oneLine() {
        return activity + (panicking ? " / PANIC" : "");
    }
}
