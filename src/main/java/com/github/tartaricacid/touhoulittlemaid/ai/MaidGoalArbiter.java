package com.github.tartaricacid.touhoulittlemaid.ai;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * 1.12.2 女仆 Brain 的纯 Java 行为生命周期仲裁内核。
 *
 * <p>实体与 Minecraft API 留在适配层。这里统一定义高优先级抢占、移动门控、
 * 每 tick 一次启动条件评估，以及 start/continue/stop/tick 的顺序，使仲裁
 * 可以脱离世界和导航直接验证。
 */
public final class MaidGoalArbiter<G> {

    public interface Lifecycle<G> {
        int priority(G goal);
        boolean requiresMovement(G goal);
        boolean canUse(G goal);
        boolean canContinue(G goal);
        void start(G goal);
        void tick(G goal);
        void stop(G goal);
    }

    private G running;
    private G lastRunning;
    private final List<G> goals;
    private final IdentityHashMap<G, Boolean> startConditions;

    public MaidGoalArbiter(List<G> goals, Lifecycle<G> lifecycle) {
        this.goals = new ArrayList<>(goals);
        startConditions = new IdentityHashMap<>(goals.size());
        // List.sort 稳定，同优先级沿用上游行为声明顺序。
        this.goals.sort(Comparator.comparingInt(lifecycle::priority));
    }

    public G running() { return running; }
    public G lastRunning() { return lastRunning; }

    public boolean wantsMovement(Lifecycle<G> lifecycle) {
        return running != null && lifecycle.requiresMovement(running);
    }

    /**
     * 执行一个完整 tick。缓存由该女仆独占，在每轮仲裁前清空。
     * 移动状态在行为启动/停止后重新读取，避免生命周期回调改变姿态时仍执行过期选择。
     */
    public void tick(Lifecycle<G> lifecycle, BooleanSupplier canMove) {
        startConditions.clear();
        G selected = acquire(lifecycle, canMove.getAsBoolean());
        if (selected != running) {
            stopRunning(lifecycle);
            running = selected;
            if (running != null) {
                lifecycle.start(running);
            }
        }

        // 一个目标在同 tick 至多尝试启动一次。最坏情况下每个候选各失败一次，
        // 因此这段循环有明确上界，不会被不稳定的 canContinue 实现卡死。
        int attempts = 0;
        while (running != null && attempts++ <= goals.size()
                && ((lifecycle.requiresMovement(running) && !canMove.getAsBoolean())
                || !lifecycle.canContinue(running))) {
            G rejected = running;
            stopRunning(lifecycle);
            startConditions.put(rejected, false);
            selected = acquire(lifecycle, canMove.getAsBoolean());
            if (selected == null) {
                running = null;
                break;
            }
            running = selected;
            lifecycle.start(running);
        }
        if (running != null) {
            lifecycle.tick(running);
        }
    }

    private G acquire(Lifecycle<G> lifecycle, boolean canMove) {
        for (G goal : goals) {
            if (goal == running) return running;
            if (lifecycle.requiresMovement(goal) && !canMove) continue;
            Boolean eligible = startConditions.get(goal);
            if (eligible == null) {
                eligible = lifecycle.canUse(goal);
                startConditions.put(goal, eligible);
            }
            if (eligible) return goal;
        }
        return null;
    }

    public void suspend(Lifecycle<G> lifecycle) {
        stopRunning(lifecycle);
    }

    private void stopRunning(Lifecycle<G> lifecycle) {
        if (running == null) return;
        G stopped = running;
        running = null;
        lastRunning = stopped;
        lifecycle.stop(stopped);
    }
}
