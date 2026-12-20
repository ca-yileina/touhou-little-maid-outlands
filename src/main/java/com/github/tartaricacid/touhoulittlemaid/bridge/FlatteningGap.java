// 由 tools/gen_flattening_bridge.py 扫描 TouhouLittleMaid-26.1 源码自动生成。
// 请勿手改：重新运行生成脚本即可与上游同步。
package com.github.tartaricacid.touhoulittlemaid.bridge;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 「扁平化鸿沟」表：把 26.1 用到、而 1.12.2 没有（或形状不同）的 API
 * 逐条列出，并给出落地策略。命中数 = 主包 1502 个 Java 文件中
 * 「API 名作为子串出现」的文件数（含 MapCodec / MaidBrain /
 * DataComponentType / IDataAttachment 等派生类，代表 API 家族使用规模）。
 *
 * <p><b>结论</b>：所谓「扁平化影响」不是单一事件，而是 1.13 的
 * The Flattening（数字 ID/metadata 退场）叠加 1.14 容器/渲染重写、
 * 1.16 Brain、1.17 Holder、1.19.4 DamageType、1.20.5 DataComponent、
 * 1.21.2 Identifier 重命名等一系列不可逆契约变更。因此这里不做
 * 「逐行搬源码」，而是把玩法语义与平台契约分层，只把语义对齐过来。
 */
public final class FlatteningGap {

    public enum Category { IDENTITY, SERIALIZATION, REGISTRY, AI, NETWORK, WORLD, GUI }

    public enum Adaptation {
        /** 语义一致，直接可用。 */ PASSTHROUGH,
        /** 换类名/工厂即可，语义基本一致。 */ SHIM,
        /** 借语义、换承载机制，必须重写实现。 */ REWRITE,
        /** 1.12.2 无此内容，需自制替代物或整体降级。 */ SUBSTITUTE,
        /** 上游 0 命中，仅存在于 1.12.2 侧 —— 即必须自己补回来的契约。 */ ABSENT
    }

    public record Rule(String upstreamApi, String display, String legacy1122Api,
                       int upstreamHits, Category category, Adaptation adaptation, String note) {}

    /** 扫描到的 26.1 主包 Java 文件数（全量参考副本 1522，主包 1502）。 */
    public static final int SOURCE_FILES = 1502;

    public static final List<Rule> RULES = List.of(
        new Rule("Identifier", "net.minecraft.resources.Identifier", "net.minecraft.util.ResourceLocation", 417, Category.IDENTITY, Adaptation.SHIM, "1.21.2+ 把 ResourceLocation 重命名为 Identifier；1.12.2 原生支持命名空间 ID，只需换类名/工厂，无需转换语义"),
        new Rule("ResourceLocation", "net.minecraft.resources.ResourceLocation (上游遗留名)", "net.minecraft.util.ResourceLocation", 14, Category.IDENTITY, Adaptation.PASSTHROUGH, "上游主流已改用 Identifier，仅少量遗留引用；扁平化并未取消命名空间 ID，1.12.2 同名可用"),
        new Rule("DeferredRegister", "net.neoforged.neoforge.registries.DeferredRegister", "RegistryEvent.Register<T> + setRegistryName", 15, Category.REGISTRY, Adaptation.REWRITE, "1.12.2 没有 DeferredRegister/IEventBus 注册，必须在 RegistryEvent 里逐个注册"),
        new Rule("Codec", "com.mojang.serialization.Codec / RecordCodecBuilder", "NBTTagCompound 手写读写", 142, Category.SERIALIZATION, Adaptation.REWRITE, "1.12.2 无 DFU/Codec；实体数据改由 NBT 字段显式读写，并自带 schema 版本"),
        new Rule("DataComponent", "net.minecraft.core.component.DataComponent* 家族", "ItemStack 的 NBTTagCompound + item damage", 42, Category.SERIALIZATION, Adaptation.REWRITE, "1.20.5+ 的数据组件取代 NBT；1.12.2 必须回落到 NBT + damage value"),
        new Rule("AttachmentType", "net.neoforged.neoforge.attachment.AttachmentType", "Capability / ICapabilitySerializable<NBTBase>", 13, Category.SERIALIZATION, Adaptation.REWRITE, "26.1 的 DataAttachment 由 AttachmentType.builder().serialize(CODEC) 定义；1.12.2 用 Capability 承载"),
        new Rule("DataAttachment", "IDataAttachment / DataAttachment* (NeoForge 附着体系)", "Capability + Entity NBT", 31, Category.SERIALIZATION, Adaptation.REWRITE, "同上，附着数据的读写/同步链路整体换实现"),
        new Rule("StreamCodec", "net.minecraft.network.codec.StreamCodec", "SimpleNetworkWrapper + IMessage + ByteBuf", 76, Category.NETWORK, Adaptation.REWRITE, "1.12.2 无 StreamCodec/RegistryFriendlyByteBuf；包体需手写 toBytes/fromBytes"),
        new Rule("CustomPacketPayload", "net.minecraft.network.protocol.common.custom.CustomPacketPayload", "IMessage / IMessageHandler", 58, Category.NETWORK, Adaptation.REWRITE, "新版 payload + type 注册表在 1.12.2 不存在"),
        new Rule("BlockState", "net.minecraft.world.level.block.state.BlockState", "IBlockState + IProperty (16 个 metadata 值上限)", 104, Category.WORLD, Adaptation.SHIM, "类名相近但语义有别：1.13 起方块变体不再受 metadata 16 值限制，1.12.2 判定要换成 Block 实例比较"),
        new Rule("Brain", "net.minecraft.world.entity.ai.Brain", "EntityAITasks + EntityAIBase + 自建 FSM", 89, Category.AI, Adaptation.REWRITE, "Brain 是 1.16+ 体系；1.12.2 只有带 priority 的任务列表，必须借语义换承载机制"),
        new Rule("MemoryModuleType", "net.minecraft.world.entity.ai.memory.MemoryModuleType", "Entity 字段 + FSM 上下文", 65, Category.AI, Adaptation.REWRITE, "记忆模块在 1.12.2 无对应物，改为实体字段/状态机上下文"),
        new Rule("Activity", "net.minecraft.world.entity.schedule.Activity", "MaidSchedule26 + MaidTaskState 三态", 20, Category.AI, Adaptation.REWRITE, "26.1 用 EnvironmentAttribute<Activity> 做 DAY/NIGHT/ALL 切换；1.12.2 由 tick 判定"),
        new Rule("BlockEntity", "net.minecraft.world.level.block.entity.BlockEntity", "net.minecraft.tileentity.TileEntity", 93, Category.WORLD, Adaptation.SHIM, "1.13 起 TileEntity 更名 BlockEntity；1.12.2 用旧类名注册 TileEntity"),
        new Rule("AbstractContainerMenu", "net.minecraft.world.inventory.AbstractContainerMenu", "Container + GuiContainer + IInventory", 10, Category.GUI, Adaptation.REWRITE, "容器/菜单体系在 1.14 重写，1.12.2 需按 Container/GuiContainer 实现"),
        new Rule("CreativeModeTab", "net.minecraft.world.item.CreativeModeTab", "net.minecraft.creativetab.CreativeTabs", 3, Category.REGISTRY, Adaptation.SHIM, "创造标签注册方式不同，语义可对齐"),
        new Rule("TagKey", "net.minecraft.tags.TagKey", "OreDictionary / 显式 Block 判定", 20, Category.WORLD, Adaptation.REWRITE, "1.13 的 tag 系统取代旧的矿物词典/数字 ID；1.12.2 需改写为方块/物品判定"),
        new Rule("Holder", "net.minecraft.core.Holder", "直接引用 RegistryNamespaced / 对象引用", 56, Category.REGISTRY, Adaptation.REWRITE, "1.17+ 的 Holder 引用语义在 1.12.2 不存在"),
        new Rule("DamageType", "net.minecraft.world.damagesource.DamageType", "net.minecraft.util.DamageSource", 16, Category.WORLD, Adaptation.REWRITE, "1.19.4 起伤害类型注册表化；1.12.2 用静态 DamageSource"),
        new Rule("ItemStack", "net.minecraft.world.item.ItemStack", "net.minecraft.item.ItemStack", 273, Category.IDENTITY, Adaptation.SHIM, "同名可用，但 1.12.2 用 item damage 表达子类型、NBT 存附加数据，不能直接照搬 26.1 的组件访问"),
        new Rule("NBTTagCompound", "net.minecraft.nbt.NBTTagCompound (1.12.2 侧)", "NBTTagCompound", 0, Category.SERIALIZATION, Adaptation.ABSENT, "上游 0 命中：这正是扁平化+Codec 化后最明显的鸿沟，1.12.2 侧必须自己补回来"),
        new Rule("EntityAITasks", "net.minecraft.entity.ai.EntityAITasks (1.12.2 侧)", "EntityAITasks", 0, Category.AI, Adaptation.ABSENT, "上游 0 命中：26.1 全部走 Brain，1.12.2 侧必须自己补回来"),
        new Rule("RegistryEvent", "net.minecraftforge.event.RegistryEvent (1.12.2 侧)", "RegistryEvent.Register", 0, Category.REGISTRY, Adaptation.ABSENT, "上游 0 命中：26.1 用 DeferredRegister，1.12.2 侧必须自己补回来"),
        new Rule("IInventory", "net.minecraft.inventory.IInventory (1.12.2 侧)", "IInventory", 0, Category.GUI, Adaptation.ABSENT, "上游 0 命中：26.1 用 Container/ItemHandler，1.12.2 侧必须自己补回来")
    );

    public static final Map<String, Rule> BY_API = RULES.stream().collect(
            Collectors.toMap(Rule::upstreamApi, Function.identity()));

    private FlatteningGap() {}

    public static long count(Adaptation a) {
        return RULES.stream().filter(r -> r.adaptation() == a).count();
    }

    /** 上游命中数为 0 的规则条数 —— 这些是 1.12.2 侧必须自己补回来的契约。 */
    public static long upstreamAbsentCount() {
        return RULES.stream().filter(r -> r.upstreamHits() == 0 && r.adaptation() == Adaptation.ABSENT).count();
    }

    /** 上游真实命中过的 API 条数（排除纯 1.12.2 侧契约）。 */
    public static long upstreamUsedCount() {
        return RULES.stream().filter(r -> r.upstreamHits() > 0).count();
    }
}
