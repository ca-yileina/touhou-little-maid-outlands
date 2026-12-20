package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.List;
import java.util.Map;

/**
 * <b>26.1 女仆 Brain 的真实接线表</b> —— 由 {@code tools/gen_brain_wiring.py}
 * 直接扫描上游 {@code MaidBrain.java} 生成，禁止手改。
 *
 * <p>26.1 的「聪明」来自 1.16+ 的 {@code Brain} 体系：
 * 记忆黑板（MemoryModuleType）+ 传感器（SensorType）+ 8 个 Activity，
 * 每个 Activity 内是一组 {@code Pair<priority, BehaviorControl>}，
 * 再由 {@code MaidSchedule} 的 DAY/NIGHT/ALL 通过
 * {@code EnvironmentAttribute<Activity>} 按世界时间切换活动。
 * 1.12.2 没有这些类，本表只保留<b>语义事实</b>，承载机制由
 * {@code ai/MaidBrainEngine} 与 {@code bridge/BrainToAiTasks} 重写。
 *
 * <p>扫描结果：8 活动 / 41 行为 / 12 记忆 / 4 传感器。
 */
public final class BrainWiring26 {

    /** 26.1 getActivities() 的注册顺序（8 个）。 */
    public enum ActivityKey {
        CORE, PANIC, RIDE_IDLE, RIDE_WORK, RIDE_REST, IDLE, WORK, REST
    }

    /** 一条上游行为：优先级 + 类名 + 所属活动。 */
    public record Behavior(int priority, String upstreamClass, ActivityKey activity) {}

    /** 全部行为，按 26.1 的 priority 升序排列（同优先级保持源码顺序）。 */
    public static final List<Behavior> BEHAVIORS = List.of(
        new Behavior(0, "MaidSwimJumpTask", ActivityKey.CORE),
        new Behavior(0, "MaidBreathAirTask", ActivityKey.CORE),
        new Behavior(0, "MaidBreathAirStopTask", ActivityKey.CORE),
        new Behavior(0, "MaidClimbTask", ActivityKey.CORE),
        new Behavior(0, "LookAtTargetSink", ActivityKey.CORE),
        new Behavior(1, "MaidPanicTask", ActivityKey.CORE),
        new Behavior(1, "MaidAwaitTask", ActivityKey.CORE),
        new Behavior(2, "MaidInteractWithDoor", ActivityKey.CORE),
        new Behavior(2, "MoveToTargetSink", ActivityKey.CORE),
        new Behavior(3, "MaidFollowOwnerTask", ActivityKey.CORE),
        new Behavior(3, "MaidFollowOwnerVehicleTask", ActivityKey.CORE),
        new Behavior(3, "MaidHealSelfTask", ActivityKey.CORE),
        new Behavior(10, "MaidPickupEntitiesTask", ActivityKey.CORE),
        new Behavior(99, "MaidClearSleepTask", ActivityKey.CORE),
        new Behavior(5, "MaidClearHurtTask", ActivityKey.PANIC),
        new Behavior(5, "MaidRunAwayTask", ActivityKey.PANIC),
        new Behavior(4, "MaidRideBegTask", ActivityKey.RIDE_IDLE),
        new Behavior(5, "MaidHomeMealTask", ActivityKey.RIDE_IDLE),
        new Behavior(6, "Look", ActivityKey.RIDE_IDLE),
        new Behavior(99, "MaidUpdateActivityFromSchedule", ActivityKey.RIDE_IDLE),
        new Behavior(99, "MaidUpdateActivityFromSchedule", ActivityKey.RIDE_WORK),
        new Behavior(6, "MaidRideBegTask", ActivityKey.RIDE_WORK),
        new Behavior(7, "MaidWorkMealTask", ActivityKey.RIDE_WORK),
        new Behavior(20, "Look", ActivityKey.RIDE_WORK),
        new Behavior(99, "MaidUpdateActivityFromSchedule", ActivityKey.RIDE_REST),
        new Behavior(5, "MaidBegTask", ActivityKey.IDLE),
        new Behavior(6, "MaidFindHomeMealTask", ActivityKey.IDLE),
        new Behavior(7, "MaidJoyTask", ActivityKey.IDLE),
        new Behavior(8, "MaidStealEdibleMoveBlockTask", ActivityKey.IDLE),
        new Behavior(8, "MaidStealEdibleUseTask", ActivityKey.IDLE),
        new Behavior(20, "LookAndRandomWalk", ActivityKey.IDLE),
        new Behavior(99, "MaidUpdateActivityFromSchedule", ActivityKey.IDLE),
        new Behavior(99, "MaidUpdateActivityFromSchedule", ActivityKey.WORK),
        new Behavior(6, "MaidBegTask", ActivityKey.WORK),
        new Behavior(7, "MaidWorkMealTask", ActivityKey.WORK),
        new Behavior(8, "MaidStealEdibleMoveBlockTask", ActivityKey.WORK),
        new Behavior(8, "MaidStealEdibleUseTask", ActivityKey.WORK),
        new Behavior(20, "LookAndRandomWalk", ActivityKey.WORK),
        new Behavior(5, "MaidBedTask", ActivityKey.REST),
        new Behavior(20, "LookAndRandomWalk", ActivityKey.REST),
        new Behavior(99, "MaidUpdateActivityFromSchedule", ActivityKey.REST)
    );

    /** 按活动分组，供引擎在 tick 时取出该活动的行为集。 */
    public static final Map<ActivityKey, List<Behavior>> BY_ACTIVITY = Map.ofEntries(
        Map.entry(ActivityKey.CORE, BEHAVIORS.stream().filter(b -> b.activity() == ActivityKey.CORE).toList()),
        Map.entry(ActivityKey.PANIC, BEHAVIORS.stream().filter(b -> b.activity() == ActivityKey.PANIC).toList()),
        Map.entry(ActivityKey.RIDE_IDLE, BEHAVIORS.stream().filter(b -> b.activity() == ActivityKey.RIDE_IDLE).toList()),
        Map.entry(ActivityKey.RIDE_WORK, BEHAVIORS.stream().filter(b -> b.activity() == ActivityKey.RIDE_WORK).toList()),
        Map.entry(ActivityKey.RIDE_REST, BEHAVIORS.stream().filter(b -> b.activity() == ActivityKey.RIDE_REST).toList()),
        Map.entry(ActivityKey.IDLE, BEHAVIORS.stream().filter(b -> b.activity() == ActivityKey.IDLE).toList()),
        Map.entry(ActivityKey.WORK, BEHAVIORS.stream().filter(b -> b.activity() == ActivityKey.WORK).toList()),
        Map.entry(ActivityKey.REST, BEHAVIORS.stream().filter(b -> b.activity() == ActivityKey.REST).toList())
    );

    /** MaidBrain.getMemoryTypes() 的 12 个记忆模块（含 2 个 TLM 自定义）。 */
    public static final List<String> MEMORY_TYPES = List.of(
        "PATH", "DOORS_TO_CLOSE", "LOOK_TARGET", "NEAREST_HOSTILE", "HURT_BY", "HURT_BY_ENTITY", "CANT_REACH_WALK_TARGET_SINCE", "WALK_TARGET", "ATTACK_TARGET", "ATTACK_COOLING_DOWN", "TARGET_POS", "MAID_EDIBLE_BLOCK_ACTION"
    );

    /** MaidBrain.getSensorTypes() 的 4 个传感器。 */
    public static final List<String> SENSOR_TYPES = List.of(
        "MAID_NEAREST_LIVING_ENTITY_SENSOR", "HURT_BY", "MAID_HOSTILES_SENSOR", "MAID_PICKUP_ENTITIES_SENSOR"
    );

    /** 扫描到的上游文件里 ActivityData.create 数量锚点，防止空表误判。 */
    public static final int SOURCE_BEHAVIOR_COUNT = 41;

    public static int behaviorCount() { return BEHAVIORS.size(); }

    public static List<Behavior> of(ActivityKey key) {
        return BY_ACTIVITY.getOrDefault(key, List.of());
    }

    /** 行为优先级范围，供 1.12.2 的 EntityAITasks 优先级带对齐。 */
    public static final int MIN_PRIORITY = 0;
    public static final int MAX_PRIORITY = 99;

    private BrainWiring26() {}
}
