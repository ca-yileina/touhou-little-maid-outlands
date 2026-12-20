// 由 tools/gen_261_playbook.py 从 TouhouLittleMaid/TouhouLittleMaid-26.1 真实源码自动生成。
// 请勿手改：重新运行生成脚本即可与上游同步。
package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 26.1 {@code entity/ai/brain/task} 的 55 个 Brain 行为，
 * 以及它们落到 1.12.2 {@code EntityAITasks} / 有限状态机的策略。
 * 1.12.2 没有 Brain/MemoryModule/Sensor，必须「借行为语义、换承载机制」。
 */
public final class BrainTasks26 {

    public enum Family { COMBAT, FARM, MEAL, SCHEDULE, NAVIGATION, UTILITY, GAME, OTHER }

    public enum Strategy {
        /** 可改成 EntityAIBase 挂进 EntityAITasks。 */
        AI_TASKS,
        /** 依赖 1.13+ 的方块/物品，需自制内容或整体降级。 */
        NEEDS_MC_FEATURE,
        /** Brain 调度/活动切换语义，只能由 FSM 顶层表达。 */
        FSM_ONLY,
        /** 需按 1.12.2 导航/交互 API 重写。 */
        REWRITE_TO_AI_TASKS
    }

    public record Task(String className, Family family, Strategy strategy) {}

    public static final List<Task> ALL = List.of(
        new Task("MaidArriveAtBlockTask", Family.NAVIGATION, Strategy.AI_TASKS),
        new Task("MaidAttackStrafingAnyItemTask", Family.COMBAT, Strategy.AI_TASKS),
        new Task("MaidAttackStrafingTask", Family.COMBAT, Strategy.AI_TASKS),
        new Task("MaidAttackTridentTask", Family.COMBAT, Strategy.NEEDS_MC_FEATURE),
        new Task("MaidAwaitTask", Family.SCHEDULE, Strategy.FSM_ONLY),
        new Task("MaidBedTask", Family.SCHEDULE, Strategy.FSM_ONLY),
        new Task("MaidBegTask", Family.UTILITY, Strategy.AI_TASKS),
        new Task("MaidBoardGameTask", Family.GAME, Strategy.AI_TASKS),
        new Task("MaidBreathAirStopTask", Family.UTILITY, Strategy.NEEDS_MC_FEATURE),
        new Task("MaidBreathAirTask", Family.UTILITY, Strategy.NEEDS_MC_FEATURE),
        new Task("MaidCheckRateTask", Family.GAME, Strategy.AI_TASKS),
        new Task("MaidClearHurtTask", Family.COMBAT, Strategy.AI_TASKS),
        new Task("MaidClearSleepTask", Family.SCHEDULE, Strategy.FSM_ONLY),
        new Task("MaidClimbTask", Family.NAVIGATION, Strategy.AI_TASKS),
        new Task("MaidCollectHoneyTask", Family.FARM, Strategy.NEEDS_MC_FEATURE),
        new Task("MaidCrossbowAttack", Family.COMBAT, Strategy.NEEDS_MC_FEATURE),
        new Task("MaidExtinguishingTask", Family.UTILITY, Strategy.AI_TASKS),
        new Task("MaidFarmMoveTask", Family.FARM, Strategy.AI_TASKS),
        new Task("MaidFarmPlantTask", Family.FARM, Strategy.AI_TASKS),
        new Task("MaidFarmSurroundingMoveTask", Family.FARM, Strategy.AI_TASKS),
        new Task("MaidFeedAnimalTask", Family.MEAL, Strategy.AI_TASKS),
        new Task("MaidFeedOwnerTask", Family.MEAL, Strategy.AI_TASKS),
        new Task("MaidFindHomeMealTask", Family.MEAL, Strategy.AI_TASKS),
        new Task("MaidFindSitTask", Family.OTHER, Strategy.REWRITE_TO_AI_TASKS),
        new Task("MaidFollowOwnerTask", Family.NAVIGATION, Strategy.AI_TASKS),
        new Task("MaidFollowOwnerVehicleTask", Family.NAVIGATION, Strategy.AI_TASKS),
        new Task("MaidHealSelfTask", Family.UTILITY, Strategy.AI_TASKS),
        new Task("MaidHomeMealTask", Family.MEAL, Strategy.AI_TASKS),
        new Task("MaidInteractWithDoor", Family.NAVIGATION, Strategy.AI_TASKS),
        new Task("MaidJoyTask", Family.SCHEDULE, Strategy.FSM_ONLY),
        new Task("MaidMeleeAttack", Family.COMBAT, Strategy.AI_TASKS),
        new Task("MaidMilkTask", Family.FARM, Strategy.AI_TASKS),
        new Task("MaidMoveToBlockTask", Family.NAVIGATION, Strategy.AI_TASKS),
        new Task("MaidMoveToPredicateBlockTask", Family.NAVIGATION, Strategy.AI_TASKS),
        new Task("MaidPanicTask", Family.COMBAT, Strategy.AI_TASKS),
        new Task("MaidPickupEntitiesTask", Family.UTILITY, Strategy.AI_TASKS),
        new Task("MaidRangedWalkToTarget", Family.NAVIGATION, Strategy.AI_TASKS),
        new Task("MaidRunAwayTask", Family.NAVIGATION, Strategy.AI_TASKS),
        new Task("MaidRunOne", Family.NAVIGATION, Strategy.AI_TASKS),
        new Task("MaidShearTask", Family.FARM, Strategy.AI_TASKS),
        new Task("MaidShootTargetAnyItemTask", Family.COMBAT, Strategy.AI_TASKS),
        new Task("MaidShootTargetTask", Family.COMBAT, Strategy.AI_TASKS),
        new Task("MaidSnowballTargetTask", Family.COMBAT, Strategy.AI_TASKS),
        new Task("MaidStartSnowballAttacking", Family.COMBAT, Strategy.AI_TASKS),
        new Task("MaidStealEdibleMoveBlockTask", Family.MEAL, Strategy.AI_TASKS),
        new Task("MaidStealEdibleUseTask", Family.MEAL, Strategy.AI_TASKS),
        new Task("MaidSwimJumpTask", Family.NAVIGATION, Strategy.AI_TASKS),
        new Task("MaidTorchMoveTask", Family.UTILITY, Strategy.AI_TASKS),
        new Task("MaidTorchPlaceTask", Family.UTILITY, Strategy.AI_TASKS),
        new Task("MaidTridentTargetTask", Family.COMBAT, Strategy.NEEDS_MC_FEATURE),
        new Task("MaidUpdateActivityFromSchedule", Family.SCHEDULE, Strategy.FSM_ONLY),
        new Task("MaidUseShieldTask", Family.COMBAT, Strategy.AI_TASKS),
        new Task("MaidWalkToLivingEntityTask", Family.NAVIGATION, Strategy.AI_TASKS),
        new Task("MaidWorkMealTask", Family.MEAL, Strategy.AI_TASKS),
        new Task("SetWalkTargetAwayFrom", Family.UTILITY, Strategy.AI_TASKS)
    );

    public static final Map<String, Task> BY_CLASS = Map.copyOf(
            ALL.stream().collect(Collectors.toMap(Task::className, Function.identity())));

    public static int size() { return ALL.size(); }
    public static long count(Strategy s) {
        return ALL.stream().filter(t -> t.strategy() == s).count();
    }

    private BrainTasks26() {}
}
