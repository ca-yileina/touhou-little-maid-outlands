package com.github.tartaricacid.touhoulittlemaid.entity.task;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidTargets;
import com.github.tartaricacid.touhoulittlemaid.ai.ApproachMemory;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidReachability;
import com.github.tartaricacid.touhoulittlemaid.playbook.WorkRange26;
import net.minecraft.entity.passive.EntityCow;
import net.minecraft.init.Items;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;

import java.util.List;

/** 挤奶前确认奶桶能放入背包，追赶期间持续检查家园边界。 */
public final class MilkTaskExecutor implements MaidTaskExecutor {
    private final ApproachMemory<java.util.UUID> approach = new ApproachMemory<>();

    private static final double SEARCH_RANGE = 8.0D;
    private static final double REACH = 2.2D;
    private static final int COOLDOWN = 40;
    private long nextMilkTick;
    private long nextSearchTick;
    private EntityCow target;

    @Override
    public String taskId() { return "milk"; }

    @Override public boolean hasWorkTarget() { return this.target != null; }

    @Override public long nextIdleWorkTick(long now) {
        if (this.target != null) return now;
        long gate = Math.max(this.nextMilkTick, this.nextSearchTick);
        return Math.max(gate, now + idleRetryTicks());
    }

    @Override
    public boolean tick(EntityMaid maid) {
        if (maid.world == null || maid.world.isRemote || maid.ticksExisted < nextMilkTick) return false;
        var inv = maid.getMaidInventory();
        int slot = inv.findSlot(Items.BUCKET);
        // 单个空桶可以原槽替换。堆叠的桶需要另一个空槽。
        if (slot < 0 || (inv.getStackInSlot(slot).getCount() > 1 && !inv.canFit(new ItemStack(Items.MILK_BUCKET)))) {
            target = null;
            return false;
        }

        double range = WorkRange26.effective(maid.getRestrictRadius(), SEARCH_RANGE);
        if (target == null || !canMilk(maid, target, range)) {
            target = null;
            if (maid.ticksExisted < nextSearchTick) return false;
            nextSearchTick = (long) maid.ticksExisted + 10;
            List<EntityCow> cows = maid.world.getEntitiesWithinAABB(EntityCow.class,
                    maid.getEntityBoundingBox().grow(range, 4.0D, range));
            cows.removeIf(cow -> approach.blocked(cow.getUniqueID(), maid.ticksExisted));
            cows.removeIf(cow -> !canMilk(maid, cow, range));
            target = MaidReachability.nearestEntity(maid, cows, (int) Math.ceil(range), 4);
            if (target == null) return false;
        }
        if (!MaidTargets.take(maid, target)) {
            target = null;
            return false;
        }
        maid.getLookHelper().setLookPositionWithEntity(target, 30.0F, 30.0F);
        if (maid.getDistance(target) > REACH) {
            if (WorkNavigation.follow(maid, target, approach)) return true;
            target = null;
            return false;
        }
        approach.resetProgress();
        maid.getNavigator().clearPath();
        if (inv.getStackInSlot(slot).getCount() == 1) {
            inv.setInventorySlotContents(slot, new ItemStack(Items.MILK_BUCKET));
        } else {
            if (inv.absorb(new ItemStack(Items.MILK_BUCKET)) != 0) return false;
            inv.decrStackSize(slot, 1);
        }
        nextMilkTick = (long) maid.ticksExisted + COOLDOWN;
        target = null;
        maid.swingArm(EnumHand.MAIN_HAND);
        maid.playSound(SoundEvents.ENTITY_COW_MILK, 1.0F, 1.0F);
        return true;
    }

    @Override
    public void reset() {
        approach.clear();
        target = null;
        nextMilkTick = nextSearchTick = 0;
    }

    private static boolean canMilk(EntityMaid maid, EntityCow cow, double range) {
        return MaidTargets.available(maid, cow) && cow.world == maid.world && cow.isEntityAlive() && !cow.isChild()
                && maid.getDistanceSq(cow) <= range * range
                && MaidPerception.withinHome(maid, cow.getPosition())
                && maid.getEntitySenses().canSee(cow);
    }
}
