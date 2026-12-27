package com.github.tartaricacid.touhoulittlemaid.registry;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.registry.EntityEntry;

import java.util.List;
import java.util.SequencedCollection;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 集中注册中心（物品 56 项 + 实体 1 项真实注册）。
 *
 * <p><b>借 26.1 的「组织方式」，不借它的 API</b>：26.1 用 {@code DeferredRegister} +
 * 注解处理器把注册集中管理；1.12.2 没有 DeferredRegister，这里落成
 * {@code RegistryEvent.Register} 的辅助类，把散落在旧项目各处的注册收进一处。
 *
 * <p><b>现代 Java 用法</b>：{@code List.of}、{@code SequencedCollection}、
 * switch 表达式、record 描述注册项、{@link AtomicInteger} 记录运行时注册计数。
 *
 * <p><b>状态</b>：{@code onItemRegister} 注册 {@link MaidItems#REGISTERED_IDS} 的
 * 24 项；{@code onEntityRegister} 注册 {@link MaidEntities#MAID}。
 * 方块注册仍为空（未引入 TileEntity）。三个计数在 headless server 冒烟里回读验证。
 */
@Mod.EventBusSubscriber(modid = TouhouLittleMaid.MOD_ID)
public final class MaidRegistries {

    /** 一条注册声明：名字 + 构造出来的对象，供注解处理器/codegen 消费。 */
    public record Entry<T>(String name, T value) {}

    private static final AtomicInteger ITEM_COUNT = new AtomicInteger();
    private static final AtomicInteger BLOCK_COUNT = new AtomicInteger();
    private static final AtomicInteger ENTITY_COUNT = new AtomicInteger();

    /** r48：祭坛合成音（对齐上游 InitSounds.ALTAR_CRAFT / sounds.json 的 block.altar_craft）。 */
    public static final net.minecraft.util.SoundEvent ALTAR_CRAFT =
            new net.minecraft.util.SoundEvent(new net.minecraft.util.ResourceLocation(
                    TouhouLittleMaid.MOD_ID, "block.altar_craft"))
                    .setRegistryName(TouhouLittleMaid.MOD_ID, "block.altar_craft");

    private MaidRegistries() {}

    public static void bootstrap() {
        // 方块实体必须在 preInit 注册：1.12.2 的 TileEntity 注册表不带 RegistryEvent，
        // 走的是 GameRegistry.registerTileEntity，晚于方块注册就会找不到。
        net.minecraftforge.fml.common.registry.GameRegistry.registerTileEntity(
                com.github.tartaricacid.touhoulittlemaid.block.TileEntityMaidAltar.class,
                TouhouLittleMaid.MOD_ID + ":altar");
        // 娱乐方块（书架/键盘/电脑/床）共用同一个 TE 类：它们只需要记坐垫 UUID
        net.minecraftforge.fml.common.registry.GameRegistry.registerTileEntity(
                com.github.tartaricacid.touhoulittlemaid.block.TileEntityJoy.class,
                TouhouLittleMaid.MOD_ID + ":joy");
        // build211：三种棋盘各有自己的棋局状态机。方块 ID 不变（旧存档可用），
        // 旧方块位置上的通用 :joy 实体会被 BlockBoardGame#ensureBoardTile 原地升级。
        net.minecraftforge.fml.common.registry.GameRegistry.registerTileEntity(
                com.github.tartaricacid.touhoulittlemaid.block.TileEntityGomoku.class,
                TouhouLittleMaid.MOD_ID + ":gomoku");
        net.minecraftforge.fml.common.registry.GameRegistry.registerTileEntity(
                com.github.tartaricacid.touhoulittlemaid.block.TileEntityChineseChess.class,
                TouhouLittleMaid.MOD_ID + ":cchess");
        net.minecraftforge.fml.common.registry.GameRegistry.registerTileEntity(
                com.github.tartaricacid.touhoulittlemaid.block.TileEntityWChess.class,
                TouhouLittleMaid.MOD_ID + ":wchess");
        // 两格高方块各自一个 TE：职责不同（一个推怪、一个加 buff）
        net.minecraftforge.fml.common.registry.GameRegistry.registerTileEntity(
                com.github.tartaricacid.touhoulittlemaid.block.TileEntityScarecrow.class,
                TouhouLittleMaid.MOD_ID + ":scarecrow");
        net.minecraftforge.fml.common.registry.GameRegistry.registerTileEntity(
                com.github.tartaricacid.touhoulittlemaid.block.TileEntityMaidBeacon.class,
                TouhouLittleMaid.MOD_ID + ":maid_beacon");
        // v75 地灵龛：存 1 张胶片，随存档持久化，破坏时掉落
        net.minecraftforge.fml.common.registry.GameRegistry.registerTileEntity(
                com.github.tartaricacid.touhoulittlemaid.block.TileEntityMaidShrine.class,
                TouhouLittleMaid.MOD_ID + ":shrine");
        // v78 三个家具储物方块共用同一个 TE（容量存在 TE 的 NBT 里）
        net.minecraftforge.fml.common.registry.GameRegistry.registerTileEntity(
                com.github.tartaricacid.touhoulittlemaid.block.TileEntityMaidStorage.class,
                TouhouLittleMaid.MOD_ID + ":maid_storage");

        TouhouLittleMaid.LOGGER.info(
                "MaidRegistries.bootstrap: {} item(s) / {} block(s) / {} entity queued for RegistryEvent",
                MaidItems.entries().size(),
                com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.ALL.size(),
                MaidEntities.ALL.size());
    }

    /** 运行时回读：本次生命周期里真正注册进注册表的物品数量（供冒烟测试校验）。 */
    public static int registeredItemCount() { return ITEM_COUNT.get(); }

    public static int registeredBlockCount() { return BLOCK_COUNT.get(); }

    /** 运行时回读：真实注册进 {@code EntityEntry} 注册表的实体数量。 */
    public static int registeredEntityCount() { return ENTITY_COUNT.get(); }

    /** r48：自定义音效注册（1.12.2 走 {@code RegistryEvent.Register<SoundEvent>}）。 */
    @SubscribeEvent
    public static void onSoundRegister(RegistryEvent.Register<net.minecraft.util.SoundEvent> event) {
        event.getRegistry().register(ALTAR_CRAFT);
        TouhouLittleMaid.LOGGER.info("[TLM/registry] registered sound: {}",
                ALTAR_CRAFT.getRegistryName());
    }

    @SubscribeEvent
    public static void onBlockRegister(RegistryEvent.Register<Block> event) {
        for (Block block : com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.ALL) {
            event.getRegistry().register(block);
            BLOCK_COUNT.incrementAndGet();
            TouhouLittleMaid.LOGGER.info("[TLM/registry] registered block: {} -> {}",
                    block.getRegistryName(), block.getTranslationKey());
        }
    }

    @SubscribeEvent
    public static void onItemRegister(RegistryEvent.Register<Item> event) {
        for (Entry<Item> entry : MaidItems.entries()) {
            event.getRegistry().register(entry.value());
            ITEM_COUNT.incrementAndGet();
            TouhouLittleMaid.LOGGER.info("[TLM/registry] registered item: {} -> {}",
                    entry.name(), entry.value().getRegistryName());
        }
    }

    /**
     * 1.12.2 用 {@code RegistryEvent.Register<EntityEntry>} + {@code EntityEntryBuilder}；
     * 26.1 用 {@code DeferredRegister<EntityType<?>>}。语义一致、机制重写。
     */
    @SubscribeEvent
    public static void onEntityRegister(RegistryEvent.Register<EntityEntry> event) {
        for (EntityEntry entry : MaidEntities.ALL) {
            event.getRegistry().register(entry);
            ENTITY_COUNT.incrementAndGet();
            TouhouLittleMaid.LOGGER.info("[TLM/registry] registered entity: {} -> {}",
                    entry.getName(), entry.getRegistryName());
        }
    }

    /** 用 sealed + switch 把「注册阶段」写成穷尽匹配，替代旧项目散落的状态判断。 */
    public static String describe(Stage stage) {
        return switch (stage) {
            case BOOTSTRAP -> "引导";
            case BLOCK     -> "方块注册";
            case ITEM      -> "物品注册";
            case ENTITY    -> "实体注册";
            case READY     -> "就绪";
        };
    }

    public enum Stage { BOOTSTRAP, BLOCK, ITEM, ENTITY, READY }

    /** codegen 产出的有序注册清单（现代 Java 的 SequencedCollection）。 */
    public static SequencedCollection<Entry<?>> template() {
        return List.<Entry<?>>of(new Entry<>("maid_charm", MaidItems.MAID_CHARM));
    }
}
