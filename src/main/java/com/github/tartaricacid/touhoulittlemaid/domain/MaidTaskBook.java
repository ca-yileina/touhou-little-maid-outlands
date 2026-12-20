package com.github.tartaricacid.touhoulittlemaid.domain;

import com.github.tartaricacid.touhoulittlemaid.playbook.MaidTaskIds;
import com.github.tartaricacid.touhoulittlemaid.playbook.TaskData26;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 任务册：集中注册与查询（纯 Java，线程安全）。
 *
 * <p><b>对应 26.1</b>：{@code entity/task/TaskManager.init()} 用
 * {@code ImmutableMap<Identifier, IMaidTask>} 集中注册 21 个内置任务，
 * 再由 {@code ILittleMaid.addMaidTask} 挂扩展任务。1.12.2 没有
 * DeferredRegister / Identifier，这里用 {@code ConcurrentHashMap} 落成等价的
 * 「一处注册、多处只读查询」，并对外只暴露不可变快照。
 *
 * <p>{@code stream().toList()}（Java 16+）返回不可变列表，
 * {@code Map.copyOf} 返回不可变映射 —— 调用方拿到的东西改不动，
 * 避免旧项目里「谁都能往注册表塞一条」的隐性 bug。
 */
public final class MaidTaskBook {

    private final Map<String, TaskDefinition> tasks = new ConcurrentHashMap<>();

    /** 重复 id 直接抛异常，而不是静默覆盖 —— 冲突要在启动期暴露。 */
    public void register(TaskDefinition task) {
        if (tasks.putIfAbsent(task.id(), task) != null)
            throw new IllegalStateException("任务 id 重复注册: " + task.id());
    }

    /**
     * 按 26.1 {@code TaskManager} 的真实 uid 批量注册内置任务。
     *
     * <p>这是「玩法以 26.1 为蓝本」的运行时落地：任务的 id、数量与分类
     * 都来自 {@link MaidTaskIds}（由 26.1 源码生成），而不是自己编一套。
     * 工作范围取 26.1 {@code MaidConfig.MaidNonHomeRange} 的默认值 8。
     * 扩展任务仍可用 {@link #register} 追加，语义对应 26.1 的
     * {@code ILittleMaid.addMaidTask}。
     */
    public int register261Builtins() {
        for (MaidTaskIds.Spec spec : MaidTaskIds.ALL) {
            var category = switch (spec.group()) {
                case ATTACK, RANGED -> TaskDefinition.TaskCategory.COMBAT;
                case FARM -> TaskDefinition.TaskCategory.FARMING;
                case FEED -> TaskDefinition.TaskCategory.FEEDING;
                case GENERAL -> TaskDefinition.TaskCategory.MISC;
            };
            register(TaskDefinition.builtin(
                    spec.uid(),
                    "task.touhou_little_maid." + spec.uid(),
                    category,
                    0,
                    TaskData26.DEFAULT_RESTRICT_RADIUS));
        }
        return size();
    }

    public Optional<TaskDefinition> find(String id) {
        return Optional.ofNullable(tasks.get(id));
    }

    public List<TaskDefinition> byCategory(TaskDefinition.TaskCategory category) {
        return tasks.values().stream()
                .filter(t -> t.category() == category)
                .sorted(Comparator.comparing(TaskDefinition::id))
                .toList();
    }

    /** 当前女仆可执行的任务（按 id 稳定排序，GUI 顺序不会随机跳）。 */
    public List<TaskDefinition> availableFor(MaidProfile maid) {
        return tasks.values().stream()
                .filter(t -> t.availableFor(maid))
                .sorted(Comparator.comparing(TaskDefinition::id))
                .toList();
    }

    public Map<String, TaskDefinition> snapshot() { return Map.copyOf(tasks); }
    public int size() { return tasks.size(); }
    public void clear() { tasks.clear(); }
}
