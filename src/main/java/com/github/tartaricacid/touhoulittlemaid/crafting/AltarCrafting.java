package com.github.tartaricacid.touhoulittlemaid.crafting;

import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.OreDictionary;

import java.util.ArrayList;
import java.util.List;

/**
 * <b>祭坛合成匹配</b>—— 对齐 26.1 {@code AltarRecipe#matches}。
 *
 * <p>上游用 {@code RecipeMatcher.findMatches(nonEmptyItems, ingredients)} 做
 * 「无序 + 每种材料只能用一次」的完美匹配，本质是一个二分图匹配问题。
 * 这里直接写成回溯：6 个材料、45 条配方，最坏 6! = 720 次比较，
 * 一次右键只跑一遍，不值得为了复杂度换成匈牙利算法。
 *
 * <p>数量必须<b>恰好相等</b>（多放一件不匹配），这一点和上游一致 ——
 * 否则「6 个原料 + 1 个杂项」也能合成，等于白送。
 */
public final class AltarCrafting {

    private AltarCrafting() {}

    /**
     * @param slots 祭坛 6 个槽位的当前内容（可以含空栈）
     * @return 命中的配方；没有则 {@code null}
     */
    public static AltarRecipes.Entry match(ItemStack[] slots) {
        List<ItemStack> present = new ArrayList<>(slots.length);
        for (ItemStack stack : slots) {
            if (stack != null && !stack.isEmpty()) {
                present.add(stack);
            }
        }
        if (present.isEmpty()) {
            return null;
        }

        for (AltarRecipes.Entry entry : AltarRecipes.ALL) {
            if (entry.ingredients().size() != present.size()) {
                continue;
            }
            if (perfectMatch(entry.ingredients(), present, new boolean[present.size()], 0)) {
                return entry;
            }
        }
        return null;
    }

    private static boolean perfectMatch(List<AltarRecipes.Ing> ingredients,
                                        List<ItemStack> present, boolean[] used, int index) {
        if (index == ingredients.size()) {
            return true;
        }
        AltarRecipes.Ing ing = ingredients.get(index);
        for (int i = 0; i < present.size(); i++) {
            if (used[i] || !accepts(ing, present.get(i))) {
                continue;
            }
            used[i] = true;
            if (perfectMatch(ingredients, present, used, index + 1)) {
                return true;
            }
            used[i] = false;  // 回溯：这一件让给后面的材料再试
        }
        return false;
    }

    /**
     * r48：当前已放的材料是否<b>仍有可能</b>凑成某条配方（允许继续补放其它件）。
     *
     * <p>用途：配方并不全是 6 件（床/耳塞/布料是 2 件、wireless_io 是 3 件）。
     * 玩家只放了 1~5 件且某件根本不参与任何配方时，此前要到放满 6 件才会收到
     * 「不匹配」提示；这里提前判断「现有材料 + 任意补充都不可能匹配」，用于
     * 给出及时反馈。
     */
    public static boolean canStillComplete(ItemStack[] slots) {
        List<ItemStack> present = new ArrayList<>(slots.length);
        for (ItemStack stack : slots) {
            if (stack != null && !stack.isEmpty()) {
                present.add(stack);
            }
        }
        if (present.isEmpty()) {
            return true;
        }
        for (AltarRecipes.Entry entry : AltarRecipes.ALL) {
            if (entry.ingredients().size() < present.size()) {
                continue;
            }
            if (fitsAsSubset(entry.ingredients(), present, new boolean[entry.ingredients().size()],
                    0)) {
                return true;
            }
        }
        return false;
    }

    private static boolean fitsAsSubset(List<AltarRecipes.Ing> ingredients,
                                        List<ItemStack> present, boolean[] usedIng, int index) {
        if (index == present.size()) {
            return true;
        }
        ItemStack stack = present.get(index);
        for (int i = 0; i < ingredients.size(); i++) {
            if (usedIng[i] || !accepts(ingredients.get(i), stack)) {
                continue;
            }
            usedIng[i] = true;
            if (fitsAsSubset(ingredients, present, usedIng, index + 1)) {
                return true;
            }
            usedIng[i] = false;
        }
        return false;
    }

    private static boolean accepts(AltarRecipes.Ing ing, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        // 1) 先试 OreDictionary：能认其它模组的等价物（通用木板、通用钢锭……）
        for (String ore : ing.ores()) {
            if (!OreDictionary.getOres(ore).isEmpty()
                    && OreDictionary.containsMatch(false, OreDictionary.getOres(ore), stack)) {
                return true;
            }
        }
        // 2) 再试具体物品兜底。
        //    1.12.2 里 carpet / glassPane / listAllfish* 的 ore 条目是空的，
        //    没有这一步，对应配方会「存在但永远合不出来」。
        for (ItemStack fallback : ing.fallbacks()) {
            if (sameItem(fallback, stack)) {
                return true;
            }
        }
        return false;
    }

    private static boolean sameItem(ItemStack want, ItemStack actual) {
        if (want.isEmpty() || actual.isEmpty() || want.getItem() != actual.getItem()) {
            return false;
        }
        int wantMeta = want.getMetadata();
        return wantMeta == OreDictionary.WILDCARD_VALUE || wantMeta == actual.getMetadata();
    }

    /**
     * <b>材料覆盖率自检</b>：返回所有「一个 1.12.2 物品都匹配不到」的材料标签。
     *
     * <p>存在的意义：OreDictionary 里只要有一个名字拼错（比如写成 {@code ingotIron}
     * 之外的名字），那条配方就<b>永远合不出来</b>，而且没有任何报错。这个自检在
     * 服务端启动时跑一次，把死配方点名，避免「配方在但做不出来」这种沉默故障。
     */
    public static List<String> deadIngredients() {
        List<String> dead = new ArrayList<>();
        for (AltarRecipes.Entry entry : AltarRecipes.ALL) {
            for (AltarRecipes.Ing ing : entry.ingredients()) {
                boolean hasOre = false;
                for (String ore : ing.ores()) {
                    if (!OreDictionary.getOres(ore).isEmpty()) {
                        hasOre = true;
                        break;
                    }
                }
                boolean hasFallback = false;
                for (ItemStack stack : ing.fallbacks()) {
                    if (!stack.isEmpty()) {
                        hasFallback = true;
                        break;
                    }
                }
                if (!hasOre && !hasFallback) {
                    dead.add(entry.id() + ":" + ing.label() + "（ore 为空且无兜底物品）");
                }
            }
        }
        return dead;
    }
}
