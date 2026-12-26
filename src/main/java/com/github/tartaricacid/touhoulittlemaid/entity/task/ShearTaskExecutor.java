package com.github.tartaricacid.touhoulittlemaid.entity.task;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidTargets;
import com.github.tartaricacid.touhoulittlemaid.ai.ApproachMemory;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidReachability;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.init.Enchantments;
import net.minecraft.item.ItemShears;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import net.minecraft.world.World;
import net.minecraftforge.common.IShearable;

import java.util.List;
import com.github.tartaricacid.touhoulittlemaid.playbook.WorkRange26;

/**
 * <b>剪毛执行器</b>（{@code shears}）—— 对齐 26.1 {@code MaidShearsTask} 与大佬版。
 *
 * <p><b>v30 接通主手链路</b>：之前只判断「背包里有剪刀」，不取用、不损耗，
 * 女仆手上空空却能把羊剪秃。现在与扫雪 / 火把任务一致，走
 * {@code EntityMaid#equipFromBackpack} 把剪刀真的拿在手上（渲染层会显示），
 * 每剪一次调 {@code damageMainHand(1)}，剪刀坏了下一 tick 自动换下一把。
 *
 * <p><b>build219 通用化（对齐大佬版 IShearable）</b>：旧实现硬编码
 * {@link net.minecraft.entity.passive.EntitySheep}，只能剪羊；大佬版走 Forge 的
 * {@link IShearable} 接口，哞菇、羊驼及第三方模组实现该接口的生物都能剪
 * （大佬版文档实测「哞菇按 Forge 接口被剪，剪刀损耗一次」；UPSTREAM-MAP 亦要求
 * 「通过 Forge IShearable 获取可剪目标和掉落」）。掉落物改由
 * {@code IShearable#onSheared} 提供（含时运加成），不再手动拼羊毛。
 */
public final class ShearTaskExecutor implements MaidTaskExecutor {
    private final ApproachMemory<java.util.UUID> approach = new ApproachMemory<>();


    private static final double SEARCH_RANGE = 8.0D;
    private static final double REACH = 2.2D;
    private static final int COOLDOWN = 40;

    private long cooldown;
    private EntityLivingBase target;

    @Override
    public String taskId() { return "shears"; }

    @Override public boolean hasWorkTarget() { return this.target != null; }

    @Override public long nextIdleWorkTick(long now) {
        return this.target != null ? now : Math.max(this.cooldown, now + idleRetryTicks());
    }

    @Override
    public boolean tick(EntityMaid maid) {
        World world = maid.world;
        if (world == null || world.isRemote) return false;
        if (maid.ticksExisted < this.cooldown) return false;

        // 从背包取剪刀到主手；没有剪刀就什么也不做（不假装挥空）
        if (!maid.equipFromBackpack(
                stack -> !stack.isEmpty() && stack.getItem() instanceof ItemShears)) {
            this.target = null;
            return false;
        }

        ItemStack tool = maid.getHeldItemMainhand();
        if (this.target == null || !canShear(maid, this.target, tool)) {
            this.target = findTarget(maid, world, tool);
            if (this.target == null) return false;
        }

        if (!MaidTargets.take(maid, target)) {
            target = null;
            return false;
        }
        maid.getLookHelper().setLookPositionWithEntity(this.target, 30.0F, 30.0F);
        if (maid.getDistance(this.target) > REACH) {
            if (WorkNavigation.follow(maid, this.target, approach)) return true;
            this.target = null;
            return false;
        }

        approach.resetProgress();
        maid.getNavigator().clearPath();
        maid.swingArm(EnumHand.MAIN_HAND);
        // build245：与上游 MaidShearTask:57-69 顺序一致——先用完好的剪刀计算
        // 时运并执行 onSheared，再损耗。旧代码先 damage 再 onSheared，剪刀只剩
        // 1 耐久时会先变成空栈，导致 fortune=0、IShearable 收到空 tool，
        // 哞菇等第三方可剪实体该次不掉物。大佬版同样是先剪后损。
        // 掉落物由 IShearable 提供（羊掉羊毛、哞菇掉蘑菇等），时运附魔生效。
        int fortune = EnchantmentHelper.getEnchantmentLevel(Enchantments.FORTUNE, tool);
        for (ItemStack drop : ((IShearable) this.target).onSheared(
                tool, world, this.target.getPosition(), fortune)) {
            if (!drop.isEmpty()) this.target.entityDropItem(drop, 1.0F);
        }
        // 剪刀按次损耗，损坏后下一 tick 会从背包换新
        maid.damageMainHand(1);
        MaidItemPickup.absorbNearby(maid, 2.5D);
        this.cooldown = (long) maid.ticksExisted + COOLDOWN;
        this.target = null;
        return true;
    }

    @Override
    public void reset() {
        approach.clear();
        this.target = null;
        this.cooldown = 0;
    }

    /**
     * 目标是否可剪：实现 IShearable、存活、在家园范围内、看得见、且自身判定可剪。
     * 对齐大佬版 canShear；{@code isShearable} 由各生物自己决定（羊看是否已剪）。
     */
    private static boolean canShear(EntityMaid maid, EntityLivingBase entity, ItemStack tool) {
        return entity instanceof IShearable shearable && MaidTargets.available(maid, entity)
                && entity.isEntityAlive() && entity.world == maid.world
                && maid.getDistance(entity) <= WorkRange26.effective(maid.getRestrictRadius(), SEARCH_RANGE)
                && MaidPerception.withinHome(maid, entity.getPosition())
                && maid.getEntitySenses().canSee(entity)
                && shearable.isShearable(tool, maid.world, entity.getPosition());
    }

    /**
     * 附近最近的、<b>走得到</b>且可剪的 IShearable 生物。
     *
     * <p>v145：旧版只按距离取最近。目标若在栅栏外/河对岸，女仆会锁定它、
     * 一路顶墙，每次扫描都重新选中同一只。这里用一次 BFS 覆盖全部候选
     * （{@code nearestEntity}），避免每只动物各跑一次 A*。
     */
    private EntityLivingBase findTarget(EntityMaid maid, World world, ItemStack tool) {
        double range = WorkRange26.effective(maid.getRestrictRadius(), SEARCH_RANGE);
        List<EntityLivingBase> candidates = world.getEntitiesWithinAABB(EntityLivingBase.class,
                maid.getEntityBoundingBox().grow(range, 4.0D, range),
                e -> e != null && !approach.blocked(e.getUniqueID(), maid.ticksExisted) && canShear(maid, e, tool));
        return MaidReachability.nearestEntity(maid, candidates, (int) Math.ceil(range), 4);
    }
}
