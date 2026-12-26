package com.github.tartaricacid.touhoulittlemaid.ai;

import com.github.tartaricacid.touhoulittlemaid.playbook.BrainWiring26;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26;

/**
 * <b>活动状态机</b>（v49）—— 26.1 Brain 里「按日程切 Activity + 恐慌抢占」
 * 这一层的等价实现。
 *
 * <p>v48 这个类还负责一件做不到的事：它把 {@code BrainWiring26} 的 41 条
 * 上游行为过滤成一个 {@code List<String>}，然后<b>没有任何人执行这个列表</b>。
 * 也就是说 41 条行为、12 个记忆模块、4 个传感器全都在为一行调试日志服务，
 * 真正的行为仍然写死在 {@code MaidBrainAi} 的 if/else 里。
 *
 * <p>v49 把「行为」交给 {@code entity.ai.MaidGoalScheduler}（每个目标都自己
 * 动手），这个类只保留它真正擅长的部分：
 * <ol>
 *   <li>每 20 tick 按 {@link MaidSchedule26} 切换活动（对齐
 *       {@code MaidUpdateActivityFromSchedule}）</li>
 *   <li>坐姿/骑乘时切到 RIDE_* 变体（不移动）</li>
 *   <li>受伤/威胁时把活动压成 PANIC，威胁消失后回到日程活动</li>
 * </ol>
 * 没有每 tick 的集合分配，也没有和上游类名对不上的死代码。
 */
public final class MaidBrainEngine {

    /** 26.1 MaidUpdateActivityFromSchedule 的节流常量：gameTime - last > 20L。 */
    public static final long SCHEDULE_UPDATE_INTERVAL = 20L;

    private MaidActivity activity = MaidActivity.IDLE;
    private long lastScheduleUpdate = Long.MIN_VALUE / 2;
    /** r41：恐慌退出保持窗截止时刻（绝对时钟 ctx.gameTick()，消除 8m 阈值边缘抖动）。 */
    private long panicHoldUntil;
    private long scheduleChanges;
    private MaidSchedule26 lastSchedule;
    private BrainDecision lastDecision = new BrainDecision(MaidActivity.IDLE, false);

    public MaidActivity activity() { return activity; }

    public BrainDecision lastDecision() { return lastDecision; }

    public long scheduleChanges() { return scheduleChanges; }

    /** r41：外部显式 clearPanic 时同步清空退出保持窗，避免跨场景残留。 */
    public void resetPanicHold() { this.panicHoldUntil = 0L; }

    /** 驱动一个 tick：日程 → 活动，恐慌优先。 */
    public BrainDecision tick(BrainContext ctx) {
        // r41：进入 PANIC 仍即时；退出加 20 tick 最小保持窗（绝对时间戳），
        // 消除苦力怕在 8.0 格边界往返导致的 PANIC↔日程活动逐 tick 抖动。
        // enablePanic=false 时不进入也不延续保持窗（立即回落日程）。
        boolean rawPanic = ctx.panicEnabled() && (ctx.hurtPanic() || ctx.threatNear());
        boolean panicking;
        if (rawPanic) {
            panicking = true;
            panicHoldUntil = ctx.gameTick() + DailyBrainPolicy.PANIC_EXIT_HOLD_TICKS;
        } else {
            panicking = ctx.panicEnabled() && DailyBrainPolicy.panicHoldActive(ctx.gameTick(), panicHoldUntil);
        }

        if (panicking) {
            // PANIC 抢占：保留原活动，威胁消失后由日程重新决定
            if (activity != MaidActivity.PANIC) {
                activity = MaidActivity.PANIC;
                scheduleChanges++;
            }
        } else if (activity == MaidActivity.PANIC) {
            activity = scheduleActivity(ctx);
            // v71：恢复时同步节流时间戳。旧版不更新，下一 tick 会立刻
            // 再走一次日程分支重复判定，scheduleChanges 的语义也不准。
            lastScheduleUpdate = ctx.gameTick();
            scheduleChanges++;
        } else if (ctx.schedule() != lastSchedule
                || activity.isRide() != (ctx.sitting() || ctx.riding())
                || ctx.gameTick() < lastScheduleUpdate
                || ctx.gameTick() - lastScheduleUpdate >= SCHEDULE_UPDATE_INTERVAL) {
            // 日程自然推进仍节流。玩家改班、起坐、上下车和切换世界需当帧生效。
            lastScheduleUpdate = ctx.gameTick();
            MaidActivity target = scheduleActivity(ctx);
            if (target != activity) {
                activity = target;
                scheduleChanges++;
            }
        }

        lastSchedule = ctx.schedule();

        // build206 后端优化：BrainDecision 是 immutable record，活动/慌乱位未变化时
        // 复用上一 tick 的实例即可。原实现每 tick、每只女仆都 new 一个对象 ——
        // 满负载几十只女仆时是持续的短命垃圾（Escape 分析未必能完全消除，
        // 因为对象经 lastDecision()/applyBrainDecision() 逃逸到其它方法）。
        // 只在状态真正翻转时分配，稳态零分配，语义完全不变。
        if (lastDecision == null || lastDecision.activity() != activity
                || lastDecision.panicking() != panicking) {
            lastDecision = new BrainDecision(activity, panicking);
        }
        return lastDecision;
    }

    /**
     * <b>当前世界时间应当处于哪个活动</b>。
     *
     * <p>v100：真机 {@link BrainContext#hasDayTime()} 为 true，走 26.1 的
     * 24000 tick 三态关键帧（WORK / IDLE / REST 都会出现）；离线自测 / 冷启动
     * 没有精确时间，退回 v49 的昼夜二分，保证既有断言不变。
     *
     * <p>坐姿 / 骑乘时按 26.1 {@code MaidUpdateActivityFromSchedule} 切到
     * RIDE_* 变体（不移动）。
     */
    public static MaidActivity scheduleActivity(BrainContext ctx) {
        MaidActivity base = ctx.hasDayTime()
                ? MaidActivity.forSchedule(ctx.schedule(), ctx.dayTime())
                : MaidActivity.forSchedule(
                        ctx.isDay(),
                        ctx.schedule() == MaidSchedule26.DAY,
                        ctx.schedule() == MaidSchedule26.NIGHT,
                        ctx.schedule() == MaidSchedule26.ALL);
        // 26.1：坐姿/骑乘时切到 RIDE_* 活动（不移动）
        return (ctx.riding() || ctx.sitting()) ? base.toRideVariant() : base;
    }

    // ------------------------------------------------------------------
    // 启动期一致性自检
    // ------------------------------------------------------------------

    /**
     * 校验枚举与上游行为表的数量关系。
     *
     * <p>注意：这<b>不是</b>「功能完整性」检查 —— 功能覆盖率由
     * {@code MaidGoals.validateCoverage()} 对着上游类名逐个比对，
     * 数量相等但名字全不对的情况不会再被放过。
     */
    public static Summary validate() {
        int behaviors = BrainWiring26.behaviorCount();
        if (behaviors != BrainWiring26.SOURCE_BEHAVIOR_COUNT || behaviors == 0) {
            throw new IllegalStateException("BrainWiring26 行为表为空或与源码不符: " + behaviors);
        }
        if (MaidActivity.values().length != 8
                || BrainWiring26.ActivityKey.values().length != 8) {
            throw new IllegalStateException("活动数应为 8");
        }
        return new Summary(MaidActivity.values().length, behaviors,
                BrainWiring26.MEMORY_TYPES.size(), BrainWiring26.SENSOR_TYPES.size());
    }

    public record Summary(int activities, int behaviors, int memories, int sensors) {}

    public static String oneLine(Summary s) {
        return "%d 活动 / %d 上游行为 / %d 记忆类型 / %d 传感器"
                .formatted(s.activities(), s.behaviors(), s.memories(), s.sensors());
    }

    public static Summary bootstrap() {
        var s = validate();
        // 冷启动跑一遍活动状态机，确保 tick 本身不抛异常
        new MaidBrainEngine().tick(BrainContext.defaults().withTick(0));
        return s;
    }
}
