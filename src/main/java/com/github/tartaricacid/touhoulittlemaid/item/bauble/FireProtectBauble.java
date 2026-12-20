package com.github.tartaricacid.touhoulittlemaid.item.bauble;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.init.MobEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.DamageSource;

/**
 * <b>防火护符</b> —— 对齐 26.1 {@code item/bauble/FireProtectBauble}。
 * 上游：取消火焰伤害 + 15 秒防火 + 生成灭火剂实体；1.12.2 用
 * {@code addPotionEffect(FIRE_RESISTANCE, 300)} + {@code extinguish()} 等价。
 *
 * @upstream 26.1 item/bauble/FireProtectBauble
 * @parity EQUIVALENT —— 灭火剂实体改为直接 extinguish，效果一致
 */
public final class FireProtectBauble extends AbstractBauble {
    @Override
    public boolean onInjured(EntityMaid maid, ItemStack bauble, DamageSource source, float damage) {
        if (!source.isFireDamage()) return false;
        consume(maid, bauble);
        maid.extinguish();
        maid.addPotionEffect(new PotionEffect(MobEffects.FIRE_RESISTANCE, 300));
        return true;
    }
}
