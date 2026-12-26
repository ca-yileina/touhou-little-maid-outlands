package com.github.tartaricacid.touhoulittlemaid.entity;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidTargets;
import com.github.tartaricacid.touhoulittlemaid.block.BlockMaidBed;
import com.github.tartaricacid.touhoulittlemaid.block.TileEntityJoy;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidMovement;
import net.minecraft.block.state.IBlockState;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;

/**
 * <b>找床睡觉</b> —— 对齐 26.1 {@code MaidBedTask}。
 *
 * <p>v49 的 {@code RestGoal} 名义上写着 {@code MaidBedTask}，实际上只是调
 * {@link JoySeating} 找个娱乐方块坐下 —— <b>夜里不会上床</b>，
 * 床只是个能坐的方块。这里补上真正的睡觉：
 * <ol>
 *   <li>在家园半径内找最近的<b>空床</b>（{@code *_maid_bed}）；</li>
 *   <li>走过去，坐到床头生成的 {@link EntitySit} 上（joyType={@code Sleep}）；</li>
 *   <li>把 {@code EntityMaid.inBed} 置为 true —— 渲染层据此换睡姿，
 *       {@code EntitySit} 每 20 tick 结算好感度，服务端另算回血。</li>
 * </ol>
 *
 * <p><b>与上游的差异</b>：26.1 调 {@code startSleeping()}，实体真的进入
 * {@code Sleeping} 状态（跳过夜晚、床上躺平）。1.12.2 的睡眠系统写死在
 * {@code EntityPlayer} 上，{@code EntityLiving} 没有可复用的入口。所以这里用
 * 「坐垫 + 睡姿 + 每 tick 回血」近似：玩家看到的是女仆躺在床上休息，
 * 起床条件与上游一致（活动不再是 REST）。
 */
public final class MaidSleeping {

    /** 搜索半径至少这么大；家园半径更宽时跟着放宽。 */
    private static final double MIN_SEARCH_RADIUS = 12.0D;

    /** 到这个距离内就坐下，不再寻路。 */
    private static final double SIT_DISTANCE_SQ = 2.25D;

    /** 重新扫描的间隔（tick）。 */
    private static final int RESCAN_INTERVAL = 20;

    private MaidSleeping() {}

    /** 当前是否真的躺在床上（坐垫类型为 Sleep）。 */
    public static boolean isInBed(EntityMaid maid) {
        return maid.getRidingEntity() instanceof EntitySit sit
                && JoyType.SLEEP.typeName().equals(sit.getJoyType());
    }

    /**
     * 尝试让女仆去睡觉。
     *
     * @return {@code true} 表示「已经在处理」（正在走过去 / 已经躺下），
     *         调用方本 tick 不应再安排别的导航
     */
    public static boolean trySleep(EntityMaid maid) {
        if (maid.world == null || maid.world.isRemote) return false;
        // 床上：什么都不用做
        if (isInBed(maid)) return true;

        BlockPos bed = findBed(maid);
        if (bed == null) {
            maid.traceAi("sleep:no-bed");
            return false;
        }
        if (!MaidTargets.take(maid, bed)) return false;
        maid.traceAi("sleep:bed@" + bed.getX() + "," + bed.getZ());

        if (maid.isRiding()) {
            // REST 里床优先于娱乐方块（26.1 的 MaidBedTask 排在 MaidJoyTask 之前）：
            // 女仆先坐到了棋盘/坐垫上时，要站起来去床上，而不是一直坐到天亮。
            // 注意必须先确认「确实有床」再起身 —— 否则没有床的场景会变成
            // 坐下 → 被赶起来 → 再坐下，每 20 tick 抖一次。
            //
            // v121：调度器的移动门控（MaidGoals.canBrainMoving）已保证 RestGoal
            // 只在「未坐 / 未骑 / 未睡 / 未拴」时运行，正常路径走不到这个分支。
            // 保留它是为了防住直接调用 trySleep 的场景（自检、将来新增的 Goal），
            // 避免在船/矿车上硬生成一个床坐垫。
            if (!(maid.getRidingEntity() instanceof EntitySit)) {
                return false;   // 坐在船/矿车上是另一回事，不要乱下车
            }
            maid.dismountRidingEntity();
        }

        if (maid.getDistanceSqToCenter(bed) > SIT_DISTANCE_SQ) {
            // r41：统一走 MaidMovement.moveTo（自带寻路、直走兜底与滚动 30-tick 零进展自停），
            // 不再每 tick 裸 tryMoveToXYZ + 无自停 walkDirectlyTowards。
            com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidMovement.moveTo(maid,
                    bed.getX() + 0.5D, bed.getY(), bed.getZ() + 0.5D, 1.0D);
            return true;
        }

        // r41：与 JoySeating.withinMountReach 一致，贴床也要射线无墙，防隔墙骑上床坐垫。
        if (!bedLineClear(maid, bed)) {
            maid.traceAi("sleep:blocked-los");
            return false;
        }

        IBlockState state = maid.world.getBlockState(bed);
        if (!(state.getBlock() instanceof BlockMaidBed bedBlock)) {
            maid.traceAi("sleep:not-bed-block");
            return false;
        }

        // 1.12.2 的 TE 惰性创建：只有被 getTileEntity 取过一次才进列表。
        // 玩家刚放下的床如果没人碰过，这里拿到的是 null，会被误判成「不能睡」。
        TileEntityJoy joy = joyAt(maid.world, bed);
        if (joy == null) {
            maid.traceAi("sleep:te-null");
            return false;
        }
        if (joy.isOccupied(maid.world)) {
            EntitySit stale = joy.findSit(maid.world);
            // 坐垫还在、但没人真的坐在上面 —— 女仆起身时实体没被清掉（被打断、
            // 被抱起来、区块重载都会这样）。不清掉的话这张床就永远「被占」，
            // 女仆会站在床边一动不动直到天亮（真机 sleep_in_bed 的另一种死法）。
            net.minecraft.entity.Entity rider = coherentRider(stale);
            if (rider != null) {
                maid.traceAi("sleep:occupied(" + rider.getClass().getSimpleName() + ")");
                return false;
            }
            if (stale != null) stale.setDead();
            joy.clearSit();
            maid.traceAi("sleep:clear-stale-sit");
        }

        EntitySit sit = bedBlock.createSit(maid.world, bed, state);
        maid.world.spawnEntity(sit);
        joy.setSitId(sit.getUniqueID());
        if (!maid.startRiding(sit, true)) {
            // 骑不上去就把坐垫撤掉：留着会让 joy.isOccupied 永远为真，
            // 女仆之后再也睡不了这张床（真机 sleep_in_bed 偶发失败的一种死法）。
            sit.setDead();
            joy.clearSit();
            maid.traceAi("sleep:ride-failed");
            return false;
        }
        maid.setInBed(true);
        maid.getNavigator().clearPath();
        // 对齐 26.1 EntityMaid.startSleeping：躺下瞬间回满血、结算 SLEEP 好感与成就。
        maid.setHealth(maid.getMaxHealth());
        maid.applyJoy("Sleep");
        com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.triggerForOwner(
                maid, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.MAID_SLEEP);
        maid.traceAi("sleep:mounted");
        return true;
    }

    /**
     * 找最近的空床。搜索范围取 {@code max(12, 家园半径)}，并且要求床在家园内 ——
     * 26.1 的 {@code MaidBedTask} 也要求 {@code maid.isWithinHome(bedPos)}，
     * 否则女仆会跑到邻居家里睡觉。
     */
    private static BlockPos findBed(EntityMaid maid) {
        long now = maid.ticksExisted;
        if (!maid.bedMemory.due(now)) {
            BlockPos cached = maid.bedMemory.read(now);
            if (cached == null) return null;
            if (MaidTargets.available(maid, cached) && maid.world.isBlockLoaded(cached) && withinHome(maid, cached) && isUsableBed(maid, cached)) return cached;
            maid.bedMemory.remember(null, now, 5);
            return null;
        }

        double radius = Math.max(MIN_SEARCH_RADIUS, maid.getRestrictRadius());
        double limit = radius * radius;
        BlockPos best = null;
        double bestDist = limit;

        // 拒绝原因计数：床明明摆在那儿却「找不到」时，光看结论没法定位，
        // 把每一类拒绝各记一次，一条日志就能看出是「被占」还是「出了家园范围」
        int seen = 0, occupied = 0, outOfHome = 0, tooFar = 0;
        StringBuilder occAt = new StringBuilder(occupied);

        for (TileEntity te : maid.world.loadedTileEntityList) {
            if (!(te instanceof TileEntityJoy joy) || joy.isInvalid()) continue;
            BlockPos pos = te.getPos();
            if (!(maid.world.getBlockState(pos).getBlock() instanceof BlockMaidBed)) continue;
            seen++;
            if (joy.isOccupied(maid.world)) {
                occupied++;
                occAt.append(pos);
                net.minecraft.entity.Entity rider = coherentRider(joy.findSit(maid.world));
                if (rider != null) occAt.append('(').append(rider.getClass().getSimpleName()).append(')');
                occAt.append(' ');
                continue;
            }
            if (!MaidTargets.available(maid, pos)) continue;
            if (!withinHome(maid, pos)) { outOfHome++; continue; }
            if (!isUsableBed(maid, pos)) continue;
            if (maid.getDistanceSqToCenter(pos) > SIT_DISTANCE_SQ && !canReachBed(maid, pos)) continue;

            double dist = maid.getDistanceSqToCenter(pos);
            if (dist >= bestDist) { tooFar++; continue; }
            best = pos;
            bestDist = dist;
        }
        if (best == null) {
            // 兜底：刚放下的床可能还没进 loadedTileEntityList（TE 惰性创建）。
            // 6 格内的小范围方块扫描，每 20 tick 一次，代价可以接受。
            // 质量门禁 P1（SpotBugs DM_INVALID_MIN_MAX）：radius = max(12, restrictRadius)
            // 恒 >= 12，旧写法 Math.min(6.0, radius) 永远等于 6，是无效表达。
            // 这里就是固定 6 格兜底（床刚放下未进 TE 列表），直接写死不再误导。
            best = scanBlocksNearby(maid, 6.0D);
        }
        maid.traceAi("sleep:scan bed=" + seen + " occ=" + occupied
                + (occupied > 0 ? "@" + occAt.toString().trim() : "")
                + " home=" + outOfHome + " far=" + tooFar + " hit=" + (best != null));
        maid.bedMemory.remember(best, now, RESCAN_INTERVAL);
        return best;
    }

    private static BlockPos scanBlocksNearby(EntityMaid maid, double radius) {
        BlockPos base = new BlockPos(maid);
        int r = (int) Math.ceil(radius);
        BlockPos best = null;
        double bestDist = radius * radius;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos pos = base.add(dx, dy, dz);
                    if (!(maid.world.getBlockState(pos).getBlock() instanceof BlockMaidBed)) continue;
                    if (!MaidTargets.available(maid, pos)) continue;
                    if (!isUsableBed(maid, pos)) continue;
                    if (!withinHome(maid, pos)) continue;
                    if (maid.getDistanceSqToCenter(pos) > SIT_DISTANCE_SQ && !canReachBed(maid, pos)) continue;
                    double dist = maid.getDistanceSqToCenter(pos);
                    if (dist < bestDist) {
                        bestDist = dist;
                        best = pos;
                    }
                }
            }
        }
        return best;
    }

    private static boolean canReachBed(EntityMaid maid, BlockPos pos) {
        return com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidMovement.canReach(maid, pos);
    }

    /** 眼高到床中心的射线不撞到其它方块（命中床本身或完全无碰撞视为通畅）。 */
    private static boolean bedLineClear(EntityMaid maid, BlockPos pos) {
        net.minecraft.util.math.Vec3d center = new net.minecraft.util.math.Vec3d(
                pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D);
        net.minecraft.util.math.RayTraceResult hit = maid.world.rayTraceBlocks(
                maid.getPositionEyes(1.0F), center, false, true, false);
        return hit == null || pos.equals(hit.getBlockPos());
    }

    /** 这张床能不能睡：能被占，但不能被「僵尸坐垫」占着。 */
    private static boolean isUsableBed(EntityMaid maid, BlockPos pos) {
        if (!(maid.world.getBlockState(pos).getBlock() instanceof BlockMaidBed)) return false;
        TileEntityJoy joy = joyAt(maid.world, pos);
        if (joy == null) return false;
        if (!joy.isOccupied(maid.world)) return true;
        return clearIfStale(maid, joy);
    }

    /**
     * 坐垫还在、但上面没人 —— 清掉并返回 true。
     *
     * <p>1.12.2 里「实体的 ridingEntity」和「载具的乘客表」是两份状态，女仆被传送、
     * 被打断、区块重载之后可能只清掉一边，于是留下一个谁也坐不了的空坐垫，
     * 床就永远「被占」。正常游戏里玩家也会遇到：床摆着，女仆死活不上去。
     */
    private static boolean clearIfStale(EntityMaid maid, TileEntityJoy joy) {
        EntitySit sit = joy.findSit(maid.world);
        if (coherentRider(sit) != null) return false;
        if (sit != null) sit.setDead();
        joy.clearSit();
        maid.traceAi("sleep:clear-stale-sit");
        return true;
    }

    /**
     * 坐垫上是否<b>真的</b>坐着谁。
     *
     * <p>不能只看 {@code isBeingRidden()}：1.12.2 里「实体自己的 ridingEntity」
     * 与「载具的乘客列表」是两份状态，女仆被传送、被打断、区块重载之后可能只清掉
     * 了一边，于是出现「女仆说自己没坐着、坐垫说有人坐着」的僵局。
     * 以乘客自己的 {@code getRidingEntity()} 为准，才是一致的那一份。
     */
    private static net.minecraft.entity.Entity coherentRider(EntitySit sit) {
        if (sit == null || sit.isDead) return null;
        for (net.minecraft.entity.Entity passenger : sit.getPassengers()) {
            if (passenger.isEntityAlive() && passenger.getRidingEntity() == sit) return passenger;
        }
        return null;
    }

    /**
     * 取床的 TileEntity，必要时<b>主动创建</b>。
     *
     * <p>{@code world.getTileEntity} 走的是 {@code CHECK} 语义：方块刚放下、
     * 区块的 TE 表还没建起来时返回 {@code null}。真机日志里
     * {@code sleep_in_bed} 时好时坏就是这个 —— 床明明在那儿，女仆却判定「不能睡」。
     * 这里退一步用 {@code CREATE} 强制建出来。
     */
    private static TileEntityJoy joyAt(net.minecraft.world.World world, BlockPos pos) {
        if (!world.isBlockLoaded(pos)) return null;
        TileEntity te = world.getTileEntity(pos);
        if (te == null) {
            var chunk = world.getChunk(pos);
            te = chunk.getTileEntity(pos, net.minecraft.world.chunk.Chunk.EnumCreateEntityType.IMMEDIATE);
        }
        return te instanceof TileEntityJoy joy ? joy : null;
    }

    /**
     * 家园范围判定：v100 起统一委托 {@code MaidPerception.withinHome}，
     * 与拾取 / 乞食 / 偷吃用同一份规则，避免「睡觉能去、捡东西不能去」
     * 这类边界不一致。
     */
    private static boolean withinHome(EntityMaid maid, BlockPos pos) {
        return com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception
                .withinHome(maid, pos);
    }
}
