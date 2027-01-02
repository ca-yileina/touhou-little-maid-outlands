package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements;
import com.github.tartaricacid.touhoulittlemaid.ai.MaidActivity;
import com.github.tartaricacid.touhoulittlemaid.block.BlockPicnicMat;
import com.github.tartaricacid.touhoulittlemaid.block.TileEntityPicnicMat;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntitySit;
import com.github.tartaricacid.touhoulittlemaid.entity.JoyType;
import com.github.tartaricacid.touhoulittlemaid.playbook.PicnicSeatPolicy;
import net.minecraft.entity.Entity;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * 野餐闭环的寻路、入座与垫上进餐结算（独立于 MaidGoals 放置，
 * 不增加 Goal 数量，也不增加 MaidGoals 内 MaidMovement.moveTo 调用点）。
 */
public final class MaidPicnicSeating {

    public static final double MAT_SEARCH_RADIUS = 16.0D;
    public static final int FIRST_EAT_TICK = 25;

    private MaidPicnicSeating() {
    }

    /** 纯读查找最近一张可入座且有食物的野餐垫中心坐标（不写目标、不改 TE）。 */
    public static BlockPos findAvailableMat(EntityMaid maid, double maxRadius) {
        if (maid == null || maid.world == null || maid.world.isRemote) return null;
        BlockPos best = null;
        double bestSq = maxRadius * maxRadius;
        for (TileEntity te : new java.util.ArrayList<>(maid.world.loadedTileEntityList)) {
            if (!(te instanceof TileEntityPicnicMat) || te.isInvalid()) continue;
            TileEntityPicnicMat mat = (TileEntityPicnicMat) te;
            if (!maid.world.getBlockState(mat.getPos()).getValue(BlockPicnicMat.CENTER)) continue;
            if (!mat.hasFood()) continue;
            BlockPos center = mat.getCenterPos();
            if (!isInPicnicArea(maid, center)) continue;
            boolean free = hasLiveFreeSeat(maid.world, mat);
            if (!free) continue;
            double d = maid.getDistanceSqToCenter(center);
            if (d >= bestSq) continue;
            bestSq = d;
            best = center;
        }
        return best;
    }

    public static boolean isInPicnicArea(EntityMaid maid, BlockPos pos) {
        if (pos == null || maid.world == null) return false;
        if (maid.isHomeModeEnable()) {
            return MaidPerception.withinHome(maid, pos);
        }
        return maid.getDistanceSq(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D)
                <= MAT_SEARCH_RADIUS * MAT_SEARCH_RADIUS;
    }

    public static boolean isValidPicnicTarget(EntityMaid maid, BlockPos center) {
        if (center == null || maid == null || maid.world == null || !maid.world.isBlockLoaded(center)) return false;
        if (!(maid.world.getBlockState(center).getBlock() instanceof BlockPicnicMat)) return false;
        TileEntityPicnicMat mat = BlockPicnicMat.centerTile(maid.world, center);
        return mat != null && mat.hasFood() && isInPicnicArea(maid, mat.getCenterPos());
    }

    public static boolean hasLiveFreeSeat(World world, TileEntityPicnicMat mat) {
        for (int i = 0; i < PicnicSeatPolicy.SEAT_COUNT; i++) {
            if (isSeatFree(world, mat, i)) return true;
        }
        return false;
    }

    private static boolean isSeatFree(World world, TileEntityPicnicMat mat, int index) {
        java.util.UUID uuid = mat.getSeatIds()[index];
        if (uuid == null) return true;
        for (Entity entity : world.loadedEntityList) {
            if (uuid.equals(entity.getUniqueID())) {
                return entity.isDead;
            }
        }
        return true;
    }

    /** 选一个距离女仆较近且未被占用的四角座位。 */
    private static int pickSeatIndex(EntityMaid maid, BlockPos center, int preferred) {
        int best = preferred >= 0 && preferred < PicnicSeatPolicy.SEAT_COUNT ? preferred : -1;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < PicnicSeatPolicy.SEAT_COUNT; i++) {
            double sx = center.getX() + 0.5D + PicnicSeatPolicy.seatOffsetX(i);
            double sz = center.getZ() + 0.5D + PicnicSeatPolicy.seatOffsetZ(i);
            double d = maid.getDistanceSq(sx, center.getY(), sz);
            if (i == preferred && preferred >= 0) {
                bestD = d - 4.0D;
            } else if (best >= 0 && i != preferred) {
                d += 0.0D;
            }
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best < 0 ? 0 : best;
    }

    /**
     * HomeMealGoal 每 tick 调用：朝目标四角座位之一移动，抵达后坐下。
     *
     * @return true 表示目标仍有效且本 tick 正常推进（寻路中或已入座）；false 表示目标失效/无空座
     */
    public static boolean tickApproach(EntityMaid maid, BlockPos center) {
        if (!isValidPicnicTarget(maid, center)) return false;
        TileEntityPicnicMat mat = BlockPicnicMat.centerTile(maid.world, center);
        BlockPos realCenter = mat.getCenterPos();
        // 挑最近空座；若四座全满则不靠近
        int seat = pickSeatIndex(maid, realCenter, -1);
        boolean hasFree = false;
        int bestFree = -1;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < PicnicSeatPolicy.SEAT_COUNT; i++) {
            if (!isSeatFree(maid.world, mat, i)) continue;
            double sx = realCenter.getX() + 0.5D + PicnicSeatPolicy.seatOffsetX(i);
            double sz = realCenter.getZ() + 0.5D + PicnicSeatPolicy.seatOffsetZ(i);
            double d = maid.getDistanceSq(sx, realCenter.getY(), sz);
            if (d < bestD) {
                bestD = d;
                bestFree = i;
            }
        }
        if (bestFree >= 0) {
            seat = bestFree;
            hasFree = true;
        }
        if (!hasFree) return false;

        double targetX = realCenter.getX() + 0.5D + PicnicSeatPolicy.seatOffsetX(seat);
        double targetZ = realCenter.getZ() + 0.5D + PicnicSeatPolicy.seatOffsetZ(seat);
        double dSq = maid.getDistanceSq(targetX, realCenter.getY(), targetZ);
        if (dSq <= PicnicSeatPolicy.ARRIVE_SQ) {
            maid.getNavigator().clearPath();
            BlockPicnicMat.startMaidSit(maid, realCenter, seat);
            return true;
        }
        MaidMovement.moveTo(maid, targetX, realCenter.getY(), targetZ, 0.65D);
        return true;
    }

    /** EntitySit 在 ON_HOME_MEAL 坐姿期间每 tick 调用：吃一次垫内食物并在到期时自动离座。 */
    public static void tickRidingMeal(EntityMaid maid, EntitySit sit) {
        maid.rotationYaw = sit.rotationYaw;
        maid.rotationYawHead = sit.rotationYaw;

        World world = maid.world;
        BlockPos anchor = sit.getAssociatedPos();
        boolean anchorAlive = world.isBlockLoaded(anchor)
                && world.getBlockState(anchor).getBlock() instanceof BlockPicnicMat;
        TileEntityPicnicMat mat = anchorAlive ? BlockPicnicMat.centerTile(world, anchor) : null;
        boolean inDanger = isMaidInDanger(maid);

        if (PicnicSeatPolicy.shouldAutoDismount(sit.ticksExisted, anchorAlive && mat != null, inDanger)) {
            releaseAndDismount(maid, sit, mat);
            return;
        }
        if (mat == null) {
            releaseAndDismount(maid, sit, null);
            return;
        }

        // 坐下后第 25 tick 取食一次；若垫子空了也提前释放
        if (!mat.hasFood() && sit.ticksExisted >= FIRST_EAT_TICK) {
            releaseAndDismount(maid, sit, mat);
            return;
        }
        if (sit.ticksExisted == FIRST_EAT_TICK || sit.ticksExisted == 100) {
            eatFromMat(maid, mat);
        }
        // 女仆脱离野餐上下文（如被切换日程去睡觉）时提前起身
        if (sit.ticksExisted > 40 && sit.ticksExisted % 20 == 0 && maid.lastDecision() != null) {
            MaidActivity act = maid.lastDecision().activity();
            if (act == MaidActivity.PANIC) {
                releaseAndDismount(maid, sit, mat);
            }
        }
    }

    public static boolean isPicnicSit(Entity entity) {
        return entity instanceof EntitySit
                && JoyType.ON_HOME_MEAL.typeName().equals(((EntitySit) entity).getJoyType());
    }

    public static void releaseAndDismount(EntityMaid maid, EntitySit sit, TileEntityPicnicMat mat) {
        if (mat == null && maid.world != null && maid.world.isBlockLoaded(sit.getAssociatedPos())) {
            mat = BlockPicnicMat.centerTile(maid.world, sit.getAssociatedPos());
        }
        if (mat != null) {
            // 座位 UUID 记录的是 EntitySit 的 UUID，按座位槽里匹配的 sit UUID 清
            UUIDHolder.clear(mat, sit.getUniqueID());
        }
        if (maid.getRidingEntity() == sit) {
            maid.dismountRidingEntity();
        }
        if (!sit.isDead) sit.setDead();
    }

    private static final class UUIDHolder {
        static void clear(TileEntityPicnicMat mat, java.util.UUID sitUuid) {
            for (int i = 0; i < mat.getSeatIds().length; i++) {
                if (sitUuid.equals(mat.getSeatIds()[i])) {
                    mat.setSeatId(i, null);
                }
            }
        }
    }

    public static boolean eatFromMat(EntityMaid maid, TileEntityPicnicMat mat) {
        if (maid == null || mat == null || !mat.hasFood()) return false;
        int slot = -1;
        int count = 0;
        for (int i = 0; i < mat.getSizeInventory(); i++) {
            ItemStack s = mat.getStackInSlot(i);
            if (!s.isEmpty() && s.getItem() instanceof ItemFood) {
                count++;
                if (maid.world.rand.nextInt(count) == 0) slot = i;
            }
        }
        if (slot < 0) return false;
        ItemStack food = mat.decrStackSize(slot, 1);
        if (food.isEmpty()) return false;

        ItemStack originalMain = maid.getHeldItem(EnumHand.MAIN_HAND).copy();
        maid.setHeldItem(EnumHand.MAIN_HAND, food.copy());
        maid.swingArm(EnumHand.MAIN_HAND);
        int nutrition = ((ItemFood) food.getItem()).getHealAmount(food);
        maid.setHunger(Math.min(20, maid.getHunger() + Math.max(2, nutrition)));
        maid.heal(1.0F);
        maid.applyJoy("HomeMeal");
        maid.playSound(SoundEvents.ENTITY_GENERIC_EAT, 0.6F, 1.0F);
        MaidAchievements.triggerForOwner(maid, MaidAchievements.MAID_PICNIC_EAT);
        // 恢复主手原物品（若原为空则 putEmpty 等价）；垫子吃掉的这份食物不塞进背包造成刷物
        maid.setHeldItem(EnumHand.MAIN_HAND, originalMain.isEmpty() ? ItemStack.EMPTY : originalMain);
        return true;
    }

    private static boolean isMaidInDanger(EntityMaid maid) {
        if (maid.lastDecision() != null && maid.lastDecision().panicking()) return true;
        return maid.lastDecision() != null && maid.lastDecision().activity() == MaidActivity.PANIC;
    }
}
