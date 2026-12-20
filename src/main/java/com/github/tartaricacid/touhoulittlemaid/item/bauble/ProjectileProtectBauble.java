package com.github.tartaricacid.touhoulittlemaid.item.bauble;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.item.ItemStack;
import net.minecraft.util.DamageSource;

/**
 * <b>弹射物护符</b> —— 对齐 26.1 {@code item/bauble/ProjectileProtectBauble}。
 *
 * @upstream 26.1 item/bauble/ProjectileProtectBauble
 * @parity FULL —— {@code DamageSource#isProjectile()} 语义一致
 */
public final class ProjectileProtectBauble extends AbstractBauble {
    @Override
    public boolean onInjured(EntityMaid maid, ItemStack bauble, DamageSource source, float damage) {
        if (!source.isProjectile()) return false;
        consume(maid, bauble);
        return true;
    }
}
