package com.github.tartaricacid.touhoulittlemaid.domain;

import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 一条女仆任务的定义（纯 Java）。
 *
 * <p><b>刻意不硬编码每种任务</b>：老项目每加一个任务就要改 Entity、GUI、
 * 网络包、语言文件四处。这里任务本身是数据（record），Java 侧只认 id；
 * 具体内容由 L2 的 NekoJS 脚本注册（{@code scriptProvided=true}），
 * 这正是 26.1「数据驱动 + 扩展点」想达到的效果，只是落在 1.12.2 上。
 *
 * <p>{@link #availableFor(MaidProfile)} 用标签做前置条件判定，
 * 与 {@code MaidTaskState.Working} 的状态机解耦。
 */
public record TaskDefinition(
        String id,
        String displayKey,
        TaskCategory category,
        int energyPerTick,
        double workRange,
        Set<String> requiredTags,
        boolean scriptProvided) {

    private static final Pattern ID_PATTERN = Pattern.compile("[a-z0-9_.:-]+");

    public TaskDefinition {
        Objects.requireNonNull(id, "id");
        if (!ID_PATTERN.matcher(id).matches())
            throw new IllegalArgumentException("非法任务 id（仅限小写字母/数字/_.::-/）: " + id);
        Objects.requireNonNull(displayKey, "displayKey");
        Objects.requireNonNull(category, "category");
        if (energyPerTick < 0)
            throw new IllegalArgumentException("energyPerTick 不能为负: " + energyPerTick);
        if (!(workRange > 0))   // 同时挡住 0、负数与 NaN
            throw new IllegalArgumentException("workRange 必须为正数: " + workRange);
        requiredTags = requiredTags == null ? Set.of() : Set.copyOf(requiredTags);
    }

    public static TaskDefinition builtin(String id, String key, TaskCategory category,
                                          int energyPerTick, double workRange) {
        return new TaskDefinition(id, key, category, energyPerTick, workRange, Set.of(), false);
    }

    public static TaskDefinition scripted(String id, String key, TaskCategory category,
                                          int energyPerTick, double workRange, Set<String> tags) {
        return new TaskDefinition(id, key, category, energyPerTick, workRange, tags, true);
    }

    /** 该女仆是否满足此任务的所有前置标签。 */
    public boolean availableFor(MaidProfile maid) {
        return requiredTags.stream().allMatch(maid::hasTag);
    }

    public enum TaskCategory {
        FARMING, COMBAT, CRAFTING, FEEDING, TRANSPORT, MISC, SCRIPT
    }
}
