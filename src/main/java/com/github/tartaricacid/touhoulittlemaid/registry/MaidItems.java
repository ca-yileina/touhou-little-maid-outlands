package com.github.tartaricacid.touhoulittlemaid.registry;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.item.ItemBauble;
import com.github.tartaricacid.touhoulittlemaid.item.ItemCamera;
import com.github.tartaricacid.touhoulittlemaid.item.ItemEntityIdCopy;
import com.github.tartaricacid.touhoulittlemaid.item.ItemExtinguisher;
import com.github.tartaricacid.touhoulittlemaid.item.ItemFairySpawnEgg;
import com.github.tartaricacid.touhoulittlemaid.item.ItemFavorabilityTool;
import com.github.tartaricacid.touhoulittlemaid.item.ItemFilm;
import com.github.tartaricacid.touhoulittlemaid.item.ItemGohei;
import com.github.tartaricacid.touhoulittlemaid.item.ItemMaidBackpack;
import com.github.tartaricacid.touhoulittlemaid.item.ItemMaidSpawnEgg;

import com.github.tartaricacid.touhoulittlemaid.item.ItemAdvancementIconNote;
import com.github.tartaricacid.touhoulittlemaid.item.ItemChairShow;
import com.github.tartaricacid.touhoulittlemaid.item.ItemChisel;
import com.github.tartaricacid.touhoulittlemaid.item.ItemFoxScroll;
import com.github.tartaricacid.touhoulittlemaid.item.ItemKappaCompass;
import com.github.tartaricacid.touhoulittlemaid.item.ItemMaidCharm;
import com.github.tartaricacid.touhoulittlemaid.item.ItemPlaceable;
import com.github.tartaricacid.touhoulittlemaid.item.ItemPowerPoint;
import com.github.tartaricacid.touhoulittlemaid.item.ItemWirelessIO;
import com.github.tartaricacid.touhoulittlemaid.item.ItemOwnerConversionTool;
import com.github.tartaricacid.touhoulittlemaid.item.ItemPhoto;
import com.github.tartaricacid.touhoulittlemaid.item.ItemServantBell;
import com.github.tartaricacid.touhoulittlemaid.item.ItemSmartSlab;
import com.github.tartaricacid.touhoulittlemaid.item.ItemSubstituteJizo;
import com.github.tartaricacid.touhoulittlemaid.item.ItemTrumpet;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.util.ResourceLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.SequencedCollection;

/**
 * <b>物品注册表</b> —— 对齐 26.1 {@code InitItems} 的全部<b>纯物品</b>。
 *
 * <p>上游 26.1.2 的 {@code InitItems} 注册 70 个 id。本工程当前注册 <b>71 项</b>
 * （= 上游 70 项 + 本地遗留 {@code maid_charm}；{@code fairy_spawn_egg} 已在 v126 补回，
 * 上游 70 个 id 全部命中、无缺失）：
 * 方块层已全部补齐，14 个 {@code BlockItem}（7 张床 + 三棋盘 + 键盘/书架/电脑 +
 * 神龛）与 3 个家具方块物品都是<b>真 ItemBlock</b>，可放置、可交互。
 *
 * <p>v78 之前「注册了但右键毫无反应」的两类已消灭：
 * <ul>
 *   <li>3 个家具是 {@code ItemBlockPlaceholder}，右键只弹「方块未移植」→ 现在是真储物方块；</li>
 *   <li>3 个棋盘方块早已存在却没注册 ItemBlock → 现在能拿到并放置。</li>
 * </ul>
 *
 * <p>{@code fairy_spawn_egg} 已注册：{@code EntityFairy} 及其生成蛋、渲染均已移植，
 * 且妖精已接入主世界自然生成（见 {@code event/FairySpawnHandler}）。
 *
 * <p>全部 id 取自上游真实注册名，模型与贴图由
 * {@code tools/sync_upstream_item_assets.py} 从 26.1.2 分发资源直接同步。
 *
 * <h3>行为覆盖（本版）</h3>
 * <table border="1">
 *   <tr><th>物品</th><th>行为</th></tr>
 *   <tr><td>maid_spawn_egg</td><td>右键生成归属自己的女仆</td></tr>
 *   <tr><td>model_switcher</td><td>右键打开换肤 GUI</td></tr>
 *   <tr><td>favorability_tool_add/reduce/full</td><td>右键女仆改好感度</td></tr>
 *   <tr><td>maid_backpack_small/middle/big</td><td>潜行右键装备（6/12/24 格）、右键开背包</td></tr>
 *   <tr><td>smart_slab_init/empty/has_maid</td><td>右键女仆收纳、右键方块放出</td></tr>
 *   <tr><td>servant_bell</td><td>右键召回 32 格内自己的女仆</td></tr>
 *   <tr><td>trumpet</td><td>蓄力 1 秒号令女仆集合</td></tr>
 *   <tr><td>extinguisher</td><td>右键扑灭周围火焰（128 耐久）</td></tr>
 *   <tr><td>hakurei_gohei / sanae_gohei</td><td>近战 5 伤害 + 右键发射符弹（1200 耐久）</td></tr>
 *   <tr><td>owner_conversion_tool</td><td>潜行右键转移女仆所有权</td></tr>
 *   <tr><td>entity_id_copy</td><td>右键输出实体 id / UUID / 类型</td></tr>
 *   <tr><td>camera / photo</td><td>拍照把女仆变照片、右键放出（v33，参考上游 ItemCamera/ItemPhoto）</td></tr>
 *   <tr><td>film</td><td>女仆死亡掉落、右键放出或祭坛复活（v33）</td></tr>
 *   <tr><td>substitute_jizo</td><td>右键女仆设无敌（v33）</td></tr>
 * </table>
 *
 * <p><b>v78 状态</b>：10 个饰品不再是纯图标 —— 装备到女仆主界面的饰品栏后，
 * 由 {@code item/bauble/BaubleManager} 分发 6 类伤害免疫 / 免死 / 吸附 / 静音 /
 * 无线搬运；无线 IO 装备后也会真正自动搬运。三个家具与三个棋盘见上文。
 * 仍为 DEGRADED 的是卷轴（跨维度 GUI → 聊天列表）、罗盘（Activity 岗位 → 单坐标）、
 * 凿子（雕像方块 → 黏土雕刻）等降级等价项；扫帚已在 build141 升级为真实载具
 * {@code EntityBroom}（双人骑乘 + 女仆自动登乘），不再是速度药水。
 * 逐项对照表见 {@code tools/audit_item_behavior_v78.py}，不假装完成。
 *
 * @upstream 26.1 init/InitItems
 * @parity EQUIVALENT —— 注册清单与上游逐 id 对齐，方块物品/饰品效果均已接通
 */
public final class MaidItems {

    private MaidItems() {}

    /**
     * 成就图标 id（对齐上游 26.1 {@code InitItems} 的 9 个 {@code ItemAdvancementIcon}：
     * change_chair_model / change_maid_model / maid_100_healthy / kill_100 /
     * kill_slime_300 / all_netherite_equipment / kill_wither / kill_dragon /
     * tacz_gun_icon）。
     *
     * <p>上游把它们当作 advancement 的<b>显示图标</b>
     * （{@code make(InitItems.XXX.get(), "xxx")}），只在成就界面显示；
     * {@code InitCreativeTabs.displayItems} 从不 {@code output.accept} 它们，
     * 玩家拿不到。<b>它们不是可拾取物品。</b>
     *
     * <p>修复前本工程 {@link #configure(Item, String)} 无条件给每个 id 设创造页签，
     * 把 9 个成就图标塞进创造栏，玩家能当普通物品拿走（tooltip 还自称
     * "no in-game use"）—— 即「上游的成就在我们这里成物品了」。这里列出名单，
     * 让 {@code configure} 跳过页签；注册本身保留以兼容旧存档 / 成就图标载体。
     */
    private static final Set<String> ADVANCEMENT_ICON_IDS = Set.of(
            "change_chair_model", "change_maid_model", "maid_100_healthy",
            "kill_100", "kill_slime_300", "all_netherite_equipment",
            "kill_wither", "kill_dragon", "tacz_gun_icon");

    // ------------------------------------------------------------------
    // 有真实行为的物品
    // ------------------------------------------------------------------

    /** 女仆护符：v75 起有真实行为（32 格内为自己的女仆回血）。 */
    public static final Item MAID_CHARM = configure(new ItemMaidCharm(), "maid_charm");

    /** 女仆生成蛋：右键生成已驯服女仆。 */
    public static final Item MAID_SPAWN_EGG = configure(new ItemMaidSpawnEgg(), "maid_spawn_egg");

    /** 妖精生成蛋（对齐上游 fairy_spawn_egg，v126 补齐唯一未注册物品）。 */
    public static final Item FAIRY_SPAWN_EGG = configure(new ItemFairySpawnEgg(), "fairy_spawn_egg");

    // 模型切换器已升级为真方块，物品形态在下面「娱乐方块」段定义（id 不变）

    /** 御币：近战 + 符弹。 */
    public static final Item HAKUREI_GOHEI = configure(new ItemGohei(), "hakurei_gohei");
    public static final Item SANAE_GOHEI = configure(new ItemGohei(), "sanae_gohei");

    /** 好感度工具三件套。 */
    public static final Item FAVORABILITY_TOOL_ADD =
            configure(new ItemFavorabilityTool(ItemFavorabilityTool.Type.ADD), "favorability_tool_add");
    public static final Item FAVORABILITY_TOOL_REDUCE =
            configure(new ItemFavorabilityTool(ItemFavorabilityTool.Type.REDUCE), "favorability_tool_reduce");
    public static final Item FAVORABILITY_TOOL_FULL =
            configure(new ItemFavorabilityTool(ItemFavorabilityTool.Type.FULL), "favorability_tool_full");

    /** 女仆背包三档：决定女仆身上 6 / 12 / 24 格。 */
    public static final Item MAID_BACKPACK_SMALL =
            configure(new ItemMaidBackpack(ItemMaidBackpack.Tier.SMALL), "maid_backpack_small");
    public static final Item MAID_BACKPACK_MIDDLE =
            configure(new ItemMaidBackpack(ItemMaidBackpack.Tier.MIDDLE), "maid_backpack_middle");
    public static final Item MAID_BACKPACK_BIG =
            configure(new ItemMaidBackpack(ItemMaidBackpack.Tier.BIG), "maid_backpack_big");

    /** 智慧石板三态。 */
    public static final Item SMART_SLAB_INIT =
            configure(new ItemSmartSlab(ItemSmartSlab.Type.INIT), "smart_slab_init");
    public static final Item SMART_SLAB_EMPTY =
            configure(new ItemSmartSlab(ItemSmartSlab.Type.EMPTY), "smart_slab_empty");
    public static final Item SMART_SLAB_HAS_MAID =
            configure(new ItemSmartSlab(ItemSmartSlab.Type.HAS_MAID), "smart_slab_has_maid");

    /** 从者之铃 / 小号 / 灭火器。 */
    public static final Item SERVANT_BELL = configure(new ItemServantBell(), "servant_bell");
    public static final Item TRUMPET = configure(new ItemTrumpet(), "trumpet");
    public static final Item EXTINGUISHER = configure(new ItemExtinguisher(), "extinguisher");

    /**
     * P 点图标 / 相机胶卷。
     *
     * <p>这两个必须在这里固定常量：{@code power_point} 要被
     * {@code RenderPowerPoint} 当模型用，{@code film} 要被祭坛配方当材料用。
     * 如果继续走 {@code build()} 的 default 分支，每次 {@code new Item()}
     * 会产生多个实例，{@code getItem() == MaidItems.FILM} 永远为 false，
     * 配方和渲染都会静默失效。
     */
    public static final Item POWER_POINT = configure(new ItemPowerPoint(), "power_point");

    // v33 女仆收纳玩法：相机拍照 → 照片放出；死亡掉胶片 → 祭坛复活；替身地藏 → 无敌。
    // 这四个此前走 default -> new Item()（图标对、行为空），现在全部接成真实物品。
    public static final Item CAMERA = configure(new ItemCamera(), "camera");
    public static final Item PHOTO = configure(new ItemPhoto(), "photo");
    public static final Item FILM = configure(new ItemFilm(), "film");
    public static final Item SUBSTITUTE_JIZO = configure(new ItemSubstituteJizo(), "substitute_jizo");

    /** 主人转换工具 / 实体 ID 复制器。 */
    public static final Item OWNER_CONVERSION_TOOL = configure(new ItemOwnerConversionTool(), "owner_conversion_tool");
    public static final Item ENTITY_ID_COPY = configure(new ItemEntityIdCopy(), "entity_id_copy");

    /**
     * 坐垫检测尺：主手拿着它时 {@code client/RenderChair} 画出坐垫 AABB 碰撞箱。
     * 对齐上游 {@code ItemChairShow}（有配方、在创造栏、有真实用途），
     * 不是成就图标 —— 必须有稳定常量供渲染器按引用比较。
     */
    public static final Item CHAIR_SHOW = configure(new ItemChairShow(), "chair_show");

    /**
     * 魔理沙的扫帚（v141）。
     *
     * <p>必须是固定常量：{@code EntityBroom#attackEntityFrom} 被破坏时按
     * {@code new ItemStack(MaidItems.BROOM)} 掉落，若每次 {@code build()} 都
     * {@code new} 一个实例，掉出来的物品和注册表里的不是同一对象，
     * {@code getItem() == MaidItems.BROOM} 就会失效。
     */
    public static final Item BROOM = configure(new ItemPlaceable(ItemPlaceable.Kind.BROOM), "broom");

    /**
     * 椅子 / 坐垫（v142）。
     *
     * <p>同样必须是固定常量：{@code EntityChair#attackEntityFrom} 破坏时按
     * {@code new ItemStack(MaidItems.CHAIR)} 掉落，理由与 {@link #BROOM} 相同。
     * v141 及以前椅子是 {@code case "chair"} 里内联 {@code configure(...)}，
     * 拿不到稳定引用，所以那时也没法做「破坏掉落本体」。
     */
    public static final Item CHAIR = configure(new ItemPlaceable(ItemPlaceable.Kind.CHAIR), "chair");

    /**
     * 无线 IO：v78 起同时是<b>女仆饰品</b>（上游 BaubleManager 把 wireless_io
     * 绑到 WirelessIOBauble）。必须有固定常量才能进 BaubleManager 的绑定表，
     * 不能只在 build() 里 new —— 否则注册表里的实例和效果表里的实例对不上。
     */
    public static final Item WIRELESS_IO = configure(new ItemWirelessIO(), "wireless_io");

    // ------------------------------------------------------------------
    // 女仆护符 / 饰品：对齐 26.1 ItemDamageableBauble / ItemNormalBauble
    // maxStack=1、附魔光效、耐久上限见上游 InitItems（括号里的数字即耐久）
    // ------------------------------------------------------------------

    public static final Item EXPLOSION_PROTECT_BAUBLE = configure(new ItemBauble(32), "explosion_protect_bauble");
    public static final Item FIRE_PROTECT_BAUBLE = configure(new ItemBauble(128), "fire_protect_bauble");
    public static final Item PROJECTILE_PROTECT_BAUBLE = configure(new ItemBauble(64), "projectile_protect_bauble");
    public static final Item MAGIC_PROTECT_BAUBLE = configure(new ItemBauble(128), "magic_protect_bauble");
    public static final Item FALL_PROTECT_BAUBLE = configure(new ItemBauble(32), "fall_protect_bauble");
    public static final Item DROWN_PROTECT_BAUBLE = configure(new ItemBauble(64), "drown_protect_bauble");
    public static final Item ULTRAMARINE_ORB_ELIXIR = configure(new ItemBauble(6), "ultramarine_orb_elixir");
    public static final Item NIMBLE_FABRIC = configure(new ItemBauble(64), "nimble_fabric");
    public static final Item ITEM_MAGNET_BAUBLE = configure(new ItemBauble(0), "item_magnet_bauble");
    public static final Item MUTE_BAUBLE = configure(new ItemBauble(0), "mute_bauble");

    // ------------------------------------------------------------------
    // v78 家具：方块层已补齐，从「提示占位」升级为真 ItemBlock（可放置 + 可开容器）
    // ------------------------------------------------------------------

    /** 手办：上游是 GeckoLib 模型方块，本阶段不移植玩法；仅保留空注册以兼容旧存档。
     *  配方与创造栏均已移除，玩家拿不到。 */
    public static final Item GARAGE_KIT =
            blockItem(com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.GARAGE_KIT);
    public static final Item PICNIC_BASKET =
            blockItem(com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.PICNIC_BASKET);
    public static final Item SNACK_CABINET =
            blockItem(com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.SNACK_CABINET);

    // scarecrow / maid_beacon / model_switcher 已经移植成真方块，物品形态见下面
    // 「娱乐方块与女仆床」段 —— 它们的 id 不变，只是从占位 Item 升级为 ItemBlock。

    // ------------------------------------------------------------------
    // 娱乐方块与女仆床：真 ItemBlock（方块已移植）
    // ------------------------------------------------------------------

    public static final Item BOOKSHELF_ITEM =
            blockItem(com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.BOOKSHELF);
    public static final Item KEYBOARD_ITEM =
            blockItem(com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.KEYBOARD);
    public static final Item COMPUTER_ITEM =
            blockItem(com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.COMPUTER);

    /**
     * 模型切换器：上游是方块（{@code BlockModelSwitcher}），这里用
     * {@link com.github.tartaricacid.touhoulittlemaid.item.ItemBlockModelSwitcher}
     * 保留「手持右键也能直接开界面」的便利，同时落地后右键方块同样可用。
     */
    public static final Item MODEL_SWITCHER_ITEM =
            blockItemSwitcher(com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.MODEL_SWITCHER);

    public static final Item MAID_BEACON_ITEM =
            blockItem(com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.MAID_BEACON);
    public static final Item SCARECROW_ITEM =
            blockItem(com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.SCARECROW);

    /** v75 地灵龛 / 神龛：胶片复活的正确入口（对齐上游 BlockShrine 的 BlockItem）。 */
    public static final Item SHRINE_ITEM =
            blockItem(com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.SHRINE);

    /**
     * v78 三种棋盘：本地 {@code BlockBoardGame} 方块 + 模型 + 贴图早就移植好了，
     * 但一直没注册 ItemBlock —— 玩家在创造栏拿不到、也放不下来，等于「有方块没物品」。
     * 上游 InitItems 里这三个就是普通 BlockItem，这里补上即可。
     */
    public static final Item GOMOKU_ITEM =
            blockItem(com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.GOMOKU);
    public static final Item CCHESS_ITEM =
            blockItem(com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.CCHESS);
    public static final Item WCHESS_ITEM =
            blockItem(com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.WCHESS);

    public static final Item PINK_MAID_BED_ITEM =
            blockItem(com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.byId("pink_maid_bed"));
    public static final Item WHITE_MAID_BED_ITEM =
            blockItem(com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.byId("white_maid_bed"));
    public static final Item BLACK_MAID_BED_ITEM =
            blockItem(com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.byId("black_maid_bed"));
    public static final Item YELLOW_MAID_BED_ITEM =
            blockItem(com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.byId("yellow_maid_bed"));
    public static final Item BLUE_MAID_BED_ITEM =
            blockItem(com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.byId("blue_maid_bed"));
    public static final Item GREEN_MAID_BED_ITEM =
            blockItem(com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.byId("green_maid_bed"));
    public static final Item PURPLE_MAID_BED_ITEM =
            blockItem(com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.byId("purple_maid_bed"));

    // ------------------------------------------------------------------
    // 注册清单（单一数据源）
    // ------------------------------------------------------------------

    /**
     * 全部注册 id，顺序即注册顺序。
     * <b>单一数据源</b>：{@code tools/sync_upstream_item_assets.py} 与
     * {@code tools/gen_item_assets.py} 都读这里，勿在别处另抄。
     */
    public static final List<String> REGISTERED_IDS = List.of(
            // 本地遗留
            "maid_charm",
            // 生物蛋与模型
            "maid_spawn_egg",
            "fairy_spawn_egg",
            "model_switcher",
            // 御币
            "hakurei_gohei",
            "sanae_gohei",
            // 好感度
            "favorability_tool_add",
            "favorability_tool_reduce",
            "favorability_tool_full",
            // 背包
            "maid_backpack_small",
            "maid_backpack_middle",
            "maid_backpack_big",
            // 智慧石板
            "smart_slab_init",
            "smart_slab_empty",
            "smart_slab_has_maid",
            // 召唤与召唤物
            "servant_bell",
            "trumpet",
            "extinguisher",
            // 工具
            "owner_conversion_tool",
            "entity_id_copy",
            "chisel",
            "power_point",
            "wireless_io",
            "kappa_compass",
            "broom",
            // 相机系列
            "camera",
            "photo",
            "film",
            // 寻回卷轴
            "red_fox_scroll",
            "white_fox_scroll",
            // 展示与家具（纯物品部分）
            "chair",
            "chair_show",
            // 娱乐方块（真方块 + ItemBlock）
            "bookshelf",
            "keyboard",
            "computer",
            // 7 色女仆床（真方块 + ItemBlock）
            "pink_maid_bed",
            "white_maid_bed",
            "black_maid_bed",
            "yellow_maid_bed",
            "blue_maid_bed",
            "green_maid_bed",
            "purple_maid_bed",
            "garage_kit",
            "picnic_basket",
            "snack_cabinet",
            "scarecrow",
            "maid_beacon",
            // 饰品
            "explosion_protect_bauble",
            "fire_protect_bauble",
            "projectile_protect_bauble",
            "magic_protect_bauble",
            "fall_protect_bauble",
            "drown_protect_bauble",
            "ultramarine_orb_elixir",
            "nimble_fabric",
            "item_magnet_bauble",
            "mute_bauble",
            // 特殊道具
            "substitute_jizo",
            // 成就图标
            "change_chair_model",
            "change_maid_model",
            "maid_100_healthy",
            "kill_100",
            "kill_slime_300",
            "all_netherite_equipment",
            "kill_wither",
            "kill_dragon",
            "tacz_gun_icon",
            // v75 地灵龛：追加在末尾，避免插在中间打乱老存档里已有物品的数字 id
            "shrine",
            // v78 三种棋盘：方块早已存在，补 ItemBlock 让玩家能拿到并放置
            "gomoku",
            "cchess",
            "wchess"
    );

    /** 静态缓存：保证每次取到的都是同一批 Item 实例，注册与回读不会漂移。 */
    private static final SequencedCollection<MaidRegistries.Entry<Item>> ENTRIES = buildEntries();

    private static Item configure(Item item, String name) {
        // 分步赋值而非链式：1.12.2 的 setRegistryName 由 IForgeRegistryEntry 提供，
        // 返回泛型 self，分步写避免不同补丁版本下链式返回类型不一致。
        item.setRegistryName(new ResourceLocation(TouhouLittleMaid.MOD_ID, name));
        // stable_39 命名：1.12 把 unlocalizedName 改叫 translationKey；
        // 老教程里的 setUnlocalizedName 在 Outlands/mcp 映射下不存在（已实测编译报错）。
        //
        // 【坑，实测踩过两次】这里**不能**再手写 "item." 前缀：
        // 1.12.2 的 Item#getTranslationKey() 内部就是 "item." + translationKey
        // （javap 反编译确认是 makeConcatWithConstants 拼常量 "item."）。
        // 写成 "item." + MOD_ID + "." + name 会拼出
        //   item.item.touhou_little_maid.broom.name
        // 游戏内直接显示这一整串原始键。正确写法是只给 MOD_ID + "." + name，
        // 由 Item 自己补前缀，最终键才是 lang 里的 item.touhou_little_maid.broom.name。
        item.setTranslationKey(TouhouLittleMaid.MOD_ID + "." + name);
        // 成就图标不是可拾取物品：对齐上游 InitCreativeTabs 不收录它们，
        // 不设创造页签（1.12.2 里 creativeTab == null 即不出现在创造栏）。
        // 修复前这里对所有 id 无条件 setCreativeTab，导致 9 个成就图标
        // 出现在创造栏、能被当普通物品拿走 —— 上游只是成就界面的显示图标。
        // r38：上游 InitCreativeTabs.displayItems 只收录 SMART_SLAB_EMPTY 与 SMART_SLAB_INIT
        // 两种魂符；SMART_SLAB_HAS_MAID 是「已收容女仆」的运行时状态物品，不进创造栏。
        if (ADVANCEMENT_ICON_IDS.contains(name) || "smart_slab_has_maid".equals(name)) {
            return item;
        }
        // 统一挂到本模组自己的页签，别把 66 个物品塞进「杂项」。
        // 1.12.2 每页签只有 45 格（basicInventory 硬编码 45，无页内滚动），
        // 66 个全塞一个页签会有 21 个显示不出来，所以饰品走扩展页签；
        // r52：56 变体的坐垫按上游单独走「坐垫」页签，尾巴 2 件挪进扩展页签。
        item.setCreativeTab(tabFor(name));
        return item;
    }

    /**
     * 66 个物品超过 1.12.2 单页签 45 格上限，按类别分流。
     *
     * <p>主页签保留：生成蛋、相机/照片/胶片、背包、魂符、工具、护符以外的常用件；
     * 第二个页签放 10 个饰品（名称都以 {@code _bauble} / {@code _elixir} / {@code fabric} 结尾），
     * 方块物品在 {@link #blockItem} 里统一走第二个页签。
     */
    private static CreativeTabs tabFor(String id) {
        boolean bauble = id.endsWith("_bauble")
                || id.equals("ultramarine_orb_elixir")
                || id.equals("nimble_fabric");
        // r52：主栏满 45 格（42 件 + 手册 + 4 附魔书 = 47）会静默吞掉尾部
        // entity_id_copy / owner_conversion_tool（上游单栏可滚动，1.12.2 不行）。
        boolean tail = id.equals("entity_id_copy") || id.equals("owner_conversion_tool");
        if ("chair".equals(id)) {
            return MaidsCreativeTabChair.INSTANCE;
        }
        return (bauble || tail) ? MaidsCreativeTabExtra.INSTANCE : MaidsCreativeTab.INSTANCE;
    }

    /**
     * 方块物品（{@code ItemBlock}）。
     *
     * <p><b>不要</b>再调 {@link #configure}：{@code ItemBlock#getTranslationKey()}
     * 返回的是方块的 translationKey，物品栏里显示的名字来自
     * {@code Block#getLocalizedName()} → {@code tile.touhou_little_maid.<id>.name}。
     * 给它设 item 的 translationKey 是无效操作，还会让人误以为本地化键在 item 命名空间。
     */
    private static Item blockItem(net.minecraft.block.Block block) {
        net.minecraft.item.ItemBlock item = new net.minecraft.item.ItemBlock(block);
        item.setRegistryName(block.getRegistryName());
        // 方块物品统一走第二个页签：主页签要留给 66-14=52 之外的常用物品，塞不下
        item.setCreativeTab(MaidsCreativeTabExtra.INSTANCE);
        return item;
    }

    /** 模型切换器专用 ItemBlock：除了放置，还能手持右键直接开女仆界面。 */
    private static Item blockItemSwitcher(net.minecraft.block.Block block) {
        net.minecraft.item.ItemBlock item =
                new com.github.tartaricacid.touhoulittlemaid.item.ItemBlockModelSwitcher(
                        (com.github.tartaricacid.touhoulittlemaid.block.BlockModelSwitcherBlock) block);
        item.setRegistryName(block.getRegistryName());
        item.setCreativeTab(MaidsCreativeTabExtra.INSTANCE);
        return item;
    }

    private static Item build(String id) {
        return switch (id) {
            case "maid_charm" -> MAID_CHARM;
            case "maid_spawn_egg" -> MAID_SPAWN_EGG;
            case "fairy_spawn_egg" -> FAIRY_SPAWN_EGG;
            case "model_switcher" -> MODEL_SWITCHER_ITEM;
            case "hakurei_gohei" -> HAKUREI_GOHEI;
            case "sanae_gohei" -> SANAE_GOHEI;
            case "favorability_tool_add" -> FAVORABILITY_TOOL_ADD;
            case "favorability_tool_reduce" -> FAVORABILITY_TOOL_REDUCE;
            case "favorability_tool_full" -> FAVORABILITY_TOOL_FULL;
            case "maid_backpack_small" -> MAID_BACKPACK_SMALL;
            case "maid_backpack_middle" -> MAID_BACKPACK_MIDDLE;
            case "maid_backpack_big" -> MAID_BACKPACK_BIG;
            case "smart_slab_init" -> SMART_SLAB_INIT;
            case "smart_slab_empty" -> SMART_SLAB_EMPTY;
            case "smart_slab_has_maid" -> SMART_SLAB_HAS_MAID;
            case "servant_bell" -> SERVANT_BELL;
            case "trumpet" -> TRUMPET;
            case "extinguisher" -> EXTINGUISHER;
            case "owner_conversion_tool" -> OWNER_CONVERSION_TOOL;
            case "entity_id_copy" -> ENTITY_ID_COPY;
            case "power_point" -> POWER_POINT;
            case "film" -> FILM;
            // v33 女仆收纳玩法：四个真实物品
            case "garage_kit" -> GARAGE_KIT;
            case "camera" -> CAMERA;
            case "photo" -> PHOTO;
            case "substitute_jizo" -> SUBSTITUTE_JIZO;
            case "picnic_basket" -> PICNIC_BASKET;
            case "snack_cabinet" -> SNACK_CABINET;
            case "scarecrow" -> SCARECROW_ITEM;
            case "maid_beacon" -> MAID_BEACON_ITEM;
            case "shrine" -> SHRINE_ITEM;
            // v78 三种棋盘：真 ItemBlock（方块、模型、贴图均已存在）
            case "gomoku" -> GOMOKU_ITEM;
            case "cchess" -> CCHESS_ITEM;
            case "wchess" -> WCHESS_ITEM;
            case "bookshelf" -> BOOKSHELF_ITEM;
            case "keyboard" -> KEYBOARD_ITEM;
            case "computer" -> COMPUTER_ITEM;
            case "pink_maid_bed" -> PINK_MAID_BED_ITEM;
            case "white_maid_bed" -> WHITE_MAID_BED_ITEM;
            case "black_maid_bed" -> BLACK_MAID_BED_ITEM;
            case "yellow_maid_bed" -> YELLOW_MAID_BED_ITEM;
            case "blue_maid_bed" -> BLUE_MAID_BED_ITEM;
            case "green_maid_bed" -> GREEN_MAID_BED_ITEM;
            case "purple_maid_bed" -> PURPLE_MAID_BED_ITEM;
            // 女仆护符 / 饰品（对应上游 ItemDamageableBauble / ItemNormalBauble）
            case "explosion_protect_bauble" -> EXPLOSION_PROTECT_BAUBLE;
            case "fire_protect_bauble" -> FIRE_PROTECT_BAUBLE;
            case "projectile_protect_bauble" -> PROJECTILE_PROTECT_BAUBLE;
            case "magic_protect_bauble" -> MAGIC_PROTECT_BAUBLE;
            case "fall_protect_bauble" -> FALL_PROTECT_BAUBLE;
            case "drown_protect_bauble" -> DROWN_PROTECT_BAUBLE;
            case "ultramarine_orb_elixir" -> ULTRAMARINE_ORB_ELIXIR;
            case "nimble_fabric" -> NIMBLE_FABRIC;
            case "item_magnet_bauble" -> ITEM_MAGNET_BAUBLE;
            case "mute_bauble" -> MUTE_BAUBLE;
            // v75：把「只有图标」的空壳全部接到真实行为 / 上游本就有的说明。
            // 上游 ItemFoxScroll / ItemKappaCompass / ItemWirelessIO / ItemChisel /
            // ItemChair / ItemBroom / ItemPowerPoint 都有实际交互，不再是 new Item()。
            case "chisel" -> configure(new ItemChisel(), "chisel");
            case "wireless_io" -> WIRELESS_IO;
            case "kappa_compass" -> configure(new ItemKappaCompass(), "kappa_compass");
            case "broom" -> BROOM;
            case "chair" -> CHAIR;
            case "red_fox_scroll" -> configure(new ItemFoxScroll(false), "red_fox_scroll");
            case "white_fox_scroll" -> configure(new ItemFoxScroll(true), "white_fox_scroll");
            // chair_show 是真实功能物品（手持显示坐垫碰撞箱），对齐上游 ItemChairShow，
            // 不是成就图标 —— build() 必须返回与渲染器比较的同一个常量实例。
            case "chair_show" -> CHAIR_SHOW;
            // 上游这 9 个是纯成就 / 展示图标（ItemAdvancementIcon），
            // 只在成就界面作显示载体，玩家拿不到（configure 已跳过创造页签）。
            case "change_chair_model", "change_maid_model",
                 "maid_100_healthy", "kill_100", "kill_slime_300",
                 "all_netherite_equipment", "kill_wither", "kill_dragon",
                 "tacz_gun_icon" -> configure(new ItemAdvancementIconNote(), id);
            // v76：绝不再静默返回 new Item()。上游以后加物品 / 包重构时，
            // 只要 REGISTERED_IDS 里新增了 id 却忘了在这里接行为，就直接
            // 在注册期抛错并点名 —— 「有贴图没功能」不该悄悄混进版本里。
            default -> throw new IllegalArgumentException(
                    "[TLM] 物品 id 未接实现: " + id
                            + "（请在 build() 里补 case，或确认它是否该进 REGISTERED_IDS）");
        };
    }

    private static SequencedCollection<MaidRegistries.Entry<Item>> buildEntries() {
        var out = new ArrayList<MaidRegistries.Entry<Item>>(REGISTERED_IDS.size());
        for (String id : REGISTERED_IDS) out.add(new MaidRegistries.Entry<>(id, build(id)));
        return Collections.unmodifiableList(out);
    }

    /** 不可变有序注册清单；顺序即注册顺序。供 {@link MaidRegistries} 消费。 */
    public static SequencedCollection<MaidRegistries.Entry<Item>> entries() {
        return ENTRIES;
    }
}
