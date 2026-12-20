package com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidMovement;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception;
import net.minecraft.block.BlockFenceGate;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLiving;
import net.minecraft.pathfinding.PathNodeType;
import net.minecraft.pathfinding.PathPoint;
import net.minecraft.pathfinding.WalkNodeProcessor;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;

/**
 * <b>女仆节点处理器</b> —— 对齐 26.1 {@code MaidNodeEvaluator}。
 *
 * <p>上游在 {@code getMaidBlockPathTypeRaw} 里做了三件本地原先没做的事：
 * <ol>
 *   <li>{@code MAID_AVOID_BLOCK} 标签里的方块改判 {@code DAMAGING}（主动绕开危险方块）；</li>
 *   <li>关闭的<b>栅栏门</b>当 {@code DOOR_WOOD_CLOSED} 处理，配置允许时可以穿过；</li>
 *   <li>{@code isWithinHome(pos)} 之外的格子直接 {@code BLOCKED}，把家园半径下沉到寻路层。</li>
 * </ol>
 *
 * <p><b>v145 补齐 2 与 3。</b>第 1 项在旧版已用 {@link MaidMovement#isHazard}
 * 落地；但 1.12.2 的 {@code WalkNodeProcessor#getPathNodeTypeRaw} 对关闭的
 * {@code BlockFenceGate} 返回 {@link PathNodeType#FENCE}（priority -1），
 * A* 根本不会把路径算到栅栏门上 —— {@code MaidDoors} 里那段「开栅栏门」
 * 的代码于是永远等不到执行机会。玩家看到的是：牧场明明留了门，女仆绕着
 * 整圈栅栏走，或者干脆站在栏外发呆。
 *
 * <p><b>为什么返回 DOOR_OPEN 而不是 DOOR_WOOD_CLOSED</b>：1.12.2 的
 * 10 参数 {@code getPathNodeType} 只有在 {@code canEnterDoors && canOpenDoors}
 * 时才把 {@code DOOR_WOOD_CLOSED} 放行，而 {@code canOpenDoors} 是全局开关，
 * 无法区分「木门」与「栅栏门」。{@code DOOR_OPEN} 只要求 {@code canEnterDoors}
 * （{@link MaidPathNavigate} 恒开），因此在栅栏门这一格上表达「配置允许就
 * 当作可通行」，不会把「开门=关」时的木门一起放行。开门动作仍由
 * {@code MaidDoors} 在路径经过时执行。
 *
 * <p><b>家园边界的软约束</b>：只在<b>女仆自己还在范围内</b>时才把范围外的
 * 格子判死。否则玩家用拴绳/传送把家模式女仆带出去之后，A* 会把所有格子
 * 都判 {@code BLOCKED}，她再也走不回来 —— 上游靠 {@code MaidTeleportManager}
 * 兜底，本地没有等价物，只能在这里留一条回家的路。
 */
public final class MaidWalkNodeProcessor extends WalkNodeProcessor {

    /** 是否允许穿过关闭的栅栏门 —— 跟随独立的栅栏门配置。 */
    private boolean openFenceGate = true;
    private boolean activeClimbing;

    /** 补齐原版地面 A* 遗漏的梯子垂直边，且只允许从梯子向上爬。 */
    @Override
    public int findPathOptions(PathPoint[] options, PathPoint node, PathPoint target, float maxDistance) {
        int count = super.findPathOptions(options, node, target, maxDistance);
        if (!activeClimbing) return count;
        BlockPos feet = new BlockPos(node.x, node.y, node.z);
        boolean ladder = isLadder(feet);
        for (int dy = -1; dy <= 1; dy += 2) {
            BlockPos to = feet.add(0, dy, 0);
            if (to.getY() < 1 || to.getY() >= 255 || count >= options.length) continue;
            if (!(dy > 0 ? ladder : isLadder(to))) continue;
            PathNodeType type = getPathNodeType(blockaccess, to.getX(), to.getY(), to.getZ(), entity,
                    entitySizeX, entitySizeY, entitySizeZ, canOpenDoors, canEnterDoors);
            if (type != PathNodeType.OPEN && type != PathNodeType.WALKABLE) continue;
            PathPoint next = openPoint(to.getX(), to.getY(), to.getZ());
            if (next.visited || next.distanceTo(target) >= maxDistance) continue;
            next.nodeType = PathNodeType.WALKABLE;
            options[count++] = next;
        }
        return count;
    }

    private boolean isLadder(BlockPos pos) {
        IBlockState state = blockaccess.getBlockState(pos);
        return state.getBlock().isLadder(state, entity.world, pos, entity);
    }

    /** 家园约束的中心与半径平方；{@code null} 表示本次寻路不做家园约束。 */
    private BlockPos homeCenter;
    private double homeRadiusSq;
    private boolean homeLimited;

    public void setOpenFenceGate(boolean openFenceGate) {
        this.openFenceGate = openFenceGate;
    }

    public boolean getOpenFenceGate() {
        return this.openFenceGate;
    }

    /**
     * 每次 {@code PathFinder} 开始时刷新家园约束的缓存。
     *
     * <p>不逐格调用 {@link MaidPerception#withinHome}：A* 一次要问上万个格子，
     * 每次都读 {@code DataManager} 太浪费。这里把同一套规则（中心非 ORIGIN、
     * 半径 &gt; 0、自身在范围内）在 init 时算一次，之后只做距离比较。
     */
    @Override
    public void init(IBlockAccess world, EntityLiving entity) {
        super.init(world, entity);
        this.homeCenter = null;
        this.homeLimited = false;
        this.activeClimbing = entity instanceof EntityMaid maid
                && maid.getConfigData().enabled(
                        com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26.Flag.CLIMBING);
        if (!(entity instanceof EntityMaid maid) || !maid.isHomeModeEnable()) return;

        BlockPos center = maid.getRestrictCenter();
        double radius = maid.getRestrictRadius();
        if (center == null || BlockPos.ORIGIN.equals(center) || radius <= 0.0D) return;

        BlockPos self = new BlockPos(maid.posX, maid.posY, maid.posZ);
        // 与 MaidPerception.withinHome 同一判据：自己在范围外时不设边界。
        if (!MaidPerception.withinHome(maid, self)) return;

        this.homeCenter = center;
        this.homeRadiusSq = radius * radius;
        this.homeLimited = true;
    }

    @Override
    protected PathNodeType getPathNodeTypeRaw(IBlockAccess world, int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);

        // 家园边界：范围外一律不可通行（仅当女仆自己在范围内，见类注释）。
        // 与 MaidPerception.withinHome / 上游 MaidNodeEvaluator.java:91 严格同一判据：
        // 可通行 ⟺ distanceSq < radius²，故恰在边界格（== radius²）按范围外 BLOCKED，
        // 不再比 withinHome 多放行一圈（r15 把 withinHome 改为严格 < 后此处需同步）。
        if (this.homeLimited && this.homeCenter.distanceSq(pos) >= this.homeRadiusSq) {
            return PathNodeType.BLOCKED;
        }

        PathNodeType type = super.getPathNodeTypeRaw(world, x, y, z);

        // 关闭的栅栏门：原版判 FENCE（不可通行），这里按配置放行。
        // 必须确认是 BlockFenceGate —— BlockFence / BlockWall 也返回 FENCE，
        // 把普通栅栏放行会让女仆直接穿墙。
        if (type == PathNodeType.FENCE && this.openFenceGate) {
            IBlockState state = world.getBlockState(pos);
            if (state.getBlock() instanceof BlockFenceGate && !state.getValue(BlockFenceGate.OPEN)) {
                return PathNodeType.DOOR_OPEN;
            }
        }
        return type;
    }

    /**
     * 危险方块改判 —— 旧版已有的能力，v145 保持原样。
     *
     * <p>{@code WalkNodeProcessor} 的 10 参数版会逐格调用这个 4 参数版，
     * {@code findPathOptions}（A* 生成候选）与 {@code PathNavigateGround#isSafeToStandAt}
     * （路径平滑的可站检查）最终都走它，所以覆写这一处即可让「危险格」在
     * 寻路与直通检查里同时生效。
     *
     * <p>返回 {@link PathNodeType#DAMAGE_OTHER}（priority {@code -1.0F}）而不是
     * {@code BLOCKED}：两者在 A* 里都会被排除，但 {@code DAMAGE_OTHER} 保留了
     * 「这是伤害格而非墙」的语义，与 {@code isSafeToStandAt} 的既有分支一致。
     */
    @Override
    public PathNodeType getPathNodeType(IBlockAccess world, int x, int y, int z) {
        PathNodeType type = super.getPathNodeType(world, x, y, z);
        // 只升级「原版认为能走」的格子；已经是 BLOCKED / LAVA / DAMAGE_* 的
        // 保持原判，避免把门、栅栏门等 1.12.2 的特殊语义意外改掉。
        if (type != PathNodeType.OPEN && type != PathNodeType.WALKABLE) {
            return type;
        }
        IBlockState state = world.getBlockState(new BlockPos(x, y, z));
        if (MaidMovement.isHazard(state)) {
            return PathNodeType.DAMAGE_OTHER;
        }
        // r17：站立型地面危险方块（岩浆块 / 仙人掌顶）占的是脚下格 (y-1)，身体格 (y) 是空气，
        // 只判身体格会漏掉 → 女仆主动寻路踩上岩浆块反复掉血。镜像上游 MaidNodeEvaluator.java:71-82
        // 用 y-1 的 DAMAGING 传播：WALKABLE 节点再查地板格，命中危险则同样改判 DAMAGE_OTHER。
        // isSafeToStandAt 也经此 4 参覆写，一处即可让「寻路 + 平滑」同时绕开。
        if (type == PathNodeType.WALKABLE
                && MaidMovement.isHazard(world.getBlockState(new BlockPos(x, y - 1, z)))) {
            return PathNodeType.DAMAGE_OTHER;
        }
        return type;
    }
}
