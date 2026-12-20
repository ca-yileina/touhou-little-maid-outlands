package com.github.tartaricacid.touhoulittlemaid.item.bauble;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.util.DamageSource;

/**
 * <b>绀珠之药</b>（群青宝珠灵药）—— 对齐 26.1 {@code item/bauble/ExtraLifeBauble}。
 * 上游：非「绕过无敌」的致命伤 → 抵消死亡、回满血、消耗 1 点耐久、播放玻璃碎裂音。
 *
 * @upstream 26.1 item/bauble/ExtraLifeBauble
 * @parity FULL —— 伤害/回血/耐久语义一致
 */
public final class ExtraLifeBauble extends AbstractBauble {
    @Override
    public boolean onDeath(EntityMaid maid, ItemStack bauble, DamageSource source) {
        if (source == DamageSource.OUT_OF_WORLD) return false;
        if (!consume(maid, bauble)) return false;   // 耐久为 0 时不再生效
        maid.setHealth(maid.getMaxHealth());
        maid.playSound(SoundEvents.ENTITY_ITEM_BREAK, 1.0F, 1.0F);
        return true;
    }
}
