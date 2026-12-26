package com.github.tartaricacid.touhoulittlemaid.ai;

/**
 * r41 日常大脑纯决策（零 Minecraft 依赖，可离线 JUnit 直测）。
 *
 * <p>集中管理非战斗「为什么看起来在抽动/发呆/卡死」的阈值与让位规则：
 * <ul>
 *   <li>无锁目标的工作重试探针不打断刚进入状态的低优先级目标，承诺窗口后才允许探测一次；
 *       已锁目标的工作与紧急灭火正常按优先级走。</li>
 *   <li>恐慌退出带最小保持窗口，苦力怕在触发半径边缘晃动时不来回切 PANIC/WORK 活动。</li>
 *   <li>回家、偷吃/在家餐等接近目标在长时间无进展时写绝对时间戳退避，放弃本轮让位但不瞬移。</li>
 *   <li>漫游选点失败或零位移取消只付短重试间隔，不再罚 100~300 tick 长冷却。</li>
 * </ul>
 */
public final class DailyBrainPolicy {

    /** 低优先级主目标获得的最小连续执行承诺窗口（tick，3 秒），防止工作空闲探针每 0.5 秒抢一次。 */
    public static final int WORK_PROBE_MIN_COMMIT_TICKS = 60;

    /** 恐慌威胁消失后继续保持 PANIC/FLEE 的 tick 数（与引擎时钟 ctx.gameTick() 一致）。 */
    public static final int PANIC_EXIT_HOLD_TICKS = 20;

    /** 回家接近无进展判定窗口（tick）与退避时长（tick）。 */
    public static final int HOME_NO_PROGRESS_LIMIT = 80;
    public static final int HOME_RETRY_BACKOFF_TICKS = 80;
    public static final int HOME_REPATH_INTERVAL = 5;

    /** 漫游候选相对女仆的最小水平距离平方（3 格），避开起点即最近节点导致的 findPath 空结果。 */
    public static final double WANDER_MIN_DIST_SQ = 9.0D;

    /** 漫游选点失败/未起步就被取消时的短重试间隔（替代旧的 100~299 tick 惩罚）。 */
    public static final int WANDER_FAILED_RETRY_TICKS = 15;
    public static final int WANDER_ENGAGED_MIN_TICKS = 20;
    public static final double WANDER_MIN_MOVED_SQ = 0.64D; // 0.8 格位移平方

    /** IDLE 娱乐座椅放行的最小主人距离阈值下限（与 FollowGoal.startDistance+4 取较大值）。 */
    public static final double IDLE_SEAT_OWNER_RELEASE_MIN = 10.0D;

    /** 紧急灭火任务 id。 */
    public static final String URGENT_FIRE_TASK_ID = "extinguishing";

    private DailyBrainPolicy() {}

    /**
     * 工作候选能否抢占当前正在运行的其它主目标（仅当候选优先级高于 runningGoal 时被调用）。
     *
     * @param hasWorkTarget 执行器当前已锁定具体工作目标（此时抢占是继续干活而非试探）
     * @param urgentWork 是否紧急灭火任务
     * @param runningGoalAgeTicks 当前运行目标已连续运行的 tick 数
     */
    public static boolean workProbeMayPreempt(boolean hasWorkTarget, boolean urgentWork, long runningGoalAgeTicks) {
        if (hasWorkTarget || urgentWork) return true;
        return runningGoalAgeTicks >= WORK_PROBE_MIN_COMMIT_TICKS;
    }

    /** 回家本轮是否因长时间无进展应退避（now 与 lastProgressTick 使用同一 ticksExisted 时钟）。 */
    public static boolean homeShouldBackOff(long now, long lastProgressTick) {
        return approachStalled(now, lastProgressTick, HOME_NO_PROGRESS_LIMIT);
    }

    /** 距上次有效进展是否已超过 limitTicks（对时钟回拨免疫：now < lastProgressTick 时不判超时）。 */
    public static boolean approachStalled(long now, long lastProgressTick, long limitTicks) {
        return now >= lastProgressTick && now - lastProgressTick >= limitTicks;
    }

    /** 恐慌保持窗是否仍有效（对时钟回拨/跨世界跳变免疫：差值超出一个保持窗则视为无效）。 */
    public static boolean panicHoldActive(long now, long holdUntil) {
        long remaining = holdUntil - now;
        return remaining > 0 && remaining <= PANIC_EXIT_HOLD_TICKS;
    }

    /** 漫游候选是否有足够距离（排除脚下同格/过近导致 findPath 判 null 的点）。 */
    public static boolean wanderSpotFarEnough(double distanceSq) {
        return distanceSq >= WANDER_MIN_DIST_SQ;
    }

    /**
     * 漫游本轮是否算真正走过：真正走过才付正常长冷却，零位移/未起步只付短重试。
     */
    public static boolean wanderCountsAsWalk(long now, long startTick, double movedSq) {
        return (now - startTick) >= WANDER_ENGAGED_MIN_TICKS || movedSq >= WANDER_MIN_MOVED_SQ;
    }

    /** IDLE 娱乐座椅是否还允许继续坐（主人走远则起身，交由正常 FOLLOW 步行追上）。 */
    public static boolean idleJoySeatAllowed(double ownerDistance, double releaseThreshold) {
        if (Double.isNaN(ownerDistance)) return false;
        return ownerDistance < releaseThreshold;
    }
}
