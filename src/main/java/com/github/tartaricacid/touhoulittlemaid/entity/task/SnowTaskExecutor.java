package com.github.tartaricacid.touhoulittlemaid.entity.task;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidTargets;
import com.github.tartaricacid.touhoulittlemaid.ai.ApproachMemory;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidMovement;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidReachability;
import net.minecraft.block.BlockSnow;
import net.minecraft.block.state.IBlockState;
import net.minecraft.item.ItemSpade;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import com.github.tartaricacid.touhoulittlemaid.playbook.WorkRange26;

import java.util.ArrayList;
import java.util.List;

/**
 * <b>扫雪任务</b> —— 对齐 26.1 {@code TaskSnow}。
 *
 * <p>上游把它归在 {@code IFarmTask} 下：判据是「方块是 {@code SnowLayerBlock}」，
 * 收割动作是：主手是铲子 → {@code destroyBlock(cropPos)}（掉落）并扣 1 点耐久；
 * 不是铲子 → {@code destroyBlock(cropPos, false)}（照样清雪，无掉落）。
 * <b>上游没有「必须持铲」的启动条件。</b>
 * 1.12.2 的等价物是 {@link BlockSnow}（雪层）与 {@link ItemSpade}（锹）。
 *
 * <p>这是 21 个任务里最适合先补的一类：不依赖任何未移植的方块，
 * 也不依赖鱼钩 / 弓箭这类 1.12.2 契约差异大的实体。
 */
public final class SnowTaskExecutor implements MaidTaskExecutor {
    private final ApproachMemory<BlockPos> approach = new ApproachMemory<>();


    private static final double SEARCH_RANGE = 8.0D;
    private static final double HARVEST_REACH = 2.2D;
    private static final int SCAN_INTERVAL = 20;

    private long scanCooldown;
    private BlockPos target;

    @Override
    public String taskId() { return "snow"; }

    @Override public boolean hasWorkTarget() { return this.target != null; }

    @Override public long nextIdleWorkTick(long now) {
        return this.target != null ? now : Math.max(this.scanCooldown, now + idleRetryTicks());
    }

    @Override
    public boolean tick(EntityMaid maid) {
        World world = maid.world;
        if (world == null || world.isRemote) return false;
        // r16 勘误：去掉 build263 加的 mobGriefing 整体门控（上游无此规则，理由见
        // MaidBlockAccess），改为到达后逐格判定。

        // r16 勘误：上游 TaskSnow 没有「必须持铲」的前置 —— 有铲子（可从背包取）就
        // 掉雪球并扣 1 点耐久；没有铲子照样清雪，只是无掉落。旧注释里的「上游
        // has_shovel 条件：没有铲子就罢工」是误读，实际表现是没给铲子的扫雪女仆原地不动。
        maid.equipFromBackpack(SnowTaskExecutor::isShovel);

        if (this.target != null && (!world.isBlockLoaded(this.target)
                || !MaidMovement.isWorkSearchTargetAllowed(maid, this.target)
                || !isSnow(world, this.target))) {
            this.target = null;
        }

        if (this.target == null) {
            if (maid.ticksExisted < this.scanCooldown) return false;
            this.scanCooldown = (long) maid.ticksExisted + SCAN_INTERVAL;
            this.target = findSnow(world, maid);
            if (this.target == null) return false;
        }

        if (!MaidTargets.take(maid, this.target)) {
            this.target = null;
            this.scanCooldown = 0;
            return false;
        }

        double dx = maid.posX - (this.target.getX() + 0.5D);
        double dy = maid.posY - this.target.getY();
        double dz = maid.posZ - (this.target.getZ() + 0.5D);
        if (dx * dx + dy * dy + dz * dz <= HARVEST_REACH * HARVEST_REACH) {
            approach.resetProgress();
            // 对齐上游 maid.destroyBlock → canDestroyBlock：方块自身 / 领地保护拒绝时
            // 放弃这一格并短暂拉黑。
            if (!MaidBlockAccess.canDestroy(maid, world, this.target)) {
                approach.reject(this.target, maid.ticksExisted);
                this.target = null;
                return false;
            }
            boolean shovel = isShovel(maid.getHeldItemMainhand());
            // 雪层破坏后会掉雪球（BlockSnow#getItemDropped 已处理）：有铲子才让掉落物生成，
            // 徒手清雪对齐上游 destroyBlock(cropPos, false)。
            if (!world.destroyBlock(this.target, shovel)) {
                this.target = null;
                return false;
            }
            maid.swingArm(EnumHand.MAIN_HAND);
            if (shovel) {
                MaidItemPickup.absorbNearby(maid, 2.5D);
                maid.damageMainHand(1);
            }
            this.target = null;
            return true;
        }

        if (!WorkNavigation.walk(maid, this.target, approach, 1.0D)) {
            this.target = null;
            return false;
        }
        return true;
    }

    @Override
    public void reset() {
        approach.clear();
        this.target = null;
        this.scanCooldown = 0;
    }

    private static boolean isShovel(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof ItemSpade;
    }

    private static boolean isSnow(World world, BlockPos pos) {
        IBlockState state = world.getBlockState(pos);
        return state.getBlock() instanceof BlockSnow;
    }

    /**
     * 附近最近的、<b>走得到</b>的雪层。
     *
     * <p>v145：与农活/灭火同样的缺陷 —— 最近的一格在屋顶/墙外时，
     * 女仆会一直锁着它而 {@code tryMoveToXYZ} 每次都失败。上游
     * {@code MaidMoveToPredicateBlockTask} 用 BFS 先筛可达。
     */
    private BlockPos findSnow(World world, EntityMaid maid) {
        BlockPos origin = MaidPerception.searchCenter(maid);
        int r = WorkRange26.effectiveInt(maid.getRestrictRadius(), (int) SEARCH_RANGE);
        List<BlockPos> candidates = new ArrayList<>();
        for (BlockPos pos : BlockPos.getAllInBox(origin.add(-r, -2, -r), origin.add(r, 2, r))) {
            if (!world.isBlockLoaded(pos) || approach.blocked(pos, maid.ticksExisted)) continue;
            if (!MaidMovement.isWorkSearchTargetAllowed(maid, pos)) continue;
            if (isSnow(world, pos) && MaidTargets.available(maid, pos)) candidates.add(pos.toImmutable());
        }
        return MaidReachability.nearest(maid, candidates, r, 3);
    }
}
