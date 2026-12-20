package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.List;
import java.util.Map;

/**
 * <b>26.1 WORK 活动的任务动态注入行为表</b> —— 由
 * {@code tools/gen_task_brain_injection.py} 扫描上游
 * {@code entity/task/Task*.java} 的 {@code createBrainTasks} 生成，禁止手改。
 *
 * <p>26.1 里 WORK 活动的行为不是静态表：
 * {@code MaidBrain.initWorkActivity} 调 {@code maid.getTask().createBrainTasks(maid)}
 * 按当前任务 uid 注入 {@code Pair<priority, BehaviorControl>}。
 * 1.12.2 侧由 {@code ai/MaidBrainEngine.taskBehaviors(taskId)} 读取本表，
 * 复现同样的优先级仲裁。
 *
 * <p>扫描结果：21 个任务 / 53 条注入行为。
 */
public final class BrainTaskInjection26 {

    /** 复用 BrainWiring26.Behavior，activity 一律记为 WORK。 */
    public static final Map<String, List<BrainWiring26.Behavior>> BY_TASK = Map.ofEntries(
        Map.entry("attack", List.of(new BrainWiring26.Behavior(5, "StartAttacking", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(5, "StopAttackingIfTargetInvalid", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(5, "SetWalkTargetFromAttackTargetIfTargetOutOfReach", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(5, "MaidMeleeAttack", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(5, "MaidUseShieldTask", BrainWiring26.ActivityKey.WORK))),
        Map.entry("board_games", List.of(new BrainWiring26.Behavior(5, "MaidBoardGameTask", BrainWiring26.ActivityKey.WORK))),
        Map.entry("cocoa", List.of(new BrainWiring26.Behavior(5, "MaidFarmSurroundingMoveTask", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(6, "MaidFarmPlantTask", BrainWiring26.ActivityKey.WORK))),
        Map.entry("crossbow_attack", List.of(new BrainWiring26.Behavior(5, "StartAttacking", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(5, "StopAttackingIfTargetInvalid", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(5, "MaidRangedWalkToTarget", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(5, "MaidAttackStrafingTask", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(5, "MaidCrossbowAttack", BrainWiring26.ActivityKey.WORK))),
        Map.entry("danmaku_attack", List.of(new BrainWiring26.Behavior(5, "StartAttacking", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(5, "StopAttackingIfTargetInvalid", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(5, "MaidRangedWalkToTarget", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(5, "MaidAttackStrafingTask", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(5, "MaidShootTargetTask", BrainWiring26.ActivityKey.WORK))),
        Map.entry("extinguishing", List.of(new BrainWiring26.Behavior(5, "MaidExtinguishingTask", BrainWiring26.ActivityKey.WORK))),
        Map.entry("farm", List.of(new BrainWiring26.Behavior(5, "MaidFarmMoveTask", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(6, "MaidFarmPlantTask", BrainWiring26.ActivityKey.WORK))),
        Map.entry("feed", List.of(new BrainWiring26.Behavior(5, "MaidFeedOwnerTask", BrainWiring26.ActivityKey.WORK))),
        Map.entry("feed_animal", List.of(new BrainWiring26.Behavior(5, "MaidFeedAnimalTask", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(6, "StartAttacking", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(6, "StopAttackingIfTargetInvalid", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(6, "SetWalkTargetFromAttackTargetIfTargetOutOfReach", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(6, "MaidMeleeAttack", BrainWiring26.ActivityKey.WORK))),
        Map.entry("fishing", List.of(new BrainWiring26.Behavior(5, "MaidFindSitTask", BrainWiring26.ActivityKey.WORK))),
        Map.entry("grass", List.of(new BrainWiring26.Behavior(5, "MaidFarmMoveTask", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(6, "MaidFarmPlantTask", BrainWiring26.ActivityKey.WORK))),
        Map.entry("honey", List.of(new BrainWiring26.Behavior(5, "MaidCollectHoneyTask", BrainWiring26.ActivityKey.WORK))),
        Map.entry("idle", List.of(new BrainWiring26.Behavior(6, "MaidStartSnowballAttacking", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(7, "MaidSnowballTargetTask", BrainWiring26.ActivityKey.WORK))),
        Map.entry("melon", List.of(new BrainWiring26.Behavior(5, "MaidFarmSurroundingMoveTask", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(6, "MaidFarmPlantTask", BrainWiring26.ActivityKey.WORK))),
        Map.entry("milk", List.of(new BrainWiring26.Behavior(5, "MaidMilkTask", BrainWiring26.ActivityKey.WORK))),
        Map.entry("ranged_attack", List.of(new BrainWiring26.Behavior(5, "StartAttacking", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(5, "StopAttackingIfTargetInvalid", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(5, "MaidRangedWalkToTarget", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(5, "MaidAttackStrafingTask", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(5, "MaidShootTargetTask", BrainWiring26.ActivityKey.WORK))),
        Map.entry("shears", List.of(new BrainWiring26.Behavior(5, "MaidShearTask", BrainWiring26.ActivityKey.WORK))),
        Map.entry("snow", List.of(new BrainWiring26.Behavior(5, "MaidFarmMoveTask", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(6, "MaidFarmPlantTask", BrainWiring26.ActivityKey.WORK))),
        Map.entry("sugar_cane", List.of(new BrainWiring26.Behavior(5, "MaidFarmMoveTask", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(6, "MaidFarmPlantTask", BrainWiring26.ActivityKey.WORK))),
        Map.entry("torch", List.of(new BrainWiring26.Behavior(5, "MaidTorchMoveTask", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(6, "MaidTorchPlaceTask", BrainWiring26.ActivityKey.WORK))),
        Map.entry("trident_attack", List.of(new BrainWiring26.Behavior(5, "StartAttacking", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(5, "StopAttackingIfTargetInvalid", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(5, "MaidRangedWalkToTarget", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(5, "MaidAttackTridentTask", BrainWiring26.ActivityKey.WORK), new BrainWiring26.Behavior(5, "MaidTridentTargetTask", BrainWiring26.ActivityKey.WORK)))
    );

    /** 全部任务 uid（与 MaidTaskIds 对齐）。 */
    public static final List<String> TASK_IDS = List.of(
        "attack", "board_games", "cocoa", "crossbow_attack", "danmaku_attack", "extinguishing", "farm", "feed", "feed_animal", "fishing", "grass", "honey", "idle", "melon", "milk", "ranged_attack", "shears", "snow", "sugar_cane", "torch", "trident_attack"
    );

    public static final int SOURCE_INJECTION_COUNT = 53;

    public static List<BrainWiring26.Behavior> of(String taskId) {
        return BY_TASK.getOrDefault(taskId, List.of());
    }

    public static int size() { return BY_TASK.size(); }

    public static int behaviorCount() {
        return BY_TASK.values().stream().mapToInt(List::size).sum();
    }

    private BrainTaskInjection26() {}
}
