package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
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
 * <b>从者之铃</b> —— 对应 26.1 {@code servant_bell}。
 *
 * <p>上游语义：右键把铃铛<b>记录过的</b>那只女仆召回身边；记录数据存在
 * {@code DataComponent} 里（{@code SAKUYA_BELL_UUID_TAG}）。
 * 1.12.2 没有 DataComponent，用 {@link ItemStack#getTagCompound()} 承载同名
 * {@code MaidUUID} 键；没记录过时退化为「召回 32 格内所有自己的女仆」，
 * 这比直接失效更符合玩家直觉（第一次拿到铃铛就能用）。
 *
 * <p>传送落点取主人身边的随机偏移，避免多只女仆叠在同一格互相挤压。
 */
public final class ItemServantBell extends Item {

    /** 搜索半径（格）。 */
    public static final double SEARCH_RADIUS = 32.0D;

    /** 记录的女仆 UUID 键，对齐上游 {@code SAKUYA_BELL_UUID_TAG} 的语义。 */
    public static final String TAG_MAID_UUID = "MaidUUID";

    public ItemServantBell() {
        this.setMaxStackSize(1);
        this.setMaxDamage(0);
    }

    /** 主手右键自己的活女仆时绑定或改绑；空气使用只读记录。 */
    public void bind(EntityMaid maid, EntityPlayer player, ItemStack stack) {
        if (!maid.isEntityAlive() || !maid.isTamed() || !maid.isOwnedBy(player)) return;
        TlmNbt.rootForWrite(stack).setString(TAG_MAID_UUID, maid.getUniqueID().toString());
        player.sendStatusMessage(new TextComponentTranslation(
                "message.touhou_little_maid.servant_bell.bound", maid.getName()), true);
    }

    @Override
    public ActionResult<ItemStack> onItemRightClick(World worldIn, EntityPlayer playerIn, EnumHand handIn) {
        ItemStack stack = playerIn.getHeldItem(handIn);
        if (worldIn.isRemote) return new ActionResult<>(EnumActionResult.SUCCESS, stack);

        // 只有缺键才是未绑定。损坏的命名空间、空值和错类型都不能触发群召。
        var data = TlmNbt.rootForRead(stack);
        if (data == null && stack.hasTagCompound() && stack.getTagCompound().hasKey(TlmNbt.ROOT)) {
            playerIn.sendStatusMessage(new TextComponentTranslation(
                    "message.touhou_little_maid.servant_bell.corrupt"), true);
            return new ActionResult<>(EnumActionResult.FAIL, stack);
        }
        // 直接匹配标准 UUID 字符串，避免 UUID.fromString 接受缩写等损坏记录。
        String recordedUuid = data != null && data.hasKey(TAG_MAID_UUID) ? data.getString(TAG_MAID_UUID) : null;

        List<EntityMaid> maids = worldIn.getEntitiesWithinAABB(EntityMaid.class,
                new AxisAlignedBB(playerIn.posX - SEARCH_RADIUS, playerIn.posY - SEARCH_RADIUS,
                        playerIn.posZ - SEARCH_RADIUS, playerIn.posX + SEARCH_RADIUS,
                        playerIn.posY + SEARCH_RADIUS, playerIn.posZ + SEARCH_RADIUS));

        int recalled = 0;
        for (EntityMaid maid : maids) {
            if (!maid.isEntityAlive() || !maid.isTamed() || !maid.isOwnedBy(playerIn)) continue;
            if (recordedUuid != null && !recordedUuid.equalsIgnoreCase(maid.getUniqueID().toString())) continue;
            teleportNear(maid, playerIn);
            recalled++;
            if (recordedUuid != null) break;
        }

        if (recalled == 0) {
            playerIn.sendStatusMessage(new TextComponentTranslation(recordedUuid == null
                    ? "message.touhou_little_maid.servant_bell.none_nearby"
                    : "message.touhou_little_maid.servant_bell.bound_target_missing",
                    (int) SEARCH_RADIUS), true);
            return new ActionResult<>(EnumActionResult.FAIL, stack);
        }

        worldIn.playSound(null, playerIn.posX, playerIn.posY, playerIn.posZ,
                net.minecraft.init.SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP,
                net.minecraft.util.SoundCategory.PLAYERS, 0.8F, 1.4F);
        playerIn.sendStatusMessage(new TextComponentTranslation(
                "message.touhou_little_maid.servant_bell.recalled", recalled), true);
        MaidAchievements.trigger(playerIn, MaidAchievements.USE_SERVANT_BELL);
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }

    /**
     * 在主人身边 1.5 格内找一个可站立的位置。
     *
     * <p>build245：对齐上游 {@code ItemServantBell#teleportMaid:134-146}——传送前先
     * 关掉家模式（否则女仆会沿路走回岗位，召回等于没用）、若骑乘中则先下马
     * （否则 setPositionAndUpdate 的位置下一 tick 被载具覆盖）。
     */
    private static void teleportNear(EntityMaid maid, EntityPlayer owner) {
        maid.setHomeModeEnable(false);
        if (maid.isRiding()) maid.dismountRidingEntity();
        double angle = owner.getRNG().nextDouble() * Math.PI * 2.0D;
        double dx = Math.cos(angle) * 1.5D;
        double dz = Math.sin(angle) * 1.5D;
        maid.setPositionAndUpdate(owner.posX + dx, owner.posY, owner.posZ + dz);
        maid.getNavigator().clearPath();
        maid.fallDistance = 0.0F;
    }
}
