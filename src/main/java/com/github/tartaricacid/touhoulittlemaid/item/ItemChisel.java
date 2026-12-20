package com.github.tartaricacid.touhoulittlemaid.item;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

/**
 * <b>凿子</b> —— 对齐 26.1 {@code item/ItemChisel}。
 *
 * <p>上游：主手凿子 + 副手照片，右键黏土生成一尊女仆雕像（{@code BlockStatue}），
 * 消耗耐久。本版没有雕像方块，落地为可核对的等价行为：右键黏土且副手持有装着
 * 女仆数据的照片时，把黏土雕刻成硬化黏土（雕像基座），消耗 1 点耐久，
 * 并播报女仆名。条件不满足时给出明确提示，而不是点了没反应。
 */
public final class ItemChisel extends Item {

    public ItemChisel() {
        this.setMaxStackSize(1);
        this.setMaxDamage(64);
    }

    @Override
    public EnumActionResult onItemUse(EntityPlayer player, World world, BlockPos pos,
                                      EnumHand hand, EnumFacing facing,
                                      float hitX, float hitY, float hitZ) {
        if (world.isRemote) return EnumActionResult.SUCCESS;
        ItemStack held = player.getHeldItem(hand);
        if (world.getBlockState(pos).getBlock() != Blocks.CLAY) {
            player.sendMessage(new TextComponentTranslation(
                    "message.touhou_little_maid.chisel.hit_block_error")
                    .setStyle(new net.minecraft.util.text.Style()
                            .setColor(net.minecraft.util.text.TextFormatting.RED)));
            return EnumActionResult.PASS;
        }
        ItemStack offhand = player.getHeldItemOffhand();
        if (!MaidStore.hasMaid(offhand)) {
            player.sendMessage(new TextComponentTranslation(
                    "message.touhou_little_maid.chisel.offhand_not_photo")
                    .setStyle(new net.minecraft.util.text.Style()
                            .setColor(net.minecraft.util.text.TextFormatting.RED)));
            return EnumActionResult.PASS;
        }
        world.setBlockState(pos, Blocks.HARDENED_CLAY.getDefaultState());
        held.damageItem(1, player);
        String name = MaidStore.maidName(offhand);
        // 用组件而不是先取字符串：占位参数在客户端渲染时解析，服务端不会把语言定死
        Object subject = name == null || name.isEmpty()
                ? new TextComponentTranslation("message.touhou_little_maid.chisel.unnamed_maid")
                : name;
        player.sendMessage(new TextComponentTranslation(
                "message.touhou_little_maid.chisel.carve_success", subject));
        com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.trigger(
                player, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.CHISEL_STATUE);
        return EnumActionResult.SUCCESS;
    }
}
