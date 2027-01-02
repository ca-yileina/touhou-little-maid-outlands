package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.CreeperDoctrine;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidPathNavigate;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.monster.EntityCreeper;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.pathfinding.Path;
import net.minecraft.pathfinding.PathPoint;
import net.minecraft.init.Blocks;
import net.minecraft.init.SoundEvents;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.List;

import java.util.Random;

/**
 * <b>女仆的移动与地形安全</b> —— 把 26.1 {@code LandRandomPos.getPosAway} +
 * {@code MaidFollowOwnerTask.teleportToOwner} 的语义落到 1.12.2。
 *
 * <p>1.12.2 的 {@code PathNavigateGround} 只会「往目标点走」，不会替你判断
 * 目标点是不是岩浆。旧版 AI 的三个硬伤都出在这里：
 * <ul>
 *   <li>{@code runAway()} 按朝向反方向直线跑，前方是岩浆也照跑；</li>
 *   <li>跟随时超过 16 格只寻路不传送，主人一飞走女仆就永久掉队；</li>
 *   <li>待机漫游只看 {@code getTopSolidOrLiquidBlock}，水面/树叶上也会选成落脚点。</li>
 * </ul>
 *
 * <p><b>v73</b>：危险方块的绕行下沉到寻路层（{@code MaidWalkNodeProcessor}
 * 把火/岩浆块/仙人掌改判为不可通行），跨水与跳 1 格由
 * {@code MaidPathNavigate} + {@code EntityMaid} 的 WATER 代价 / stepHeight 处理。
 * 本类继续负责另外两层：选安全落点、{@link #moveTo} 的寻路失败直走兜底。
 *
 * <p>本类统一提供四个动作：<b>选安全落点</b>、<b>远离威胁</b>、<b>回到主人身边</b>、
 * <b>从火/岩浆/仙人掌边挪开</b>。所有落点在交给导航器之前都会过
 * {@link #isSafeStand}：脚下有实体方块、脚与头两格可站、四周没有岩浆/火/仙人掌。
 */
public final class MaidMovement {

    private MaidMovement() {}

    /**
     * 目标点是否走得过去 —— 对齐上游 {@code EntityMaid.canPathReach}。
     * 委托给 {@link MaidPathNavigate#canReach} 的纯探测（不打断当前导航）。
     * navigator 不是女仆专用类型时保守返回 true，避免误伤非标准环境。
     */
    public static boolean canReach(EntityMaid maid, BlockPos target) {
        if (maid.getNavigator() instanceof MaidPathNavigate nav) {
            return nav.canReach(target);
        }
        return true;
    }

    // ------------------------------------------------------------------
    // 地形判定
    // ------------------------------------------------------------------

    /** 这一格是不是「踩上去会出事」的方块。 */
    public static boolean isHazard(IBlockState state) {
        if (state == null) return false;
        Material material = state.getMaterial();
        if (material == Material.LAVA || material == Material.FIRE) return true;
        return state.getBlock() == Blocks.CACTUS
                || state.getBlock() == Blocks.MAGMA
                || state.getBlock() == Blocks.FLOWING_LAVA;
    }

    private static boolean isHazardAt(World world, BlockPos pos) {
        return isHazard(world.getBlockState(pos));
    }

    /** 脚与头两格是否可站（空气/草/花可以，水与岩浆不行）。 */
    private static boolean isPassable(World world, BlockPos pos, IBlockState state) {
        if (state == null) return false;
        if (isHazard(state)) return false;
        Material material = state.getMaterial();
        if (material == Material.WATER) return false;
        return state.getBlock().isPassable(world, pos) || !material.isSolid();
    }

    /**
     * 能否安全站立：脚下是实体方块，脚/头两格可通行，且三格都不是危险方块。
     * 树叶不算可靠地面（会踩空），所以要求 {@code isSideSolid(UP)}。
     */
    public static boolean isSafeStand(World world, BlockPos pos) {
        if (world == null || !world.isBlockLoaded(pos)) return false;
        IBlockState below = world.getBlockState(pos.down());
        IBlockState feet = world.getBlockState(pos);
        IBlockState head = world.getBlockState(pos.up());

        if (isHazard(below) || isHazard(feet) || isHazard(head)) return false;
        if (!isPassable(world, pos, feet) || !isPassable(world, pos.up(), head)) return false;

        return below.isSideSolid(world, pos.down(), EnumFacing.UP)
                || below.getMaterial().isSolid();
    }

    // ------------------------------------------------------------------
    // 选点
    // ------------------------------------------------------------------

    /**
     * 在 (cx, cz) 附近随机找一个安全落点。
     *
     * @param avoid   尽量远离的实体（逃跑时传威胁，其余传 null）
     * @param radius  搜索半径
     * @param preferY 期望高度（通常传女仆当前 Y，避免爬上爬下）
     */
    public static BlockPos findSafeSpot(EntityMaid maid, double cx, double cz, double preferY,
                                        Entity avoid, double radius) {
        World world = maid.world;
        if (world == null || world.isRemote) return null;
        Random rand = maid.getRNG();
        BlockPos best = null;
        double bestScore = -Double.MAX_VALUE;

        for (int i = 0; i < 12; i++) {
            double angle = rand.nextDouble() * Math.PI * 2.0D;
            double dist = 3.0D + rand.nextDouble() * Math.max(1.0D, radius - 3.0D);
            int x = (int) Math.floor(cx + Math.cos(angle) * dist);
            int z = (int) Math.floor(cz + Math.sin(angle) * dist);

            for (int dy = 2; dy >= -3; dy--) {
                BlockPos pos = new BlockPos(x, (int) Math.floor(preferY) + dy, z);
                if (!isSafeStand(world, pos)) continue;

                double score = 0.0D;
                if (avoid != null) {
                    score += pos.distanceSq(avoid.posX, avoid.posY, avoid.posZ);
                }
                // 同一高度优先，避免为了逃跑跳下悬崖
                score -= Math.abs(pos.getY() - preferY) * 2.0D;
                // 离当前位置太近的点没有意义
                score += Math.min(4.0D, pos.distanceSq(maid.posX, maid.posY, maid.posZ));
                if (score > bestScore) {
                    bestScore = score;
                    best = pos;
                }
                break;
            }
        }
        return best;
    }

    /** 在指定点周围找一个能站的位置（传送/让位用），找不到返回 null。 */
    public static BlockPos findSafeSpotNear(EntityMaid maid, BlockPos center, int radius) {
        World world = maid.world;
        for (int r = 0; r <= radius; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    for (int dy = 2; dy >= -2; dy--) {
                        BlockPos pos = center.add(dx, dy, dz);
                        if (isSafeStand(world, pos)) return pos;
                    }
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // 动作
    // ------------------------------------------------------------------

    /** 对齐 26.1 MaidRunAwayTask.entity(NEAREST_HOSTILE, 0.7f, false) 的逃跑速度倍率。 */
    public static final double PANIC_SPEED = 0.7D;
    /** 对齐 26.1 SetWalkTargetAwayFrom -> LandRandomPos.getPosAway(mob, radius, 7, avoid)。 */
    public static final int PANIC_VERTICAL_RANGE = 7;

    /**
     * 远离威胁。有威胁时对齐 26.1 {@code MaidRunAwayTask} /
     * {@code SetWalkTargetAwayFrom}：只在距离威胁小于 {@code homeRadius} 且当前
     * 没有沿背离方向以同速行走时，随机挑一个背离落点（最多 10 次尝试）走过去；
     * 威胁为空时保留旧的「背对当前朝向找安全点」兜底（受伤无明确来源时使用）。
     */
    public static void fleeFrom(EntityMaid maid, Entity threat) {
        if (maid.isSitting()) maid.setSitting(false);
        if (threat != null) {
            runAwayFrom(maid, threat);
            return;
        }
        // build169 修方向反转：1.12.2 getVectorForRotation(pitch=0, yaw)
        // 的前向是 (-sin(yaw), 0, +cos(yaw))。背对朝向 = (+sin(yaw), 0, -cos(yaw))。
        double yaw = Math.toRadians(maid.rotationYaw);
        double dx = Math.sin(yaw);
        double dz = -Math.cos(yaw);
        double cx = maid.posX + dx * 6.0D;
        double cz = maid.posZ + dz * 6.0D;
        BlockPos target = findSafeSpot(maid, cx, cz, maid.posY, null, 8.0D);
        if (target != null) {
            moveTo(maid, target.getX() + 0.5D, target.getY(),
                    target.getZ() + 0.5D, PANIC_SPEED);
        }
    }

    /**
     * 对齐 26.1 {@code MaidRunAwayTask.entity(NEAREST_HOSTILE, 0.7f, false)}。
     *
     * <p>上游行为由 {@code SetWalkTargetAwayFrom} 驱动：
     * <ul>
     *   <li>半径取 {@code getHomeRadius()}（本地为工作半径，默认 8）；距离不小于半径不跑；</li>
     *   <li>已经在以相同速度朝背离威胁的方向走时，不重置行走目标；</li>
     *   <li>启动时最多尝试 10 次 {@code LandRandomPos.getPosAway(mob, radius, 7, avoid)}，
     *       1.12.2 对应 {@code RandomPositionGenerator.findRandomTargetBlockAwayFrom}；</li>
     *   <li>速度倍率 0.7（{@code PANIC_SPEED}）。</li>
     * </ul>
     */
    public static boolean runAwayFrom(EntityMaid maid, Entity threat) {
        if (maid == null || maid.world == null || maid.world.isRemote || threat == null) return false;
        int radius = Math.max(1, (int) Math.round(maid.getWorkRange()));
        if (maid.getDistanceSq(threat) >= (double) radius * radius) return false;
        if (alreadyWalkingAwayFromPosWithSameSpeed(maid, threat)) return false;
        net.minecraft.util.math.Vec3d avoid = new net.minecraft.util.math.Vec3d(
                threat.posX, threat.posY, threat.posZ);
        for (int i = 0; i < 10; i++) {
            net.minecraft.util.math.Vec3d pos = net.minecraft.entity.ai.RandomPositionGenerator
                    .findRandomTargetBlockAwayFrom(maid, radius, PANIC_VERTICAL_RANGE, avoid);
            if (pos == null) continue;
            if (!isSafeStand(maid.world, new BlockPos(pos))) continue;
            moveTo(maid, pos.x, pos.y, pos.z, PANIC_SPEED);
            return true;
        }
        return false;
    }

    /**
     * r41：恐慌逃跑兜底 —— 当 runAwayFrom 因工作半径小于触发距离（workRange<8）或家围栏
     * 拒绝落点而返回 false 时调用。固定 12 格候选半径绕开家园围栏（moveToEscape），不瞬移、
     * 不给威胁实体写速度；10 次随机点全失败时退化到背离方向的已校验安全直走。
     */
    public static boolean fleeEscape(EntityMaid maid, Entity threat) {
        if (maid == null || maid.world == null || maid.world.isRemote || threat == null) return false;
        // 确定性背离径向选点：优先背离主方向，依次试左右偏角，避免随机候选总落在栏内被 A* 截断。
        // 必须每 tick 调用：原版 EntityMoveHelper 每 tick 消费一次 MOVE_TO。候选点相对背离方向固定，
        // 女仆前移时落点同步前移，不会每 tick 换方向造成抖动；不走 alreadyWalkingAway 早退。
        double heading = Math.atan2(maid.posZ - threat.posZ, maid.posX - threat.posX);
        double ox = maid.posX - threat.posX, oz = maid.posZ - threat.posZ;
        double curSq = ox * ox + oz * oz;
        double[] distances = {10.0D, 6.0D};
        for (int i = 0; i <= 8; i++) {
            int offset = (i + 1) / 2 * (i % 2 == 0 ? 1 : -1);
            double angle = heading + offset * Math.PI / 8.0D;
            for (double dist : distances) {
                double x = maid.posX + Math.cos(angle) * dist;
                double z = maid.posZ + Math.sin(angle) * dist;
                double nx = x - threat.posX, nz = z - threat.posZ;
                if (nx * nx + nz * nz < curSq + 4.0D) continue;
                BlockPos goal = new BlockPos(x, maid.posY, z);
                if (!isSafeStand(maid.world, goal)) continue;
                if (moveToEscape(maid, x, maid.posY, z, PANIC_SPEED)) return true;
            }
        }
        return false;
    }

    /**
     * 对齐 26.1 {@code SetWalkTargetAwayFrom.alreadyWalkingAwayFromPosWithSameSpeed}：
     * 当前已有同速度的移动目标，且目标方向与「远离威胁」方向同向，就不重设。
     */
    public static boolean alreadyWalkingAwayFromPosWithSameSpeed(EntityMaid maid, Entity threat) {
        if (maid == null || threat == null || maid.getNavigator() == null) return false;
        if (maid.getNavigator().noPath()) return false;
        if (Math.abs(maid.getMoveHelper().getSpeed() - PANIC_SPEED) > 1.0E-4D) return false;
        net.minecraft.pathfinding.Path path = maid.getNavigator().getPath();
        if (path == null) return false;
        net.minecraft.pathfinding.PathPoint end = path.getFinalPathPoint();
        if (end == null) return false;
        double tx = end.x + 0.5D - maid.posX;
        double tz = end.z + 0.5D - maid.posZ;
        double ax = threat.posX - maid.posX;
        double az = threat.posZ - maid.posZ;
        return tx * ax + tz * az < 0.0D;
    }

    /**
     * <b>引爆规避的撤离速度倍率</b>（r16）—— 保命反射，与危险地形自救同档（1.3）。
     * 苦力怕引信只有 30 tick，比恐慌逃跑的 {@link #PANIC_SPEED}（0.7）必须快得多。
     */
    public static final double DODGE_SPEED = 1.3D;

    /** 撤离起步冲量之外，找不到安全落点时背向直走的距离（格）。 */
    private static final double DODGE_FALLBACK_DISTANCE = 6.0D;

    /** 引爆规避的随机备用落点探测上限；路径重用优先，避免每 tick 无界增加 A* 工作量。 */
    private static final int DODGE_PICK_TRIES = 8;

    private record BlastSnapshot(double[] x, double[] y, double[] z, boolean[] armed, boolean[] powered) {
        boolean routeSafe(double startX, double startY, double startZ,
                          double[] pathX, double[] pathY, double[] pathZ) {
            return CreeperDoctrine.escapeRouteSafe(startX, startY, startZ,
                    pathX, pathY, pathZ, x, y, z, armed, powered);
        }
    }

    private static boolean escapePathSafe(EntityMaid maid, Path path) {
        if (path == null || path.isFinished()) return false;
        int start = Math.max(0, path.getCurrentPathIndex());
        int length = path.getCurrentPathLength();
        if (start >= length) return false;
        double[] pathX = new double[length - start];
        double[] pathY = new double[length - start];
        double[] pathZ = new double[length - start];
        for (int i = start; i < length; i++) {
            PathPoint point = path.getPathPointFromIndex(i);
            int index = i - start;
            pathX[index] = point.x + 0.5D;
            pathY[index] = point.y;
            pathZ[index] = point.z + 0.5D;
        }
        BlastSnapshot snapshot = blastSnapshot(maid, pathX, pathY, pathZ);
        return snapshot.routeSafe(maid.posX, maid.posY, maid.posZ, pathX, pathY, pathZ);
    }

    private static BlastSnapshot blastSnapshot(EntityMaid maid, double[] pathX, double[] pathY, double[] pathZ) {
        double minX = maid.posX, maxX = maid.posX;
        double minY = maid.posY, maxY = maid.posY;
        double minZ = maid.posZ, maxZ = maid.posZ;
        for (int i = 0; i < pathX.length; i++) {
            minX = Math.min(minX, pathX[i]);
            maxX = Math.max(maxX, pathX[i]);
            minY = Math.min(minY, pathY[i]);
            maxY = Math.max(maxY, pathY[i]);
            minZ = Math.min(minZ, pathZ[i]);
            maxZ = Math.max(maxZ, pathZ[i]);
        }
        return blastSnapshot(maid.world, new AxisAlignedBB(minX, minY, minZ, maxX, maxY, maxZ));
    }

    private static BlastSnapshot blastSnapshot(World world, AxisAlignedBB routeBounds) {
        double radius = CreeperDoctrine.blastRadius(true);
        AxisAlignedBB bounds = routeBounds.grow(radius);
        List<EntityCreeper> creepers = world.getEntitiesWithinAABB(EntityCreeper.class, bounds);
        double[] x = new double[creepers.size()];
        double[] y = new double[creepers.size()];
        double[] z = new double[creepers.size()];
        boolean[] armed = new boolean[creepers.size()];
        boolean[] powered = new boolean[creepers.size()];
        for (int i = 0; i < creepers.size(); i++) {
            EntityCreeper creeper = creepers.get(i);
            x[i] = creeper.posX;
            y[i] = creeper.posY;
            z[i] = creeper.posZ;
            armed[i] = MaidCreeperDefense.armed(creeper);
            powered[i] = creeper.getPowered();
        }
        return new BlastSnapshot(x, y, z, armed, powered);
    }

    /**
     * 同 {@link #alreadyWalkingAwayFromPosWithSameSpeed}，但按给定撤离速度判定。
     * 已在沿背离方向、以撤离速度行走时不重设路径，避免每 tick 重算 A* 把起步冲量抵消掉。
     */
    public static boolean alreadyWalkingAway(EntityMaid maid, Entity threat, double speed) {
        if (maid == null || threat == null || maid.getNavigator() == null) return false;
        if (maid.getNavigator().noPath()) return false;
        if (Math.abs(maid.getMoveHelper().getSpeed() - speed) > 1.0E-4D) return false;
        Path path = maid.getNavigator().getPath();
        if (path == null) return false;
        PathPoint end = path.getFinalPathPoint();
        if (end == null) return false;
        double tx = end.x + 0.5D - maid.posX;
        double tz = end.z + 0.5D - maid.posZ;
        double ax = threat.posX - maid.posX;
        double az = threat.posZ - maid.posZ;
        return tx * ax + tz * az < 0.0D;
    }

    /**
     * <b>远离某个即将爆炸的位置</b>（r16，供 {@link MaidCreeperDefense} 使用）。
     *
     * <p>与 {@link #runAwayFrom} 的区别：落点必须落在 {@code clearRadius}（杀伤圈含余量）
     * 之外，速度用 {@link #DODGE_SPEED}；找不到达标的安全落点时退化为背向直走 ——
     * 在狭窄洞穴里顶着墙跑，也比站在苦力怕旁边等它炸要强。
     */
    public static void dodgeAwayFrom(EntityMaid maid, Entity threat, double clearRadius) {
        if (maid == null || maid.world == null || maid.world.isRemote || threat == null) return;
        net.minecraft.util.math.Vec3d avoid = new net.minecraft.util.math.Vec3d(
                threat.posX, threat.posY, threat.posZ);
        double clearSq = clearRadius * clearRadius;
        Path existingPath = maid.getNavigator().getPath();
        if (alreadyWalkingAway(maid, threat, DODGE_SPEED) && escapePathSafe(maid, existingPath)) return;
        if (existingPath != null) maid.getNavigator().clearPath();
        // 优先沿爆心径向跑，减少引信期间横向绕路。正后方堵住时依次试两侧。
        double heading = Math.atan2(maid.posZ - threat.posZ, maid.posX - threat.posX);
        for (int i = 0; i <= 6; i++) {
            int offset = (i + 1) / 2 * (i % 2 == 0 ? 1 : -1);
            double angle = heading + offset * Math.PI / 8;
            double x = threat.posX + Math.cos(angle) * (clearRadius + 0.75D);
            double z = threat.posZ + Math.sin(angle) * (clearRadius + 0.75D);
            if ((x - maid.posX) * (maid.posX - threat.posX)
                    + (z - maid.posZ) * (maid.posZ - threat.posZ) < 0) continue;
            BlockPos goal = new BlockPos(x, maid.posY, z);
            if (!isSafeStand(maid.world, goal)) continue;
            Path path = maid.getNavigator().getPathToPos(goal);
            if (!escapePathSafe(maid, path)) continue;
            if (maid.getNavigator().setPath(path, DODGE_SPEED)) return;
        }
        for (int i = 0; i < DODGE_PICK_TRIES; i++) {
            net.minecraft.util.math.Vec3d pos = net.minecraft.entity.ai.RandomPositionGenerator
                    .findRandomTargetBlockAwayFrom(maid, 14, 4, avoid);
            if (pos == null) continue;
            double dx = pos.x - threat.posX;
            double dz = pos.z - threat.posZ;
            if (dx * dx + dz * dz < clearSq) continue;
            if (!isSafeStand(maid.world, new BlockPos(pos))) continue;
            Path path = maid.getNavigator().getPathToPos(new BlockPos(pos));
            if (!escapePathSafe(maid, path)) continue;
            if (maid.getNavigator().setPath(path, DODGE_SPEED)) return;
        }
        net.minecraft.util.math.Vec3d away = new net.minecraft.util.math.Vec3d(
                maid.posX - threat.posX, 0.0D, maid.posZ - threat.posZ);
        if (away.lengthSquared() < 1.0E-8D) {
            double yaw = Math.toRadians(maid.rotationYaw);
            away = new net.minecraft.util.math.Vec3d(Math.sin(yaw), 0.0D, -Math.cos(yaw));
        }
        // r19：兜底距离按实际杀伤圈缩放 —— 高压苦力怕含余量 13 格，固定退 6 格时
        // 贴身起跳仍会停在圈内。至少退到 clearRadius 外 0.5 格。
        double current = Math.sqrt((maid.posX - threat.posX) * (maid.posX - threat.posX)
                + (maid.posZ - threat.posZ) * (maid.posZ - threat.posZ));
        double fallback = Math.max(DODGE_FALLBACK_DISTANCE, clearRadius - current + 0.5D);
        away = away.normalize().scale(fallback);
        BlastSnapshot fallbackBlasts = blastSnapshot(maid.world,
                new AxisAlignedBB(maid.posX, maid.posY, maid.posZ, maid.posX, maid.posY, maid.posZ)
                        .grow(fallback, 0.0D, fallback));
        for (int i = 0; i <= 8; i++) {
            int offset = (i + 1) / 2 * (i % 2 == 0 ? 1 : -1);
            double angle = Math.atan2(away.z, away.x) + offset * Math.PI / 8;
            double candidateX = maid.posX + Math.cos(angle) * fallback;
            double candidateZ = maid.posZ + Math.sin(angle) * fallback;
            if (maid.onGround && !maid.isInWater() && !safeDirectStep(maid, candidateX, candidateZ)) continue;
            if (!fallbackBlasts.routeSafe(maid.posX, maid.posY, maid.posZ,
                    new double[]{candidateX}, new double[]{maid.posY}, new double[]{candidateZ})) continue;
            walkDirectlyTowards(maid, candidateX, maid.posY, candidateZ, DODGE_SPEED);
            return;
        }
        double outside = CreeperDoctrine.blastRadius(true) + fallback;
        double extra = Math.max(fallback, outside - current + 1.0D);
        away = away.normalize().scale(extra);
        walkDirectlyTowards(maid, maid.posX + away.x, maid.posY, maid.posZ + away.z, DODGE_SPEED);
    }

    /**
     * <b>绕过寻路直接走过去</b> —— 只在导航器算不出路径时使用。
     *
     * <p>原版 {@code PathNavigateGround} 找不到路时返回 {@code false}，实体就地发呆：
     * 主人站在一扇关着的门后面，寻路认为门是实心方块，女仆就永远杵在墙前。
     * 26.1 的 {@code MoveToTargetSink} 在路径为空时会退化成一格一格地挪，
     * 这里用 {@code EntityMoveHelper} 等价处理 —— 它不经过 A*，只朝目标推速度，
     * 因此会真的撞上门板（{@code collidedHorizontally}），
     * {@link MaidDoors} 的撞墙扫描才有机会把门打开，下一 tick 寻路自然就通了。
     *
     * <p>必须每 tick 调用：{@code MoveHelper} 到位后会自己切回 WAIT。
     */
    public static void walkDirectlyTowards(EntityMaid maid, double x, double y, double z, double speed) {
        // A* 失败后的直走不会经过节点处理器，补查前方落脚点，保留撞门开门能力。
        if (maid.onGround && !maid.isInWater() && !safeDirectStep(maid, x, z)) {
            stopDirectMove(maid);
            return;
        }
        maid.getMoveHelper().setMoveTo(x, y, z, speed);
        maid.getLookHelper().setLookPosition(x, y + 1.6D, z, 30.0F, 30.0F);
    }

    public static boolean safeDirectStep(EntityMaid maid, double x, double z) {
        double dx = x - maid.posX, dz = z - maid.posZ;
        double length = Math.hypot(dx, dz);
        if (length < 1.0E-6D) return true;
        World world = maid.world;
        BlockPos feet = new BlockPos(maid.posX, maid.posY, maid.posZ);
        // 最多前探一格。斜向同时跨过两条格线时，身体也会扫过两侧的格子。
        BlockPos last = feet;
        for (int i = 1; i <= 2; i++) {
            double fraction = Math.min(1.0D, 0.5D * i / length);
            BlockPos step = new BlockPos(maid.posX + dx * fraction, maid.posY, maid.posZ + dz * fraction);
            if (step.equals(last)) continue;
            if (step.getX() != last.getX() && step.getZ() != last.getZ()) {
                if (!safeColumn(world, new BlockPos(last.getX(), feet.getY(), step.getZ()))
                        || !safeColumn(world, new BlockPos(step.getX(), feet.getY(), last.getZ()))) return false;
            }
            if (!safeColumn(world, step)) return false;
            last = step;
        }
        return true;
    }

    private static boolean safeColumn(World world, BlockPos step) {
        if (!world.isBlockLoaded(step) || isHazardAt(world, step) || isHazardAt(world, step.up())) return false;
        // r29 修复：不再"脚下第一步是水就 return true" —— 女仆可能踩在水膜/水坑之上，
        // 底下藏着岩浆块或岩浆。上游 r22 changelog 自称这轮补上"直走风险检查"，本地这一处
        // 却漏了同判据；同类工程 `MaidPerception.checkHazard` / `MaidMovement.escapeHazard` 已
        // 补检 down()，仅寻路层此前把水当"安全地板"直接放行。
        // 现在水/岩浆/空气一律"穿过继续向下找"，只认真正实心落脚面；isHazard 优先返回危险。
        for (int depth = 1; depth <= 8; depth++) {
            BlockPos below = step.down(depth);
            IBlockState floor = world.getBlockState(below);
            if (isHazard(floor)) return false;
            Material m = floor.getMaterial();
            // 流体与非实心方块不阻挡视线：继续向下探测。
            if (m == Material.WATER || m == Material.LAVA || m == Material.AIR) continue;
            if (floor.isSideSolid(world, below, EnumFacing.UP)) return true;
            if (m.isSolid()) return true;
        }
        return false;
    }

    /**
     * 撤销 {@link #walkDirectlyTowards} 下发的直走兜底（build165）。
     *
     * <p>{@code MoveHelper#setMoveTo} 把 action 置为 MOVE_TO，vanilla 会在每 tick 的
     * {@code onUpdateMoveHelper} 里朝目标持续推进、<b>撞墙也不会自行停止</b>（见
     * EntityMoveHelper MOVE_TO 分支字节码：只有到达终点才转 WAIT）。因此
     * {@code navigator.clearPath()} 清不掉它 —— 寻路失败走了直走兜底后，自救即使
     * 清了路径，下一 tick 女仆仍顶着障碍推，腿在摆却零位移，就是玩家看到的
     * 「一直原地走」。这里用 vanilla 自身的退出条件收尾：把目标设回脚下、速度 0，
     * 下一次 onUpdate 算出 d2≈0 → 转 WAIT，直走真正停下，让 A* 重算/跳跃生效。
     */
    public static void stopDirectMove(EntityMaid maid) {
        if (maid == null || maid.getMoveHelper() == null) return;
        maid.getMoveHelper().setMoveTo(maid.posX, maid.posY, maid.posZ, 0.0D);
    }

    /**
     * 直走兜底的「撞墙自停」阈值（build168）。
     *
     * <p>上游 26.1 根本没有绕开 A* 的直走兜底：{@code MaidFollowOwnerTask.start()}
     * 只设一次 {@code WALK_TARGET} memory，之后由 vanilla {@code MoveToTargetSink}
     * 消费；撞墙由 {@code MaidMoveControl} 的跳跃分支和 vanilla
     * {@code PathNavigate} 自带的「同节点超时清路径」处理。我们移植时为了撞门开门
     * （{@link MaidDoors}）加了直走兜底，但 FollowGoal 每 tick 无条件重发
     * {@code setMoveTo}，撞墙时不自停 —— 腿在摆（MoveHelper MOVE_TO → moveForward）
     * 却零位移，就是玩家说的「一直原地走 / 抽风卡住」。
     *
     * <p>取 12 tick：{@link MaidDoors#RECHECK_TICKS}=3，撞门时扫描 4 轮足够开门；
     * 真正撞死墙时也在 0.6 秒内停下交给 A* 重算，不再永久顶墙。
     */
    public static final int DIRECT_COLLIDE_LIMIT = 12;

    /**
     * 直走兜底撞墙后的冷却 tick（build168）。停下后给 A* 重算/自救留时间，
     * 冷却期内不再每 tick 重发直走，避免「停一帧又顶上去」的抖动。
     */
    public static final int DIRECT_COOLDOWN_TICKS = 20;

    /**
     * 直走兜底的「零进展自停」窗口（build176）。
     *
     * <p>build168 的撞墙自停只写在 {@code FollowGoal.walkIfNoPath} 里，用了
     * {@code collidedHorizontally}；但「原地走」并不只发生在撞墙时：
     * <ul>
     *   <li>目标点在墙里 / 悬空 / 隔着栅栏，{@code MoveHelper} 会贴着障碍横向蹭，
     *       {@code collidedHorizontally} 时真时假，撞墙计数被清零，永远到不了阈值；</li>
     *   <li>水边、台阶、栅栏门、被方块围住的野餐篮等场景，女仆在 0.5 格内反复微调，
     *       每帧位移都不为 0，却始终没接近目标。</li>
     * </ul>
     * 这两种在玩家眼里都是「腿一直在摆、人一直在原地」。所以判据不能只看撞墙，
     * 要看<b>这个窗口里到底有没有真的靠近</b>：连续 {@code 30} tick 的累计位移
     * 不足 {@code 0.75} 格，就认定这一轮直走无效。
     *
     * <p>取 30 tick（1.5 秒）：比 {@link #DIRECT_COLLIDE_LIMIT}（12 tick）宽松，
     * 保证「撞门 → {@link MaidDoors} 每 3 tick 扫描一次」仍有 10 轮开门机会；
     * 又比 {@link MaidStuckRecovery#STUCK_TICKS}（40 tick）短，让停止动作先于
     * 全局自救发生，自救的 jump + 重算才落在一个真的静止的女仆身上。
     */
    public static final int DIRECT_STUCK_TICKS = 30;

    /** 上述窗口内判定「没有真的走动」的累计位移下限（格）。 */
    public static final double DIRECT_MIN_PROGRESS = 0.75D;

    /** 零进展自停后的静默 tick，与 {@link #stopDirectMove} 配合让 MoveHelper 转 WAIT。 */
    public static final int DIRECT_STALL_COOLDOWN_TICKS = 30;

    /** 每只女仆一份直走兜底状态（运行时行为，不写 NBT，实体卸载即回收）。 */
    private static final java.util.Map<EntityMaid, DirectState> DIRECT_STATE =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** 直走兜底的进展观测。 */
    private static final class DirectState {
        private double anchorX;
        private double anchorZ;
        private int ticks;
        private int cooldown;
        private boolean active;
    }

    /**
     * 直走兜底是否该因撞墙而自停（纯函数，便于离线契约校验）。
     *
     * @param collideTicks 连续撞墙 tick 数
     * @return 达到阈值则本 tick 停下并进入冷却
     */
    public static boolean shouldStopOnCollision(int collideTicks) {
        return collideTicks >= DIRECT_COLLIDE_LIMIT;
    }

    /**
     * <b>统一的「走到某点」入口</b>（v73）——先寻路，算不出路就退化成直走。
     *
     * <p>此前 {@link #walkDirectlyTowards} 只被跟随目标和上床调用，
     * 逃跑 / 后退 / 危险自救这三处仍然直接调 {@code tryMoveToXYZ}，
     * 一旦返回 false 就原地不动：主人站在河对岸、危险点被门挡住时，
     * 女仆宁可站在岩浆边也不挪一步。把兜底放到统一入口，
     * 所有自研移动都共享同一条降级路径，同时仍会撞上门板让
     * {@link MaidDoors} 有机会开门。
     *
     * <p>必须每 tick 调用：{@code MoveHelper} 到位后会自己切回 WAIT。
     *
     * <p><b>build176 零进展自停</b>：直走兜底在 vanilla 里是「撞墙也不停」的
     * （{@code EntityMoveHelper} 的 MOVE_TO 只有到达终点才转 WAIT），
     * 而 1.12.2 的 A* 对「目标点在墙里 / 隔着栅栏 / 悬空」只会持续返回 false。
     * 于是每个每 tick 重发 {@code moveTo} 的目标（回家、拾取、漫游、取食、钓鱼）
     * 都会把女仆钉在原地顶墙 —— 腿在摆、零位移，即玩家说的「一直原地走」。
     * 这里用<b>位移进展</b>而不是撞墙标志来判定：窗口内没有真的靠近目标，
     * 就撤销直走并静默一段时间，把机会还给 A* 重算与全局自救。
     *
     * @return 导航器是否给出了路径（false 表示本 tick 走了直走兜底或处于静默期）
     */
    public static boolean moveTo(EntityMaid maid, double x, double y, double z, double speed) {
        // 对齐 26.1 MaidAwaitTask：家模式下不执行指向家园外的行走目标（直走兜底也算）。
        if (maid.isHomeModeEnable()
                && !com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception
                        .withinHome(maid, new BlockPos(x, y, z))) {
            return false;
        }
        return moveToUnchecked(maid, x, y, z, speed);
    }

    /**
     * <b>保命反射专用</b>（r16，引爆规避）—— 同 {@link #moveTo}，但不受家模式围栏约束。
     *
     * <p>缺氧求生（{@code MaidBrainAi.breathTick}）同样直接下 {@code tryMoveToXYZ} 绕过围栏；
     * 引爆规避只有 30 tick，被围栏拦在原地就是站在杀伤圈里等炸 —— 守家的攻击女仆
     * 恰恰最常遇到这种局面。A* 仍受 {@code MaidWalkNodeProcessor} 的家园约束，
     * 真能走出围栏的只有直走兜底；撤离结束后 HOME 目标会照常把她领回岗位。
     * 只给引爆规避用，日常工作 / 跟随一律走 {@link #moveTo}。
     */
    public static boolean moveToEscape(EntityMaid maid, double x, double y, double z, double speed) {
        if (maid.isHomeModeEnable()
                && !com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception
                        .withinHome(maid, new BlockPos(x, y, z))) {
            // A* 受 MaidWalkNodeProcessor 家园约束只会返回截断在栏内的部分路径（tryMoveToXYZ 误报成功），
            // 家园外逃生点必须清掉该残路径直接走 MoveHelper 跨过家园逻辑边界。
            maid.getNavigator().clearPath();
            walkDirectlyTowards(maid, x, y, z, speed);
            return true;
        }
        return moveToUnchecked(maid, x, y, z, speed);
    }

    private static boolean moveToUnchecked(EntityMaid maid, double x, double y, double z, double speed) {
        if (maid.getNavigator().tryMoveToXYZ(x, y, z, speed)) {
            // A* 接管：清空直走观测，下次失败重新起算窗口
            clearDirectState(maid);
            return true;
        }

        DirectState state = DIRECT_STATE.computeIfAbsent(maid, k -> new DirectState());
        if (state.cooldown > 0) {
            // 静默期：不重发直走，并每 tick 收尾，确保 MoveHelper 停在 WAIT
            // （只清 path 是清不掉 MOVE_TO 的，见 stopDirectMove 注释）
            state.cooldown--;
            stopDirectMove(maid);
            return false;
        }

        if (!state.active) {
            state.active = true;
            state.ticks = 0;
            state.anchorX = maid.posX;
            state.anchorZ = maid.posZ;
        }
        state.ticks++;

        double progress = Math.abs(maid.posX - state.anchorX) + Math.abs(maid.posZ - state.anchorZ);
        if (state.ticks >= DIRECT_STUCK_TICKS) {
            if (shouldStopOnNoProgress(state.ticks, progress)) {
                stopDirectMove(maid);
                state.cooldown = DIRECT_STALL_COOLDOWN_TICKS;
                state.active = false;
                state.ticks = 0;
                return false;
            }
            // r19：滚动窗口 —— 这一窗确实走出了 >= DIRECT_MIN_PROGRESS，从当前位置起算下一窗。
            // 旧实现只在首次进入时设锚点：只要一开始动过 0.75 格，progress 就永远够大，
            // 之后顶墙几百 tick 也再不会触发零进展自停。
            state.anchorX = maid.posX;
            state.anchorZ = maid.posZ;
            state.ticks = 0;
        }

        walkDirectlyTowards(maid, x, y, z, speed);
        return false;
    }

    /** 交还移动权时同时结束寻路、直走和旧目的地的卡住计时。 */
    static void releasePath(EntityMaid maid) {
        maid.getNavigator().clearPath();
        if (maid.getMoveHelper().isUpdating()) stopDirectMove(maid);
        clearDirectState(maid);
    }

    /** 清掉某只女仆的直走观测（A* 成功 / 实体离开时调用）。 */
    private static void clearDirectState(EntityMaid maid) {
        DirectState state = DIRECT_STATE.get(maid);
        if (state == null) return;
        if (state.active || state.cooldown != 0) {
            state.active = false;
            state.ticks = 0;
            state.cooldown = 0;
        }
    }

    /** 纯函数：本窗口是否应判为「直走无效」（供离线契约校验）。 */
    public static boolean shouldStopOnNoProgress(int ticks, double progress) {
        return ticks >= DIRECT_STUCK_TICKS && progress < DIRECT_MIN_PROGRESS;
    }

    /**
     * 对齐 26.1 {@code MaidMoveToBlockTask.searchForDestination} 的候选过滤：
     * 必须在家园内；非家模式下还必须在主人 8 格内（{@code checkOwnerPos}）。
     */
    public static boolean isWorkSearchTargetAllowed(EntityMaid maid, BlockPos pos) {
        if (maid == null || pos == null) return false;
        if (!com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception.withinHome(maid, pos)) {
            return false;
        }
        if (maid.isHomeModeEnable()) return true;
        EntityLivingBase owner = maid.getOwner();
        if (owner == null) return false;
        return pos.distanceSqToCenter(owner.posX, owner.posY, owner.posZ) <= 64.0D;
    }

    /**
     * 对齐 26.1 {@code MaidAwaitTask}：每 tick 检查当前路径 / 直走目标是否仍在家园内，
     * 越界立即清路径与直走兜底（家模式关闭时不做限制）。
     */
    public static void enforceHomeBoundary(EntityMaid maid) {
        if (maid == null || maid.world == null || maid.world.isRemote) return;
        if (!maid.isHomeModeEnable()) return;
        BlockPos target = null;
        net.minecraft.pathfinding.Path path = maid.getNavigator().getPath();
        if (path != null && !path.isFinished()) {
            net.minecraft.pathfinding.PathPoint end = path.getFinalPathPoint();
            if (end != null) target = new BlockPos(end.x, end.y, end.z);
        }
        if (target == null && maid.getMoveHelper().isUpdating()) {
            target = new BlockPos(maid.getMoveHelper().getX(), maid.getMoveHelper().getY(),
                    maid.getMoveHelper().getZ());
        }
        if (target != null && !com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception
                .withinHome(maid, target)) {
            maid.getNavigator().clearPath();
            stopDirectMove(maid);
        }
    }

    /**
     * 按上游 MaidTeleportManager 的水平 ±3、垂直 ±1 范围寻找落点，优先同层陆地。
     *
     * <p>只在主人与女仆同维度时尝试；落点找不到就不传，避免把女仆送进墙里。
     */
    public static boolean teleportToOwner(EntityMaid maid) {
        // 换气途中绝不传送回主人：主人的落点未必有空气，且会把女仆从水下出口拉走。
        if (maid.brainAi() != null && maid.brainAi().isSeekingAir()) return false;
        EntityLivingBase owner = maid.getOwner();
        if (owner == null || !owner.isEntityAlive() || owner.world != maid.world
                || owner instanceof net.minecraft.entity.player.EntityPlayer player && player.isSpectator()) return false;
        BlockPos base = new BlockPos(owner.posX, owner.posY, owner.posZ);
        // 从随机方向开始逐一检查，避免窄桥/小平台上反复抽到同一个受阻位置。
        int start = maid.getRNG().nextInt(49);
        BlockPos target = null;
        BlockPos water = null;
        for (int layer = 0; layer < 3 && target == null; layer++) {
            int dy = layer == 2 ? -1 : layer;
            for (int i = 0; i < 49; i++) {
                int index = (start + i * 17) % 49; // 与 49 互质，每层不重复
                BlockPos pos = base.add(index % 7 - 3, dy, index / 7 - 3);
                if (Math.abs(pos.getX() + 0.5D - owner.posX) < 2
                        && Math.abs(pos.getZ() + 0.5D - owner.posZ) < 2) continue;
                if (!maid.world.isBlockLoaded(pos) || !maid.world.getWorldBorder().contains(pos)) continue;
                if (maid.world.getBlockState(pos).getMaterial() == Material.WATER) {
                    // 水面可以落脚，但头部必须能呼吸，脚下不能是岩浆块。
                    if (water == null && !isHazardAt(maid.world, pos.down())
                            && isPassable(maid.world, pos.up(), maid.world.getBlockState(pos.up()))
                            && canOccupy(maid, pos)) water = pos;
                } else if (isSafeStand(maid.world, pos)
                        && maid.world.getBlockState(pos.down()).isSideSolid(maid.world, pos.down(), EnumFacing.UP)
                        && canOccupy(maid, pos)) {
                    target = pos;
                    break;
                }
            }
        }
        if (target == null) target = water;
        if (target == null) return false;
        double oldX = maid.posX;
        double oldY = maid.posY;
        double oldZ = maid.posZ;
        maid.setPositionAndUpdate(target.getX() + 0.5D, target.getY(), target.getZ() + 0.5D);
        releasePath(maid);
        maid.motionX = maid.motionY = maid.motionZ = 0;
        maid.fallDistance = 0;
        // v120：清掉旧的攻击/复仇目标，避免「刚传送到主人身边又立刻冲回去打旧目标」的鬼畜。
        maid.setAttackTarget(null);
        maid.setRevengeTarget(null);
        maid.noteTeleport();

        for (int i = 0; i < 12; i++) {
            maid.world.spawnParticle(EnumParticleTypes.PORTAL,
                    oldX + (maid.getRNG().nextDouble() - 0.5D),
                    oldY + maid.getRNG().nextDouble() * 1.6D,
                    oldZ + (maid.getRNG().nextDouble() - 0.5D),
                    0.0D, 0.0D, 0.0D);
        }
        maid.world.playSound(null, oldX, oldY, oldZ,
                SoundEvents.ITEM_CHORUS_FRUIT_TELEPORT, SoundCategory.NEUTRAL, 0.6F, 1.2F);
        return true;
    }

    /**
     * 落点是否能容纳女仆本体（v120，对齐上游 {@code MaidTeleportManager.canTeleportTo}）：
     * 方块合法还不够，若该位置被箱子、矿车或其它生物占据，传送会把女仆塞进方块。
     */
    private static boolean canOccupy(EntityMaid maid, BlockPos pos) {
        if (maid.world == null) return false;
        AxisAlignedBB self = maid.getEntityBoundingBox();
        double dx = pos.getX() + 0.5D - maid.posX;
        double dy = pos.getY() - maid.posY;
        double dz = pos.getZ() + 0.5D - maid.posZ;
        // 1.12.2 AxisAlignedBB 无 copy()；用 min/max 显式平移构造新盒。
        AxisAlignedBB box = new AxisAlignedBB(
                self.minX + dx, self.minY + dy, self.minZ + dz,
                self.maxX + dx, self.maxY + dy, self.maxZ + dz);
        List<AxisAlignedBB> collisions = maid.world.getCollisionBoxes(maid, box);
        return collisions == null || collisions.isEmpty();
    }

    /**
     * 危险地形自救：站在火/岩浆/仙人掌上就挪开；身上着火就找 8 格内的水。
     *
     * @return true 表示这一 tick 正在自救，调用方应跳过任务逻辑
     */
    public static boolean escapeHazard(EntityMaid maid) {
        World world = maid.world;
        if (world == null || world.isRemote) return false;

        BlockPos feet = new BlockPos(maid.posX, maid.posY + 0.1D, maid.posZ);
        // feet 是「脚所在的空气格」，脚下的完整方块（岩浆块/仙人掌）在 feet.down()。
        // 只查 feet 与 feet.up 会漏掉「被推落到岩浆块上、站在仙人掌格上」这类
        // 非自主寻路进入的危险地形 —— 女仆持续掉血却不自救。补检正下方一格。
        if (isHazardAt(world, feet) || isHazardAt(world, feet.up())
                || isHazardAt(world, feet.down())) {
            BlockPos safe = findSafeSpot(maid, maid.posX, maid.posZ, maid.posY, null, 4.0D);
            if (safe != null) {
                // build172：findSafeSpot 只验「方块能站」，不验「走得过去」。
                // 选到隔墙 / 隔着岩浆的安全点时，moveTo 的 A* 失败退化为直走顶墙，
                // 女仆零位移却仍在危险格上 → onHazard 恒真 → ESCAPE(priority 0)
                // 永久霸占调度器，饿死跟随/工作/休息所有目标（玩家看到「原地抽风」）。
                // 这里必须校验可达；不可达就当作没找到，交给调用方推进 giveUpAt 退避重找。
                if (!canReach(maid, safe)) {
                    return false;
                }
                moveTo(maid, safe.getX() + 0.5D, safe.getY(),
                        safe.getZ() + 0.5D, 1.3D);
                return true;
            }
        }

        if (maid.isBurning()) {
            BlockPos water = findWater(maid, 8);
            if (water != null) {
                moveTo(maid, water.getX() + 0.5D, water.getY() + 1.0D,
                        water.getZ() + 0.5D, 1.2D);
                return true;
            }
        }
        return false;
    }

    private static BlockPos findWater(EntityMaid maid, int radius) {
        World world = maid.world;
        BlockPos center = maid.getPosition();
        BlockPos min = center.add(-radius, -3, -radius);
        BlockPos max = center.add(radius, 3, radius);
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.getAllInBox(min, max)) {
            IBlockState state = world.getBlockState(pos);
            if (state.getMaterial() != Material.WATER) continue;
            // r19：与岩浆块分支用同一套候选过滤 —— 家模式 / 隔墙时最近的水走不到，
            // 旧实现仍每 tick 朝它跑（moveTo 被围栏拒绝也算成功），直到 80 tick 超时。
            if (!com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception.withinHome(maid, pos)) continue;
            if (!canReach(maid, pos)) continue;
            double dist = pos.distanceSq(center);
            if (dist < bestDist) {
                bestDist = dist;
                best = pos;
            }
        }
        return best;
    }
}
