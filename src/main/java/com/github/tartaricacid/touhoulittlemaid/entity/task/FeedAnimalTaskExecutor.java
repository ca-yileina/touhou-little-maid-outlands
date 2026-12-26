package com.github.tartaricacid.touhoulittlemaid.entity.task;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidTargets;
import com.github.tartaricacid.touhoulittlemaid.ai.ApproachMemory;
import com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidCombatLogic;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidReachability;
import com.github.tartaricacid.touhoulittlemaid.playbook.WorkRange26;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.passive.EntityAnimal;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EnumHand;

import java.util.ArrayList;
import java.util.List;

/** 按动物实际接受的繁殖食物选槽，抵达前每次复核动物和背包。 */
public final class FeedAnimalTaskExecutor implements MaidTaskExecutor {
    private final ApproachMemory<java.util.UUID> approach = new ApproachMemory<>();

    private static final double SEARCH_RANGE = 8.0D;
    private static final double REACH = 2.2D;
    private static final int COOLDOWN = 30;
    private static final int MAX_ANIMALS = 50; // 26.1 FeedAnimalMaxNumber 默认值
    private long nextFeedTick;
    private long nextSearchTick;
    private EntityAnimal target;
    /** 畜群接近上限且主手有武器时的清理目标（对齐上游 TaskFeedAnimal 的 assult_weapon 分支）。 */
    private EntityAnimal attackTarget;

    @Override
    public String taskId() { return "feed_animal"; }

    @Override public boolean hasWorkTarget() { return this.target != null || this.attackTarget != null; }

    @Override public long nextIdleWorkTick(long now) {
        if (hasWorkTarget()) return now;
        long gate = Math.max(this.nextFeedTick, this.nextSearchTick);
        return Math.max(gate, now + idleRetryTicks());
    }

    @Override
    public boolean tick(EntityMaid maid) {
        if (maid.world == null || maid.world.isRemote) return false;
        double range = WorkRange26.effective(maid.getRestrictRadius(), SEARCH_RANGE);
        List<EntityAnimal> nearby = maid.world.getEntitiesWithinAABB(EntityAnimal.class,
                maid.getEntityBoundingBox().grow(range, 4.0D, range));
        long animalCount = nearby.stream().filter(a -> inRange(maid, a, range)).count();
        if (animalCount >= MAX_ANIMALS - 2 && hasAssaultWeapon(maid)) {
            if (attackTick(maid, nearby, range)) return true;
        } else {
            attackTarget = null;
        }
        if (maid.ticksExisted < nextFeedTick) return false;
        if (animalCount >= MAX_ANIMALS) {
            target = null;
            return false;
        }
        int slot = foodSlot(maid, target, range);
        if (slot < 0) {
            target = null;
            if (maid.ticksExisted < nextSearchTick || maid.getMaidInventory().isEmpty()) return false;
            nextSearchTick = (long) maid.ticksExisted + 12;
            target = findAnimal(maid, nearby, range);
            slot = foodSlot(maid, target, range);
            if (slot < 0) return false;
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
        if (maid.getMaidInventory().decrStackSize(slot, 1).isEmpty()) return false;
        target.setInLove(null);
        target = null;
        nextFeedTick = (long) maid.ticksExisted + COOLDOWN;
        maid.swingArm(EnumHand.MAIN_HAND);
        MaidAchievements.triggerForOwner(maid, MaidAchievements.MAID_FEED_ANIMAL);
        return true;
    }

    @Override
    public void reset() {
        approach.clear();
        target = null;
        attackTarget = null;
        nextFeedTick = nextSearchTick = 0;
    }

    private static boolean hasAssaultWeapon(EntityMaid maid) {
        ItemStack main = maid.getHeldItemMainhand();
        return !main.isEmpty() && !main.getAttributeModifiers(EntityEquipmentSlot.MAINHAND)
                .get(SharedMonsterAttributes.ATTACK_DAMAGE.getName()).isEmpty();
    }

    /** 对齐上游 TaskFeedAnimal 的 StartAttacking + MaidMeleeAttack：只打超过上限前 2 只的动物。 */
    private boolean attackTick(EntityMaid maid, List<EntityAnimal> nearby, double range) {
        if (attackTarget != null && (!MaidTargets.available(maid, attackTarget) || !canAttackTarget(maid, attackTarget))) {
            attackTarget = null;
        }
        if (attackTarget == null) {
            List<EntityAnimal> candidates = new ArrayList<>(nearby);
            candidates.removeIf(animal -> foodSlot(maid, animal, range) < 0);
            attackTarget = MaidReachability.nearestEntity(maid, candidates, (int) Math.ceil(range), 4);
        }
        if (attackTarget == null) return false;
        if (!MaidTargets.take(maid, attackTarget)) return false;

        maid.getLookHelper().setLookPositionWithEntity(attackTarget, 30.0F, 30.0F);
        double reach = MaidCombatLogic.meleeReach(maid);
        if (maid.getDistance(attackTarget) > reach || !maid.canEntityBeSeen(attackTarget)) {
            if (maid.getNavigator().noPath() || maid.ticksExisted % 5 == 0) {
                maid.getNavigator().tryMoveToEntityLiving(attackTarget, 0.6D);
            }
            return true;
        }
        maid.getNavigator().clearPath();
        if (maid.isMeleeReady()) {
            maid.setMeleeCooldown(MaidCombatLogic.meleeCooldown(maid));
            maid.swingArm(EnumHand.MAIN_HAND);
            float dealt = MaidCombatLogic.attackDamage(maid, attackTarget);
            if (attackTarget.attackEntityFrom(DamageSource.causeMobDamage(maid), dealt)) {
                MaidCombatLogic.damageMainHand(maid);
                double dx = maid.posX - attackTarget.posX;
                double dz = maid.posZ - attackTarget.posZ;
                if (dx * dx + dz * dz > 1.0E-8D) {
                    attackTarget.knockBack(maid, 0.35F, dx, dz);
                }
            }
        }
        return true;
    }

    private static boolean canAttackTarget(EntityMaid maid, EntityAnimal animal) {
        return animal.world == maid.world && animal.isEntityAlive()
                && maid.getDistance(animal) <= 8.0D
                && MaidPerception.withinHome(maid, animal.getPosition());
    }

    private static boolean inRange(EntityMaid maid, EntityAnimal animal, double range) {
        // 1.12.2 EntityMaid 继承 EntityAnimal，默认接受小麦。自身和同伴都不能计入畜群。
        return !(animal instanceof EntityMaid) && animal.world == maid.world && animal.isEntityAlive()
                && maid.getDistanceSq(animal) <= range * range
                && MaidPerception.withinHome(maid, animal.getPosition())
                && maid.getEntitySenses().canSee(animal);
    }

    private static int foodSlot(EntityMaid maid, EntityAnimal animal, double range) {
        // 1.12.2 正年龄是繁殖冷却，负年龄是幼崽。setInLove 本身不检查年龄和食物。
        if (animal == null || !MaidTargets.available(maid, animal) || animal.getGrowingAge() != 0 || animal.isInLove()
                || !inRange(maid, animal, range)) return -1;
        var inv = maid.getMaidInventory();
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            var stack = inv.getStackInSlot(i);
            if (!stack.isEmpty() && animal.isBreedingItem(stack)) return i;
        }
        return -1;
    }

    private EntityAnimal findAnimal(EntityMaid maid, List<EntityAnimal> nearby, double range) {
        List<EntityAnimal> animals = new ArrayList<>(nearby);
        animals.removeIf(animal -> approach.blocked(animal.getUniqueID(), maid.ticksExisted));
        animals.removeIf(animal -> foodSlot(maid, animal, range) < 0);
        return MaidReachability.nearestEntity(maid, animals, (int) Math.ceil(range), 4);
    }
}
