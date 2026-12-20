package com.github.tartaricacid.touhoulittlemaid.entity.task;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;

/**
 * <b>空闲任务</b> —— 对齐 26.1 {@code TaskIdle}。
 *
 * <p>这个执行器<b>故意什么都不做</b>：上游的空闲任务本身就没有
 * {@code createBrainTasks} 里的工作行为，女仆只会执行 Brain 里的
 * 通用活动（跟随主人、四处看看、躲避危险）。
 *
 * <p>之所以仍然注册它，是为了让「切到空闲」与「切到一个没实现的任务」
 * 在系统里可区分：前者是<b>设计如此</b>，后者是<b>能力缺口</b>。
 * 没有这个类，{@code MaidTaskExecutors.has("idle")} 会是 false，
 * 报告里就会把它错算成未实现。
 */
public final class IdleTaskExecutor implements MaidTaskExecutor {

    @Override
    public String taskId() { return "idle"; }

    /** 空闲没有工作行为，必须让出 WorkGoal，把控制权交回 Brain 的漫游/观察目标。 */
    @Override
    public boolean hasWork() { return false; }

    @Override
    public boolean tick(EntityMaid maid) {
        // 空闲 = 不主动干活，把控制权完全交回 Brain
        return false;
    }
}
