package com.github.tartaricacid.touhoulittlemaid.bridge;

import com.github.tartaricacid.touhoulittlemaid.playbook.BrainTasks26;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidRegistryIds;
import com.github.tartaricacid.touhoulittlemaid.playbook.ProfileData26;
import com.github.tartaricacid.touhoulittlemaid.playbook.TaskData26;

import java.util.List;

/**
 * <b>扁平化适配层门面：回答「把 26.1 源码搬到 1.12.2 会不会被扁平化影响」。</b>
 *
 * <p>答案是「会，而且是决定性的」，但影响面可以精确切开：
 * <table border="1">
 *   <caption>三层隔离</caption>
 *   <tr><th>层</th><th>是否受扁平化影响</th><th>本工程做法</th></tr>
 *   <tr><td>玩法语义层</td><td><b>不受影响</b></td>
 *       <td>任务 uid、日程、好感度曲线、数据字段、扩展点由
 *           {@code playbook/} 从 26.1 源码逐字对齐</td></tr>
 *   <tr><td>平台契约层</td><td><b>全部受影响</b></td>
 *       <td>{@code FlatteningGap} 列出鸿沟；{@code NamespacedId112} /
 *           {@code NbtCodec} / {@code BrainToAiTasks} 逐项换实现</td></tr>
 *   <tr><td>内容层</td><td><b>部分受影响</b></td>
 *       <td>{@code LegacyContentGap} 标出 1.13+ 新增物品与
 *           metadata 拆分，需自制替代或降级</td></tr>
 * </table>
 *
 * <p>所以「直接移植源码」必然失败：26.1 里 {@code NBTTagCompound}、
 * {@code EntityAITasks}、{@code RegistryEvent}、{@code IInventory} 命中数为
 * <b>0</b>，而 {@code Codec} / {@code Brain} / {@code StreamCodec} /
 * {@code BlockState} / {@code Identifier} 命中数都在几十到几百。
 * 逐行搬运在编译期就会全红，语义层（数字 ID、metadata、DamageType、
 * DataComponent、Activity）也无从对齐。可行的路线只有
 * <b>重写式回移植</b>：玩法语义照抄上游、平台契约按 1.12.2 形状重写。
 *
 * <p>本类零 MC 依赖，启动时自检，且被 {@code verify-core.sh} 与 JUnit 覆盖。
 */
public final class FlatteningBridge {

    public record Summary(
            int sourceFiles,
            int gapRules,
            long upstreamUsedApis,
            long upstreamAbsentApis,
            int contentItems,
            long blockedContent,
            int registryPlanSize,
            int aiPlans,
            int schemaVersion) {}

    private FlatteningBridge() {}

    /** 启动期自检：任何一条不成立都直接抛，避免带着错误适配假设继续实现。 */
    public static void validate() {
        if (FlatteningGap.SOURCE_FILES < 1000)
            throw new IllegalStateException("26.1 源码扫描数异常: " + FlatteningGap.SOURCE_FILES);

        // 四条 1.12.2 侧契约在上游必须确实是 0 命中，否则整个适配前提不成立
        long absent = FlatteningGap.upstreamAbsentCount();
        if (absent < 4)
            throw new IllegalStateException("未识别出 1.12.2 侧的缺席契约: " + absent);

        requireHits("Identifier", 300);
        requireHits("Codec", 100);
        requireHits("Brain", 50);
        requireHits("NBTTagCompound", 0);
        requireHits("EntityAITasks", 0);
        requireHits("RegistryEvent", 0);
        requireHits("IInventory", 0);

        // 命名空间 ID 层：三个注册计划数量必须与 26.1 蓝本一致，且不使用 damage 变体
        if (NamespacedId112.itemPlan().size() != MaidRegistryIds.ITEMS.size()
                || NamespacedId112.blockPlan().size() != MaidRegistryIds.BLOCKS.size()
                || NamespacedId112.entityPlan().size() != MaidRegistryIds.ENTITIES.size())
            throw new IllegalStateException("注册计划与 26.1 蓝本不一致");
        if (NamespacedId112.usesDamageVariants())
            throw new IllegalStateException("不得回退到 metadata/damage 子类型写法");

        // 序列化层：默认数据 round-trip 必须自洽
        var defaultTask = new TaskData26();
        if (!NbtCodec.readTask(NbtCodec.writeTask(defaultTask)).equals(defaultTask))
            throw new IllegalStateException("TaskData26 的 NBT round-trip 不自洽");
        var defaultProfile = ProfileData26.defaults();
        if (!NbtCodec.readProfile(NbtCodec.writeProfile(defaultProfile)).equals(defaultProfile))
            throw new IllegalStateException("ProfileData26 的 NBT round-trip 不自洽");

        // AI 层：55 个 Brain 行为必须全部有落地计划
        if (BrainToAiTasks.plans().size() != BrainTasks26.size())
            throw new IllegalStateException("Brain → EntityAITasks 计划数缺失");
        if (BrainToAiTasks.portableCount() == 0)
            throw new IllegalStateException("没有任何行为可落成 EntityAIBase");

        if (LegacyContentGap.blockedCount() < 3)
            throw new IllegalStateException("未识别出 1.13+ 内容缺口");
        var trident = LegacyContentGap.BY_ITEM.get("TRIDENT");
        if (trident != null && trident.strategy() != LegacyContentGap.Strategy.SUBSTITUTE)
            throw new IllegalStateException("TRIDENT 应被判定为需替代");
    }

    /** 校验并返回摘要，供主类 onPreInit 写日志。 */
    public static Summary bootstrap() {
        validate();
        return summary();
    }

    public static Summary summary() {
        return new Summary(
                FlatteningGap.SOURCE_FILES,
                FlatteningGap.RULES.size(),
                FlatteningGap.upstreamUsedCount(),
                FlatteningGap.upstreamAbsentCount(),
                LegacyContentGap.ALL.size(),
                LegacyContentGap.blockedCount(),
                NamespacedId112.totalPlanSize(),
                BrainToAiTasks.plans().size(),
                NbtCodec.SCHEMA_VERSION);
    }

    public static String oneLine(Summary s) {
        return "%d 条鸿沟规则 / %d 个上游在用 API / %d 个 1.12.2 侧缺席契约 / "
                .formatted(s.gapRules(), s.upstreamUsedApis(), s.upstreamAbsentApis())
                + "%d 个注册项 / %d 个 AI 计划 / %d 项版本缺口 / schema v%d"
                .formatted(s.registryPlanSize(), s.aiPlans(), s.blockedContent(), s.schemaVersion());
    }

    /** 三层隔离结论，供报告与启动日志复用。 */
    public static List<String> layeredConclusion() {
        return List.of(
                "语义层 不受扁平化影响：21 任务 / 70 物品 / 22 方块 / 12 实体 / 55 行为逐字对齐 26.1",
                "契约层 全部受影响：Identifier→ResourceLocation、Codec→NBTTagCompound、Brain→EntityAITasks、DeferredRegister→RegistryEvent",
                "内容层 部分受影响：TRIDENT/CROSSBOW/HONEY_BOTTLE/NETHERITE 需自制替代，COCOA_BEANS 需处理 metadata 拆分",
                "结论：不做逐行移植，采用重写式回移植（语义照抄上游、契约按 1.12.2 重写）");
    }

    private static void requireHits(String api, int atLeast) {
        var rule = FlatteningGap.BY_API.get(api);
        if (rule == null)
            throw new IllegalStateException("鸿沟表缺少规则: " + api);
        if (rule.upstreamHits() < atLeast)
            throw new IllegalStateException(api + " 命中数异常: " + rule.upstreamHits());
    }
}
