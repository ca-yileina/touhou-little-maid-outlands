package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 缺氧时先检查正上方；有顶盖时从真实脚格搜索可游到的空气列。
 * 不走地面导航：1.12.2 的游泳起点会被抬到水柱顶端，可能落在实心顶盖里。
 */
public final class MaidBreathAir {

    /** 搜索半径，对齐上游 {@code AIR_SEARCH_RANGE = 16}（含垂直方向）。 */
    public static final int AIR_SEARCH_RANGE = 16;

    public static final int NODE_BUDGET = 2048;
    public static final int WAYPOINT_TIMEOUT = 30;

    /** 每 N tick 才重扫一次，避免深水里每帧重建路径。 */
    public static final int RESCAN_INTERVAL = 10;

    private MaidBreathAir() {}

    /**
     * 该格能否呼吸：非流体、无碰撞（能容下一只女仆）。
     * 对齐上游 {@code givesAir}：
     * {@code noFluid && collisionShape.isEmpty()}。
     *
     * <p>1.12.2 没有气泡柱，故不特判；岩浆同样是不可呼吸流体，
     * 用 {@link Material#isLiquid()} 一并排除。
     */
    public static boolean givesAir(World world, BlockPos pos) {
        if (pos.getY() < 0 || pos.getY() >= world.getHeight() || !world.isBlockLoaded(pos)) return false;
        IBlockState state = world.getBlockState(pos);
        Material material = state.getMaterial();
        if (material.isLiquid()) return false;
        return state.getCollisionBoundingBox(world, pos) == Block.NULL_AABB;
    }

    public static boolean canSurface(EntityMaid maid) {
        World world = maid.world;
        BlockPos feet = new BlockPos(maid.posX, maid.getEntityBoundingBox().minY, maid.posZ);
        for (int height = 1; height <= AIR_SEARCH_RANGE; height++) {
            BlockPos pos = feet.up(height);
            if (givesAir(world, pos)) {
                double rise = Math.max(0.0D, pos.getY() + 0.1D - maid.posY - maid.getEyeHeight());
                return !world.collidesWithAnyBlock(maid.getEntityBoundingBox().expand(0.0D, rise, 0.0D));
            }
            if (!isWater(world, pos)) return false;
        }
        return false;
    }

    /**
     * 从真实脚格走六向相邻水格。首次到达可抬头呼吸的水格即停止；
     * 搜索期间只读取已加载方块，节点去重且总数封顶。
     */
    public static List<BlockPos> findRoute(EntityMaid maid, BlockPos avoid) {
        World world = maid.world;
        BlockPos start = new BlockPos(maid.posX, maid.getEntityBoundingBox().minY, maid.posZ);
        if (!isWater(world, start)) return List.of();
        AxisAlignedBB body = maid.getEntityBoundingBox().offset(-maid.posX, -maid.posY, -maid.posZ);
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        parent.put(start, null);
        queue.add(start);
        while (!queue.isEmpty()) {
            BlockPos current = queue.remove();
            if (!current.equals(start) && !current.equals(avoid)
                    && canBreatheAt(world, body, current, maid.getEyeHeight())) {
                List<BlockPos> route = new ArrayList<>();
                for (BlockPos step = current; !step.equals(start); step = parent.get(step)) route.add(step);
                Collections.reverse(route);
                return route;
            }
            if (parent.size() >= NODE_BUDGET) continue;
            AxisAlignedBB from = current.equals(start) ? maid.getEntityBoundingBox() : bodyAt(body, current);
            for (EnumFacing direction : EnumFacing.VALUES) {
                BlockPos next = current.offset(direction);
                if (Math.abs(next.getX() - start.getX()) > AIR_SEARCH_RANGE
                        || Math.abs(next.getY() - start.getY()) > AIR_SEARCH_RANGE
                        || Math.abs(next.getZ() - start.getZ()) > AIR_SEARCH_RANGE
                        || parent.containsKey(next) || !isWater(world, next)
                        || world.collidesWithAnyBlock(from.union(bodyAt(body, next)))) continue;
                parent.put(next, current);
                queue.add(next);
                if (parent.size() >= NODE_BUDGET) break;
            }
        }
        return List.of();
    }

    public static boolean canSwimTo(EntityMaid maid, BlockPos next) {
        AxisAlignedBB box = maid.getEntityBoundingBox();
        AxisAlignedBB body = box.offset(-maid.posX, -maid.posY, -maid.posZ);
        return isWater(maid.world, next) && !maid.world.collidesWithAnyBlock(box.union(bodyAt(body, next)));
    }

    private static boolean canBreatheAt(World world, AxisAlignedBB body, BlockPos feet, float eyeHeight) {
        double rise = Math.max(0.0D, 1.1D - eyeHeight);
        return givesAir(world, feet.up())
                && !world.collidesWithAnyBlock(bodyAt(body, feet).expand(0.0D, rise, 0.0D));
    }

    private static AxisAlignedBB bodyAt(AxisAlignedBB body, BlockPos feet) {
        return body.offset(feet.getX() + 0.5D, feet.getY(), feet.getZ() + 0.5D);
    }

    private static boolean isWater(World world, BlockPos pos) {
        return pos.getY() >= 0 && pos.getY() < world.getHeight() && world.isBlockLoaded(pos)
                && world.getBlockState(pos).getMaterial() == Material.WATER;
    }
}
