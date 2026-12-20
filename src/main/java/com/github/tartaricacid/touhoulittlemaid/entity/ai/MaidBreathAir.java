package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

/**
 * <b>缺氧求生：主动寻找可呼吸位置</b> —— 对齐 26.1
 * {@code MaidBreathAirTask#findAirPosition} + {@code MaidPathFindingBFS}。
 *
 * <p>上游在 {@code air < 100} 时，用 BFS 从女仆所在格向外扩散，找第一个
 * {@code givesAir}（无流体、无碰撞）且 {@code canPathReach} 的格子设为行走目标；
 * 找不到则取当前列的海平面上方，再取海平面 5×5 邻域。
 * 1.12.2 没有 {@code NodeEvaluator} / BFS 的轻量查询接口，这里用
 * <b>分层候选点 + 逐个 canReach 探测</b>做语义等价：候选点按「离女仆由近到远」
 * 生成，取第一个既给出空气又可达的点。可达性复用
 * {@code MaidPathNavigate.canReach()}（纯探测、无副作用）。
 *
 * <p><b>为什么先判正上方</b>：绝大多数溺水只需要浮上去。若正上方就能呼吸，
 * 直接上浮即可，不必也不该改水平导航去抢 Goal 的路径——这与上游
 * 「BFS 命中的是最近点、通常就是上方」的结果一致，且把导航冲突降到最低。
 * 只有当头顶被实心方块挡住（水下洞穴 / 船底 / 冰层）时，才侧向找出口并导航。
 *
 * <p>所有扫描都是读操作；{@link #candidates} 是不依赖世界对象的纯函数，
 * 便于离线契约校验（tools/verify_breath_air.py）。
 *
 * @upstream 26.1 entity/ai/brain/task/MaidBreathAirTask.java
 *           + entity/passive/MaidPathFindingBFS.java
 */
public final class MaidBreathAir {

    /** 搜索半径，对齐上游 {@code AIR_SEARCH_RANGE = 16}（含垂直方向）。 */
    public static final int AIR_SEARCH_RANGE = 16;

    /** 海平面邻域半径：上游 {@code seaLevelOffset = 2} → 5×5。 */
    public static final int SEA_LEVEL_OFFSET = 2;

    /** 每 N tick 才重扫一次，避免深水里每帧 A*。 */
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
        IBlockState state = world.getBlockState(pos);
        Material material = state.getMaterial();
        if (material.isLiquid()) return false;
        return state.getCollisionBoundingBox(world, pos) == Block.NULL_AABB;
    }

    /**
     * 生成候选呼吸点，顺序即「优先级：由近到远」。纯函数，无世界依赖。
     *
     * <ol>
     *   <li>当前列正上方 1..radius 格（最快出水路径）；</li>
     *   <li>当前列的海平面 +1（上游 fallback 第一档）；</li>
     *   <li>海平面 5×5 邻域（上游 fallback 第二档）；</li>
     *   <li>当前高度的水平同心方环，半径 1..radius（侧向找出口）。</li>
     * </ol>
     *
     * <p>不做全局去重：同一格可能在多档出现，但 {@code givesAir} 判定很便宜，
     * 且「先近后远」的顺序本身就要求保留档内次序。调用方命中即停。
     */
    public static List<BlockPos> candidates(BlockPos center, int seaLevel, int radius) {
        List<BlockPos> out = new ArrayList<>();

        // 1) 当前列向上逐格 —— 绝大多数情况下第 1 个就命中
        for (int dy = 1; dy <= radius; dy++) {
            out.add(center.up(dy));
        }

        // 2) 当前列的海平面上方一格
        BlockPos sea = new BlockPos(center.getX(), seaLevel + 1, center.getZ());
        out.add(sea);

        // 3) 海平面 5×5 邻域
        for (int dx = -SEA_LEVEL_OFFSET; dx <= SEA_LEVEL_OFFSET; dx++) {
            for (int dz = -SEA_LEVEL_OFFSET; dz <= SEA_LEVEL_OFFSET; dz++) {
                if (dx != 0 || dz != 0) {
                    out.add(sea.add(dx, 0, dz));
                }
            }
        }

        // 4) 当前高度的水平同心方环，按半径由小到大
        for (int r = 1; r <= radius; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) == r) {
                        out.add(center.add(dx, 0, dz));
                    }
                }
            }
        }
        return out;
    }
}
