package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityFairy;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

/**
 * <b>妖精生成蛋</b> —— 对齐 26.1 {@code fairy_spawn_egg}（唯一此前未注册的物品）。
 *
 * <p>右键生成一只 {@link EntityFairy}；对齐 1.12.2 原版刷怪蛋的放置语义：
 * 在命中方块的上方生成、蛋消耗（创造模式不消耗）。只对服务端生效。
 */
public final class ItemFairySpawnEgg extends Item {

    @Override
    public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
        ItemStack stack = player.getHeldItem(hand);
        if (!world.isRemote) {
            EntityFairy fairy = new EntityFairy(world);
            // 对齐原版 ItemSpawnEgg：在玩家视线前方略上方生成
            net.minecraft.util.math.Vec3d look = player.getLookVec();
            fairy.setLocationAndAngles(
                    player.posX + look.x * 2.0D,
                    player.posY + 0.5D,
                    player.posZ + look.z * 2.0D,
                    player.rotationYaw, 0.0F);
            fairy.onInitialSpawn(world.getDifficultyForLocation(new BlockPos(fairy)), null);
            world.spawnEntity(fairy);
            player.sendStatusMessage(new TextComponentTranslation(
                    "message.touhou_little_maid.fairy_spawn_egg.spawned"), true);
            if (!player.capabilities.isCreativeMode) stack.shrink(1);
        }
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }
}
