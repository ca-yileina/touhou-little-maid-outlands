package com.github.tartaricacid.touhoulittlemaid.entity.task;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidTargets;
import com.github.tartaricacid.touhoulittlemaid.ai.ApproachMemory;
import com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements;
import com.github.tartaricacid.touhoulittlemaid.api.event.MaidFishedEvent;
import com.github.tartaricacid.touhoulittlemaid.compat.FfdFishing;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidMovement;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidReachability;
import com.github.tartaricacid.touhoulittlemaid.entity.projectile.MaidFishingHook;
import com.github.tartaricacid.touhoulittlemaid.playbook.WorkRange26;
import net.minecraft.block.material.Material;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.init.Items;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemFishingRod;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.loot.LootContext;
import net.minecraft.world.storage.loot.LootTableList;
import net.minecraftforge.common.MinecraftForge;

import java.util.ArrayList;
import java.util.List;

/** Casts a maid-owned float from a reachable bank and reels in the world's fishing loot. */
public final class FishingTaskExecutor implements MaidTaskExecutor {
    private final ApproachMemory<BlockPos> approach = new ApproachMemory<>();


    /** 默认扫描半径（未改任务配置时），与其余采集类任务一致。 */
    private static final int SEARCH_RANGE = 8;
    /** 岸边的重扫间隔（tick）：水格不会频繁变化，无需每 tick 跑 BFS。 */
    private static final int SCAN_INTERVAL = 20;
    /** 距岸边站位多近算「到位」——低于此值就地垂钓。 */
    private static final double STAND_REACH = 1.5D;

    private MaidFishingHook hook;
    private long scanCooldown;
    private long lastCastTick;
    private BlockPos rideWater;
    private long nextRideSearch;
    /** 缓存的岸边站位；null 表示尚未找到或已失效。 */
    private BlockPos standTarget;

    @Override
    public String taskId() { return "fishing"; }

    @Override
    public boolean tick(EntityMaid maid) {
        World world = maid.world;
        if (!(world instanceof WorldServer)) return false;

        // 没钓竿就罢工（和 v30 一致：竿必须在手上、渲染层可见）
        if (!maid.equipFromBackpack(
                stack -> !stack.isEmpty() && stack.getItem() instanceof ItemFishingRod)) {
            cancelCast();
            return false;
        }

        if (hook != null && !hook.isSameCast(maid.getHeldItemMainhand())) cancelCast();
        if (hook != null && world.getTotalWorldTime() - lastCastTick > 1) cancelCast();
        lastCastTick = world.getTotalWorldTime();
        // 岸边失效（被填/被围死）就清掉重选；standTarget 必须是「可站的岸格」
        if (this.standTarget != null && (!MaidPerception.withinHome(maid, standTarget) || !isBank(world, this.standTarget))) {
            cancelCast();
            this.standTarget = null;
        }
        if (this.standTarget == null) {
            if (maid.ticksExisted < this.scanCooldown) return false;
            this.scanCooldown = (long) maid.ticksExisted + SCAN_INTERVAL;
            this.standTarget = findBank(maid, world);
            if (this.standTarget == null) return false;
        }

        // 走向岸边：与挤奶/扫雪同一范式，未到位时保持工作姿态（返回 true）
        if (!MaidTargets.take(maid, this.standTarget)) {
            cancelCast();
            this.standTarget = null;
            this.scanCooldown = 0;
            return false;
        }

        double dx = maid.posX - (this.standTarget.getX() + 0.5D);
        double dy = maid.posY - this.standTarget.getY();
        double dz = maid.posZ - (this.standTarget.getZ() + 0.5D);
        if (!isAtBank(dx, dy, dz, STAND_REACH)) {
            cancelCast();
            if (!approach.observe(standTarget, Math.sqrt(dx * dx + dy * dy + dz * dz), maid.ticksExisted)) {
                standTarget = null;
                return false;
            }
            MaidMovement.moveTo(maid, this.standTarget.getX() + 0.5D,
                    this.standTarget.getY(), this.standTarget.getZ() + 0.5D, 1.0D);
            return true;
        }

        approach.resetProgress();
        maid.getNavigator().clearPath();
        BlockPos water = surfaceWater(world, standTarget);
        if (water == null) return false;
        return fish(maid, (WorldServer) world, hook == null ? castTarget(world, standTarget, water) : water);
    }

    /** 对齐 MaidRideFindWaterTask(6, 3)，不调用岸边寻路。 */
    public boolean tickRiding(EntityMaid maid) {
        if (!(maid.world instanceof WorldServer world) || !maid.isRiding()) return false;
        if (!maid.equipFromBackpack(stack -> !stack.isEmpty() && stack.getItem() instanceof ItemFishingRod)) {
            stopRiding();
            return false;
        }
        long now = world.getTotalWorldTime();
        if (hook != null && (rideWater == null || !hook.isSameCast(maid.getHeldItemMainhand())
                || now - lastCastTick > 1)) cancelCast();
        lastCastTick = now;
        if (rideWater != null && !canCastFromRide(maid, rideWater)) {
            stopRiding();
        }
        if (rideWater == null) {
            if (now < nextRideSearch) return false;
            nextRideSearch = now + 20;
            BlockPos center = maid.getPosition().down();
            double best = Double.MAX_VALUE;
            for (BlockPos pos : BlockPos.getAllInBox(center.add(-5, -3, -5), center.add(5, 3, 5))) {
                double distance = maid.getDistanceSqToCenter(pos);
                if (distance < best && canCastFromRide(maid, pos)) {
                    best = distance;
                    rideWater = pos.toImmutable();
                }
            }
            if (rideWater == null) return false;
        }
        maid.getLookHelper().setLookPosition(rideWater.getX() + 0.5D, rideWater.getY() + 0.9D,
                rideWater.getZ() + 0.5D, 30F, 30F);
        return fish(maid, world, rideWater);
    }

    private static boolean canCastFromRide(EntityMaid maid, BlockPos pos) {
        return maid.getDistanceSqToCenter(pos) < 36 && MaidPerception.withinHome(maid, pos)
                && maid.world.isBlockLoaded(pos) && maid.world.getBlockState(pos).getMaterial() == Material.WATER
                && maid.world.isAirBlock(pos.up())
                && maid.world.rayTraceBlocks(maid.getPositionEyes(1F),
                    new net.minecraft.util.math.Vec3d(pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5),
                    false, true, false) == null;
    }

    public void stopRiding() {
        approach.resetProgress();
        cancelCast();
        rideWater = null;
        nextRideSearch = 0;
        standTarget = null;
        scanCooldown = 0;
    }

    private boolean fish(EntityMaid maid, WorldServer world, BlockPos water) {
        if (hook == null) {
            MaidFishingHook cast = new MaidFishingHook(maid, water, maid.getHeldItemMainhand());
            if (!world.spawnEntity(cast)) return false;
            hook = cast;
            world.playSound(null, maid.getPosition(), SoundEvents.ENTITY_BOBBER_THROW, SoundCategory.NEUTRAL, 0.5F, 1.0F);
            maid.swingArm(EnumHand.MAIN_HAND);
        } else {
            hook.keepCasting();
            if (hook.shouldReel()) reel(maid, world);
        }
        return true;
    }

    private void reel(EntityMaid maid, WorldServer world) {
        ItemStack rod = maid.getHeldItemMainhand();
        IAttributeInstance attribute = maid.getEntityAttribute(SharedMonsterAttributes.LUCK);
        float luck = EnchantmentHelper.getFishingLuckBonus(rod) + (attribute == null ? 0F : (float) attribute.getAttributeValue());
        LootContext context = new LootContext.Builder(world).withLuck(luck).withLootedEntity(hook.getFishingLootEntity()).build();
        List<ItemStack> drops = world.getLootTableManager().getLootTableFromLocation(LootTableList.GAMEPLAY_FISHING)
                .generateLootForPools(world.rand, context);
        MaidFishedEvent event = new MaidFishedEvent(drops, 1, maid, hook);
        boolean canceled = MinecraftForge.EVENT_BUS.post(event);
        cancelCast();
        world.playSound(null, maid.getPosition(), SoundEvents.ENTITY_BOBBER_RETRIEVE, SoundCategory.NEUTRAL, 1F, 1F);
        maid.swingArm(EnumHand.MAIN_HAND);
        // A listener can change the maid's equipment while editing the catch.
        if (maid.getHeldItemMainhand() == rod) maid.damageMainHand(event.getRodDamage());
        if (canceled) return;
        for (ItemStack caught : event.getDrops()) {
            if (caught.isEmpty()) continue;
            int rest = maid.getMaidInventory().absorb(caught);
            if (rest > 0) {
                ItemStack extra = caught.copy();
                extra.setCount(rest);
                maid.entityDropItem(extra, 0.5F);
            }
            world.spawnEntity(new EntityXPOrb(world, maid.posX, maid.posY + 0.5, maid.posZ, 1 + world.rand.nextInt(6)));
            if (caught.getItem() == Items.ENCHANTED_BOOK) {
                MaidAchievements.triggerForOwner(maid, MaidAchievements.MAID_FISHING_ENCHANTED_BOOK);
            }
            MaidAchievements.triggerForOwner(maid, MaidAchievements.MAID_FISHING);
        }
    }

    private void cancelCast() {
        if (hook != null) hook.setDead();
        hook = null;
    }

    /**
     * 这一格是不是「岸边」：自身能安全站立，且 3×3×3 邻域内有水。
     *
     * <p>用邻域而非仅水平四邻，是因为女仆可能站在比水面高一格的岸坎上，
     * 或被台阶垫高；3×3×3 覆盖这些情况，仍 restrict 在「够得着水」的范围。
     */
    private static boolean isBank(World world, BlockPos pos) {
        return MaidMovement.isSafeStand(world, pos) && surfaceWater(world, pos) != null;
    }

    private static BlockPos surfaceWater(World world, BlockPos bank) {
        for (BlockPos near : BlockPos.getAllInBox(bank.add(-1, -1, -1), bank.add(1, 1, 1))) {
            if (world.isBlockLoaded(near) && world.getBlockState(near).getMaterial() == Material.WATER
                    && world.isAirBlock(near.up())) return near.toImmutable();
        }
        return null;
    }

    /** Look a few blocks past the bank so treasure is reachable on a sufficiently large pond. */
    private static BlockPos castTarget(World world, BlockPos bank, BlockPos shoreWater) {
        if (!FfdFishing.isAvailable()) return shoreWater;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                for (int step = 1; step <= 5; step++) {
                    BlockPos pos = new BlockPos(bank.getX() + dx * step, shoreWater.getY(), bank.getZ() + dz * step);
                    if (!world.isBlockLoaded(pos) || world.getBlockState(pos).getMaterial() != Material.WATER
                            || !world.isAirBlock(pos.up())) break;
                    if (FfdFishing.isOpen(world, pos)) return pos;
                }
            }
        }
        return shoreWater;
    }

    /**
     * 工作半径内最近的、<b>走得到</b>的岸边格。可达性用 BFS 一次筛完，
     * 避免「最近的岸格在墙外/栅栏里」时女仆锁着它一路顶墙。
     */
    private BlockPos findBank(EntityMaid maid, World world) {
        // 对齐上游作业搜索中心：家模式以岗位中心搜索，否则以女仆当前位置。
        BlockPos origin = MaidPerception.searchCenter(maid);
        int r = WorkRange26.effectiveInt(maid.getRestrictRadius(), SEARCH_RANGE);
        List<BlockPos> candidates = new ArrayList<>();
        for (BlockPos pos : BlockPos.getAllInBox(origin.add(-r, -2, -r), origin.add(r, 2, r))) {
            if (!MaidPerception.withinHome(maid, pos)) continue;
            if (approach.blocked(pos, maid.ticksExisted)) continue;
            if (isBank(world, pos) && MaidTargets.available(maid, pos)) candidates.add(pos.toImmutable());
        }
        return MaidReachability.nearest(maid, candidates, r, 3);
    }

    @Override
    public void reset() {
        approach.clear();
        cancelCast();
        rideWater = null;
        nextRideSearch = 0;
        this.scanCooldown = 0;
        this.standTarget = null;
    }

    // ------------------------------------------------------------------
    // 纯函数判定（供离线契约校验，不依赖 Minecraft）
    // ------------------------------------------------------------------

    /** 岸边格是否仍在垂钓可达范围内（到位判定）。 */
    public static boolean isAtBank(double dx, double dy, double dz, double reach) {
        return dx * dx + dy * dy + dz * dz <= reach * reach;
    }

}
