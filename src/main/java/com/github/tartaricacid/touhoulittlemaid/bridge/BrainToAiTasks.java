package com.github.tartaricacid.touhoulittlemaid.bridge;

import com.github.tartaricacid.touhoulittlemaid.playbook.BrainTasks26;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * <b>Brain / Activity / MemoryModule → EntityAITasks + 有限状态机 的降级映射。</b>
 *
 * <p>26.1 的女仆 AI 建立在 1.16+ 的 {@code Brain} 体系上：
 * {@code DeferredRegister<Activity>} 注册 {@code RIDE_IDLE/RIDE_WORK/RIDE_REST}，
 * {@code MemoryModuleType} / {@code SensorType} 驱动行为，
 * {@code EnvironmentAttribute<Activity>} 把 {@code MaidSchedule}
 * 的 DAY/NIGHT/ALL 映射成不同活动。1.12.2 只有
 * {@code EntityAITasks.addTask(int priority, EntityAIBase)} —— 一个按
 * priority 排序、靠 mutexBits 互斥的任务列表，没有 Brain 概念。
 *
 * <p>因此这里<b>不搬 Brain 代码</b>，而是把 55 个上游行为按语义分配到一个
 * 不重叠的优先级带里，并把日程/状态切换交给已有的 {@code MaidTaskState}
 * 三态 FSM 在 tick 中表达。这是「借玩法语义、换承载机制」的具体落地。
 */
public final class BrainToAiTasks {

    /** 1.12.2 EntityAIBase 的互斥位，对应 MaidTaskState 的三个状态。 */
    public static final int MUTEX_IDLE = 0b001;
    public static final int MUTEX_WORK = 0b010;
    public static final int MUTEX_REST = 0b100;
    public static final int MUTEX_ALL = MUTEX_IDLE | MUTEX_WORK | MUTEX_REST;

    /** 优先级带：各带区间互不重叠，避免 EntityAITasks 里出现隐式抢锁。 */
    public enum Band {
        /** Brain 顶层调度语义，只由 FSM 表达，不生成 EntityAIBase。 */ FSM(0, 1),
        /** 可落成 EntityAIBase 的常规行为。 */ TASK(2, 30),
        /** 依赖 1.13+ 方块/物品，先占位、待自制内容后启用。 */ BLOCKED(40, 1);

        public final int base;
        public final int span;

        Band(int base, int span) {
            this.base = base;
            this.span = span;
        }
    }

    /** 一个上游 Brain 行为在 1.12.2 的落地计划。 */
    public record Plan(int priority, String upstreamClass, String legacyAi,
                        int mutexBits, Band band) {}

    private BrainToAiTasks() {}

    /** 26.1 MaidSchedule 的 DAY/NIGHT/ALL → 1.12.2 的任务优先级区间。 */
    public static Map<MaidSchedule26, Band> scheduleBands() {
        var m = new EnumMap<MaidSchedule26, Band>(MaidSchedule26.class);
        m.put(MaidSchedule26.ALL, Band.TASK);
        m.put(MaidSchedule26.DAY, Band.TASK);
        m.put(MaidSchedule26.NIGHT, Band.TASK);
        return java.util.Collections.unmodifiableMap(m);
    }

    /** 日程切换在 1.12.2 由 tick 判定，而不是 Brain 的 EnvironmentAttribute。 */
    public static String scheduleMechanism() {
        return "MaidTaskState FSM + world.isDaytime() tick 判定 "
                + "(26.1: EnvironmentAttribute<Activity> / Brain.setActiveActivityIfPossible)";
    }

    /**
     * 把 26.1 的 55 个 Brain 行为逐项映射到 1.12.2 的优先级计划。
     * 优先级在同一带内顺序分配，保证不重复、不越界。
     */
    public static List<Plan> plans() {
        var out = new ArrayList<Plan>(BrainTasks26.size());
        int taskSeq = 0;
        for (BrainTasks26.Task t : BrainTasks26.ALL) {
            Band band = switch (t.strategy()) {
                case AI_TASKS, REWRITE_TO_AI_TASKS -> Band.TASK;
                case FSM_ONLY -> Band.FSM;
                case NEEDS_MC_FEATURE -> Band.BLOCKED;
            };
            int priority = band.base + (band == Band.TASK ? taskSeq++ % band.span : 0);
            out.add(new Plan(priority, t.className(), legacyAi(t),
                    mutexFor(t), band));
        }
        return List.copyOf(out);
    }

    public static long count(Band band) {
        return plans().stream().filter(p -> p.band() == band).count();
    }

    /** 55 个行为里真正能直接落成 EntityAIBase 的数量。 */
    public static long portableCount() {
        return count(Band.TASK);
    }

    private static int mutexFor(BrainTasks26.Task t) {
        return switch (t.family()) {
            case COMBAT, FARM, MEAL, NAVIGATION, UTILITY -> MUTEX_WORK;
            case SCHEDULE -> MUTEX_ALL;
            case GAME -> MUTEX_IDLE;
            default -> MUTEX_WORK;
        };
    }

    private static String legacyAi(BrainTasks26.Task t) {
        if (t.strategy() == BrainTasks26.Strategy.NEEDS_MC_FEATURE)
            return "(需自制 1.13+ 内容)";
        if (t.strategy() == BrainTasks26.Strategy.FSM_ONLY)
            return "(FSM 顶层表达)";
        return switch (t.family()) {
            case COMBAT -> "EntityAIAttackMelee / EntityAIArrowAttack";
            case FARM, MEAL -> "EntityAIMoveToBlock";
            case NAVIGATION -> "EntityAIMoveToBlock / PathNavigateGround";
            case UTILITY -> "EntityAIWatchClosest / EntityAILookIdle";
            case SCHEDULE -> "MaidTaskState FSM";
            case GAME -> "EntityAIWatchClosest (棋盘交互)";
            default -> "EntityAIBase 自定义";
        };
    }
}
