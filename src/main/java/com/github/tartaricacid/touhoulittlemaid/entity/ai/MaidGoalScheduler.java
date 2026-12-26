package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.ai.MaidGoalArbiter;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;

import java.util.ArrayList;
import java.util.List;

/**
 * Minecraft 实体与自研 1.12.2 Brain 行为仲裁内核之间的适配层。
 *
 * <p>本类负责感知刷新、Minecraft 状态访问、导航清理和调试日志。
 * 纯仲裁与行为生命周期由 {@link MaidGoalArbiter} 统一处理，以便无世界环境测试。
 * 行为表保留 HOME_MEAL(19) 在家餐目标，工作目标空转时也能让出调度。
 */
public final class MaidGoalScheduler {

    private final EntityMaid maid;
    private final MaidPerception perception = new MaidPerception();
    private final List<MaidGoal> goals = new ArrayList<>();
    private final MaidGoalArbiter<MaidGoal> arbiter;
    private final MaidGoalArbiter<MaidGoal> gaze;
    private String lastLogged = "";
    /** r41：当前主目标连续运行起点，用于无目标工作探针承诺窗口。 */
    private MaidGoal observedRunning;
    private long runningSinceTick;

    private final MaidGoalArbiter.Lifecycle<MaidGoal> lifecycle =
            new MaidGoalArbiter.Lifecycle<>() {
                @Override public int priority(MaidGoal goal) { return goal.priority(); }
                @Override public boolean requiresMovement(MaidGoal goal) {
                    return goal.requiresMovement();
                }
                @Override public boolean canUse(MaidGoal goal) {
                    return goal.scope().allows(maid.brain().activity()) && goal.canUse(maid, perception);
                }
                @Override public boolean canContinue(MaidGoal goal) {
                    return goal.scope().allows(maid.brain().activity()) && goal.canContinue(maid, perception);
                }
                @Override public void start(MaidGoal goal) {
                    goal.start(maid, perception);
                    logTransition(goal);
                }
                @Override public void tick(MaidGoal goal) {
                    goal.tick(maid, perception);
                }
                @Override public boolean canPreempt(MaidGoal candidate, MaidGoal runningGoal) {
                    if (!(candidate instanceof MaidGoals.WorkGoal) || runningGoal == null) return true;
                    com.github.tartaricacid.touhoulittlemaid.entity.task.MaidTaskExecutor executor = maid.taskExecutor();
                    boolean hasTarget = executor != null && executor.hasWorkTarget();
                    boolean urgent = "extinguishing".equals(maid.getTaskId());
                    long age = (long) maid.ticksExisted - runningSinceTick;
                    return com.github.tartaricacid.touhoulittlemaid.ai.DailyBrainPolicy
                            .workProbeMayPreempt(hasTarget, urgent, age);
                }
                @Override public void stop(MaidGoal goal) {
                    goal.stop(maid, perception);
                    if (goal.requiresMovement()) MaidTargets.release(maid);
                    // 新目标尚未 start，此时只会清理上一目标留下的移动指令。
                    if (goal.requiresMovement()) MaidMovement.releasePath(maid);
                }
            };

    public MaidGoalScheduler(EntityMaid maid) {
        this.maid = maid;
        goals.addAll(MaidGoals.create());
        List<MaidGoal> primary = new ArrayList<>();
        List<MaidGoal> passive = new ArrayList<>();
        for (MaidGoal goal : goals) {
            if (goal instanceof MaidGoals.LookGoal) passive.add(goal);
            else primary.add(goal);
        }
        arbiter = new MaidGoalArbiter<>(primary, lifecycle);
        gaze = new MaidGoalArbiter<>(passive, lifecycle);
    }

    /** 执行器按任务缓存。切出再切回同一任务时也必须取消旧的空闲等待。 */
    public void resetWorkRetry() {
        for (MaidGoal goal : goals) {
            if (goal instanceof MaidGoals.WorkGoal work) work.resetRetry();
        }
    }

    public MaidPerception perception() { return perception; }

    /** 当前正在执行的目标名；没有则为 {@code IDLE}。 */
    public String state() {
        MaidGoal running = running();
        return running == null ? "IDLE" : running.name();
    }

    public MaidGoal running() {
        return arbiter.running() == null ? gaze.running() : arbiter.running();
    }

    /** 当前运行目标是否有移动意图，供全局卡住自救读取。 */
    public boolean wantsMovement() {
        MaidGoal running = arbiter.running();
        return running != null && running.requiresMovement();
    }

    public List<MaidGoal> goals() { return List.copyOf(goals); }

    /** 每 tick 刷新实体感知，再由 Brain 活动层和目标层依次消费。 */
    public void refreshPerception() {
        perception.refresh(maid);
    }

    /** 单次仲裁事务，所有 Goal 的启动条件在本 tick 内最多评估一次。 */
    public void tickGoals() {
        perception.refreshActivities(maid);
        trackRunningAge();
        arbiter.tick(lifecycle, () -> MaidGoals.canBrainMoving(maid));
        trackRunningAge();
        MaidGoal primary = arbiter.running();
        if (primary == null || primary.allowsIdleLook()) gaze.tick(lifecycle, () -> false);
        else gaze.suspend(lifecycle);
    }

    /**
     * 挂起调度器并统一结束当前行为。骑乘载具期间导航由载具控制，
     * 因此恢复前不保留乞食姿态、工作灯或旧路径。
     */
    private void trackRunningAge() {
        MaidGoal running = arbiter.running();
        if (running != observedRunning) {
            observedRunning = running;
            runningSinceTick = maid.ticksExisted;
        }
    }

    /** r41：自检/切任务时复位生活类目标退避，避免 suspend 残留跨场景冷却。 */
    public void resetIdleGoalCooldowns() {
        for (MaidGoal goal : goals) {
            if (goal instanceof MaidGoals.WanderGoal wander) wander.resetCooldown();
            else if (goal instanceof MaidGoals.RestGoal rest) rest.resetCooldown();
            else if (goal instanceof MaidGoals.JoyGoal joy) joy.resetCooldown();
        }
    }

    /** r42：自检切题时复位偷吃/在家餐的 900~1800 tick 长冷却（仅 harness 调用）。 */
    public void resetMealCooldowns() {
        for (MaidGoal goal : goals) {
            if (goal instanceof MaidGoals.StealEdibleGoal steal) steal.resetCooldown();
            else if (goal instanceof MaidGoals.HomeMealGoal meal) meal.resetCooldown();
        }
    }

    public void suspend() {
        arbiter.suspend(lifecycle);
        gaze.suspend(lifecycle);
        if (maid.isRiding()) perception.forgetGround();
        else perception.invalidate();
        if (maid.getNavigator() != null) maid.getNavigator().clearPath();
        maid.setWorking(false);
        observedRunning = null;
        runningSinceTick = maid.ticksExisted;
    }

    /** 最近一次结束的目标（自检用）。 */
    public MaidGoal lastRunning() { return arbiter.lastRunning(); }

    /** 状态切换日志：只对自定义名以 {@code AI-} 开头的女仆生效。 */
    private void logTransition(MaidGoal goal) {
        if (!maid.hasCustomName() || !maid.getName().startsWith("AI-")) return;
        if (goal.name().equals(lastLogged)) return;
        lastLogged = goal.name();
        TouhouLittleMaid.LOGGER.info("[TLM/ai] {} state={} priority={} target={} d={} hp={} hunger={}",
                maid.getName(), goal.name(), goal.priority(),
                perception.threat() == null ? "-" : perception.threat().getClass().getSimpleName(),
                String.format("%.1f", perception.ownerDistance()),
                String.format("%.1f", maid.getHealth()), maid.getHunger());
    }
}
