package com.github.tartaricacid.touhoulittlemaid.block;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import net.minecraft.block.Block;
import net.minecraft.util.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * <b>方块注册清单</b>（单一数据源，供 {@code MaidRegistries} 消费）。
 *
 * <p>v78 共 21 个：祭坛核心 + 书架 / 键盘 / 电脑 + 3 棋盘 + 模型切换器 /
 * 信标 / 稻草人 / 神龛 + 3 件家具储物方块 + 7 色女仆床。
 *
 * <p>祭坛核心<b>刻意不提供 ItemBlock</b>：它只能由御币点击真实结构生成，
 * 给物品形式会误导玩家以为能手摆。其余 10 个都有对应 {@code ItemBlock}，
 * 可以在创造栏拿到、可以放置。
 *
 * <p>上游的方块 id 用 {@code InitBlocks} 的 {@code register("xxx")} 声明；
 * 这里改成显式 {@code setRegistryName}，因为 1.12.2 的方块注册没有
 * 自动按字段名取 id 的机制，而且显式写能保证顺序与创造栏一致。
 */
public final class MaidBlocks {

    /** 祭坛核心（不可见载体方块）。 */
    public static final BlockMaidAltar ALTAR = (BlockMaidAltar) new BlockMaidAltar()
            .setRegistryName(new ResourceLocation(TouhouLittleMaid.MOD_ID, "altar"))
            // 1.12.2 的 Block#getLocalizedName 是 tile.<key>.name，
            // 所以 key 不能再带 tile. 前缀，否则拼出 tile.tile.*
            .setTranslationKey(TouhouLittleMaid.MOD_ID + ".altar");

    // ------------------------------------------------------------------
    // 娱乐方块（对齐 26.1 block/BlockJoy 的三个子类）
    // ------------------------------------------------------------------

    public static final Block BOOKSHELF = joy(new BlockBookshelf(), "bookshelf");
    public static final Block KEYBOARD = joy(new BlockKeyboard(), "keyboard");
    public static final Block COMPUTER = joy(new BlockComputer(), "computer");

    // ------------------------------------------------------------------
    // 三种棋盘（对齐 26.1 gomoku / cchess / wchess）
    // ------------------------------------------------------------------

    /** 五子棋：15×15 交叉点 + 完整五子棋 AI（build211 移植）。 */
    public static final Block GOMOKU = joy(new BlockGomoku(), "gomoku");
    /** 中国象棋：9×10 交叉点 + 象棋引擎（build211 移植）。 */
    public static final Block CCHESS = joy(new BlockChineseChess(), "cchess");
    /** 国际象棋：8×8 + 国际象棋引擎（build211 移植）。 */
    public static final Block WCHESS = joy(new BlockWChess(), "wchess");

    // ------------------------------------------------------------------
    // 对齐 26.1 的独立方块（有完整 1.12.2 模型 + 贴图，非 GeckoLib）
    // ------------------------------------------------------------------

    /** 模型切换器：右键打开最近一只自己的女仆的主界面。 */
    public static final Block MODEL_SWITCHER = plain(new BlockModelSwitcherBlock(), "model_switcher");

    /** 女仆信标：两格高，范围回血 + 抗性。 */
    public static final Block MAID_BEACON = plain(new BlockMaidBeacon(), "maid_beacon");

    /** 稻草人：两格高，范围推走敌对生物。 */
    public static final Block SCARECROW = plain(new BlockScarecrow(), "scarecrow");

    /**
     * 地灵龛 / 神龛（v75）：对齐 26.1 {@code BlockShrine}。
     * 胶片复活的正确入口 —— 放入胶片后空手右键，消耗玩家生命值复活原女仆。
     * 上游只在战利品箱里罕见产出；本版额外给了工作台配方，方便实机复测。
     */
    public static final Block SHRINE = plain(new BlockMaidShrine(), "shrine");

    // ------------------------------------------------------------------
    // v78 家具：从「ItemBlockPlaceholder（右键只弹提示）」升级为真储物方块
    // ------------------------------------------------------------------

    /**
     * 旧版「野餐篮箱子」方块：只为兼容旧存档已放置方块而保留，不再由新物品绑定，
     * 也不出现在任何创造页签中（新野餐篮物品绑定下面的 {@link #PICNIC_MAT}）。
     */
    public static final Block PICNIC_BASKET = storage(new BlockMaidStorage(9, true), "picnic_basket");
    /** 零食柜：27 格，任意物品（对齐上游 BlockEntitySnackCabinet 无食物过滤）。 */
    public static final Block SNACK_CABINET = storage(new BlockMaidStorage(27, false), "snack_cabinet");
    /** 5×5 野餐垫：由 {@code ItemPicnicBasket} 右键地面铺设，无独立 ItemBlock。 */
    public static final Block PICNIC_MAT = plain(new BlockPicnicMat(), "picnic_mat");

    static {
        PICNIC_BASKET.setCreativeTab(null);
        PICNIC_MAT.setCreativeTab(null);
    }

    // ------------------------------------------------------------------
    // 7 色女仆床（对齐 26.1 的 7 个独立 block id）
    // ------------------------------------------------------------------

    /** 上游顺序：pink / white / black / yellow / blue / green / purple。 */
    public static final String[] BED_COLORS =
            {"pink", "white", "black", "yellow", "blue", "green", "purple"};

    public static final List<Block> BEDS = createBeds();

    /** 全部方块，顺序即注册顺序。 */
    public static final List<Block> ALL = all();

    /** 方块 id → 方块实例（按注册名索引）。 */
    private static final java.util.Map<String, Block> BY_ID = index();

    private MaidBlocks() {}

    private static Block joy(Block block, String name) {
        block.setRegistryName(new ResourceLocation(TouhouLittleMaid.MOD_ID, name));
        block.setTranslationKey(TouhouLittleMaid.MOD_ID + "." + name);
        // 【坑】ItemBlock#getCreativeTab() 返回的是 block.getCreativeTabToDisplayOn()，
        // 物品自己 setCreativeTab 会被它盖掉。所以方块物品分到哪个页签，
        // 必须在 Block 这一侧决定 —— 否则 13 个方块物品会挤在主页签里，
        // 把 1.12.2 每页 45 格的名额占满（实测主页签 45 满、11 个物品看不到）。
        block.setCreativeTab(com.github.tartaricacid.touhoulittlemaid.registry.MaidsCreativeTabExtra.INSTANCE);
        return block;
    }

    /** 普通方块：与 {@link #joy} 同样做 id/本地化/创造页签，只是语义上不是「可坐」。 */
    private static Block plain(Block block, String name) {
        block.setRegistryName(new ResourceLocation(TouhouLittleMaid.MOD_ID, name));
        block.setTranslationKey(TouhouLittleMaid.MOD_ID + "." + name);
        // 【坑】ItemBlock#getCreativeTab() 返回的是 block.getCreativeTabToDisplayOn()，
        // 物品自己 setCreativeTab 会被它盖掉。所以方块物品分到哪个页签，
        // 必须在 Block 这一侧决定 —— 否则 13 个方块物品会挤在主页签里，
        // 把 1.12.2 每页 45 格的名额占满（实测主页签 45 满、11 个物品看不到）。
        block.setCreativeTab(com.github.tartaricacid.touhoulittlemaid.registry.MaidsCreativeTabExtra.INSTANCE);
        return block;
    }

    /** v78 家具储物方块：与 plain 相同，只是语义分组独立，便于追随上游时定位。 */
    private static Block storage(Block block, String name) {
        return plain(block, name);
    }

    private static List<Block> createBeds() {
        List<Block> out = new ArrayList<>(BED_COLORS.length);
        for (String color : BED_COLORS) {
            out.add(joy(new BlockMaidBed(color), color + "_maid_bed"));
        }
        return List.copyOf(out);
    }

    private static List<Block> all() {
        List<Block> out = new ArrayList<>();
        out.add(ALTAR);
        out.add(BOOKSHELF);
        out.add(KEYBOARD);
        out.add(COMPUTER);
        out.add(GOMOKU);
        out.add(CCHESS);
        out.add(WCHESS);
        out.add(MODEL_SWITCHER);
        out.add(MAID_BEACON);
        out.add(SCARECROW);
        out.add(SHRINE);
        out.add(PICNIC_BASKET);
        out.add(SNACK_CABINET);
        out.add(PICNIC_MAT);
        out.addAll(BEDS);
        return List.copyOf(out);
    }

    private static java.util.Map<String, Block> index() {
        java.util.Map<String, Block> map = new java.util.LinkedHashMap<>();
        for (Block block : ALL) {
            map.put(block.getRegistryName().getPath(), block);
        }
        return java.util.Collections.unmodifiableMap(map);
    }

    /** 按 id 取方块；没有则返回 {@code null}。 */
    public static Block byId(String id) {
        return BY_ID.get(id);
    }

    /** 所有带 ItemBlock 的方块（祭坛、旧野餐篮箱子、野餐垫均无 ItemBlock）。 */
    public static List<Block> itemBlocks() {
        return ALL.stream().filter(b -> b != ALTAR && b != PICNIC_BASKET
                && b != PICNIC_MAT).toList();
    }
}
