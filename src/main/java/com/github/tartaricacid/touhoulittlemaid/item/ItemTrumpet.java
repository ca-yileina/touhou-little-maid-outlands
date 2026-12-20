package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

import java.util.List;

/**
 * <b>小号</b> —— 对应 26.1 {@code trumpet}。
 *
 * <p>上游是<b>蓄力物品</b>：{@code releaseUsing} 里判断 {@code timeLeft < 20} 就作废，
 * 也就是「按住满 1 秒才响」。1.12.2 用 {@code setMaxItemUseDuration(20)} +
 * {@code onItemUseFinish} 复刻同一手感：按住满 20 tick 自动触发，提前松手走
 * 父类取消，什么都不会发生。
 *
 * <p>效果：32 格内自己的女仆把「岗位中心」重设为玩家脚下 —— 上游同样是把女仆
 * 召唤到主人附近（{@code teleportToOwner}），差别在它同时会检索未加载区块里的
 * 女仆记录；本工程没有 {@code MaidWorldData}，只处理已加载实体。
 */
public final class ItemTrumpet extends Item {

    public static final int CHARGE_TICKS = 20;
    public static final double RANGE = 32.0D;

    public ItemTrumpet() {
        this.setMaxStackSize(1);
    }

    /** 1.12.2 的蓄力时长由 {@code getMaxItemUseDuration} 决定，没有 setter。 */
    @Override
    public int getMaxItemUseDuration(ItemStack stack) {
        return CHARGE_TICKS;
    }

    @Override
    public ActionResult<ItemStack> onItemRightClick(World worldIn, EntityPlayer playerIn, EnumHand handIn) {
        playerIn.setActiveHand(handIn);
        return new ActionResult<>(EnumActionResult.SUCCESS, playerIn.getHeldItem(handIn));
    }

    @Override
    public ItemStack onItemUseFinish(ItemStack stack, World worldIn, EntityLivingBase entityLiving) {
        if (entityLiving instanceof EntityPlayer player && !worldIn.isRemote) {
            List<EntityMaid> maids = worldIn.getEntitiesWithinAABB(EntityMaid.class,
                    new AxisAlignedBB(player.posX - RANGE, player.posY - RANGE, player.posZ - RANGE,
                            player.posX + RANGE, player.posY + RANGE, player.posZ + RANGE));

            int moved = 0;
            for (EntityMaid maid : maids) {
                if (maid.isDead || !maid.isOwnedBy(player)) continue;
                // 只挪岗位中心，不硬传送：女仆会自己走过来，观感比瞬移自然
                maid.setRestrictCenter(new net.minecraft.util.math.BlockPos(player.posX, player.posY, player.posZ));
                maid.getNavigator().clearPath();
                moved++;
            }

            worldIn.playSound(null, player.posX, player.posY, player.posZ,
                    net.minecraft.init.SoundEvents.BLOCK_NOTE_HARP,
                    net.minecraft.util.SoundCategory.PLAYERS, 1.0F, 1.0F);

            player.sendStatusMessage(new TextComponentTranslation(
                    moved == 0
                            ? "message.touhou_little_maid.trumpet.no_response"
                            : "message.touhou_little_maid.trumpet.responded", moved), true);
            if (moved > 0) MaidAchievements.trigger(player, MaidAchievements.USE_TRUMPET);
        }
        return stack;
    }
}
