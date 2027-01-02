package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.inventory.MaidInventory;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.potion.PotionUtils;

import java.util.List;

/**
 * 缺氧时可饮用的水肺药水识别（仅普通饮用型 {@code Items.POTIONITEM}）。
 * 上游 26.1 还识别带 {@code WATER_BREATHING} 效果的食物；1.12.2 原版没有这种食物，故不做。
 */
public final class MaidBreathPolicy {

    private MaidBreathPolicy() {}

    public static boolean isWaterBreathingPotion(ItemStack stack) {
        if (stack == null || stack.isEmpty() || stack.getItem() != Items.POTIONITEM) return false;
        List<PotionEffect> effects = PotionUtils.getEffectsFromStack(stack);
        if (effects == null || effects.isEmpty()) return false;
        Potion waterBreathing = Potion.getPotionFromResourceLocation("water_breathing");
        if (waterBreathing == null) return false;
        for (PotionEffect effect : effects) {
            if (effect != null && effect.getPotion() == waterBreathing && effect.getDuration() > 0) {
                return true;
            }
        }
        return false;
    }

    public static int findPotionSlot(MaidInventory inventory) {
        if (inventory == null) return -1;
        for (int i = 0; i < inventory.getSizeInventory(); i++) {
            if (isWaterBreathingPotion(inventory.getStackInSlot(i))) return i;
        }
        return -1;
    }
}
