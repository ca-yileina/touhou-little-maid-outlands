#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
从 TouhouLittleMaid-26.1 真实源码生成「扁平化适配层」的两张证据表。

产物（请勿手改，重跑本脚本即可与上游同步）：
  src/main/java/com/github/tartaricacid/touhoulittlemaid/bridge/FlatteningGap.java
  src/main/java/com/github/tartaricacid/touhoulittlemaid/bridge/LegacyContentGap.java

设计原则：
  * 「API 鸿沟」的命中数由扫描 26.1 源码得到，不是凭印象手抄；
  * 「1.13+ 内容缺口」由扫描 Task 源码里引用的 net.minecraft.world.item.Items.*
    与一张明确标注 MC 引入版本的事实表 join 得到；
  * 两张表都是纯 Java 常量，零 MC 依赖，可被 verify-core.sh / JUnit 直接覆盖。

用法：
  python3 tools/gen_flattening_bridge.py [26.1源码主包目录]
"""
from __future__ import annotations

import re
import sys
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]

DEFAULT_SRC = Path("/workspace/tlm-26.1-reference/src/main/java/com/github/tartaricacid/touhoulittlemaid")
OUT = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/bridge"


# ---------------------------------------------------------------------------
# 1) API 鸿沟规则：上游 API -> 1.12.2 契约 -> 适配方式
#    (关键词, 上游展示名, 1.12.2 对应名, 类别, 适配方式, 说明)
# ---------------------------------------------------------------------------
RULES = [
    ("Identifier",            "net.minecraft.resources.Identifier",
     "net.minecraft.util.ResourceLocation", "IDENTITY", "SHIM",
     "1.21.2+ 把 ResourceLocation 重命名为 Identifier；1.12.2 原生支持命名空间 ID，只需换类名/工厂，无需转换语义"),
    ("ResourceLocation",      "net.minecraft.resources.ResourceLocation (上游遗留名)",
     "net.minecraft.util.ResourceLocation", "IDENTITY", "PASSTHROUGH",
     "上游主流已改用 Identifier，仅少量遗留引用；扁平化并未取消命名空间 ID，1.12.2 同名可用"),
    ("DeferredRegister",      "net.neoforged.neoforge.registries.DeferredRegister",
     "RegistryEvent.Register<T> + setRegistryName", "REGISTRY", "REWRITE",
     "1.12.2 没有 DeferredRegister/IEventBus 注册，必须在 RegistryEvent 里逐个注册"),
    ("Codec",                 "com.mojang.serialization.Codec / RecordCodecBuilder",
     "NBTTagCompound 手写读写", "SERIALIZATION", "REWRITE",
     "1.12.2 无 DFU/Codec；实体数据改由 NBT 字段显式读写，并自带 schema 版本"),
    ("DataComponent",         "net.minecraft.core.component.DataComponent* 家族",
     "ItemStack 的 NBTTagCompound + item damage", "SERIALIZATION", "REWRITE",
     "1.20.5+ 的数据组件取代 NBT；1.12.2 必须回落到 NBT + damage value"),
    ("AttachmentType",        "net.neoforged.neoforge.attachment.AttachmentType",
     "Capability / ICapabilitySerializable<NBTBase>", "SERIALIZATION", "REWRITE",
     "26.1 的 DataAttachment 由 AttachmentType.builder().serialize(CODEC) 定义；1.12.2 用 Capability 承载"),
    ("DataAttachment",       "IDataAttachment / DataAttachment* (NeoForge 附着体系)",
     "Capability + Entity NBT", "SERIALIZATION", "REWRITE",
     "同上，附着数据的读写/同步链路整体换实现"),
    ("StreamCodec",           "net.minecraft.network.codec.StreamCodec",
     "SimpleNetworkWrapper + IMessage + ByteBuf", "NETWORK", "REWRITE",
     "1.12.2 无 StreamCodec/RegistryFriendlyByteBuf；包体需手写 toBytes/fromBytes"),
    ("CustomPacketPayload",   "net.minecraft.network.protocol.common.custom.CustomPacketPayload",
     "IMessage / IMessageHandler", "NETWORK", "REWRITE",
     "新版 payload + type 注册表在 1.12.2 不存在"),
    ("BlockState",            "net.minecraft.world.level.block.state.BlockState",
     "IBlockState + IProperty (16 个 metadata 值上限)", "WORLD", "SHIM",
     "类名相近但语义有别：1.13 起方块变体不再受 metadata 16 值限制，1.12.2 判定要换成 Block 实例比较"),
    ("Brain",                 "net.minecraft.world.entity.ai.Brain",
     "EntityAITasks + EntityAIBase + 自建 FSM", "AI", "REWRITE",
     "Brain 是 1.16+ 体系；1.12.2 只有带 priority 的任务列表，必须借语义换承载机制"),
    ("MemoryModuleType",      "net.minecraft.world.entity.ai.memory.MemoryModuleType",
     "Entity 字段 + FSM 上下文", "AI", "REWRITE",
     "记忆模块在 1.12.2 无对应物，改为实体字段/状态机上下文"),
    ("Activity",              "net.minecraft.world.entity.schedule.Activity",
     "MaidSchedule26 + MaidTaskState 三态", "AI", "REWRITE",
     "26.1 用 EnvironmentAttribute<Activity> 做 DAY/NIGHT/ALL 切换；1.12.2 由 tick 判定"),
    ("BlockEntity",           "net.minecraft.world.level.block.entity.BlockEntity",
     "net.minecraft.tileentity.TileEntity", "WORLD", "SHIM",
     "1.13 起 TileEntity 更名 BlockEntity；1.12.2 用旧类名注册 TileEntity"),
    ("AbstractContainerMenu", "net.minecraft.world.inventory.AbstractContainerMenu",
     "Container + GuiContainer + IInventory", "GUI", "REWRITE",
     "容器/菜单体系在 1.14 重写，1.12.2 需按 Container/GuiContainer 实现"),
    ("CreativeModeTab",       "net.minecraft.world.item.CreativeModeTab",
     "net.minecraft.creativetab.CreativeTabs", "REGISTRY", "SHIM",
     "创造标签注册方式不同，语义可对齐"),
    ("TagKey",                "net.minecraft.tags.TagKey",
     "OreDictionary / 显式 Block 判定", "WORLD", "REWRITE",
     "1.13 的 tag 系统取代旧的矿物词典/数字 ID；1.12.2 需改写为方块/物品判定"),
    ("Holder",                "net.minecraft.core.Holder",
     "直接引用 RegistryNamespaced / 对象引用", "REGISTRY", "REWRITE",
     "1.17+ 的 Holder 引用语义在 1.12.2 不存在"),
    ("DamageType",            "net.minecraft.world.damagesource.DamageType",
     "net.minecraft.util.DamageSource", "WORLD", "REWRITE",
     "1.19.4 起伤害类型注册表化；1.12.2 用静态 DamageSource"),
    ("ItemStack",             "net.minecraft.world.item.ItemStack",
     "net.minecraft.item.ItemStack", "IDENTITY", "SHIM",
     "同名可用，但 1.12.2 用 item damage 表达子类型、NBT 存附加数据，不能直接照搬 26.1 的组件访问"),
    ("NBTTagCompound",        "net.minecraft.nbt.NBTTagCompound (1.12.2 侧)",
     "NBTTagCompound", "SERIALIZATION", "ABSENT",
     "上游 0 命中：这正是扁平化+Codec 化后最明显的鸿沟，1.12.2 侧必须自己补回来"),
    ("EntityAITasks",          "net.minecraft.entity.ai.EntityAITasks (1.12.2 侧)",
     "EntityAITasks", "AI", "ABSENT",
     "上游 0 命中：26.1 全部走 Brain，1.12.2 侧必须自己补回来"),
    ("RegistryEvent",         "net.minecraftforge.event.RegistryEvent (1.12.2 侧)",
     "RegistryEvent.Register", "REGISTRY", "ABSENT",
     "上游 0 命中：26.1 用 DeferredRegister，1.12.2 侧必须自己补回来"),
    ("IInventory",           "net.minecraft.inventory.IInventory (1.12.2 侧)",
     "IInventory", "GUI", "ABSENT",
     "上游 0 命中：26.1 用 Container/ItemHandler，1.12.2 侧必须自己补回来"),
]

# 1.13+ 才出现的原版内容（事实表）。不在表内的 Items.* 视为 1.12.2 已有。
# (常量, MC 引入版本, 1.12.2 等价物, 策略, 说明)
INTRODUCED = {
    "TRIDENT":        ("1.13",   "无（可用箭/雪球投掷物替代）", "SUBSTITUTE", "三叉戟在 1.13 加入，1.12.2 需自制投掷物或整体降级为弓"),
    "CROSSBOW":       ("1.14",   "Items.BOW", "SUBSTITUTE", "弩在 1.14 加入，可降级为弓或自制弩物品"),
    "HONEY_BOTTLE":   ("1.15",   "无", "SUBSTITUTE", "蜂蜜瓶/蜂巢是 1.15 内容，1.12.2 无对应物"),
    "HONEYCOMB":      ("1.15",   "无", "SUBSTITUTE", "蜜脾是 1.15 内容"),
    "BEE_NEST":       ("1.15",   "无", "SUBSTITUTE", "蜂巢是 1.15 内容"),
    "NETHERITE_INGOT":("1.16",   "Items.DIAMOND / 自制", "SUBSTITUTE", "下界合金是 1.16 内容"),
    "NETHERITE_SWORD":("1.16",  "Items.DIAMOND_SWORD", "SUBSTITUTE", "下界合金装备是 1.16 内容"),
    "SHORT_GRASS":    ("1.20+",  "Blocks.TALLGRASS / double_plant", "REWRITE", "26.1 用短草判定，1.12.2 需改判 tallgrass/double_plant"),
    "COCOA_BEANS":    ("1.3.1",  "Items.DYE (damage=3)", "SHIM",
                        "可可豆 1.12.2 存在，但扁平化前是 dye 的 metadata 3，并非独立物品常量 —— 这正是扁平化影响的实例"),
}


def java_str(s: str) -> str:
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"').replace("\n", "\\n") + '"'


def scan(src: Path):
    files = sorted(src.rglob("*.java"))
    texts = {p: p.read_text(encoding="utf-8", errors="replace") for p in files}
    # 统计口径：API 名作为「子串」出现的文件数（覆盖 MapCodec / MaidBrain /
    # DataComponentType / IDataAttachment 等派生类名），即该 API 家族的使用规模。
    hits = {}
    for kw, *_ in RULES:
        hits[kw] = sum(1 for t in texts.values() if kw in t)
    items = set()
    pat_items = re.compile(r"\bItems\.([A-Z][A-Z0-9_]*)\b")
    for p in files:
        # 只扫任务实现与注册表，避免把测试/兼容层的无关引用算进来
        rel = p.relative_to(src).as_posix()
        if rel.startswith("entity/task/") or rel == "init/InitItems.java" or rel.startswith("entity/ai/brain/task/"):
            items.update(pat_items.findall(texts[p]))
    return len(files), hits, sorted(items)


def gen_gap(n_files: int, hits: dict) -> str:
    lines = [
        "// 由 tools/gen_flattening_bridge.py 扫描 TouhouLittleMaid-26.1 源码自动生成。",
        "// 请勿手改：重新运行生成脚本即可与上游同步。",
        "package com.github.tartaricacid.touhoulittlemaid.bridge;",
        "",
        "import java.util.List;",
        "import java.util.Map;",
        "import java.util.function.Function;",
        "import java.util.stream.Collectors;",
        "",
        "/**",
        " * 「扁平化鸿沟」表：把 26.1 用到、而 1.12.2 没有（或形状不同）的 API",
        " * 逐条列出，并给出落地策略。命中数 = 主包 %d 个 Java 文件中" % n_files,
        " * 「API 名作为子串出现」的文件数（含 MapCodec / MaidBrain /",
        " * DataComponentType / IDataAttachment 等派生类，代表 API 家族使用规模）。",
        " *",
        " * <p><b>结论</b>：所谓「扁平化影响」不是单一事件，而是 1.13 的",
        " * The Flattening（数字 ID/metadata 退场）叠加 1.14 容器/渲染重写、",
        " * 1.16 Brain、1.17 Holder、1.19.4 DamageType、1.20.5 DataComponent、",
        " * 1.21.2 Identifier 重命名等一系列不可逆契约变更。因此这里不做",
        " * 「逐行搬源码」，而是把玩法语义与平台契约分层，只把语义对齐过来。",
        " */",
        "public final class FlatteningGap {",
        "",
        "    public enum Category { IDENTITY, SERIALIZATION, REGISTRY, AI, NETWORK, WORLD, GUI }",
        "",
        "    public enum Adaptation {",
        "        /** 语义一致，直接可用。 */ PASSTHROUGH,",
        "        /** 换类名/工厂即可，语义基本一致。 */ SHIM,",
        "        /** 借语义、换承载机制，必须重写实现。 */ REWRITE,",
        "        /** 1.12.2 无此内容，需自制替代物或整体降级。 */ SUBSTITUTE,",
        "        /** 上游 0 命中，仅存在于 1.12.2 侧 —— 即必须自己补回来的契约。 */ ABSENT",
        "    }",
        "",
        "    public record Rule(String upstreamApi, String display, String legacy1122Api,",
        "                       int upstreamHits, Category category, Adaptation adaptation, String note) {}",
        "",
        "    /** 扫描到的 26.1 主包 Java 文件数（全量参考副本 1522，主包 1502）。 */",
        "    public static final int SOURCE_FILES = %d;" % n_files,
        "",
        "    public static final List<Rule> RULES = List.of(",
    ]
    for kw, display, legacy, cat, adapt, note in RULES:
        lines.append(
            "        new Rule(%s, %s, %s, %d, Category.%s, Adaptation.%s, %s),"
            % (java_str(kw), java_str(display), java_str(legacy), hits[kw], cat, adapt, java_str(note))
        )
    lines[-1] = lines[-1].rstrip(",")
    lines += [
        "    );",
        "",
        "    public static final Map<String, Rule> BY_API = RULES.stream().collect(",
        "            Collectors.toMap(Rule::upstreamApi, Function.identity()));",
        "",
        "    private FlatteningGap() {}",
        "",
        "    public static long count(Adaptation a) {",
        "        return RULES.stream().filter(r -> r.adaptation() == a).count();",
        "    }",
        "",
        "    /** 上游命中数为 0 的规则条数 —— 这些是 1.12.2 侧必须自己补回来的契约。 */",
        "    public static long upstreamAbsentCount() {",
        "        return RULES.stream().filter(r -> r.upstreamHits() == 0 && r.adaptation() == Adaptation.ABSENT).count();",
        "    }",
        "",
        "    /** 上游真实命中过的 API 条数（排除纯 1.12.2 侧契约）。 */",
        "    public static long upstreamUsedCount() {",
        "        return RULES.stream().filter(r -> r.upstreamHits() > 0).count();",
        "    }",
        "}",
        "",
    ]
    return "\n".join(lines)


def gen_content(items: list) -> str:
    lines = [
        "// 由 tools/gen_flattening_bridge.py 扫描 TouhouLittleMaid-26.1 源码自动生成。",
        "// 请勿手改：重新运行生成脚本即可与上游同步。",
        "package com.github.tartaricacid.touhoulittlemaid.bridge;",
        "",
        "import java.util.List;",
        "import java.util.Map;",
        "import java.util.function.Function;",
        "import java.util.stream.Collectors;",
        "",
        "/**",
        " * 26.1 任务实现里引用的原版物品，与 1.12.2 的可用性对照。",
        " *",
        " * <p>扁平化除了改 ID，还把「metadata 子类型」拆成独立物品（如可可豆",
        " * 从 dye:3 变成 COCOA_BEANS），并在 1.13~1.20 陆续加入新内容。",
        " * 这张表把「哪些玩法会被版本差直接卡住」显式化，避免实现阶段才踩坑。",
        " */",
        "public final class LegacyContentGap {",
        "",
        "    public enum Strategy {",
        "        /** 1.12.2 同名常量可用。 */ PASSTHROUGH,",
        "        /** 1.12.2 存在但形状不同（metadata/类名），需垫片。 */ SHIM,",
        "        /** 需按 1.12.2 方块/物品判定重写。 */ REWRITE,",
        "        /** 1.12.2 没有该内容，需自制替代或降级。 */ SUBSTITUTE",
        "    }",
        "",
        "    public record Gap(String upstreamItem, String introducedMc, String legacy1122,",
        "                     Strategy strategy, String note) {}",
        "",
        "    public static final List<Gap> ALL = List.of(",
    ]
    rows = []
    for item in items:
        if item in INTRODUCED:
            ver, legacy, strat, note = INTRODUCED[item]
        else:
            ver, legacy, strat, note = "<=1.12.2", "Items." + item, "PASSTHROUGH", "1.12.2 已存在同名常量"
        rows.append(
            "        new Gap(%s, %s, %s, Strategy.%s, %s),"
            % (java_str(item), java_str(ver), java_str(legacy), strat, java_str(note))
        )
    lines += rows
    lines[-1] = lines[-1].rstrip(",")
    lines += [
        "    );",
        "",
        "    public static final Map<String, Gap> BY_ITEM = ALL.stream().collect(",
        "            Collectors.toMap(Gap::upstreamItem, Function.identity()));",
        "",
        "    private LegacyContentGap() {}",
        "",
        "    public static long count(Strategy s) {",
        "        return ALL.stream().filter(g -> g.strategy() == s).count();",
        "    }",
        "",
        "    /** 明确被 MC 版本差卡住（需替代或重写）的条目数。 */",
        "    public static long blockedCount() {",
        "        return count(Strategy.SUBSTITUTE) + count(Strategy.REWRITE);",
        "    }",
        "}",
        "",
    ]
    return "\n".join(lines)


def main() -> int:
    src = Path(sys.argv[1]) if len(sys.argv) > 1 else DEFAULT_SRC
    if not src.is_dir():
        print("找不到 26.1 源码目录: %s" % src, file=sys.stderr)
        return 1
    OUT.mkdir(parents=True, exist_ok=True)
    n_files, hits, items = scan(src)
    (OUT / "FlatteningGap.java").write_text(gen_gap(n_files, hits), encoding="utf-8")
    (OUT / "LegacyContentGap.java").write_text(gen_content(items), encoding="utf-8")
    print("扫描 26.1 主包 Java 文件: %d" % n_files)
    print("上游命中 / 1.12.2 侧缺席:")
    for kw, *_ in RULES:
        print("  %-24s %4d" % (kw, hits[kw]))
    print("任务引用的原版物品: %d 个" % len(items))
    blocked = [x for x in items if x in INTRODUCED and INTRODUCED[x][2] in ("SUBSTITUTE", "REWRITE")]
    print("被 MC 版本差卡住: %s" % ", ".join(blocked))
    print("已生成 FlatteningGap.java / LegacyContentGap.java")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
