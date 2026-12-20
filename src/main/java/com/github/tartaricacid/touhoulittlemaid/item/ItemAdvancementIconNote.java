package com.github.tartaricacid.touhoulittlemaid.item;

import net.minecraft.client.resources.I18n;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.List;

/**
 * <b>成就 / 展示图标</b> —— 对齐 26.1 {@code item/ItemAdvancementIcon}。
 *
 * <p>这 9 个 id（{@code change_*_model} / {@code maid_100_healthy} /
 * {@code kill_*} / {@code all_netherite_equipment} / {@code tacz_gun_icon}）
 * 在上游是 advancement 的显示图标：{@code ItemAdvancementIcon} 只在成就界面
 * 显示，{@code InitCreativeTabs} 不收录，<b>玩家拿不到</b>。本工程保留 Item
 * 注册只为兼容旧存档 / 成就图标载体，并由 {@code MaidItems.configure} 跳过
 * 创造页签；这里补上上游本就有的 tooltip 描述。
 *
 * <p>注意 {@code chair_show} <b>不属于</b>这一类：它是有配方、在创造栏、
 * 手持能显示坐垫碰撞箱的真实功能物品，见 {@link ItemChairShow}。
 */
public final class ItemAdvancementIconNote extends Item {

    public ItemAdvancementIconNote() {
        this.setMaxStackSize(1);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, World world, List<String> tooltip, ITooltipFlag flag) {
        tooltip.add(TextFormatting.GRAY
                + I18n.format("tooltips.touhou_little_maid.advancement_icon.desc"));
    }
}
