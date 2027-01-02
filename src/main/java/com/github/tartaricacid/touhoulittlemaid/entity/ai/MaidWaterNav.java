package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;

import com.github.tartaricacid.touhoulittlemaid.playbook.BreathSearchPolicy;
import com.github.tartaricacid.touhoulittlemaid.playbook.UnderwaterNavPolicy;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * 深水三维水路寻路与跟随执行器。
 *
 * <p>与 {@link MaidBreathAir} 的区别：换气是缺氧时的六向 BFS 找最近空气，而这里用
 * 三维有界 A* 追到指定水下目标（主人或敌人），允许自由上浮/下潜，且绝不把起点
 * 抬到水面（原版 {@code WalkNodeProcessor#getStart} 会在深水里把起点塞进顶盖）。
 */
public final class MaidWaterNav {

    public static final int MAX_FAILED_REPATHS = 4;

    private MaidWaterNav() {}

    /**
     * 从女仆真实脚格出发找一条水下路线。目标可以是非水格（主人站在岸边或水中悬停点）：
     * 非水目标只要求终点水格与其水平相邻且高度差在 ±1 内。
     */
    public static List<BlockPos> findRoute(EntityMaid maid, BlockPos target) {
        if (maid == null || target == null || maid.world == null || maid.world.isRemote) return List.of();
        World world = maid.world;
        BlockPos start = new BlockPos(maid.posX, maid.getEntityBoundingBox().minY, maid.posZ);
        if (!isWaterCell(world, start)) {
            BlockPos up = start.up();
            if (isWaterCell(world, up)) start = up;
            else return List.of();
        }
        if (isGoalCell(world, maid, start, target)) return List.of();

        AxisAlignedBB body = maid.getEntityBoundingBox().offset(-maid.posX, -maid.posY, -maid.posZ);
        Map<Long, Node> openMap = new HashMap<>();
        Set<Long> closed = new HashSet<>();
        PriorityQueue<Node> queue = new PriorityQueue<>();
        Node first = new Node(start, null, 0, UnderwaterNavPolicy.heuristic(
                start.getX(), start.getY(), start.getZ(), target.getX(), target.getY(), target.getZ()));
        openMap.put(start.toLong(), first);
        queue.add(first);

        int visited = 0;
        while (!queue.isEmpty() && visited < UnderwaterNavPolicy.WATER_NAV_BUDGET) {
            Node current = queue.poll();
            long key = current.pos.toLong();
            Node known = openMap.get(key);
            if (known != current || closed.contains(key)) continue;
            closed.add(key);
            visited++;

            if (!current.pos.equals(start) && isGoalCell(world, maid, current.pos, target)) {
                return reconstruct(current, start);
            }

            for (int[] offset : UnderwaterNavPolicy.neighborOffsets()) {
                if (!UnderwaterNavPolicy.isCardinalStep(offset[0], offset[1], offset[2])) continue;
                BlockPos next = current.pos.add(offset[0], offset[1], offset[2]);
                if (Math.abs(next.getX() - start.getX()) > UnderwaterNavPolicy.WATER_NAV_RANGE
                        || Math.abs(next.getZ() - start.getZ()) > UnderwaterNavPolicy.WATER_NAV_RANGE
                        || Math.abs(next.getY() - start.getY()) > UnderwaterNavPolicy.WATER_NAV_RANGE) continue;
                long nextKey = next.toLong();
                if (closed.contains(nextKey)) continue;
                if (!canOccupy(maid, world, body, next)) continue;
                // 上潜水格时，身体碰撞箱 union 也不能撞进上方固体。
                AxisAlignedBB fromBox = current.pos.equals(start) ? maid.getEntityBoundingBox()
                        : bodyAt(body, current.pos);
                if (world.collidesWithAnyBlock(fromBox.union(bodyAt(body, next)))) continue;
                // 家园约束：只在家里的女仆不把路铺到家外面。
                if (maid.isHomeModeEnable() && !MaidPerception.withinHome(maid, next)) continue;

                int g = current.g + 1;
                Node old = openMap.get(nextKey);
                if (old != null && g >= old.g) continue;
                Node nextNode = new Node(next, current, g, UnderwaterNavPolicy.heuristic(
                        next.getX(), next.getY(), next.getZ(), target.getX(), target.getY(), target.getZ()));
                openMap.put(nextKey, nextNode);
                queue.add(nextNode);
            }
        }
        return List.of();
    }

    public static boolean canSwimStep(EntityMaid maid, BlockPos next) {
        AxisAlignedBB box = maid.getEntityBoundingBox();
        AxisAlignedBB body = box.offset(-maid.posX, -maid.posY, -maid.posZ);
        if (!canOccupy(maid, maid.world, body, next)) return false;
        return !maid.world.collidesWithAnyBlock(box.union(bodyAt(body, next)));
    }

    /** 是否已贴近水下目标（无需继续寻路）。 */
    public static boolean nearTarget(EntityMaid maid, BlockPos target) {
        if (maid == null || target == null || !maid.isInWater()) return false;
        double dx = maid.posX - (target.getX() + 0.5D);
        double dz = maid.posZ - (target.getZ() + 0.5D);
        double dy = maid.getEntityBoundingBox().minY - target.getY();
        return dx * dx + dz * dz <= 2.25D && Math.abs(dy) <= 1.5D;
    }

    /** 近处无遮挡水下目标的直接三维游动（路线重算冷却期的补充，不寻路、不穿墙）。 */
    public static boolean directSwimTowards(EntityMaid maid, double x, double y, double z, double speed) {
        if (maid == null || !maid.isInWater()) return false;
        AxisAlignedBB box = maid.getEntityBoundingBox();
        double dx = x - maid.posX, dy = y - maid.posY, dz = z - maid.posZ;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1.0E-4D) return true;
        double step = Math.min(0.35D, len);
        AxisAlignedBB nextBox = box.offset(dx / len * step, dy / len * step, dz / len * step);
        if (maid.world.collidesWithAnyBlock(nextBox)) return false;
        return Runner.swimTowards(maid, x, y, z, speed);
    }

    private static boolean canOccupy(EntityMaid maid, World world, AxisAlignedBB body, BlockPos pos) {
        if (!isWaterCell(world, pos)) return false;
        if (MaidMovement.isHazard(world.getBlockState(pos))) return false;
        if (MaidMovement.isHazard(world.getBlockState(pos.down()))) return false;
        return !world.collidesWithAnyBlock(bodyAt(body, pos));
    }

    private static boolean isGoalCell(World world, EntityMaid maid, BlockPos pos, BlockPos target) {
        if (pos.equals(target)) return true;
        int dx = Math.abs(pos.getX() - target.getX());
        int dz = Math.abs(pos.getZ() - target.getZ());
        int dy = pos.getY() - target.getY();
        // 非水目标（例如岸边主人或略高的悬停点）只需水平相邻、高度差 ±1。
        boolean targetWater = isWaterCell(world, target);
        if (!targetWater) return dx <= 1 && dz <= 1 && dx + dz >= 1 && Math.abs(dy) <= 1
                && maid.getDistance(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D) <= 2.5D;
        return false;
    }

    private static List<BlockPos> reconstruct(Node end, BlockPos start) {
        List<BlockPos> route = new ArrayList<>();
        for (Node node = end; node != null && !node.pos.equals(start); node = node.parent) {
            route.add(node.pos);
        }
        Collections.reverse(route);
        return route;
    }

    static boolean isWaterCell(World world, BlockPos pos) {
        if (world == null || pos == null || pos.getY() < 0 || pos.getY() >= world.getHeight()
                || !world.isBlockLoaded(pos)) return false;
        IBlockState state = world.getBlockState(pos);
        if (state.getMaterial() == Material.WATER) return true;
        return false;
    }

    private static AxisAlignedBB bodyAt(AxisAlignedBB body, BlockPos pos) {
        return body.offset(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D);
    }

    private static final class Node implements Comparable<Node> {
        final BlockPos pos;
        final Node parent;
        final int g;
        final int f;

        Node(BlockPos pos, Node parent, int g, int h) {
            this.pos = pos;
            this.parent = parent;
            this.g = g;
            this.f = g + h;
        }

        @Override public int compareTo(Node other) {
            return Integer.compare(this.f, other.f);
        }
    }

    /**
     * 有状态的水下路线跟随器：一条实例只服务于一次持续的水下移动意图，
     * 由持有方在离开水中或停止移动时 {@link #reset}。
     */
    public static final class Runner {
        private List<BlockPos> route = List.of();
        private int index;
        private int waypointTicks;
        private int scanCooldown;
        private int failedRepaths;
        private BlockPos goal;
        private boolean reached;

        public boolean isActive() { return !route.isEmpty(); }

        public boolean isReached() { return reached; }

        public int remainingNodes() { return route.isEmpty() ? 0 : Math.max(0, route.size() - index); }

        public List<BlockPos> route() { return route; }

        public void reset() {
            route = List.of();
            index = 0;
            waypointTicks = 0;
            scanCooldown = 0;
            failedRepaths = 0;
            goal = null;
            reached = false;
        }

        /**
         * 每 tick 驱动一次。返回 true 表示正在沿水路推进；false 表示到达、不可达或已放弃，
         * 调用方可选择普通直走/上浮兜底。
         */
        public boolean tick(EntityMaid maid, BlockPos target, double speed) {
            if (maid == null || target == null || !maid.isInWater()) {
                reset();
                return false;
            }
            if (scanCooldown > 0) scanCooldown--;
            if (nearTarget(maid, target)) {
                route = List.of();
                index = 0;
                reached = true;
                return false;
            }
            reached = false;

            if (!route.isEmpty() && followCurrentRoute(maid, target, speed)) {
                return true;
            }

            if (scanCooldown > 0) {
                if (targetInOpenWater(maid, target) && directSwimTowards(maid, target.getX() + 0.5D,
                        target.getY(), target.getZ() + 0.5D, speed)) return true;
                return false;
            }
            scanCooldown = UnderwaterNavPolicy.RESCAN_INTERVAL;
            List<BlockPos> found = findRoute(maid, target);
            if (found.isEmpty()) {
                failedRepaths++;
                if (failedRepaths >= MAX_FAILED_REPATHS) reset();
                return false;
            }
            failedRepaths = 0;
            route = found;
            index = 0;
            waypointTicks = 0;
            goal = target;
            return followCurrentRoute(maid, goal, speed);
        }

        private static boolean targetInOpenWater(EntityMaid maid, BlockPos target) {
            if (!isWaterCell(maid.world, target)) return false;
            AxisAlignedBB box = maid.getEntityBoundingBox();
            double dx = target.getX() + 0.5D - maid.posX;
            double dy = target.getY() - box.minY;
            double dz = target.getZ() + 0.5D - maid.posZ;
            int steps = Math.max(1, (int) Math.ceil(Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz))) * 2.0D));
            for (int i = 1; i <= steps; i++) {
                double t = (double) i / steps;
                if (maid.world.collidesWithAnyBlock(box.offset(dx * t, dy * t, dz * t))) return false;
            }
            return true;
        }

        private boolean followCurrentRoute(EntityMaid maid, BlockPos target, double speed) {
            if (!route.isEmpty()) {
                while (index < route.size() && UnderwaterNavPolicy.reachedNode(
                        route.get(index).getX() + 0.5D - maid.posX,
                        route.get(index).getY() - maid.posY,
                        route.get(index).getZ() + 0.5D - maid.posZ)) {
                    index++;
                    waypointTicks = 0;
                }
                if (index >= route.size()) {
                    // 最后一段结束但目标本身在水里（例如悬停目标略偏离终点格心），补一段受控接近。
                    if (isWaterCell(maid.world, target) && maid.getDistanceSq(
                            target.getX() + 0.5D, target.getY(), target.getZ() + 0.5D) > 1.0D) {
                        return swimTowards(maid, target.getX() + 0.5D, target.getY(), target.getZ() + 0.5D, speed);
                    }
                    reset();
                    return false;
                }
                BlockPos next = route.get(index);
                waypointTicks++;
                if (waypointTicks <= UnderwaterNavPolicy.NODE_TIMEOUT && canSwimStep(maid, next)) {
                    return swimTowards(maid, next.getX() + 0.5D, next.getY(), next.getZ() + 0.5D, speed);
                }
                // 节点超时或水路被新方块封住：清掉失败路线，进入重算冷却。
                route = List.of();
                index = 0;
                waypointTicks = 0;
                scanCooldown = UnderwaterNavPolicy.RESCAN_INTERVAL;
                return false;
            }
            return false;
        }

        static boolean swimTowards(EntityMaid maid, double x, double y, double z, double speed) {
            double scale = Math.max(0.5D, Math.min(1.2D, speed));
            maid.setMoveForward(0.0F);
            maid.setMoveStrafing(0.0F);
            maid.getMoveHelper().setMoveTo(maid.posX, maid.posY, maid.posZ, 0.0D);
            maid.motionX = BreathSearchPolicy.swimHorizontalSpeed(x - maid.posX) * scale;
            maid.motionZ = BreathSearchPolicy.swimHorizontalSpeed(z - maid.posZ) * scale;
            maid.motionY = BreathSearchPolicy.swimVerticalSpeed(y - maid.posY);
            maid.fallDistance = 0.0F;
            maid.getLookHelper().setLookPosition(x, y + maid.getEyeHeight(), z, 30.0F, 30.0F);
            maid.setWaterSwimming(true);
            return true;
        }
    }
}
