package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.BehaviorScope;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;

/**
 * <b>一个真正会被执行的行为目标</b>（v49 重构的核心抽象）。
 *
 * <p>26.1 的 Brain 里，{@code BehaviorControl} 是<b>自己动手</b>的：
 * {@code start / tick / stop} 直接改实体状态。v48 及以前的「移植」只把
 * 上游类名收集成一个 {@code List<String>} 当调试字符串打印，没有任何执行者 ——
 * 那不是 Brain，是 Brain 的目录。
 *
 * <p>本接口把「目录」换成「可执行单元」：
 * <pre>
 *   canUse      对齐 26.1 {@code checkExtraStartConditions}
 *   canContinue 对齐 {@code canStillUse}
 *   start/tick/stop 对齐 {@code start / tick / stop}
 *   priority    直接沿用 26.1 {@code ActivityData.create} 里的优先级数字
 * </pre>
 *
 * <p>优先级数值越小越优先（与 1.16+ Brain 一致）：0 是保命，3 是跟随，
 * 5~8 是任务工作，20 是漫游。仲裁由 {@link MaidGoalScheduler} 负责。
 */
public interface MaidGoal {
    /** 只有明确不写入视线的目标才与待机注视并行。 */
    default boolean allowsIdleLook() { return false; }

    default BehaviorScope scope() { return BehaviorScope.CORE; }


    /** 目标名，用于调试与真机日志（与 {@link #upstreamName()} 区分）。 */
    String name();

    /** 26.1 里对应的一组行为类名，供覆盖率自检使用。 */
    String[] upstreamName();

    /** 优先级，数值越小越优先；取自 26.1 的行为优先级。 */
    int priority();

    /** 本 tick 是否可以开始（26.1 {@code checkExtraStartConditions}）。 */
    boolean canUse(EntityMaid maid, MaidPerception perception);

    /** 已在运行的目标是否继续（26.1 {@code canStillUse}），默认复用 canUse。 */
    default boolean canContinue(EntityMaid maid, MaidPerception perception) {
        return canUse(maid, perception);
    }

    /**
     * <b>本目标是否要求女仆「当前可移动」</b> —— 26.1 {@code EntityMaid.canBrainMoving()}
     * 在 1.12.2 的契约位（v121）。
     *
     * <p>上游那个方法只有一行：
     * <pre>
     *   return !isMaidInSittingPose() &amp;&amp; !isPassenger() &amp;&amp; !isSleeping() &amp;&amp; !isLeashed();
     * </pre>
     * 它被 {@code MaidFollowOwnerTask} / {@code MaidBedTask} / {@code MaidJoyTask} /
     * {@code MaidPickupEntitiesTask} / {@code MaidFindHomeMealTask} / {@code MaidBreathAirTask}
     * 等<b>每一条会移动的行为</b>作为前置条件。
     *
     * <p>本地此前把这个判定散落在各 Goal 的 {@code canUse} 里，而且<b>漏了骑乘、
     * 睡觉和拴绳三种状态</b>，于是：
     * <ul>
     *   <li>女仆上床后主人走远，{@code FOLLOW} 抢走 {@code REST} —— 但她躺在
     *       {@code EntitySit} 上无法移动，画面上就是「赖床不起」；</li>
     *   <li>女仆坐在椅子/书架上时同理，{@code FOLLOW} 抢走目标后原地不动；</li>
     *   <li>玩家用拴绳牵着女仆，她仍然追怪/漫游，绳子被拉成直线。</li>
     * </ul>
     *
     * <p>改成声明式而不是在 12 个 Goal 里各写一遍：新增 Goal 默认受门控，
     * 只有明确「不需要移动」的目标（保命、恐慌、看主人、进食）才覆写为
     * {@code false} —— 漏写即安全，而不是漏写即回归。
     */
    default boolean requiresMovement() {
        return true;
    }

    default void start(EntityMaid maid, MaidPerception perception) {}

    void tick(EntityMaid maid, MaidPerception perception);

    default void stop(EntityMaid maid, MaidPerception perception) {}
}
