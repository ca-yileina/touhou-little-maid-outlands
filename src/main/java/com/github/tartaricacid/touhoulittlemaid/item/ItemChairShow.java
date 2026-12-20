package com.github.tartaricacid.touhoulittlemaid.item;

import net.minecraft.client.resources.I18n;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import javax.annotation.Nullable;
import java.util.List;

/**
 * <b>坐垫检测尺</b> —— 对齐 26.1 {@code item/ItemChairShow}。
 *
 * <p>上游 {@code ItemChairShow} 是<b>有实际用途</b>的物品：主手拿着它时，
 * {@code EntityChairRenderer.canShowHitBox()} 返回 true，渲染器画出椅子的 AABB
 * 碰撞箱（方便玩家确认坐垫尺寸/摆位）。tooltip 原文：
 * "Hold this item and sneak to see the hit box of a chair"。
 *
 * <p>修复前本工程把它和 9 个成就图标一起归到 {@link ItemAdvancementIconNote}，
 * tooltip 变成 "no in-game use"、渲染器也没有对应钩子 —— 物品功能完全缺失。
 * 这里按上游语义恢复为独立功能物品，渲染钩子在 {@code client/RenderChair}。
 *
 * @upstream 26.1 item/ItemChairShow
 */
public final class ItemChairShow extends Item {

    public ItemChairShow() {
        this.setMaxStackSize(1);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, @Nullable World world, List<String> tooltip, ITooltipFlag flag) {
        tooltip.add(TextFormatting.GRAY
                + I18n.format("tooltips.touhou_little_maid.chair_show.desc"));
    }
}
