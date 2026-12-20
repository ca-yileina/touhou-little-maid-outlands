package com.github.tartaricacid.touhoulittlemaid.item.bauble;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.item.ItemStack;
import net.minecraft.util.DamageSource;

/**
 * <b>防摔护符</b> —— 对齐 26.1 {@code item/bauble/FallProtectBauble}。
 *
 * @upstream 26.1 item/bauble/FallProtectBauble
 * @parity FULL —— {@code DamageSource.FALL} 常量判定，语义一致
 */
public final class FallProtectBauble extends AbstractBauble {
    @Override
    public boolean onInjured(EntityMaid maid, ItemStack bauble, DamageSource source, float damage) {
        if (source != DamageSource.FALL) return false;
        consume(maid, bauble);
        return true;
    }
}
