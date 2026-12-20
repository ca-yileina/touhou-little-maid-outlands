package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.EnumRarity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.List;

/**
 * <b>替身地藏</b> —— 对应 26.1 {@code ItemSubstituteJizo}。
 *
 * <p>对自己的女仆右键 → 设为无敌（免一切伤害），消耗 1 个。上游用
 * {@code maid.setSyncInvulnerable(true)}（一个同步布尔），本版在
 * {@link EntityMaid} 加等价的 {@code INVULNERABLE} 数据参数 + NBT 持久化 +
 * {@code attackEntityFrom} 拦截，语义一致。
 *
 * <p>上游 {@code interactLivingEntity} 结算；1.12.2 走项目验证过的
 * {@code EntityMaid#applyHeldItem} 分派（{@code interactLivingEntity} 不透传）。
 *
 * <p>EPIC 稀有度 + 恒附魔光效，对齐上游 {@code Rarity.EPIC} / {@code isFoil}。
 */
public final class ItemSubstituteJizo extends Item {

    public ItemSubstituteJizo() {
        this.setMaxStackSize(1);
    }

    /**
     * 对女仆施加无敌。供 {@code EntityMaid#applyHeldItem} 调用。仅服务端。
     *
     * @return 是否已消费这次交互（重复给同一只女仆时返回 true 但不消耗，避免空点浪费）
     */
    public boolean apply(EntityMaid maid, EntityPlayer player, ItemStack held) {
        if (maid == null || maid.world.isRemote || !maid.isOwnedBy(player)) return false;
        if (maid.isMaidInvulnerable()) {
            player.sendStatusMessage(new TextComponentTranslation(
                    "message.touhou_little_maid.substitute_jizo.already_invulnerable"), true);
            return true;
        }
        maid.setMaidInvulnerable(true);
        if (!player.capabilities.isCreativeMode) held.shrink(1);
        maid.playMaidSound(com.github.tartaricacid.touhoulittlemaid.sound.MaidSounds.AI_TAMED);
        player.sendStatusMessage(new TextComponentTranslation(
                "message.touhou_little_maid.substitute_jizo.protected"), true);
        return true;
    }

    @Override
    public EnumRarity getRarity(ItemStack stack) {
        return EnumRarity.EPIC;
    }

    @Override
    public boolean hasEffect(ItemStack stack) {
        return true;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, World worldIn, List<String> tooltip,
                               net.minecraft.client.util.ITooltipFlag flagIn) {
        tooltip.add(TextFormatting.GRAY + net.minecraft.client.resources.I18n.format(
                "tooltips.touhou_little_maid.substitute_jizo.desc"));
    }
}
