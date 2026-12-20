package com.github.tartaricacid.touhoulittlemaid.item;

import net.minecraft.block.BlockFire;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

/**
 * <b>灭火器</b> —— 对应 26.1 {@code extinguisher}。
 *
 * <p><b>与上游的差异，必须写清楚</b>：26.1 的灭火器<b>不让玩家直接用</b>，
 * {@code use()} 只回一句「player_cannot_use」，真正的灭火逻辑挂在
 * {@code ItemExtinguisher} 的女仆 Task 上（女仆拿它去灭附近火）。
 * 本工程女仆任务里还没有「灭火」这一项，如果照抄上游，这个物品就是
 * 一个右键只会弹提示的死物 —— 那正是「半成品」的来源。
 *
 * <p>所以这里做<b>玩家可用版</b>：右键扑灭半径内所有火焰，消耗 1 点耐久，
 * 耐久 128（与上游 {@code .durability(128)} 一致）。等女仆灭火任务补上后，
 * 只需在任务里复用 {@link #extinguish(World, BlockPos, int)} 即可，两边不冲突。
 */
public final class ItemExtinguisher extends Item {

    /** 扑灭半径。 */
    public static final int RADIUS = 4;
    /** 耐久，对齐上游 {@code .durability(128)}。 */
    public static final int DURABILITY = 128;

    public ItemExtinguisher() {
        this.setMaxStackSize(1);
        this.setMaxDamage(DURABILITY);
    }

    @Override
    public ActionResult<ItemStack> onItemRightClick(World worldIn, EntityPlayer playerIn, EnumHand handIn) {
        ItemStack stack = playerIn.getHeldItem(handIn);
        if (worldIn.isRemote) return new ActionResult<>(EnumActionResult.SUCCESS, stack);

        int removed = extinguish(worldIn, new BlockPos(playerIn.posX, playerIn.posY, playerIn.posZ), RADIUS);
        if (removed == 0) {
            playerIn.sendStatusMessage(new TextComponentTranslation(
                    "message.touhou_little_maid.extinguisher.no_fire"), true);
            return new ActionResult<>(EnumActionResult.PASS, stack);
        }

        worldIn.playSound(null, playerIn.posX, playerIn.posY, playerIn.posZ,
                net.minecraft.init.SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.PLAYERS, 1.0F, 1.0F);
        // 创造模式不消耗耐久，和原版工具一致
        if (!playerIn.capabilities.isCreativeMode) {
            stack.damageItem(1, playerIn);
        }
        playerIn.sendStatusMessage(new TextComponentTranslation(
                "message.touhou_little_maid.extinguisher.extinguished", removed), true);
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }

    /**
     * 扑灭以 {@code center} 为中心、半径 {@code radius} 的立方体内的火。
     * 返回被扑灭的方块数。立方体扫描而非球形，是因为火常成片贴地蔓延，
     * 球形会在脚边漏掉几格，观感上像「没灭干净」。
     */
    public static int extinguish(World world, BlockPos center, int radius) {
        int removed = 0;
        for (BlockPos pos : BlockPos.getAllInBox(
                center.add(-radius, -radius, -radius),
                center.add(radius, radius, radius))) {
            IBlockState state = world.getBlockState(pos);
            if (state.getBlock() != Blocks.FIRE && !(state.getBlock() instanceof BlockFire)) continue;
            world.setBlockToAir(pos);
            removed++;
        }
        return removed;
    }
}
