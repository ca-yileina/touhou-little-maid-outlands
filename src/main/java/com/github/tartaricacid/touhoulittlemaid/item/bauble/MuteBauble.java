package com.github.tartaricacid.touhoulittlemaid.item.bauble;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.item.ItemStack;

/**
 * <b>静音护符</b> —— 对齐 26.1 {@code item/bauble/MuteBauble}。
 * 上游用 {@code MaidPlaySoundEvent} 在事件优先级 HIGH 处取消；
 * 1.12.2 没有该事件，改为在 {@code EntityMaid#playMaidSound} 入口查饰品栏，
 * 语义完全一致：装备后女仆一条语音都不发。
 *
 * @upstream 26.1 item/bauble/MuteBauble
 * @parity EQUIVALENT —— 事件拦截改为调用点拦截
 */
public final class MuteBauble extends AbstractBauble {
    @Override
    public boolean mutes(EntityMaid maid, ItemStack bauble) { return true; }
}
