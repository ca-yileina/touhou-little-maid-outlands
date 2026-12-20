package com.github.tartaricacid.touhoulittlemaid.domain;

import com.github.tartaricacid.touhoulittlemaid.playbook.BrainTasks26;
import com.github.tartaricacid.touhoulittlemaid.playbook.DataSlots26;
import com.github.tartaricacid.touhoulittlemaid.playbook.ExtensionPoints26;
import com.github.tartaricacid.touhoulittlemaid.playbook.FavorabilityTiers26;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidPlaybook;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidRegistryIds;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidTaskIds;
import com.github.tartaricacid.touhoulittlemaid.playbook.ProfileData26;
import com.github.tartaricacid.touhoulittlemaid.playbook.TaskData26;

/**
 * 26.1 玩法蓝本自测（零第三方依赖）。
 *
 * <p>独立成类是为了不改已经跑绿的 {@link DomainSelfTest} 断言体系，
 * 只由 {@code DomainSelfTest.runAll()} 汇总失败数，
 * 因此 Gradle 侧的 JUnit 桥接无需改动即可自动覆盖本类。
 */
public final class PlaybookSelfTest {

    private static int passed;
    private static int failed;

    private PlaybookSelfTest() {}

    private static void check(boolean condition, String name) {
        if (condition) { passed++; System.out.println("  PASS  " + name); }
        else { failed++; System.out.println("  FAIL  " + name); }
    }

    private static void eq(Object expected, Object actual, String name) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        if (!ok) System.out.println("        expected=" + expected + "  actual=" + actual);
        check(ok, name);
    }

    /** 供 {@link DomainSelfTest} 汇总总通过数。 */
    public static int passed() { return passed; }

    public static int run() {
        passed = 0;
        failed = 0;
        System.out.println("-- 26.1 玩法蓝本 (playbook) --");

        // 1) 启动期自检本身就是最强的断言：清单不一致会直接抛
        MaidPlaybook.Summary s = MaidPlaybook.bootstrap();
        eq(21, s.tasks(), "26.1 TaskManager 内置任务 21 个");
        eq(70, s.items(), "26.1 InitItems 物品 70 个");
        eq(22, s.blocks(), "26.1 InitBlocks 方块 22 个");
        eq(12, s.entities(), "26.1 InitEntities 实体 12 个");
        eq(55, s.brainBehaviors(), "26.1 brain/task 行为 55 个");
        eq(8, s.dataSlots(), "26.1 entity/data 数据槽 8 个");
        eq(14, s.extensionPoints(), "26.1 ILittleMaid 扩展点 14 个");
        eq(13, s.favorabilityTypes(), "26.1 好感度事件 13 条");
        eq(4, s.favorabilityTiers(), "26.1 好感度等级 4 级");
        check(s.directlyPortableTasks() > 0, "存在可直接移植的任务");
        check(s.mcVersionBlockedTasks() >= 3, "存在受 MC 版本阻塞的任务");
        check(s.mcVersionBlockedBehaviors() > 0, "存在受 MC 版本阻塞的 Brain 行为");
        check(MaidPlaybook.oneLine(s).contains("21 任务"), "摘要单行可读");

        // 2) 任务蓝本逐字对齐上游
        eq("TaskNormalFarm", MaidTaskIds.BY_ID.get("farm").implClass(), "farm 实现类名对齐 26.1");
        eq("IFarmTask", MaidTaskIds.BY_ID.get("farm").apiInterface(), "farm 接口对齐 26.1");
        eq("IRON_HOE", MaidTaskIds.BY_ID.get("farm").iconItem(), "farm 图标对齐 26.1");
        eq("IRangedAttackTask", MaidTaskIds.BY_ID.get("ranged_attack").apiInterface(),
                "TaskBowAttack 的 uid 是 ranged_attack");
        eq(MaidTaskIds.Group.GENERAL, MaidTaskIds.BY_ID.get("idle").group(), "idle 分类");
        eq(MaidTaskIds.PortStatus.NEEDS_MC_ITEM, MaidTaskIds.BY_ID.get("crossbow_attack").status(),
                "弩是 1.14 内容，标记高版本依赖");
        eq(MaidTaskIds.PortStatus.NEEDS_MC_ITEM, MaidTaskIds.BY_ID.get("honey").status(),
                "蜂蜜是 1.15 内容，标记高版本依赖");
        check(MaidTaskIds.BY_ID.size() == MaidTaskIds.size(), "任务 uid 无重复");

        // 3) 注册表蓝本
        eq(18, MaidRegistryIds.ITEM_GROUPS.size(), "InitItems 中文分组 18 组");
        check(MaidRegistryIds.ITEMS.contains("hakurei_gohei"), "御币在 26.1 物品表内");
        check(MaidRegistryIds.ITEMS.contains("maid_backpack_big"), "大背包在 26.1 物品表内");
        check(MaidRegistryIds.BLOCKS.contains("altar"), "祭坛在 26.1 方块表内");
        check(MaidRegistryIds.ENTITIES.contains("maid"), "女仆实体在 26.1 实体表内");
        check(MaidRegistryIds.ENTITIES.contains("fishing_hook"), "钓钩实体在 26.1 实体表内");

        // 4) Brain 行为移植策略
        check(BrainTasks26.BY_CLASS.containsKey("MaidFarmPlantTask"), "Brain 清单含 MaidFarmPlantTask");
        eq(BrainTasks26.Strategy.NEEDS_MC_FEATURE,
                BrainTasks26.BY_CLASS.get("MaidTridentTargetTask").strategy(),
                "三叉戟行为标记为高版本依赖");
        check(BrainTasks26.count(BrainTasks26.Strategy.AI_TASKS) > 0, "存在可转 EntityAITasks 的行为");

        // 5) 26.1 数据契约（TaskData / ProfileData / Schedule）
        TaskData26 td = new TaskData26();
        eq("idle", td.taskId(), "TaskData 默认任务 idle");
        eq(MaidSchedule26.ALL, td.schedule(), "TaskData 默认日程 ALL");
        eq(8, td.restrictRadius(), "TaskData 默认范围 = 26.1 MaidNonHomeRange 8");
        eq("task.touhou_little_maid.farm", td.withTaskId("farm").translationKey(),
                "任务本地化键对齐 26.1 IMaidTask.getName()");
        eq(0, new TaskData26("idle", MaidSchedule26.DAY, TaskData26.BlockPos26.ZERO, -5)
                .restrictRadius(), "负半径夹到 0");
        check(new TaskData26().isBuiltinTask(), "默认任务在 26.1 蓝本内");
        check(MaidSchedule26.DAY.activeAt(true) && !MaidSchedule26.DAY.activeAt(false),
                "DAY 日程判定");
        check(MaidSchedule26.ALL.activeAt(false), "ALL 日程全天工作");
        eq("night", MaidSchedule26.NIGHT.serializedName(), "序列化名对齐 26.1");
        eq("touhou_little_maid:hakurei_reimu", ProfileData26.defaults().modelId(),
                "默认模型 id 对齐 26.1");
        eq("touhou_little_maid", ProfileData26.defaults().modelNamespace(), "模型 namespace");
        eq("littlemaid_peco", ProfileData26.defaults().withSoundPackId("littlemaid_peco")
                .soundPackId(), "音效包可替换");

        // 6) 好感度真实数值
        eq(0, FavorabilityTiers26.tierFor(0).level(), "0 点 → 0 级");
        eq(1, FavorabilityTiers26.tierFor(64).level(), "64 点 → 1 级");
        eq(3, FavorabilityTiers26.tierFor(384).level(), "384 点 → 3 级");
        eq(80, FavorabilityTiers26.healthFor(384), "3 级 80 点生命");
        eq(6, FavorabilityTiers26.attackDamageFor(384), "3 级 6 点攻击");
        check(FavorabilityTiers26.TYPES.stream().anyMatch(FavorabilityTiers26.Type::reduce),
                "存在扣减类好感度事件（Death）");

        // 7) 数据槽与扩展点
        eq(DataSlots26.Target.CAPABILITY, DataSlots26.BY_NAME.get("TaskData").target(),
                "TaskData 走 Capability");
        eq(DataSlots26.Target.DATA_MANAGER, DataSlots26.BY_NAME.get("AnimationData").target(),
                "AnimationData 走 EntityDataManager");
        eq("addMaidTask", ExtensionPoints26.ADD_MAID_TASK.methodName(), "扩展点方法名对齐 26.1");

        // 8) 任务册按 26.1 真实 uid 注册（运行时蓝本）
        var book = new MaidTaskBook();
        eq(21, book.register261Builtins(), "任务册按 26.1 注册 21 个任务");
        check(book.find("farm").isPresent(), "farm 任务可查");
        eq(TaskDefinition.TaskCategory.FARMING, book.find("farm").orElseThrow().category(),
                "farm 归为 FARMING");
        eq(TaskDefinition.TaskCategory.COMBAT, book.find("attack").orElseThrow().category(),
                "attack 归为 COMBAT");
        eq(21, book.availableFor(MaidProfile.newborn(java.util.UUID.randomUUID(), "m")).size(),
                "21 个内置任务默认均可用");

        System.out.printf("  蓝本自测：%d 通过 / %d 失败%n", passed, failed);
        return failed;
    }
}
