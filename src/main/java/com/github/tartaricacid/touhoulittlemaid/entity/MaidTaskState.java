package com.github.tartaricacid.touhoulittlemaid.entity;

/**
 * 女仆 AI 状态机（骨架草案）—— Brain / Sensor / Activity / POI 的 1.12.2 近似实现。
 *
 * <p><b>为什么不是照抄 26.1</b>：1.12.2 没有 Brain 体系，它是 1.16 之后才进原版的。
 * 26.1 的任务行为设计可以借（有哪些状态、状态间怎么转移、每个状态做什么），
 * 但承载机制必须换成有限状态机。这是「借思想、重写实现」最典型的一处。
 *
 * <p><b>用 sealed interface 的原因</b>：状态的种类是封闭的，编译器能强制
 * switch 穷尽检查 —— 加一个新状态时，所有没处理它的地方会直接编译报错，
 * 这比旧项目里一堆 if/else + 字符串状态名可靠得多。
 */
public sealed interface MaidTaskState permits MaidTaskState.Idle, MaidTaskState.Follow,
        MaidTaskState.Working, MaidTaskState.Rest, MaidTaskState.Switching {

    /** 每 tick 推进，返回下一个状态；返回 this 表示保持不变。 */
    MaidTaskState tick(MaidContext ctx);

    record Idle() implements MaidTaskState {
        @Override public MaidTaskState tick(MaidContext ctx) {
            return ctx.ownerOrdered() ? new Follow() : this;
        }
    }

    record Follow() implements MaidTaskState {
        @Override public MaidTaskState tick(MaidContext ctx) {
            // taskId 由上下文（脚本层/任务册）给出，状态机本身不硬编码任务种类。
            return ctx.hasWork() ? new Working(ctx.nextTaskId()) : this;
        }
    }

    /** 具体任务由 L2 的 NekoJS 脚本提供 id，Java 侧不硬编码每种任务。 */
    record Working(String taskId) implements MaidTaskState {
        @Override public MaidTaskState tick(MaidContext ctx) {
            // 休息时长取自配置（MaidConfig.restTicks），不在状态机里写死。
            if (ctx.energyLow()) return new Rest(ctx.restTicks());
            return ctx.taskFinished(taskId) ? new Idle() : this;
        }
    }

    record Rest(int ticksLeft) implements MaidTaskState {
        @Override public MaidTaskState tick(MaidContext ctx) {
            return ticksLeft <= 0 ? new Idle() : new Rest(ticksLeft - 1);
        }
    }

    record Switching(String from, String to) implements MaidTaskState {
        @Override public MaidTaskState tick(MaidContext ctx) {
            return new Idle();
        }
    }

    /**
     * 上下文刻意做成窄接口：状态机不依赖 Entity 类，便于脱离游戏做单元测试。
     * 两个带默认值的钩子让「任务 id / 休息时长」由脚本层或配置注入，
     * 同时不强迫每个测试实现都提供它们。
     */
    interface MaidContext {
        boolean ownerOrdered();
        boolean hasWork();
        boolean energyLow();
        boolean taskFinished(String taskId);

        default String nextTaskId() { return "default"; }
        default int restTicks() { return 100; }
    }

    /** 现代 Java：穷尽 switch + 模式匹配，避免 instanceof 链条。 */
    static String label(MaidTaskState state) {
        return switch (state) {
            case Idle i                  -> "待机";
            case Follow f                -> "跟随";
            case Working w               -> "工作中: " + w.taskId();
            case Rest r                  -> "休息(" + r.ticksLeft() + "t)";
            case Switching s             -> "切换: " + s.from() + " → " + s.to();
        };
    }
}
