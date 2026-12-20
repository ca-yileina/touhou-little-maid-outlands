package com.github.tartaricacid.touhoulittlemaid.item.bauble;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.item.ItemStack;
import net.minecraft.util.DamageSource;

/**
 * <b>防爆护符</b> —— 对齐 26.1 {@code item/bauble/ExplosionProtectBauble}。
 * 上游判定 {@code source.is(DamageTypeTags.IS_EXPLOSION)}；1.12.2 用
 * {@link DamageSource#isExplosion()} 等价判断，消耗 1 点耐久并取消伤害。
 *
 * @upstream 26.1 item/bauble/ExplosionProtectBauble
 * @parity FULL —— 伤害类型判定换 1.12.2 API，语义一致
 */
public final class ExplosionProtectBauble extends AbstractBauble {
    @Override
    public boolean onInjured(EntityMaid maid, ItemStack bauble, DamageSource source, float damage) {
        if (!source.isExplosion()) return false;
        consume(maid, bauble);
        return true;
    }
}
