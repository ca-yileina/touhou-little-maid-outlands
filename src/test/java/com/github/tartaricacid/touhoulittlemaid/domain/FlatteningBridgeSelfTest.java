package com.github.tartaricacid.touhoulittlemaid.domain;

import com.github.tartaricacid.touhoulittlemaid.bridge.BrainToAiTasks;
import com.github.tartaricacid.touhoulittlemaid.bridge.FlatteningBridge;
import com.github.tartaricacid.touhoulittlemaid.bridge.FlatteningGap;
import com.github.tartaricacid.touhoulittlemaid.bridge.LegacyContentGap;
import com.github.tartaricacid.touhoulittlemaid.bridge.NamespacedId112;
import com.github.tartaricacid.touhoulittlemaid.bridge.NbtCodec;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidRegistryIds;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidTaskIds;
import com.github.tartaricacid.touhoulittlemaid.playbook.ProfileData26;
import com.github.tartaricacid.touhoulittlemaid.playbook.TaskData26;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

/** 扁平化适配层自测（零 MC 依赖，与 DomainSelfTest 同包，结果并入总汇总）。 */
public final class FlatteningBridgeSelfTest {

    private static int passed;
    private static int failed;

    private FlatteningBridgeSelfTest() {}

    public static int passed() { return passed; }

    private static void check(boolean ok, String name) {
        if (ok) { passed++; System.out.println("  PASS  " + name); }
        else { failed++; System.out.println("  FAIL  " + name); }
    }

    private static void eq(Object expected, Object actual, String name) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        if (!ok) System.out.println("        expected=" + expected + "  actual=" + actual);
        check(ok, name);
    }

    public static int run() {
        passed = 0;
        failed = 0;
        System.out.println("-- 扁平化适配层 --");

        gapTable();
        namespaceIds();
        nbtCodec();
        brainMapping();
        contentGaps();
        facade();

        System.out.printf("适配层结果：%d 通过 / %d 失败%n", passed, failed);
        return failed;
    }

    private static void gapTable() {
        check(FlatteningGap.SOURCE_FILES >= 1500, "26.1 源码扫描数 >= 1500 (" + FlatteningGap.SOURCE_FILES + ")");
        hits("Identifier", 300);
        hits("Codec", 100);
        hits("Brain", 50);
        hits("StreamCodec", 50);
        hits("BlockState", 80);
        hits("ItemStack", 200);
        zero("NBTTagCompound");
        zero("EntityAITasks");
        zero("RegistryEvent");
        zero("IInventory");
        check(FlatteningGap.upstreamAbsentCount() >= 4, "至少 4 条 1.12.2 侧缺席契约被识别");
        check(FlatteningGap.upstreamUsedCount() >= 15, "上游在用 API 规则 >= 15");
        check(FlatteningGap.count(FlatteningGap.Adaptation.REWRITE) >= 10, "需重写的契约 >= 10 条");
        eq("net.minecraft.util.ResourceLocation",
                FlatteningGap.BY_API.get("Identifier").legacy1122Api(),
                "Identifier 的 1.12.2 对应是 ResourceLocation");
        eq(FlatteningGap.Category.AI,
                FlatteningGap.BY_API.get("Brain").category(),
                "Brain 鸿沟归入 AI 类别");
    }

    private static void namespaceIds() {
        eq(MaidRegistryIds.ITEMS.size(), NamespacedId112.itemPlan().size(), "物品注册计划 70 项");
        eq(MaidRegistryIds.BLOCKS.size(), NamespacedId112.blockPlan().size(), "方块注册计划 22 项");
        eq(MaidRegistryIds.ENTITIES.size(), NamespacedId112.entityPlan().size(), "实体注册计划 12 项");
        eq(104, NamespacedId112.totalPlanSize(), "注册计划合计 104 项");
        check(!NamespacedId112.usesDamageVariants(), "刻意不使用 damage/metadata 子类型");
        eq(16, NamespacedId112.LEGACY_METADATA_BUDGET, "1.12.2 metadata 预算为 16");
        eq(10, NamespacedId112.legacyVariantPressure().get("合计"), "变体压力合计 10（7 色床 + 3 档背包）");
        eq("touhou_little_maid:maid_charm", NamespacedId112.of("maid_charm").resourceLocation(), "裸 path 归属本模组命名空间");
        eq("minecraft:stone", NamespacedId112.of("minecraft:stone").resourceLocation(), "带 namespace 的 id 原样保留");
        var items = NamespacedId112.itemPlan();
        var blocks = NamespacedId112.blockPlan();
        var entities = NamespacedId112.entityPlan();
        // 判重只能在单个注册表内做：Item / Block / Entity 是三套独立注册表
        check(distinctWithin(items), "物品注册计划内部无重复");
        check(distinctWithin(blocks), "方块注册计划内部无重复");
        check(distinctWithin(entities), "实体注册计划内部无重复");
        // 跨注册表同名完全合法：26.1 的 Block 与 ItemBlock 共用同一 id
        Set<String> itemIds = new HashSet<>();
        for (var i : items) itemIds.add(i.resourceLocation());
        long overlap = blocks.stream().filter(b -> itemIds.contains(b.resourceLocation())).count();
        check(overlap >= 7, "物品/方块跨注册表同名 " + overlap + " 项（Forge 双注册表合法，非 id 冲突）");
        // 7 色床在 1.12.2 仍可注册为独立 id，不受 16 值预算约束
        long beds = blocks.stream().filter(i -> i.path().endsWith("_maid_bed")).count();
        eq(7L, beds, "7 色女仆床按 26.1 语义注册为 7 个独立方块");
    }

    private static void nbtCodec() {
        var def = new TaskData26();
        eq(def, NbtCodec.readTask(NbtCodec.writeTask(def)), "默认 TaskData26 的 NBT round-trip");
        eq(ProfileData26.defaults(),
                NbtCodec.readProfile(NbtCodec.writeProfile(ProfileData26.defaults())),
                "默认 ProfileData26 的 NBT round-trip");

        var custom = new TaskData26("attack", MaidSchedule26.DAY,
                new TaskData26.BlockPos26(11, 64, -9), 16);
        eq(custom, NbtCodec.readTask(NbtCodec.writeTask(custom)), "自定义 TaskData26 的 NBT round-trip");
        var tag = NbtCodec.writeTask(custom);
        check(tag.value().containsKey("restrict_center"), "BlockPos 写成 NBTTagIntArray 形状的键");
        check(tag.value().get("restrict_center") instanceof NbtCodec.Nbt.IntArr, "restrict_center 节点为 IntArr");
        check(NbtCodec.schemaMatches(tag), "schema 版本匹配 v" + NbtCodec.SCHEMA_VERSION);
        check(NbtCodec.describe(tag).contains("task_id:attack"), "describe 输出可读字段快照");
        eq(6, NbtCodec.fieldMapping().size(), "26.1→1.12.2 字段映射表 6 项");

        // 缺 schema / 未知 schema / 脏类型：一律回落 26.1 默认值，等价 DFU 的未知版本处理
        var noSchema = new LinkedHashMap<String, NbtCodec.Nbt>();
        noSchema.put("task_id", new NbtCodec.Nbt.Str("farm"));
        eq(def, NbtCodec.readTask(new NbtCodec.Nbt.Compound(noSchema)), "无 schema 旧档回落默认");
        var future = new LinkedHashMap<String, NbtCodec.Nbt>();
        future.put("schema", new NbtCodec.Nbt.Int64(999));
        future.put("task_id", new NbtCodec.Nbt.Str("farm"));
        eq(def, NbtCodec.readTask(new NbtCodec.Nbt.Compound(future)), "未来 schema 回落默认");
        var dirty = new LinkedHashMap<String, NbtCodec.Nbt>();
        dirty.put("schema", new NbtCodec.Nbt.Int64(NbtCodec.SCHEMA_VERSION));
        dirty.put("task_id", new NbtCodec.Nbt.Int64(42));
        dirty.put("schedule", new NbtCodec.Nbt.Str("not_a_schedule"));
        eq(MaidTaskIds.DEFAULT_TASK_ID,
                NbtCodec.readTask(new NbtCodec.Nbt.Compound(dirty)).taskId(),
                "脏类型 task_id 回落默认 idle");
        eq(MaidSchedule26.ALL,
                NbtCodec.readTask(new NbtCodec.Nbt.Compound(dirty)).schedule(),
                "非法 schedule 回落 ALL");

        // IntArr 按内容比较（record 里数组必须自定义 equals）
        eq(new NbtCodec.Nbt.IntArr(new int[]{1, 2, 3}),
                new NbtCodec.Nbt.IntArr(new int[]{1, 2, 3}),
                "Nbt.IntArr 按内容比较");
        check(!new NbtCodec.Nbt.IntArr(new int[]{1, 2, 3})
                        .equals(new NbtCodec.Nbt.IntArr(new int[]{3, 2, 1})),
                "Nbt.IntArr 内容不同则不相等");
    }

    private static void brainMapping() {
        var plans = BrainToAiTasks.plans();
        eq(55, plans.size(), "55 个 Brain 行为全部有落地计划");
        long sum = BrainToAiTasks.count(BrainToAiTasks.Band.FSM)
                + BrainToAiTasks.count(BrainToAiTasks.Band.TASK)
                + BrainToAiTasks.count(BrainToAiTasks.Band.BLOCKED);
        eq(55L, sum, "三个优先级带覆盖全部行为");
        check(BrainToAiTasks.portableCount() > 30, "可直接落成 EntityAIBase 的行为 > 30");
        boolean inRange = plans.stream()
                .filter(p -> p.band() == BrainToAiTasks.Band.TASK)
                .allMatch(p -> p.priority() >= 2 && p.priority() < 32);
        check(inRange, "TASK 带优先级落在 [2,32) 且不越界");
        eq(3, BrainToAiTasks.scheduleBands().size(), "DAY/NIGHT/ALL 三种日程均有映射");
        eq(7, BrainToAiTasks.MUTEX_ALL, "三态互斥位合计 7");
        check(BrainToAiTasks.scheduleMechanism().contains("isDaytime"), "日程切换由 tick 判定而非 Brain");
    }

    private static void contentGaps() {
        check(LegacyContentGap.blockedCount() >= 3, "至少 3 项内容被 MC 版本差卡住");
        check(LegacyContentGap.count(LegacyContentGap.Strategy.PASSTHROUGH) > 0, "存在 1.12.2 可直接用的原版物品");
        var trident = LegacyContentGap.BY_ITEM.get("TRIDENT");
        if (trident != null) {
            eq(LegacyContentGap.Strategy.SUBSTITUTE, trident.strategy(), "TRIDENT 判定为需替代");
            eq("1.13", trident.introducedMc(), "TRIDENT 引入于 1.13");
        }
        var cocoa = LegacyContentGap.BY_ITEM.get("COCOA_BEANS");
        if (cocoa != null) {
            eq(LegacyContentGap.Strategy.SHIM, cocoa.strategy(), "可可豆需处理 metadata 拆分");
            check(cocoa.legacy1122().contains("DYE"), "1.12.2 可可豆是 dye 的 damage=3");
        }
        var honey = LegacyContentGap.BY_ITEM.get("HONEY_BOTTLE");
        if (honey != null) eq("1.15", honey.introducedMc(), "蜂蜜瓶引入于 1.15");
    }

    private static void facade() {
        var s = FlatteningBridge.bootstrap();
        check(s.sourceFiles() >= 1500, "门面自检通过，源码数 " + s.sourceFiles());
        eq(104, s.registryPlanSize(), "门面摘要注册项 104");
        eq(55, s.aiPlans(), "门面摘要 AI 计划 55");
        eq(1, s.schemaVersion(), "门面摘要 schema v1");
        eq(4, FlatteningBridge.layeredConclusion().size(), "三层隔离结论 4 条");
        check(FlatteningBridge.oneLine(s).contains("鸿沟规则"), "oneLine 可用于启动日志");
    }

    private static boolean distinctWithin(List<NamespacedId112.Id> plan) {
        Set<String> seen = new HashSet<>();
        for (var id : plan) if (!seen.add(id.resourceLocation())) return false;
        return true;
    }

    private static void hits(String api, int atLeast) {
        var r = FlatteningGap.BY_API.get(api);
        check(r != null && r.upstreamHits() >= atLeast,
                api + " 上游命中 >= " + atLeast + " (实际 " + (r == null ? -1 : r.upstreamHits()) + ")");
    }

    private static void zero(String api) {
        var r = FlatteningGap.BY_API.get(api);
        check(r != null && r.upstreamHits() == 0,
                api + " 在上游 0 命中 (实际 " + (r == null ? -1 : r.upstreamHits()) + ")");
    }
}
