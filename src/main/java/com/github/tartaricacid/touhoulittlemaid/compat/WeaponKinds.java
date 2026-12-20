package com.github.tartaricacid.touhoulittlemaid.compat;

import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

/**
 * <b>可选武器类型识别</b>（build213）—— 仅通过物品 {@link ResourceLocation} 判定，
 * <b>不 import 任何外部 Mod 类</b>，因此在 SlashBlade / FFD / Wizardry 缺席时同样安全。
 *
 * <p>用途：把第三方武器映射到本模组动画资源里真实存在的后缀
 * （{@code hold_mainhand:crossbow / spear}、{@code swing:slashblade} 等）。
 * 所有判定都是纯字符串比较，无反射、无类初始化副作用。
 */
public final class WeaponKinds {

    private WeaponKinds() { }

    /** 弩：path 含 crossbow（FFD / futuremc 等通用）。 */
    public static boolean isCrossbow(ItemStack stack) {
        return pathContains(stack, "crossbow");
    }

    /** 三叉戟 / 长矛：path 含 trident 或 spear。 */
    public static boolean isSpear(ItemStack stack) {
        return pathContains(stack, "trident") || pathContains(stack, "spear");
    }

    /** 望远镜：path 含 spyglass（26.1 资源带 use:spyglass 动作）。 */
    public static boolean isSpyglass(ItemStack stack) {
        return pathContains(stack, "spyglass");
    }

    /** SlashBlade：命名空间为 flammpfeil.slashblade。 */
    public static boolean isSlashBlade(ItemStack stack) {
        ResourceLocation id = id(stack);
        return id != null && "flammpfeil.slashblade".equals(id.getNamespace())
                && id.getPath().startsWith("slashblade");
    }

    private static boolean pathContains(ItemStack stack, String token) {
        ResourceLocation id = id(stack);
        return id != null && id.getPath().contains(token);
    }

    private static ResourceLocation id(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        return stack.getItem().getRegistryName();
    }
}
