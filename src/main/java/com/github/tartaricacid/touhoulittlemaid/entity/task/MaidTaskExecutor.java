package com.github.tartaricacid.touhoulittlemaid.entity.task;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;

/**
 * <b>任务执行器</b> —— 把「任务 id」变成「每 tick 的具体动作」。
 *
 * <p>这是本工程此前最大的空洞：GUI 能把 {@code task_id} 从 {@code attack} 切到
 * {@code farm}，Brain 也会据此换掉行为池、把 {@code ACTIVITY} 置成 {@code WORK}，
 * 但<b>没有任何代码去真的挥剑或收麦子</b>。26.1 里这件事由 53 条
 * {@code Behavior} 直接操作实体完成（{@code MaidAttackTask}、{@code MaidFarmTask}…）；
 * 1.12.2 没有 Brain 的 {@code Behavior} 容器，所以在这里补一层显式执行器。
 *
 * <p>契约刻意做窄：一个任务一个实例，{@link #tick} 每 tick 调一次，
 * 返回 {@code true} 表示「本 tick 确实在干活」（用于把 {@code WORKING} 同步给渲染层，
 * 驱动伸手臂的姿态）。执行器内部自己管冷却与目标缓存，不依赖 Brain 的记忆。
 */
public interface MaidTaskExecutor {

    /** 主任务 id（同一实例可注册多个别名，见 {@link MaidTaskExecutors}）。 */
    String taskId();

    /**
     * 每 tick 调用一次。返回 {@code true} 表示正在执行有效动作。
     *
     * <p>实现方必须自己处理「没目标 → 返回 false」，不要抛异常，
     * 也不要假设 {@code maid} 一定已驯服或已有主人。
     */
    boolean tick(EntityMaid maid);

    /**
     * 这个任务是否有<b>工作行为</b>。
     *
     * <p>供目标仲裁使用：空闲任务的执行器永远返回 {@code false}，
     * 但它不该占住 {@code WorkGoal} 的位置 —— 否则优先级 7 的工作目标
     * 会一直压着优先级 20 的漫游目标，空闲女仆就变成一尊雕像。
     * （真机自检 {@code idle_wander} 用例抓到的就是这个：300 tick 位移 0 格。）
     */
    default boolean hasWork() { return true; }

    /** 无工作时让低优先级行为运行，正在执行的任务仍每 tick 更新。 */
    default int idleRetryTicks() { return 10; }

    /**
     * r41：执行器是否仍锁着具体工作目标（含内部动作/扫描冷却期间的未丢失目标）。
     * WorkGoal 据此区分「暂时没挥臂但还在干活」与「真的无目标空闲」，避免冷却期释放预约与路径。
     */
    default boolean hasWorkTarget() { return false; }

    /**
     * r41：无目标空闲探针下一次最早值得运行的绝对 tick（基于 maid.ticksExisted）。
     * 默认走 {@link #idleRetryTicks()} 退避；内部有更长扫描/动作冷却的执行器覆写为真实冷却截止。
     */
    default long nextIdleWorkTick(long now) { return now + idleRetryTicks(); }

    /** 该任务是否允许女仆留在指定座位类型上工作；默认不允许。 */
    default boolean canSitInJoy(EntityMaid maid, String joyType) { return false; }

    /** 对齐 26.1 IMaidTask.enableEating：该任务是否允许自动进食（默认允许）。 */
    default boolean enableEating(EntityMaid maid) { return true; }

    /** 对齐 26.1 IMaidTask.enableLookAndRandomWalk：待机张望/漫游（默认允许）。 */
    default boolean enableLookAndRandomWalk(EntityMaid maid) { return true; }

    /** 对齐 26.1 IMaidTask.workPointTask：有工作点、骑乘时仍允许工作的任务。 */
    default boolean workPointTask(EntityMaid maid) { return false; }

    /** 切到别的任务时调用，清掉目标与冷却。 */
    default void reset() { }
}
