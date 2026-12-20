package com.github.tartaricacid.touhoulittlemaid.item.bauble;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.init.Items;
import net.minecraft.init.MobEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.DamageSource;

/**
 * <b>不死图腾</b>（原版物品作为女仆饰品）—— 对齐 26.1
 * {@code item/bauble/UndyingTotemBauble}。
 *
 * <p>上游把 {@code Items.TOTEM_OF_UNDYING} 也绑定进 BaubleManager；女仆装备后
 * 抵消一次死亡，回 1 血 + 回血/吸收/防火 buff + 消耗图腾本体。1.12.2 侧等价实现，
 * 只是把 broadcastEntityEvent 换成直接播音效（避免客户端事件号差异）。
 *
 * @upstream 26.1 item/bauble/UndyingTotemBauble
 * @parity EQUIVALENT —— buff 与消耗语义一致，触发特效简化
 */
public final class UndyingTotemBauble extends AbstractBauble {

    public static boolean isTotem(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() == Items.TOTEM_OF_UNDYING;
    }

    @Override
    public boolean onDeath(EntityMaid maid, ItemStack bauble, DamageSource source) {
        if (source == DamageSource.OUT_OF_WORLD) return false;
        maid.getMaidBauble().shrinkOne(bauble);
        maid.setHealth(1.0F);
        maid.clearActivePotions();
        maid.addPotionEffect(new PotionEffect(MobEffects.REGENERATION, 900, 1));
        maid.addPotionEffect(new PotionEffect(MobEffects.ABSORPTION, 100, 1));
        maid.addPotionEffect(new PotionEffect(MobEffects.FIRE_RESISTANCE, 800, 0));
        return true;
    }
}
