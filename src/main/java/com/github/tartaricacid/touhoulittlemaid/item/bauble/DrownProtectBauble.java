package com.github.tartaricacid.touhoulittlemaid.item.bauble;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.item.ItemStack;
import net.minecraft.util.DamageSource;

/**
 * <b>防溺护符</b> —— 对齐 26.1 {@code item/bauble/DrownProtectBauble}。
 * 上游补满空气值并生成气泡粒子；1.12.2 用 {@code setAir(300)} 等价。
 *
 * @upstream 26.1 item/bauble/DrownProtectBauble
 * @parity EQUIVALENT —— 气泡粒子省略，补满空气语义一致
 */
public final class DrownProtectBauble extends AbstractBauble {
    @Override
    public boolean onInjured(EntityMaid maid, ItemStack bauble, DamageSource source, float damage) {
        if (source != DamageSource.DROWN) return false;
        consume(maid, bauble);
        maid.setAir(300);
        return true;
    }
}
