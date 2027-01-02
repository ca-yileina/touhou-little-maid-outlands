package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.playbook.TrumpetPolicy;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * 女仆安全传送落点检查与搜索（供岗位回岗与小号召回共用）。
 */
public final class TeleportSafety {

    private TeleportSafety() {
    }

    /** 判断以 pos 作为脚部位置能否安全站立（下方固体、脚与头非固体且非危险液体）。 */
    public static boolean canStandAt(World world, BlockPos pos) {
        if (world == null || pos == null) return false;
        if (pos.getY() < world.getSeaLevel() - 120 || pos.getY() > 255) return false;
        if (!world.isBlockLoaded(pos)) return false;
        IBlockState below = world.getBlockState(pos.down());
        if (!below.getMaterial().isSolid()) return false;
        IBlockState foot = world.getBlockState(pos);
        IBlockState head = world.getBlockState(pos.up());
        if (foot.getMaterial() == Material.WATER || foot.getMaterial() == Material.LAVA
                || head.getMaterial() == Material.WATER || head.getMaterial() == Material.LAVA) {
            return false;
        }
        if (foot.getBlock() == Blocks.FIRE || foot.getBlock() == Blocks.LAVA || foot.getBlock() == Blocks.MAGMA) return false;
        if (head.getBlock() == Blocks.FIRE || head.getBlock() == Blocks.LAVA) return false;
        return !foot.getBlock().isFullCube(foot) && !head.getBlock().isFullCube(head)
                && !foot.getBlock().isNormalCube(foot) && !head.getBlock().isNormalCube(head);
    }

    /**
     * 在目标点附近寻找安全落点（向上找空间，再向下贴近地面）。
     * maxRadiusXZ 控制水平搜索半径，maxYOffset 控制垂直搜索偏移范围。
     */
    public static BlockPos findSafeLanding(World world, BlockPos center, int maxRadiusXZ, int maxYOffset) {
        if (world == null || center == null) return null;
        BlockPos p = searchNear(world, center, maxRadiusXZ, maxYOffset);
        return p;
    }

    private static BlockPos searchNear(World world, BlockPos center, int maxRadiusXZ, int maxYOffset) {
        int cx = center.getX();
        int cy = center.getY();
        int cz = center.getZ();
        // 先精确点本身，再向外扩方形环，垂直先上后下
        for (int r = 0; r <= maxRadiusXZ; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    for (int dy = 0; dy <= maxYOffset; dy++) {
                        for (int sign : (dy == 0 ? new int[]{0} : new int[]{1, -1})) {
                            int y = cy + dy * sign;
                            BlockPos cand = new BlockPos(cx + dx, y, cz + dz);
                            if (canStandAt(world, cand)) return cand;
                        }
                    }
                }
            }
        }
        return null;
    }

    /** 小号专用：在玩家附近多女仆分散落点（避开已被本次占用的位置）。 */
    public static BlockPos findTrumpetSpot(World world, BlockPos playerPos, java.util.Set<Long> taken) {
        if (world == null || playerPos == null) return null;
        for (int[] off : TrumpetPolicy.OFFSETS) {
            for (int dy : TrumpetPolicy.DY_ORDER) {
                BlockPos cand = new BlockPos(playerPos.getX() + off[0], playerPos.getY() + dy, playerPos.getZ() + off[1]);
                if (taken != null && taken.contains(cand.toLong())) continue;
                if (canStandAt(world, cand)) {
                    if (taken != null) taken.add(cand.toLong());
                    return cand;
                }
            }
        }
        return null;
    }

    /** 向家模型偏移点尝试传送（对齐上游向上找到地面、避开水中）。 */
    public static boolean safeTeleport(net.minecraft.entity.Entity entity, BlockPos target) {
        if (entity == null || target == null || entity.world.isRemote) return false;
        BlockPos ground = target.down();
        // 对齐上游 TeleportHelper：向下找到固体地面（最多下查 8 格，避免把高空传进地底太深）
        BlockPos solid = null;
        for (int y = target.getY() + 4; y >= target.getY() - 12; y--) {
            BlockPos probe = new BlockPos(target.getX(), y, target.getZ());
            if (!entity.world.isBlockLoaded(probe)) break;
            IBlockState st = entity.world.getBlockState(probe);
            if (st.getMaterial().isSolid() && entity.world.getBlockState(probe.up()).getMaterial() != Material.LAVA) {
                solid = probe.up();
                break;
            }
        }
        BlockPos dest = solid != null && canStandAt(entity.world, solid) ? solid : findSafeLanding(entity.world, target, 3, 4);
        if (dest == null) return false;
        entity.dismountRidingEntity();
        entity.setPositionAndUpdate(dest.getX() + 0.5D, dest.getY(), dest.getZ() + 0.5D);
        return entity.isEntityAlive();
    }
}
