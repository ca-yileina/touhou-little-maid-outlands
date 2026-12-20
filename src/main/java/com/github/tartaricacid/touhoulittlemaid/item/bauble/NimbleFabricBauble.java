package com.github.tartaricacid.touhoulittlemaid.item.bauble;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.item.ItemStack;
import net.minecraft.util.DamageSource;

/**
 * <b>迅捷布</b> —— 对齐 26.1 {@code item/bauble/NimbleFabricBauble}。
 * 上游：弹射物伤害取消 + 消耗 1 耐久 + 最多 16 次随机瞬移。
 * 1.12.2 用 {@code Entity#attemptTeleport} 等价实现随机落点。
 *
 * @upstream 26.1 item/bauble/NimbleFabricBauble
 * @parity EQUIVALENT —— 瞬移改 attemptTeleport，重试次数与取消伤害一致
 */
public final class NimbleFabricBauble extends AbstractBauble {

    private static final int MAX_RETRY = 16;

    @Override
    public boolean onInjured(EntityMaid maid, ItemStack bauble, DamageSource source, float damage) {
        if (!source.isProjectile()) return false;
        consume(maid, bauble);
        for (int i = 0; i < MAX_RETRY; i++) {
            double dx = (maid.getRNG().nextDouble() - 0.5D) * 16.0D;
            double dz = (maid.getRNG().nextDouble() - 0.5D) * 16.0D;
            double y = maid.posY + (maid.getRNG().nextDouble() - 0.5D) * 4.0D;
            if (maid.attemptTeleport(maid.posX + dx, y, maid.posZ + dz)) break;
        }
        return true;
    }
}
