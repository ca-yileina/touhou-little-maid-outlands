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
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

/**
 * <b>小号</b> —— 对应 26.1 {@code trumpet}。
 *
 * <p>上游是<b>蓄力物品</b>：{@code releaseUsing} 里判断 {@code timeLeft < 20} 就作废，
 * 也就是「按住满 1 秒才响」。1.12.2 用 {@code setMaxItemUseDuration(20)} +
 * {@code onItemUseFinish} 复刻同一手感：按住满 20 tick 自动触发，提前松手走
 * 父类取消，什么都不会发生。
 *
 * <p>效果（r59 对齐上游）：当前维度内所有自己名下的存活女仆瞬移到玩家附近安全落点，
 * 关闭其家模式并脱离骑乘；加 200 tick（10 秒）冷却。档案中未加载/其他维度的女仆不跨维度传送，
 * 仅通过 {@code MaidWorldData} 查询后提示数量。
 */
public final class ItemTrumpet extends Item {

    public static final int CHARGE_TICKS = 20;
    public static final int COOLDOWN_TICKS =
            com.github.tartaricacid.touhoulittlemaid.playbook.TrumpetPolicy.COOLDOWN_TICKS;
    /** 保留常量供旧外部引用。 */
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
        if (playerIn.getCooldownTracker().hasCooldown(this)) {
            return new ActionResult<>(EnumActionResult.FAIL, playerIn.getHeldItem(handIn));
        }
        playerIn.setActiveHand(handIn);
        return new ActionResult<>(EnumActionResult.SUCCESS, playerIn.getHeldItem(handIn));
    }

    @Override
    public ItemStack onItemUseFinish(ItemStack stack, World worldIn, EntityLivingBase entityLiving) {
        if (entityLiving instanceof EntityPlayer player && !worldIn.isRemote) {
            if (player.getCooldownTracker().hasCooldown(this)) return stack;

            net.minecraft.util.math.BlockPos playerPos = player.getPosition();
            java.util.Set<Long> usedSpots = new java.util.HashSet<>();
            int moved = 0;
            // 遍历当前已加载女仆（先快照，防止传送过程中列表变动）
            for (net.minecraft.entity.Entity entity : new java.util.ArrayList<>(worldIn.loadedEntityList)) {
                if (!(entity instanceof EntityMaid maid) || maid.isDead || !maid.isOwnedBy(player)) continue;
                maid.setHomeModeEnable(false);
                if (maid.isRiding()) {
                    net.minecraft.entity.Entity riding = maid.getRidingEntity();
                    maid.dismountRidingEntity();
                    if (riding instanceof com.github.tartaricacid.touhoulittlemaid.entity.EntitySit sit
                            && com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPicnicSeating.isPicnicSit(sit)) {
                        com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPicnicSeating.releaseAndDismount(maid, sit, null);
                    }
                }
                net.minecraft.util.math.BlockPos spot =
                        com.github.tartaricacid.touhoulittlemaid.entity.ai.TeleportSafety
                                .findTrumpetSpot(worldIn, playerPos, usedSpots);
                if (spot != null) {
                    maid.getNavigator().clearPath();
                    maid.setPositionAndUpdate(spot.getX() + 0.5D, spot.getY(), spot.getZ() + 0.5D);
                    maid.setRestrictCenter(new net.minecraft.util.math.BlockPos(player.posX, player.posY, player.posZ));
                    moved++;
                }
            }

            player.getCooldownTracker().setCooldown(this, COOLDOWN_TICKS);
            worldIn.playSound(null, player.posX, player.posY, player.posZ,
                    net.minecraft.init.SoundEvents.BLOCK_NOTE_HARP,
                    net.minecraft.util.SoundCategory.PLAYERS, 1.0F, 1.0F);

            player.sendStatusMessage(new TextComponentTranslation(
                    moved == 0
                            ? "message.touhou_little_maid.trumpet.no_response"
                            : "message.touhou_little_maid.trumpet.responded", moved), true);
            int unloaded = countUnloadedForPlayer(worldIn, player);
            if (unloaded > 0) {
                player.sendMessage(new TextComponentTranslation(
                        "message.touhou_little_maid.trumpet.unloaded_maid", unloaded));
            }
            MaidAchievements.trigger(player, MaidAchievements.USE_TRUMPET);
        }
        return stack;
    }

    /** 统计档案里当前维度之外或当前未加载（未被本次召回）的女仆数量。 */
    private static int countUnloadedForPlayer(World world, EntityPlayer player) {
        if (!(world instanceof net.minecraft.world.WorldServer ws) || ws.getMinecraftServer() == null) return 0;
        com.github.tartaricacid.touhoulittlemaid.world.MaidWorldData data =
                com.github.tartaricacid.touhoulittlemaid.world.MaidWorldData.get(ws.getMinecraftServer());
        if (data == null) return 0;
        java.util.Set<java.util.UUID> loadedIds = new java.util.HashSet<>();
        for (net.minecraft.entity.Entity e : world.loadedEntityList) {
            if (e instanceof EntityMaid m && m.isTamed() && m.isOwnedBy(player)) {
                loadedIds.add(m.getUniqueID());
            }
        }
        int count = 0;
        for (com.github.tartaricacid.touhoulittlemaid.world.MaidWorldData.Record r : data.listMaids(player.getUniqueID())) {
            if (!loadedIds.contains(r.uuid)) count++;
        }
        return count;
    }
}
