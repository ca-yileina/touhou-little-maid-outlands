package com.github.tartaricacid.touhoulittlemaid.entity.task;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidTargets;
import com.github.tartaricacid.touhoulittlemaid.ai.ApproachMemory;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidMovement;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidReachability;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import com.github.tartaricacid.touhoulittlemaid.playbook.WorkRange26;

import java.util.ArrayList;
import java.util.List;

/**
 * <b>插火把任务</b> —— 对齐 26.1 {@code TaskTorch + MaidTorchMoveTask/MaidTorchPlaceTask}。
 *
 * <p>上游把这件事拆成两个 Brain 行为：一个负责走到目标点，一个负责放置。
 * 1.12.2 没有 Behavior 容器，合并成一个执行器完全够用。
 *
 * <p>判据与上游一致：<b>光照 &lt; 9 的落脚点</b>（脚下是固体、本身是空气、
 * 附近没有火把）。主手必须有火把，没有就从背包取；放完消耗 1 个，
 * 背包空了任务自然停下来 —— 不做「凭空生成火把」这种假动作。
 */
public final class TorchTaskExecutor implements MaidTaskExecutor {
    private final ApproachMemory<BlockPos> approach = new ApproachMemory<>();


    private static final double SEARCH_RANGE = 6.0D;
    private static final double REACH = 2.0D;
    /** 上游 {@code MaidTorchMoveTask.LOW_BRIGHTNESS = 9}：亮度 < 9 才放。 */
    private static final int LIGHT_THRESHOLD = 9;
    private static final int SCAN_INTERVAL = 15;

    /** 火把的物品形态（1.12.2 里 torch 是方块，物品由 Block 反查）。 */
    private static final Item TORCH_ITEM = Item.getItemFromBlock(Blocks.TORCH);

    private long scanCooldown;
    private BlockPos target;

    @Override public int idleRetryTicks() { return 5; }

    @Override
    public String taskId() { return "torch"; }

    @Override public boolean hasWorkTarget() { return this.target != null; }

    @Override public long nextIdleWorkTick(long now) {
        return this.target != null ? now : Math.max(this.scanCooldown, now + idleRetryTicks());
    }

    @Override
    public boolean tick(EntityMaid maid) {
        World world = maid.world;
        if (world == null || world.isRemote) return false;

        if (!maid.equipFromBackpack(TorchTaskExecutor::isTorch)) return false;

        if (this.target != null && (!world.isBlockLoaded(this.target)
                || !MaidMovement.isWorkSearchTargetAllowed(maid, this.target)
                || !canPlaceAt(world, this.target)
                || world.getLightFromNeighbors(this.target) >= LIGHT_THRESHOLD)) {
            this.target = null;
        }

        if (this.target == null) {
            if (maid.ticksExisted < this.scanCooldown) return false;
            this.scanCooldown = (long) maid.ticksExisted + SCAN_INTERVAL;
            this.target = findDarkSpot(world, maid);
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
        // 除 3D 距离外还要限制高度差：findDarkSpot 扫了 dy∈[-2,2]，若只按距离，
        // 头顶 2 格平台上方的暗点（下方可达、直线距离≤2.5）会被隔空插上火把。
        // 限制 |dy|≤1 使女仆只能放在脚下相邻高度，符合 1.12.2 的放置交互范围。
        if (Math.abs(dy) <= 1.0D && dx * dx + dy * dy + dz * dz <= REACH * REACH) {
            approach.resetProgress();
            if (!world.setBlockState(this.target, Blocks.TORCH.getDefaultState(), 3)) {
                this.target = null;
                return false;
            }
            world.playSound(null, this.target, SoundEvents.BLOCK_WOOD_PLACE,
                    SoundCategory.BLOCKS, 0.8F, 1.0F);
            maid.swingArm(net.minecraft.util.EnumHand.MAIN_HAND);
            maid.consumeMainHand();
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

    private static boolean isTorch(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() == TORCH_ITEM;
    }

    private static boolean canPlaceAt(World world, BlockPos pos) {
        if (!world.isAirBlock(pos)) return false;
        IBlockState below = world.getBlockState(pos.down());
        if (below.getBlock() == Blocks.TORCH) return false;
        // 需要可附着的实体方块面（1.12.2 用 isSideSolid 判断更准，这里取保守的「有碰撞体积」）
        return below.isSideSolid(world, pos.down(), net.minecraft.util.EnumFacing.UP);
    }

    /**
     * 附近最近的、<b>走得到</b>的暗处落脚点。
     *
     * <p>v145：旧版取欧氏最近，不管中间隔着什么。山洞里最常见的场景是
     * 「亮点就在隔壁洞穴，直线 3 格、绕路 40 格」—— 女仆锁死它，穿不过岩壁，
     * 站一会儿又锁死同一格。上游 {@code MaidTorchMoveTask} 用 BFS 筛可达；
     * 这里同一次扩散覆盖整个工作半径，候选按距离查表。
     */
    private BlockPos findDarkSpot(World world, EntityMaid maid) {
        BlockPos origin = MaidPerception.searchCenter(maid);
        int r = WorkRange26.effectiveInt(maid.getRestrictRadius(), (int) SEARCH_RANGE);
        List<BlockPos> candidates = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dy = -2; dy <= 2; dy++) {
                    BlockPos pos = origin.add(dx, dy, dz);
                    if (!world.isBlockLoaded(pos) || approach.blocked(pos, maid.ticksExisted)) continue;
                    if (!MaidMovement.isWorkSearchTargetAllowed(maid, pos)) continue;
                    if (!canPlaceAt(world, pos)) continue;
                    if (world.getLightFromNeighbors(pos) >= LIGHT_THRESHOLD) continue;
                    if (MaidTargets.available(maid, pos)) candidates.add(pos.toImmutable());
                }
            }
        }
        return MaidReachability.nearest(maid, candidates, r, 3);
    }
}
