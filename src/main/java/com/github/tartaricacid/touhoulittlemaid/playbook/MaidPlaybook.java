package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 26.1 玩法蓝本门面：把从真实源码抽出的任务 / 注册表 / Brain 行为 / 数据槽 /
 * 扩展点 / 好感度数值汇总成一份可在启动期校验的只读快照。
 *
 * <p><b>存在的意义</b>：这个工程是「26.1 玩法 → 1.12.2」的重写式回移植，
 * 而不是拿老 1.12 项目改。玩法清单必须来自 26.1 源码（由
 * {@code tools/gen_261_playbook.py} 生成），并在启动时自检一致性，
 * 防止后续实现阶段悄悄偏离上游、或者又退回老项目的旧结构。
 *
 * <p>本类零 MC 依赖，可直接被 {@code verify-core.sh} 与 JUnit 覆盖。
 */
public final class MaidPlaybook {

    private static final Pattern ID = Pattern.compile("[a-z0-9_]+");

    public record Summary(
            int tasks, int items, int blocks, int entities,
            int brainBehaviors, int dataSlots, int extensionPoints,
            int favorabilityTypes, int favorabilityTiers,
            long directlyPortableTasks, long mcVersionBlockedTasks,
            long mcVersionBlockedBehaviors) {}

    private MaidPlaybook() {}

    public static Summary summary() {
        return new Summary(
                MaidTaskIds.size(),
                MaidRegistryIds.ITEMS.size(),
                MaidRegistryIds.BLOCKS.size(),
                MaidRegistryIds.ENTITIES.size(),
                BrainTasks26.size(),
                DataSlots26.size(),
                ExtensionPoints26.size(),
                FavorabilityTiers26.TYPES.size(),
                FavorabilityTiers26.TIERS.size(),
                MaidTaskIds.count(MaidTaskIds.PortStatus.DIRECT),
                MaidTaskIds.count(MaidTaskIds.PortStatus.NEEDS_MC_ITEM),
                BrainTasks26.count(BrainTasks26.Strategy.NEEDS_MC_FEATURE));
    }

    /** 启动期自检：任何一条不一致都直接抛，避免带着错误蓝本继续实现。 */
    public static void validate() {
        requireDistinct("任务 uid", MaidTaskIds.ALL.stream().map(MaidTaskIds.Spec::uid).toList());
        requireDistinct("Brain 行为类名", BrainTasks26.ALL.stream().map(BrainTasks26.Task::className).toList());
        requireDistinct("物品 id", MaidRegistryIds.ITEMS);
        requireDistinct("方块 id", MaidRegistryIds.BLOCKS);
        requireDistinct("实体 id", MaidRegistryIds.ENTITIES);
        requireDistinct("数据槽名", DataSlots26.ALL.stream().map(DataSlots26.Slot::name).toList());

        for (String id : MaidRegistryIds.ITEMS) requireId("物品 id", id);
        for (MaidTaskIds.Spec spec : MaidTaskIds.ALL) requireId("任务 uid", spec.uid());

        if (!MaidTaskIds.BY_ID.containsKey(MaidTaskIds.DEFAULT_TASK_ID))
            throw new IllegalStateException("26.1 默认任务 idle 缺失");
        int grouped = MaidRegistryIds.ITEM_GROUPS.values().stream()
                .mapToInt(List::size).sum();
        if (grouped != MaidRegistryIds.ITEMS.size())
            throw new IllegalStateException("InitItems 中文分组未覆盖全部物品: "
                    + grouped + " != " + MaidRegistryIds.ITEMS.size());
        if (!new TaskData26().isBuiltinTask())
            throw new IllegalStateException("TaskData26 默认任务不在 26.1 蓝本内");
        if (!"task.touhou_little_maid.idle".equals(new TaskData26().translationKey()))
            throw new IllegalStateException("任务本地化键与 26.1 IMaidTask.getName() 不一致");
    }

    /** 校验并返回摘要，供主类 onPreInit 写日志。 */
    public static Summary bootstrap() {
        validate();
        return summary();
    }

    public static String oneLine(Summary s) {
        return "%d 任务 / %d 物品 / %d 方块 / %d 实体 / %d Brain 行为 / %d 数据槽 / %d 扩展点"
                .formatted(s.tasks(), s.items(), s.blocks(), s.entities(),
                        s.brainBehaviors(), s.dataSlots(), s.extensionPoints());
    }

    private static void requireDistinct(String what, List<String> ids) {
        Set<String> seen = new HashSet<>();
        for (String id : ids) {
            if (!seen.add(id))
                throw new IllegalStateException(what + " 重复: " + id);
        }
    }

    private static void requireId(String what, String id) {
        if (!ID.matcher(id).matches())
            throw new IllegalStateException(what + " 非法: " + id);
    }
}
