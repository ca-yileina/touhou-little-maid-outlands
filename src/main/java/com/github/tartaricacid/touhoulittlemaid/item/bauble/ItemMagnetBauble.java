package com.github.tartaricacid.touhoulittlemaid.item.bauble;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.task.MaidItemPickup;
import net.minecraft.item.ItemStack;

/**
 * <b>物品磁铁</b> —— 对齐 26.1 {@code item/bauble/ItemMagnetBauble}。
 * 上游每 3 秒（60 tick）把半径 6 格内的掉落物 / 经验球 / P 点 / 箭矢收进女仆背包。
 *
 * <p><b>补齐四类</b>：旧实现只手写了 ItemEntity 一种，理由注释称「经验球 / P 点 /
 * 箭矢系统未移植」。但 {@link MaidItemPickup#absorbNearby} 早已实现全部四类
 * （absorbItems / absorbXp / absorbArrows / absorbPowerPoints），女仆拾取任务天天在用。
 * 该理由已过时——直接复用 absorbNearby 即对齐全覆盖，且与上游 handlePickup 同构。
 * 同时补上上游的 {@code isPickup} 开关门控：磁铁与主动拾取共享同一个开关，
 * 玩家关掉拾取后磁铁也不该继续吸。
 *
 * @upstream 26.1 item/bauble/ItemMagnetBauble
 * @parity FULL —— 四类目标 + isPickup 门控，对齐上游 handlePickup
 */
public final class ItemMagnetBauble extends AbstractBauble {

    private static final int DELAY = 3 * 20;
    private static final double RANGE = 6.0D;

    @Override
    public void onTick(EntityMaid maid, ItemStack bauble) {
        if (maid.ticksExisted % DELAY != 0) return;
        if (maid.isDead || !maid.isTamed()) return;
        // 对齐上游 handlePickup：磁铁受拾取开关控制；关掉拾取后不再吸。
        if (!maid.isPickup()) return;

        // 复用拾取任务的统一入口，一次覆盖掉落物 / 经验球 / P 点 / 箭矢四类，
        // 与上游 pickupItem + pickupXPOrb + pickupPowerPoint + pickupArrow 同构。
        MaidItemPickup.absorbNearby(maid, RANGE);
    }
}
