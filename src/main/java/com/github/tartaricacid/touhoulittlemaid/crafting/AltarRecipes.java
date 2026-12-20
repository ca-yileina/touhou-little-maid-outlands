package com.github.tartaricacid.touhoulittlemaid.crafting;

import com.github.tartaricacid.touhoulittlemaid.bridge.FarmersFutureDelight;
import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import java.util.Collections;
import java.util.List;

/**
 * <b>祭坛配方表</b>——由 {@code tools/gen_altar_recipes.py} 从上游 26.1 的
 * {@code data/touhou_little_maid/recipe/altar_recipe/*.json} 生成，<b>请勿手改</b>。
 *
 * <p>上游 44 个 altar 配方<b>全部覆盖</b>，另加 1 条 {@code spawn_lightning_bolt}
 * （上游同目录文件，本地并入本表）= 45 条。不会出现「合成了但产出空气」。
 *
 * <p>tag 映射到 1.12.2 的 OreDictionary（1.12.2 没有 tag 系统）；
 * 只有 {@code minecraft:bamboo} 与 {@code minecraft:barrel} 是 1.14 才加入的物品，
 * 分别用甘蔗、箱子替代 —— 这是平台限制，不是遗漏。
 */
public final class AltarRecipes {

    /**
     * 一条配方。
     *
     * @param id          上游配方名，仅用于日志与调试
     * @param power       消耗的 P 点（1.0 = 100 P 点，上游 {@code PowerAttachment.MAX_POWER = 5}）
     * @param resultId    产物物品 id（不含命名空间）
     * @param entity      产物形态：{@code minecraft:item} / {@code touhou_little_maid:maid}
     * @param ingredients 无序材料表，顺序无关
     */
    public record Entry(String id, float power, String resultId, String entity, List<Ing> ingredients) {}

    /**
     * 一种材料。
     *
     * <p>{@code ores} 是 OreDictionary 名（任一命中即可，兼容其它模组的等价物），
     * {@code fallbacks} 是具体物品兜底。<b>两者都要有</b>：1.12.2 里
     * {@code carpet} / {@code glassPane} / {@code listAllfish*} 这些 ore 名
     * 存在但条目为空（getOreNames 列得出来、getOres 返回 size=0），
     * 只写 ore 的配方在游戏里永远合不出来且不报错。
     */
    public record Ing(List<String> ores, List<ItemStack> fallbacks, String label) {
        /**
         * 延迟解析：配方在 preInit 构建，晚注册的 FFD 竹子/木桶当时拿不到。
         * 匹配时若 FFD 已注册对应物品则优先用现代材料，否则回退甘蔗/箱子。
         */
        @Override
        public List<ItemStack> fallbacks() {
            if ("minecraft:bamboo".equals(label) || "minecraft:barrel".equals(label)) {
                Item modern = FarmersFutureDelight.item(label.substring("minecraft:".length()));
                if (modern != null) return Collections.singletonList(new ItemStack(modern));
            }
            return this.fallbacks;
        }

        public static Ing item(ItemStack stack, String label) {
            return new Ing(List.of(), List.of(stack), label);
        }

        public static Ing ore(String label, String[] ores, ItemStack[] fallbacks) {
            return new Ing(List.of(ores), List.of(fallbacks), label);
        }
    }

    /** 全部可用配方。 */
    public static final List<Entry> ALL = List.of(
            new Entry("black_maid_bed", 0.2f, "black_maid_bed", "minecraft:item",
                    List.of(
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 15), "minecraft:black_wool"),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)})
                    )),
            new Entry("blue_maid_bed", 0.2f, "blue_maid_bed", "minecraft:item",
                    List.of(
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 11), "minecraft:blue_wool"),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)})
                    )),
            new Entry("bookshelf", 0.1f, "bookshelf", "minecraft:item",
                    List.of(
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.item(new ItemStack(Items.BOOK), "minecraft:book"),
                    Ing.ore("#c:gems/diamond", new String[]{"gemDiamond"}, new ItemStack[]{new ItemStack(Items.DIAMOND)})
                    )),
            new Entry("broom", 0.2f, "broom", "minecraft:item",
                    List.of(
                    Ing.item(new ItemStack(Blocks.HAY_BLOCK), "minecraft:hay_block"),
                    Ing.item(new ItemStack(Blocks.HAY_BLOCK), "minecraft:hay_block"),
                    Ing.item(new ItemStack(Blocks.HAY_BLOCK), "minecraft:hay_block"),
                    Ing.ore("#c:rods/wooden", new String[]{"stickWood"}, new ItemStack[]{new ItemStack(Items.STICK)}),
                    Ing.ore("#c:rods/wooden", new String[]{"stickWood"}, new ItemStack[]{new ItemStack(Items.STICK)}),
                    Ing.item(new ItemStack(Items.ENDER_EYE), "minecraft:ender_eye")
                    )),
            new Entry("camera", 0.2f, "camera", "minecraft:item",
                    List.of(
                    Ing.item(new ItemStack(Blocks.QUARTZ_BLOCK), "minecraft:quartz_block"),
                    Ing.item(new ItemStack(Blocks.QUARTZ_BLOCK), "minecraft:quartz_block"),
                    Ing.item(new ItemStack(Blocks.QUARTZ_BLOCK), "minecraft:quartz_block"),
                    Ing.item(new ItemStack(Blocks.QUARTZ_BLOCK), "minecraft:quartz_block"),
                    Ing.ore("#c:obsidians", new String[]{"obsidian"}, new ItemStack[]{new ItemStack(Blocks.OBSIDIAN)}),
                    Ing.ore("#c:obsidians", new String[]{"obsidian"}, new ItemStack[]{new ItemStack(Blocks.OBSIDIAN)})
                    )),
            new Entry("chisel", 0.2f, "chisel", "minecraft:item",
                    List.of(
                    Ing.ore("#c:rods/wooden", new String[]{"stickWood"}, new ItemStack[]{new ItemStack(Items.STICK)}),
                    Ing.ore("#c:rods/wooden", new String[]{"stickWood"}, new ItemStack[]{new ItemStack(Items.STICK)}),
                    Ing.ore("#c:ingots/iron", new String[]{"ingotIron"}, new ItemStack[]{new ItemStack(Items.IRON_INGOT)}),
                    Ing.ore("#c:ingots/iron", new String[]{"ingotIron"}, new ItemStack[]{new ItemStack(Items.IRON_INGOT)}),
                    Ing.ore("#c:dyes/yellow", new String[]{"dyeYellow"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 11)}),
                    Ing.ore("#c:dyes/red", new String[]{"dyeRed"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 1)})
                    )),
            new Entry("computer", 0.1f, "computer", "minecraft:item",
                    List.of(
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.item(new ItemStack(Blocks.NOTEBLOCK), "minecraft:note_block"),
                    Ing.item(new ItemStack(Blocks.LEVER), "minecraft:lever"),
                    Ing.ore("#c:gems/diamond", new String[]{"gemDiamond"}, new ItemStack[]{new ItemStack(Items.DIAMOND)})
                    )),
            new Entry("drown_protect_bauble", 0.2f, "drown_protect_bauble", "minecraft:item",
                    List.of(
                    Ing.ore("#c:crops/nether_wart", new String[]{"cropNetherWart"}, new ItemStack[]{new ItemStack(Items.NETHER_WART)}),
                    Ing.ore("#c:dyes/lime", new String[]{"dyeLime"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 10)}),
                    Ing.ore("#minecraft:fishes", new String[]{"listAllfishraw", "listAllfishcooked"}, new ItemStack[]{new ItemStack(Items.FISH, 1, 0), new ItemStack(Items.COOKED_FISH, 1, 0)}),
                    Ing.ore("#minecraft:fishes", new String[]{"listAllfishraw", "listAllfishcooked"}, new ItemStack[]{new ItemStack(Items.FISH, 1, 0), new ItemStack(Items.COOKED_FISH, 1, 0)}),
                    Ing.ore("#minecraft:fishes", new String[]{"listAllfishraw", "listAllfishcooked"}, new ItemStack[]{new ItemStack(Items.FISH, 1, 0), new ItemStack(Items.COOKED_FISH, 1, 0)}),
                    Ing.ore("#minecraft:fishes", new String[]{"listAllfishraw", "listAllfishcooked"}, new ItemStack[]{new ItemStack(Items.FISH, 1, 0), new ItemStack(Items.COOKED_FISH, 1, 0)})
                    )),
            new Entry("explosion_protect_bauble", 0.2f, "explosion_protect_bauble", "minecraft:item",
                    List.of(
                    Ing.ore("#c:crops/nether_wart", new String[]{"cropNetherWart"}, new ItemStack[]{new ItemStack(Items.NETHER_WART)}),
                    Ing.ore("#c:dyes/orange", new String[]{"dyeOrange"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 14)}),
                    Ing.ore("#c:obsidians", new String[]{"obsidian"}, new ItemStack[]{new ItemStack(Blocks.OBSIDIAN)}),
                    Ing.ore("#c:obsidians", new String[]{"obsidian"}, new ItemStack[]{new ItemStack(Blocks.OBSIDIAN)}),
                    Ing.ore("#c:obsidians", new String[]{"obsidian"}, new ItemStack[]{new ItemStack(Blocks.OBSIDIAN)}),
                    Ing.ore("#c:obsidians", new String[]{"obsidian"}, new ItemStack[]{new ItemStack(Blocks.OBSIDIAN)})
                    )),
            new Entry("extinguisher", 0.2f, "extinguisher", "minecraft:item",
                    List.of(
                    Ing.item(new ItemStack(Items.CLAY_BALL), "minecraft:clay_ball"),
                    Ing.item(new ItemStack(Items.CLAY_BALL), "minecraft:clay_ball"),
                    Ing.item(new ItemStack(Items.CLAY_BALL), "minecraft:clay_ball"),
                    Ing.item(new ItemStack(Items.CLAY_BALL), "minecraft:clay_ball"),
                    Ing.ore("#c:dyes/orange", new String[]{"dyeOrange"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 14)}),
                    Ing.ore("#c:dyes/red", new String[]{"dyeRed"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 1)})
                    )),
            new Entry("fall_protect_bauble", 0.2f, "fall_protect_bauble", "minecraft:item",
                    List.of(
                    Ing.ore("#c:crops/nether_wart", new String[]{"cropNetherWart"}, new ItemStack[]{new ItemStack(Items.NETHER_WART)}),
                    Ing.ore("#c:dyes/yellow", new String[]{"dyeYellow"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 11)}),
                    Ing.ore("#c:feathers", new String[]{"feather"}, new ItemStack[]{new ItemStack(Items.FEATHER)}),
                    Ing.ore("#c:feathers", new String[]{"feather"}, new ItemStack[]{new ItemStack(Items.FEATHER)}),
                    Ing.ore("#c:feathers", new String[]{"feather"}, new ItemStack[]{new ItemStack(Items.FEATHER)}),
                    Ing.ore("#c:feathers", new String[]{"feather"}, new ItemStack[]{new ItemStack(Items.FEATHER)})
                    )),
            new Entry("fire_protect_bauble", 0.2f, "fire_protect_bauble", "minecraft:item",
                    List.of(
                    Ing.ore("#c:crops/nether_wart", new String[]{"cropNetherWart"}, new ItemStack[]{new ItemStack(Items.NETHER_WART)}),
                    Ing.ore("#c:dyes/red", new String[]{"dyeRed"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 1)}),
                    Ing.item(new ItemStack(Items.BLAZE_POWDER), "minecraft:blaze_powder"),
                    Ing.item(new ItemStack(Items.BLAZE_POWDER), "minecraft:blaze_powder"),
                    Ing.item(new ItemStack(Items.BLAZE_POWDER), "minecraft:blaze_powder"),
                    Ing.item(new ItemStack(Items.BLAZE_POWDER), "minecraft:blaze_powder")
                    )),
            new Entry("green_maid_bed", 0.2f, "green_maid_bed", "minecraft:item",
                    List.of(
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 13), "minecraft:green_wool"),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)})
                    )),
            new Entry("hakurei_gohei", 0.15f, "hakurei_gohei", "minecraft:item",
                    List.of(
                    Ing.ore("#c:rods/wooden", new String[]{"stickWood"}, new ItemStack[]{new ItemStack(Items.STICK)}),
                    Ing.ore("#c:rods/wooden", new String[]{"stickWood"}, new ItemStack[]{new ItemStack(Items.STICK)}),
                    Ing.ore("#c:rods/wooden", new String[]{"stickWood"}, new ItemStack[]{new ItemStack(Items.STICK)}),
                    Ing.item(new ItemStack(Items.PAPER), "minecraft:paper"),
                    Ing.item(new ItemStack(Items.PAPER), "minecraft:paper"),
                    Ing.item(new ItemStack(Items.PAPER), "minecraft:paper")
                    )),
            new Entry("item_magnet_bauble", 0.2f, "item_magnet_bauble", "minecraft:item",
                    List.of(
                    Ing.ore("#c:dusts/redstone", new String[]{"dustRedstone"}, new ItemStack[]{new ItemStack(Items.REDSTONE)}),
                    Ing.ore("#c:dusts/redstone", new String[]{"dustRedstone"}, new ItemStack[]{new ItemStack(Items.REDSTONE)}),
                    Ing.ore("#c:dusts/redstone", new String[]{"dustRedstone"}, new ItemStack[]{new ItemStack(Items.REDSTONE)}),
                    Ing.ore("#c:ingots/iron", new String[]{"ingotIron"}, new ItemStack[]{new ItemStack(Items.IRON_INGOT)}),
                    Ing.ore("#c:ingots/iron", new String[]{"ingotIron"}, new ItemStack[]{new ItemStack(Items.IRON_INGOT)}),
                    Ing.ore("#c:ingots/iron", new String[]{"ingotIron"}, new ItemStack[]{new ItemStack(Items.IRON_INGOT)})
                    )),
            new Entry("kappa_compass", 0.1f, "kappa_compass", "minecraft:item",
                    List.of(
                    Ing.ore("#c:obsidians", new String[]{"obsidian"}, new ItemStack[]{new ItemStack(Blocks.OBSIDIAN)}),
                    Ing.ore("#c:obsidians", new String[]{"obsidian"}, new ItemStack[]{new ItemStack(Blocks.OBSIDIAN)}),
                    Ing.ore("#c:obsidians", new String[]{"obsidian"}, new ItemStack[]{new ItemStack(Blocks.OBSIDIAN)}),
                    Ing.ore("#c:dyes/cyan", new String[]{"dyeCyan"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 6)}),
                    Ing.ore("#c:dusts/redstone", new String[]{"dustRedstone"}, new ItemStack[]{new ItemStack(Items.REDSTONE)}),
                    Ing.ore("#c:dusts/redstone", new String[]{"dustRedstone"}, new ItemStack[]{new ItemStack(Items.REDSTONE)})
                    )),
            new Entry("keyboard", 0.1f, "keyboard", "minecraft:item",
                    List.of(
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.item(new ItemStack(Blocks.NOTEBLOCK), "minecraft:note_block"),
                    Ing.ore("#c:gems/diamond", new String[]{"gemDiamond"}, new ItemStack[]{new ItemStack(Items.DIAMOND)})
                    )),
            new Entry("magic_protect_bauble", 0.2f, "magic_protect_bauble", "minecraft:item",
                    List.of(
                    Ing.ore("#c:crops/nether_wart", new String[]{"cropNetherWart"}, new ItemStack[]{new ItemStack(Items.NETHER_WART)}),
                    Ing.ore("#c:dyes/cyan", new String[]{"dyeCyan"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 6)}),
                    Ing.item(new ItemStack(Items.SUGAR), "minecraft:sugar"),
                    Ing.item(new ItemStack(Items.SUGAR), "minecraft:sugar"),
                    Ing.item(new ItemStack(Items.SUGAR), "minecraft:sugar"),
                    Ing.item(new ItemStack(Items.SUGAR), "minecraft:sugar")
                    )),
            new Entry("maid_backpack_big", 0.3f, "maid_backpack_big", "minecraft:item",
                    List.of(
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 7), "minecraft:gray_wool"),
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 7), "minecraft:gray_wool"),
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 7), "minecraft:gray_wool"),
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 7), "minecraft:gray_wool"),
                    Ing.ore("#c:gems/diamond", new String[]{"gemDiamond"}, new ItemStack[]{new ItemStack(Items.DIAMOND)}),
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 7), "minecraft:gray_wool")
                    )),
            new Entry("maid_backpack_middle", 0.2f, "maid_backpack_middle", "minecraft:item",
                    List.of(
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 6), "minecraft:pink_wool"),
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 6), "minecraft:pink_wool"),
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 6), "minecraft:pink_wool"),
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 6), "minecraft:pink_wool"),
                    Ing.ore("#c:ingots/gold", new String[]{"ingotGold"}, new ItemStack[]{new ItemStack(Items.GOLD_INGOT)}),
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 6), "minecraft:pink_wool")
                    )),
            new Entry("maid_backpack_small", 0.1f, "maid_backpack_small", "minecraft:item",
                    List.of(
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 14), "minecraft:red_wool"),
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 14), "minecraft:red_wool"),
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 14), "minecraft:red_wool"),
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 14), "minecraft:red_wool"),
                    Ing.ore("#c:ingots/iron", new String[]{"ingotIron"}, new ItemStack[]{new ItemStack(Items.IRON_INGOT)}),
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 14), "minecraft:red_wool")
                    )),
            new Entry("maid_beacon", 0.2f, "maid_beacon", "minecraft:item",
                    List.of(
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#c:dyes/red", new String[]{"dyeRed"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 1)}),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#c:obsidians", new String[]{"obsidian"}, new ItemStack[]{new ItemStack(Blocks.OBSIDIAN)}),
                    Ing.ore("#c:gems/diamond", new String[]{"gemDiamond"}, new ItemStack[]{new ItemStack(Items.DIAMOND)}),
                    Ing.ore("#c:obsidians", new String[]{"obsidian"}, new ItemStack[]{new ItemStack(Blocks.OBSIDIAN)})
                    )),
            new Entry("mute_bauble", 0.2f, "mute_bauble", "minecraft:item",
                    List.of(
                    Ing.ore("#minecraft:wool", new String[]{"wool"}, new ItemStack[]{new ItemStack(Blocks.WOOL, 1, 32767)}),
                    Ing.item(new ItemStack(Items.CLAY_BALL), "minecraft:clay_ball")
                    )),
            new Entry("nimble_fabric", 0.2f, "nimble_fabric", "minecraft:item",
                    List.of(
                    Ing.ore("#c:ender_pearls", new String[]{"enderpearl"}, new ItemStack[]{new ItemStack(Items.ENDER_PEARL)}),
                    Ing.ore("#minecraft:wool", new String[]{"wool"}, new ItemStack[]{new ItemStack(Blocks.WOOL, 1, 32767)})
                    )),
            new Entry("picnic_basket", 0.2f, "picnic_basket", "minecraft:item",
                    List.of(
                    Ing.ore("#c:chests/wooden", new String[]{"chestWood"}, new ItemStack[]{new ItemStack(Blocks.CHEST)}),
                    Ing.item(new ItemStack(Items.REEDS), "minecraft:bamboo"),
                    Ing.item(new ItemStack(Items.REEDS), "minecraft:bamboo"),
                    Ing.item(new ItemStack(Items.REEDS), "minecraft:bamboo"),
                    Ing.item(new ItemStack(Items.REEDS), "minecraft:bamboo"),
                    Ing.ore("#minecraft:wool_carpets", new String[]{"carpet"}, new ItemStack[]{new ItemStack(Blocks.CARPET, 1, 32767)})
                    )),
            new Entry("pink_maid_bed", 0.2f, "pink_maid_bed", "minecraft:item",
                    List.of(
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 6), "minecraft:pink_wool"),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)})
                    )),
            new Entry("projectile_protect_bauble", 0.2f, "projectile_protect_bauble", "minecraft:item",
                    List.of(
                    Ing.ore("#c:crops/nether_wart", new String[]{"cropNetherWart"}, new ItemStack[]{new ItemStack(Items.NETHER_WART)}),
                    Ing.ore("#c:dyes/blue", new String[]{"dyeBlue"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 4)}),
                    Ing.item(new ItemStack(Items.SHIELD), "minecraft:shield"),
                    Ing.item(new ItemStack(Items.SHIELD), "minecraft:shield"),
                    Ing.item(new ItemStack(Items.SHIELD), "minecraft:shield"),
                    Ing.item(new ItemStack(Items.SHIELD), "minecraft:shield")
                    )),
            new Entry("purple_maid_bed", 0.2f, "purple_maid_bed", "minecraft:item",
                    List.of(
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 10), "minecraft:purple_wool"),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)})
                    )),
            new Entry("reborn_maid", 0.5f, "maid_spawn_egg", "touhou_little_maid:maid",
                    List.of(
                    Ing.item(new ItemStack(MaidItems.FILM), "touhou_little_maid:film"),
                    Ing.ore("#c:gems/lapis", new String[]{"gemLapis"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 4)}),
                    Ing.ore("#c:ingots/gold", new String[]{"ingotGold"}, new ItemStack[]{new ItemStack(Items.GOLD_INGOT)}),
                    Ing.ore("#c:dusts/redstone", new String[]{"dustRedstone"}, new ItemStack[]{new ItemStack(Items.REDSTONE)}),
                    Ing.ore("#c:ingots/iron", new String[]{"ingotIron"}, new ItemStack[]{new ItemStack(Items.IRON_INGOT)}),
                    Ing.item(new ItemStack(Items.COAL, 1, 0), "minecraft:coal")
                    )),
            // v37：补上游 spawn_box —— 「不靠胶片、直接用六种矿物造一只女仆」。
            // 上游产物是 touhou_little_maid:box（女仆箱），1.12.2 没有该方块，
            // 因此直接走 maid 产物路径（无胶片数据时 spawnMaid 会新建一只归施法者的女仆）。
            new Entry("spawn_box", 0.5f, "maid_spawn_egg", "touhou_little_maid:maid",
                    List.of(
                    Ing.ore("#c:gems/diamond", new String[]{"gemDiamond"}, new ItemStack[]{new ItemStack(Items.DIAMOND)}),
                    Ing.ore("#c:gems/lapis", new String[]{"gemLapis"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 4)}),
                    Ing.ore("#c:ingots/gold", new String[]{"ingotGold"}, new ItemStack[]{new ItemStack(Items.GOLD_INGOT)}),
                    Ing.ore("#c:dusts/redstone", new String[]{"dustRedstone"}, new ItemStack[]{new ItemStack(Items.REDSTONE)}),
                    Ing.ore("#c:ingots/iron", new String[]{"ingotIron"}, new ItemStack[]{new ItemStack(Items.IRON_INGOT)}),
                    Ing.item(new ItemStack(Items.COAL, 1, 0), "minecraft:coal")
                    )),
            // v42：三种棋盘（上游 altar_recipe/{gomoku,cchess,wchess}.json）
            // 材料：木板×3 + 黑染料 + 白/红染料 + 钻石/绿宝石
            new Entry("gomoku", 0.1f, "gomoku", "minecraft:item",
                    List.of(
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#c:dyes/black", new String[]{"dyeBlack"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 0)}),
                    Ing.ore("#c:dyes/white", new String[]{"dyeWhite"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 15)}),
                    Ing.ore("#c:gems/diamond", new String[]{"gemDiamond"}, new ItemStack[]{new ItemStack(Items.DIAMOND)})
                    )),
            new Entry("cchess", 0.1f, "cchess", "minecraft:item",
                    List.of(
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#c:dyes/black", new String[]{"dyeBlack"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 0)}),
                    Ing.ore("#c:dyes/red", new String[]{"dyeRed"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 1)}),
                    Ing.ore("#c:gems/diamond", new String[]{"gemDiamond"}, new ItemStack[]{new ItemStack(Items.DIAMOND)})
                    )),
            new Entry("wchess", 0.1f, "wchess", "minecraft:item",
                    List.of(
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#c:dyes/black", new String[]{"dyeBlack"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 0)}),
                    Ing.ore("#c:dyes/white", new String[]{"dyeWhite"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 15)}),
                    Ing.ore("#c:gems/emerald", new String[]{"gemEmerald"}, new ItemStack[]{new ItemStack(Items.EMERALD)})
                    )),
            // v37：补上游 spawn_lightning_bolt（type 是 altar，产物是实体闪电）
            new Entry("spawn_lightning_bolt", 0.2f, "light", "minecraft:lightning_bolt",
                    List.of(
                    Ing.ore("#c:gunpowders", new String[]{"gunpowder"}, new ItemStack[]{new ItemStack(Items.GUNPOWDER)}),
                    Ing.ore("#c:gunpowders", new String[]{"gunpowder"}, new ItemStack[]{new ItemStack(Items.GUNPOWDER)}),
                    Ing.ore("#c:gunpowders", new String[]{"gunpowder"}, new ItemStack[]{new ItemStack(Items.GUNPOWDER)}),
                    Ing.item(new ItemStack(Items.BLAZE_POWDER), "minecraft:blaze_powder"),
                    Ing.item(new ItemStack(Items.BLAZE_POWDER), "minecraft:blaze_powder"),
                    Ing.item(new ItemStack(Items.BLAZE_POWDER), "minecraft:blaze_powder")
                    )),
            new Entry("red_fox_scroll", 0.1f, "red_fox_scroll", "minecraft:item",
                    List.of(
                    Ing.item(new ItemStack(Items.PAPER), "minecraft:paper"),
                    Ing.item(new ItemStack(Items.PAPER), "minecraft:paper"),
                    Ing.item(new ItemStack(Items.PAPER), "minecraft:paper"),
                    Ing.item(new ItemStack(Items.PAPER), "minecraft:paper"),
                    Ing.ore("#c:dyes/red", new String[]{"dyeRed"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 1)}),
                    Ing.ore("#c:gems/diamond", new String[]{"gemDiamond"}, new ItemStack[]{new ItemStack(Items.DIAMOND)})
                    )),
            new Entry("sanae_gohei", 0.15f, "sanae_gohei", "minecraft:item",
                    List.of(
                    Ing.ore("#c:rods/wooden", new String[]{"stickWood"}, new ItemStack[]{new ItemStack(Items.STICK)}),
                    Ing.ore("#c:rods/wooden", new String[]{"stickWood"}, new ItemStack[]{new ItemStack(Items.STICK)}),
                    Ing.ore("#c:rods/wooden", new String[]{"stickWood"}, new ItemStack[]{new ItemStack(Items.STICK)}),
                    Ing.ore("#c:rods/wooden", new String[]{"stickWood"}, new ItemStack[]{new ItemStack(Items.STICK)}),
                    Ing.item(new ItemStack(Items.PAPER), "minecraft:paper"),
                    Ing.item(new ItemStack(Items.PAPER), "minecraft:paper")
                    )),
            new Entry("scarecrow", 0.2f, "scarecrow", "minecraft:item",
                    List.of(
                    Ing.item(new ItemStack(Blocks.HAY_BLOCK), "minecraft:hay_block"),
                    Ing.item(new ItemStack(Blocks.HAY_BLOCK), "minecraft:hay_block"),
                    Ing.item(new ItemStack(Blocks.STONE, 1, 1), "minecraft:granite"),
                    Ing.item(new ItemStack(Blocks.STONE, 1, 1), "minecraft:granite"),
                    Ing.ore("#c:dusts/redstone", new String[]{"dustRedstone"}, new ItemStack[]{new ItemStack(Items.REDSTONE)}),
                    Ing.ore("#c:dusts/redstone", new String[]{"dustRedstone"}, new ItemStack[]{new ItemStack(Items.REDSTONE)})
                    )),
            new Entry("servant_bell", 0.2f, "servant_bell", "minecraft:item",
                    List.of(
                    Ing.ore("#c:ingots/gold", new String[]{"ingotGold"}, new ItemStack[]{new ItemStack(Items.GOLD_INGOT)}),
                    Ing.ore("#c:ingots/gold", new String[]{"ingotGold"}, new ItemStack[]{new ItemStack(Items.GOLD_INGOT)}),
                    Ing.ore("#c:nuggets/gold", new String[]{"nuggetGold"}, new ItemStack[]{new ItemStack(Items.GOLD_NUGGET)}),
                    Ing.ore("#c:nuggets/gold", new String[]{"nuggetGold"}, new ItemStack[]{new ItemStack(Items.GOLD_NUGGET)}),
                    Ing.ore("#c:rods/wooden", new String[]{"stickWood"}, new ItemStack[]{new ItemStack(Items.STICK)}),
                    Ing.ore("#c:rods/wooden", new String[]{"stickWood"}, new ItemStack[]{new ItemStack(Items.STICK)})
                    )),
            new Entry("snack_cabinet", 0.1f, "snack_cabinet", "minecraft:item",
                    List.of(
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)}),
                    Ing.ore("#c:glass_panes", new String[]{"glassPane"}, new ItemStack[]{new ItemStack(Blocks.GLASS_PANE)}),
                    Ing.ore("#c:glass_panes", new String[]{"glassPane"}, new ItemStack[]{new ItemStack(Blocks.GLASS_PANE)}),
                    Ing.item(new ItemStack(Blocks.CHEST), "minecraft:barrel")
                    )),
            new Entry("trumpet", 0.2f, "trumpet", "minecraft:item",
                    List.of(
                    Ing.ore("#c:ingots/gold", new String[]{"ingotGold"}, new ItemStack[]{new ItemStack(Items.GOLD_INGOT)}),
                    Ing.ore("#c:ingots/gold", new String[]{"ingotGold"}, new ItemStack[]{new ItemStack(Items.GOLD_INGOT)}),
                    Ing.ore("#c:ingots/iron", new String[]{"ingotIron"}, new ItemStack[]{new ItemStack(Items.IRON_INGOT)}),
                    Ing.ore("#c:ingots/iron", new String[]{"ingotIron"}, new ItemStack[]{new ItemStack(Items.IRON_INGOT)}),
                    Ing.ore("#c:ingots/iron", new String[]{"ingotIron"}, new ItemStack[]{new ItemStack(Items.IRON_INGOT)}),
                    Ing.item(new ItemStack(Blocks.NOTEBLOCK), "minecraft:note_block")
                    )),
            new Entry("ultramarine_orb_elixir", 0.3f, "ultramarine_orb_elixir", "minecraft:item",
                    List.of(
                    Ing.ore("#c:gems/emerald", new String[]{"gemEmerald"}, new ItemStack[]{new ItemStack(Items.EMERALD)}),
                    Ing.ore("#c:ender_pearls", new String[]{"enderpearl"}, new ItemStack[]{new ItemStack(Items.ENDER_PEARL)}),
                    Ing.ore("#c:dyes/cyan", new String[]{"dyeCyan"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 6)}),
                    Ing.ore("#c:dyes/cyan", new String[]{"dyeCyan"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 6)}),
                    Ing.ore("#c:dyes/cyan", new String[]{"dyeCyan"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 6)}),
                    Ing.ore("#c:dyes/cyan", new String[]{"dyeCyan"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 6)})
                    )),
            new Entry("white_fox_scroll", 0.1f, "white_fox_scroll", "minecraft:item",
                    List.of(
                    Ing.item(new ItemStack(Items.PAPER), "minecraft:paper"),
                    Ing.item(new ItemStack(Items.PAPER), "minecraft:paper"),
                    Ing.item(new ItemStack(Items.PAPER), "minecraft:paper"),
                    Ing.item(new ItemStack(Items.PAPER), "minecraft:paper"),
                    Ing.ore("#c:dyes/white", new String[]{"dyeWhite"}, new ItemStack[]{new ItemStack(Items.DYE, 1, 15)}),
                    Ing.ore("#c:gems/diamond", new String[]{"gemDiamond"}, new ItemStack[]{new ItemStack(Items.DIAMOND)})
                    )),
            new Entry("white_maid_bed", 0.2f, "white_maid_bed", "minecraft:item",
                    List.of(
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 0), "minecraft:white_wool"),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)})
                    )),
            new Entry("wireless_io", 0.2f, "wireless_io", "minecraft:item",
                    List.of(
                    Ing.ore("#c:ender_pearls", new String[]{"enderpearl"}, new ItemStack[]{new ItemStack(Items.ENDER_PEARL)}),
                    Ing.ore("#c:chests/wooden", new String[]{"chestWood"}, new ItemStack[]{new ItemStack(Blocks.CHEST)}),
                    Ing.item(new ItemStack(Blocks.HOPPER), "minecraft:hopper")
                    )),
            new Entry("yellow_maid_bed", 0.2f, "yellow_maid_bed", "minecraft:item",
                    List.of(
                    Ing.item(new ItemStack(Blocks.WOOL, 1, 4), "minecraft:yellow_wool"),
                    Ing.ore("#minecraft:planks", new String[]{"plankWood"}, new ItemStack[]{new ItemStack(Blocks.PLANKS, 1, 32767)})
                    ))

    );

    private AltarRecipes() {}
}
