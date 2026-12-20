package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.entity.projectile.EntityThrowPowerPoint;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.SoundCategory;
import net.minecraft.world.World;

/**
 * <b>P 点 —— 对齐 26.1 {@code item/ItemPowerPoint}</b>。
 *
 * <p>上游右键 {@code use()} 投掷 {@code EntityThrowPowerPoint}（经验瓶一样抛出，
 * 落地炸成一把 P 点），并播 {@code EXPERIENCE_BOTTLE_THROW} 音效。旧版退化成
 * 「右键直接给 0.5 点 P」占位符，本版恢复真实投掷语义。
 *
 * <p>投出去的飞行物用 {@code power_point} 物品图标渲染（红"P"），落地才散成
 * 发光小点——玩家能明确看到"砸出来"的过程，而不是凭空加数值。
 */
public final class ItemPowerPoint extends Item {

    /** 与上游 shootFromRotation(pitch, yaw, -20F, 0.7F, 1.0F) 对齐。 */
    private static final float PITCH_OFFSET = -20.0F;
    private static final float VELOCITY = 0.7F;
    private static final float SPREAD = 1.0F;

    @Override
    public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
        ItemStack stack = player.getHeldItem(hand);
        if (!world.isRemote) {
            EntityThrowPowerPoint thrown = new EntityThrowPowerPoint(world, player);
            // 1.12.2 EntityThrowable.shoot(shooter, pitch, yaw, pitchOffset, velocity, spread)
            thrown.shoot(player, player.rotationPitch, player.rotationYaw,
                    PITCH_OFFSET, VELOCITY, SPREAD);
            world.spawnEntity(thrown);
            if (!player.capabilities.isCreativeMode) {
                stack.shrink(1);
            }
        }
        float pitch = 0.4F / (player.getRNG().nextFloat() * 0.4F + 0.8F);
        world.playSound(null, player.posX, player.posY, player.posZ,
                net.minecraft.init.SoundEvents.ENTITY_EXPERIENCE_BOTTLE_THROW,
                SoundCategory.PLAYERS, 0.5F, pitch);
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }
}
