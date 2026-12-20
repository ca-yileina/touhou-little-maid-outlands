package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

/**
 * <b>第一个真正有交互行为的物品</b>：右键生成一只已驯服、归属于玩家的
 * {@link EntityMaid}。对应 26.1 的 {@code maid_spawn_egg}。
 *
 * <p>26.1 靠 {@code DeferredRegister} + {@code EntityType.Builder} + 原版刷怪蛋机制；
 * 1.12.2 没有通用刷怪蛋注册表，这里按 1.12.2 的
 * {@code Item#onItemRightClick(World, EntityPlayer, EnumHand)} 契约手写生成逻辑，
 * 只在服务端 ({@code !world.isRemote}) 生成实体，避免客户端/服务端双份。
 *
 * <p>这是「玩法语义照抄上游、平台契约按 1.12.2 重写」的一个最小可运行样例：
 * 生成 → 设主人 UUID → 设驯服 → 写入世界 → 反馈玩家 → 消耗物品。
 */
public final class ItemMaidSpawnEgg extends Item {

    @Override
    public ActionResult<ItemStack> onItemRightClick(World worldIn, EntityPlayer playerIn, EnumHand handIn) {
        ItemStack stack = playerIn.getHeldItem(handIn);
        if (stack.isEmpty()) return new ActionResult<>(EnumActionResult.PASS, stack);

        if (!worldIn.isRemote) {
            var maid = EntityMaid.createTamed(worldIn, playerIn);
            maid.setLocationAndAngles(playerIn.posX, playerIn.posY, playerIn.posZ,
                    playerIn.rotationYaw, 0.0F);
            maid.setRestrictCenter(maid.getPosition());
            worldIn.spawnEntity(maid);
            playerIn.sendStatusMessage(
                    new TextComponentTranslation(
                            "message.touhou_little_maid.maid_spawn_egg.summoned"), true);
            if (!playerIn.isCreative()) stack.shrink(1);
        }
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }
}
