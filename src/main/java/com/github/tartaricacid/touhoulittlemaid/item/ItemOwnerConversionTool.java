package com.github.tartaricacid.touhoulittlemaid.item;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.util.text.TextComponentTranslation;

/**
 * <b>主人转换工具</b> —— 对应 26.1 {@code owner_conversion_tool}。
 *
 * <p>上游用途：把一只女仆的所有权转给当前玩家（服务器里帮别人找回女仆、
 * 或从别的玩家手里接手）。1.12.2 的所有权是 {@code EntityTameable} 自带的
 * {@code OwnerUUID}，改写即可，不需要额外数据。
 *
 * <p>同样只在 {@code EntityMaid#processInteract} 里结算 —— 理由与好感度工具一致：
 * 1.12.2 的物品回调拿不到目标实体。
 */
public final class ItemOwnerConversionTool extends Item {

    public ItemOwnerConversionTool() {
        this.setMaxStackSize(1);
        // 消耗品：转一次就消失，避免被拿来抢夺他人女仆
        this.setMaxDamage(1);
    }

    /**
     * 把女仆转给 {@code player}。返回是否成功。
     *
     * <p>v120 修复：此前本方法挂在 {@code EntityMaid.applyHeldItem} 里，而那里的调用
     * 被 {@code isOwnedBy(player)} 门控挡住 —— 本工具的用途恰恰是转「无主 / 别人的」
     * 女仆，于是永远不会被执行，成为「做了但压根没效果」的空壳。现已移到
     * {@code processInteract} 中绕过该门控。
     *
     * <p>转换规则：无主女仆任何模式都可接手（主要使用场景）；他主女仆需创造模式
     * （防玩家间抢夺，保留了本地既有的安全设计）；已经是自己的则提示无需转换。
     */
    public boolean convert(net.minecraft.entity.passive.EntityTameable maid, EntityPlayer player) {
        if (maid.world.isRemote) return false;

        boolean hasOwner = maid.getOwnerId() != null;
        boolean alreadyMine = maid.isOwner(player);
        if (alreadyMine) {
            player.sendStatusMessage(new TextComponentTranslation(
                    "message.touhou_little_maid.owner_conversion_tool.already_owned"), true);
            return false;
        }
        // 他主女仆需创造模式，避免普通模式下抢夺他人女仆；无主女仆不受此限。
        if (hasOwner && !player.capabilities.isCreativeMode) {
            player.sendStatusMessage(new TextComponentTranslation(
                    "message.touhou_little_maid.owner_conversion_tool.owned_by_other"), true);
            return false;
        }

        maid.setOwnerId(player.getUniqueID());
        maid.setTamed(true);
        player.sendStatusMessage(new TextComponentTranslation(
                "message.touhou_little_maid.owner_conversion_tool.converted"), true);
        return true;
    }
}
