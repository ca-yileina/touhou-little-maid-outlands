package com.github.tartaricacid.touhoulittlemaid.crafting;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import com.github.tartaricacid.touhoulittlemaid.registry.MaidRegistries;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.item.crafting.Ingredient;
import net.minecraft.item.crafting.ShapedRecipes;
import net.minecraft.item.crafting.ShapelessRecipes;
import net.minecraft.util.NonNullList;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.registries.IForgeRegistry;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * <b>工作台配方</b> —— 对应上游 26.1.2 {@code data/touhou_little_maid/recipe/*.json}
 * 里的 12 条工作台配方。目录下第 13 个 {@code spawn_lightning_bolt.json} 的
 * {@code type} 是 {@code touhou_little_maid:altar}，属于祭坛配方，
 * 由 {@link AltarRecipes} 负责（v37 已补）。
 *
 * <p>26.1 用数据包 JSON + 标签（{@code #c:dyes/black}、{@code #minecraft:wool}）；
 * 1.12.2 没有标签配方，等价物是 {@link Ingredient#fromStacks(ItemStack...)}：
 * 把所有颜色的羊毛 / 木板 / 女仆床枚举成 ItemStack 数组，语义一致
 * （任意羊毛、任意木板、任意颜色床）。
 *
 * <p>之前这层完全没接：物品能拿命令给，却合成不出来，玩家实际拿不到。
 * 现在一次补齐 12 条，并打印注册数量便于真机核对。
 */
@Mod.EventBusSubscriber(modid = TouhouLittleMaid.MOD_ID)
public final class WorkbenchRecipes {

    /** 上游 7 色床颜色 → 染料 damage 值（1.12.2 ItemDye meta）。 */
    private static final String[] BED_COLORS =
            {"black", "blue", "green", "pink", "purple", "white", "yellow"};
    private static final int[] DYE_META = {0, 4, 2, 9, 5, 15, 11};

    private WorkbenchRecipes() {}

    @SubscribeEvent
    public static void onRecipeRegister(RegistryEvent.Register<IRecipe> event) {
        IForgeRegistry<IRecipe> reg = event.getRegistry();
        int n = 0;

        // ---- 1) 7 色女仆床染色：任意床 + 对应染料 → 目标色床 ----
        ItemStack[] anyBed = new ItemStack[BED_COLORS.length];
        for (int i = 0; i < BED_COLORS.length; i++) {
            anyBed[i] = item(BED_COLORS[i] + "_maid_bed");
        }
        for (int i = 0; i < BED_COLORS.length; i++) {
            String color = BED_COLORS[i];
            NonNullList<Ingredient> ing = NonNullList.create();
            ing.add(Ingredient.fromStacks(anyBed));
            ing.add(Ingredient.fromStacks(new ItemStack(Items.DYE, 1, DYE_META[i])));
            String id = color + "_maid_bed_from_dye";
            ShapelessRecipes r = new ShapelessRecipes(
                    TouhouLittleMaid.MOD_ID + ":" + id, item(color + "_maid_bed"), ing);
            reg.register(named(r, id));
            n++;
        }

        // ---- 2) 椅子 / 展示椅（有序） ----
        Ingredient wool = Ingredient.fromStacks(wools());
        Ingredient planks = Ingredient.fromStacks(planks());
        Ingredient iron = Ingredient.fromStacks(new ItemStack(Items.IRON_INGOT));
        Ingredient redstone = Ingredient.fromStacks(new ItemStack(Items.REDSTONE));

        Map<Character, Ingredient> chairKeys = new LinkedHashMap<>();
        chairKeys.put('W', wool);
        chairKeys.put('I', iron);
        chairKeys.put('P', planks);
        reg.register(named(new ShapedRecipes(TouhouLittleMaid.MOD_ID + ":chair", 3, 3,
                grid(new String[]{"   ", "WWW", "IPI"}, chairKeys), item("chair")), "chair"));
        n++;

        Map<Character, Ingredient> showKeys = new LinkedHashMap<>(chairKeys);
        showKeys.put('R', redstone);
        reg.register(named(new ShapedRecipes(TouhouLittleMaid.MOD_ID + ":chair_show", 3, 3,
                grid(new String[]{" R ", "WWW", "IPI"}, showKeys), item("chair_show")), "chair_show"));
        n++;

        // ---- 3) 两把御币（有序） ----
        Ingredient diamond = Ingredient.fromStacks(new ItemStack(Items.DIAMOND));
        Ingredient stick = Ingredient.fromStacks(new ItemStack(Items.STICK));
        Ingredient paper = Ingredient.fromStacks(new ItemStack(Items.PAPER));
        Map<Character, Ingredient> goheiKeys = new LinkedHashMap<>();
        goheiKeys.put('D', diamond);
        goheiKeys.put('S', stick);
        goheiKeys.put('P', paper);
        reg.register(named(new ShapedRecipes(TouhouLittleMaid.MOD_ID + ":hakurei_gohei", 3, 3,
                grid(new String[]{"  D", " SP", "S P"}, goheiKeys),
                new ItemStack(com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.HAKUREI_GOHEI)),
                "hakurei_gohei"));
        n++;
        reg.register(named(new ShapedRecipes(TouhouLittleMaid.MOD_ID + ":sanae_gohei", 3, 3,
                grid(new String[]{" PD", " SP", "S  "}, goheiKeys),
                new ItemStack(com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.SANAE_GOHEI)),
                "sanae_gohei"));
        n++;

        // ---- 4) 实体 ID 复制器（无序） ----
        NonNullList<Ingredient> copyIng = NonNullList.create();
        copyIng.add(Ingredient.fromStacks(new ItemStack(Items.LEATHER)));
        copyIng.add(Ingredient.fromStacks(new ItemStack(Items.PAPER)));
        ShapelessRecipes copy = new ShapelessRecipes(TouhouLittleMaid.MOD_ID + ":entity_id_copy",
                new ItemStack(com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.ENTITY_ID_COPY),
                copyIng);
        reg.register(named(copy, "entity_id_copy"));
        n++;

        TouhouLittleMaid.LOGGER.info("[TLM/crafting] 工作台配方注册完成: {} 条", n);
    }

    private static <T extends IRecipe> T named(T recipe, String id) {
        recipe.setRegistryName(new ResourceLocation(TouhouLittleMaid.MOD_ID, id));
        return recipe;
    }

    private static ItemStack item(String id) {
        // 1.12.2 没有 ForgeRegistries；直接在本 mod 的注册清单里按 id 找，
        // 避免依赖注册表查询时序（配方注册发生在物品注册之后，清单已就绪）。
        for (MaidRegistries.Entry<Item> e : MaidItems.entries()) {
            if (e.name().equals(id)) return new ItemStack(e.value());
        }
        return ItemStack.EMPTY;
    }

    /** 3x3 有序配方展开；空格 = Ingredient.EMPTY。 */
    private static NonNullList<Ingredient> grid(String[] pattern,
                                                Map<Character, Ingredient> keys) {
        NonNullList<Ingredient> out = NonNullList.withSize(9, Ingredient.EMPTY);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                char c = pattern[row].charAt(col);
                Ingredient ing = keys.get(c);
                out.set(row * 3 + col, ing == null ? Ingredient.EMPTY : ing);
            }
        }
        return out;
    }

    private static ItemStack[] wools() {
        ItemStack[] out = new ItemStack[16];
        for (int i = 0; i < 16; i++) out[i] = new ItemStack(Blocks.WOOL, 1, i);
        return out;
    }

    private static ItemStack[] planks() {
        ItemStack[] out = new ItemStack[6];
        for (int i = 0; i < 6; i++) out[i] = new ItemStack(Blocks.PLANKS, 1, i);
        return out;
    }
}
