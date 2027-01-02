package com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidMovement;
import com.github.tartaricacid.touhoulittlemaid.playbook.ReachRange26;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.entity.Entity;
import net.minecraft.pathfinding.PathPoint;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * <b>可达性 BFS</b> —— 对齐 26.1 {@code MaidPathFindingBFS}。
 *
 * <p>上游的动机很直接：任务每 10~20 tick 就要在「一片候选方块」里挑一个
 * 走得到的（农田、火、暗处、雪、棋盘、牛、羊、掉落物……）。如果每个候选
 * 都跑一次 A*，成本随候选数量线性增长，只能像旧版这样退化成「取最近的，
 * 走不过去就下一轮再试同一个」—— 女仆于是对着沟对面的小麦原地转圈，
 * 玩家看到的是「任务不干活」。
 *
 * <p>上游用一次<b>从中心向外扩散的 BFS</b>，把整片可达区域标进
 * {@code CenterOffsetBlockPosSet}，之后每个候选只查一次集合，O(1)。
 * 本类是它的 1.12.2 等价物：
 * <ul>
 *   <li>节点展开复用 {@link MaidWalkNodeProcessor#findPathOptions} —— 与
 *       A* 完全相同的通行判定（门、栅栏门、水、危险方块、家园边界），
 *       不存在「BFS 说能走、A* 说不能走」的双标；</li>
 *   <li>扩散惰性进行：{@link #canReach} 只跑到命中或耗尽为止，
 *       最坏情况才铺满整个半径；</li>
 *   <li>{@link #MAX_NODES} 封顶，防止半径配到 32 格时在密集洞穴里
 *       把主线程拖住。</li>
 * </ul>
 *
 * <p>与上游的差异：上游按 {@code maxDistance + verticalSearchRange} 建
 * {@code PathNavigationRegion} 并缓存节点；1.12.2 没有 region 抽象，
 * 这里用「水平方形 + 垂直范围」直接过滤坐标，语义等价。
 */
public final class MaidReachability implements AutoCloseable {

    /**
     * 单次 BFS 的节点上限。
     *
     * <p>16 格半径的方形区域理论上有 33×33×13 ≈ 14k 格，实际可达区域
     * 通常只有几百到两千格；8192 足以覆盖开阔地，又能在洞穴/密林里
     * 及时收手。超出后视为「剩下的都不可达」，与上游 BFS 耗尽队列同义。
     */
    public static final int MAX_NODES = 8192;

    /** 邻居数组长度与 {@code PathFinder} 保持一致（1.12.2 为 32）。 */
    private static final int OPTION_CAPACITY = 32;

    private final EntityMaid maid;
    private final MaidWalkNodeProcessor processor;
    private final BlockPos center;
    private final int radius;
    private final int yRange;

    private final LongOpenHashSet visited = new LongOpenHashSet();
    private final ArrayDeque<PathPoint> queue = new ArrayDeque<>();
    private final PathPoint[] options = new PathPoint[OPTION_CAPACITY];

    private final PathPoint origin;
    private boolean finished;

    private MaidReachability(EntityMaid maid, MaidWalkNodeProcessor processor,
                             BlockPos center, int radius, int yRange) {
        this.maid = maid;
        this.processor = processor;
        this.radius = Math.max(1, radius);
        this.yRange = Math.max(1, yRange);

        World world = maid.world;
        PathPoint start = null;
        if (world != null && !world.isRemote) {
            this.processor.init(world, maid);
            start = this.processor.getStart();
        }
        // 边界中心必须用「实际的 BFS 起点」而不是女仆脚格：WalkNodeProcessor.getStart()
        // 在 canSwim && isInWater() 时会把起点上移到水面首个非水方块。若仍以脚格为
        // 中心，深水中起点 Y 可能高出水面数格，inBounds 按脚格±yRange 剪枝会把起点
        // 自身和它展开的邻居全部判为越界 → 队列立刻耗尽 → 深水里战斗索敌/拾取/喂羊
        // 等一切 BFS 查询恒 false，女仆对身边目标「视而不见」。改用起点坐标作中心，
        // 地面场景起点≈脚格几乎无变化，深水场景边界随之上移，语义自洽。
        this.center = start != null ? new BlockPos(start.x, start.y, start.z) : center;
        this.origin = start;
        if (start != null) {
            this.visited.add(key(start.x, start.y, start.z));
            this.queue.add(start);
        } else {
            this.finished = true;
        }
    }

    /**
     * 以女仆当前位置为中心创建 BFS。
     *
     * <p>配置从 {@link MaidPathNavigate#newNodeProcessor()} 取，确保与主寻路
     * 的门/栅栏门/游泳开关一致；导航器不是女仆专用类型时退回默认处理器
     * （保守：不放行门，但绝不会把能走的地方判死）。
     */
    public static MaidReachability around(EntityMaid maid, int radius, int yRange) {
        MaidWalkNodeProcessor processor = maid.getNavigator() instanceof MaidPathNavigate nav
                ? nav.newNodeProcessor()
                : new MaidWalkNodeProcessor();
        BlockPos center = new BlockPos(maid.posX, maid.posY, maid.posZ);
        return new MaidReachability(maid, processor, center, radius, yRange);
    }

    /**
     * 起点是否有效。
     *
     * <p>{@code getStart()} 在女仆卡进方块/悬空时可能返回 {@code null}，
     * 此时 BFS 没有任何种子，所有查询都会是 false。调用方应据此决定
     * 「本轮放弃」而不是误判「附近全不可达」。上游同样以空队列表达这一点。
     */
    public boolean isUsable() {
        return this.origin != null;
    }

    /** 目标格（或它上面一格）是否在已扩散的可达区域内。 */
    public boolean canReach(BlockPos pos) {
        if (pos == null || this.origin == null) return false;

        long key = pos.toLong();
        long keyUp = pos.up().toLong();
        // build169 修边界漏判：上游 canPathReachInternal 是 isVis(pos)||isVis(pos.above())，
        // 没有提前边界拒绝。旧版在 pos 越界时立即 return false，漏掉了 pos.up() 仍在
        // 界内且可达的情况（深水里 center 被上移时最易触发）。改为：pos 与 pos.up()
        // 都越界才直接 false；否则仍让 BFS 展开去查那一个在界内的 key。
        boolean posIn = inBounds(pos.getX(), pos.getY(), pos.getZ());
        boolean upIn = inBounds(pos.getX(), pos.getY() + 1, pos.getZ());
        if (!posIn && !upIn) return false;
        while (!this.finished && !this.visited.contains(key) && !this.visited.contains(keyUp)) advance();
        return this.visited.contains(key) || this.visited.contains(keyUp);
    }

    /** 实体脚部（或它脚下的地面格）是否可达。 */
    public boolean canReach(Entity entity) {
        if (entity == null) return false;
        return canReach(probePos(this.maid, entity));
    }

    /**
     * 目标格<b>自身或相邻一圈</b>是否可达 —— 对齐上游
     * {@code MaidMoveToBlockTask#checkPathReach} 的默认实现（3×3×3 邻域）。
     *
     * <p>为什么需要它：火、岩浆这类方块本身被 A* 判为伤害格，永远不会进
     * 可达集合；但「站在火旁边」是可达的。若只查目标格自身，灭火任务会
     * 认为满地的火全都够不着 —— 这正是上游把邻域检查做成默认实现的理由。
     * 作物/雪层这类可穿过的方块不受影响（自身即可达，第一步就命中）。
     */
    public boolean canReachAdjacent(BlockPos pos) {
        if (pos == null || this.origin == null) return false;
        if (canReach(pos)) return true;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (canReach(pos.add(dx, dy, dz))) return true;
                }
            }
        }
        return false;
    }

    /**
     * 按 BFS 扩散顺序找第一个满足条件的可达格。找不到返回 {@code null}。
     *
     * <p>扩散顺序是广度优先，因此结果近似「跳数最少」而非「欧氏最近」；
     * 对「找一片可站的农田/雪地」这类需求足够，且天然跳过墙后的候选。
     */
    public BlockPos findNearest(Predicate<BlockPos> predicate) {
        if (predicate == null || this.origin == null) return null;
        while (!this.finished) {
            PathPoint node = this.queue.peek();
            if (node == null) {
                this.finished = true;
                return null;
            }
            BlockPos pos = new BlockPos(node.x, node.y, node.z);
            if (predicate.test(pos)) return pos;
            advance();
        }
        return null;
    }

    /**
     * 候选方块里「最近且可达」的一个；全部不可达返回 {@code null}。
     *
     * <p>会按距离对传入列表排序（调用方传的是本次扫描新建的列表）。
     * 共享同一次 BFS，因此候选越多，相对一次 A* 的优势越明显。
     */
    public static BlockPos nearest(EntityMaid maid, List<BlockPos> candidates, int radius, int yRange) {
        return nearest(maid, candidates, radius, yRange, false);
    }

    /**
     * 同上，但可选「邻域可达」—— 处理火/岩浆这类自身不可站、只能站在旁边
     * 操作的目标（上游 {@code MaidMoveToBlockTask.checkPathReach} 的默认语义）。
     */
    public static BlockPos nearest(EntityMaid maid, List<BlockPos> candidates,
                                   int radius, int yRange, boolean adjacent) {
        if (candidates == null || candidates.isEmpty()) return null;
        candidates.sort(Comparator.comparingDouble(maid::getDistanceSqToCenter));
        try (MaidReachability reach = around(maid, radius, yRange)) {
            if (!reach.isUsable()) return null;
            for (BlockPos pos : candidates) {
                if (adjacent ? reach.canReachAdjacent(pos) : reach.canReach(pos)) return pos;
            }
        }
        return null;
    }

    /**
     * 候选实体里「最近且可达」的一个；全部不可达返回 {@code null}。
     *
     * <p>飞行目标（蝙蝠、烈焰人、恶魂）脚下是空气，直接探测它们的脚部坐标
     * 会因「终点必须与目标同高」恒为不可达 —— 与战斗索敌同一处理：
     * 向下找最近的可站地面格作为探测点。
     */
    public static <T extends Entity> T nearestEntity(EntityMaid maid, List<T> candidates,
                                                     int radius, int yRange) {
        if (candidates == null || candidates.isEmpty()) return null;
        candidates.sort(Comparator.comparingDouble(maid::getDistanceSq));
        try (MaidReachability reach = around(maid, radius, yRange)) {
            if (!reach.isUsable()) return null;
            for (T candidate : candidates) {
                if (reach.canReach(probePos(maid, candidate))) return candidate;
            }
        }
        return null;
    }

    /**
     * 可达性探测点：地面目标原样返回；悬空/飞行目标向下找最近的可站地面格。
     *
     * <p>找不到地面（深坑、空中结构）时保持原脚部坐标，维持旧行为，
     * 不误伤「能走到目标下方」的场景。
     */
    public static BlockPos probePos(EntityMaid maid, Entity target) {
        BlockPos feet = new BlockPos(target.posX, target.posY, target.posZ);
        World world = maid.world;
        if (world == null || !world.isBlockLoaded(feet)) return feet;
        if (MaidMovement.isSafeStand(world, feet)) return feet;
        for (int d = 1; d <= 12; d++) {
            BlockPos below = feet.down(d);
            if (!world.isBlockLoaded(below)) break;
            if (MaidMovement.isSafeStand(world, below)) return below;
        }
        return feet;
    }

    private void advance() {
        PathPoint node = this.queue.poll();
        if (node == null || this.visited.size() >= MAX_NODES) {
            this.finished = true;
            return;
        }
        expand(node);
    }

    private void expand(PathPoint node) {
        // target 传 origin：findPathOptions 用它做距离剪枝；null 虽然被 1.12.2
        // 的分支容忍，但传一个真实节点可以少走一些无用的邻居计算。
        int count = this.processor.findPathOptions(this.options, node, this.origin, this.radius * 2.0F + 2.0F);
        for (int i = 0; i < count; i++) {
            PathPoint next = this.options[i];
            if (next == null) continue;
            if (!inBounds(next.x, next.y, next.z)) continue;
            if (!this.visited.add(key(next.x, next.y, next.z))) continue;
            this.queue.add(next);
            if (this.visited.size() >= MAX_NODES) {
                this.finished = true;
                return;
            }
        }
    }

    /**
     * 坐标打包。直接复用 {@link BlockPos#toLong()} 的位布局，而不自己写一份
     * mask/shift —— 后者一旦与 MC 的常量漂移，就会出现「两个不同坐标撞 key」，
     * 表现为随机漏格，极难排查。临时 BlockPos 由 JIT 标量替换，实测可忽略。
     */
    private static long key(int x, int y, int z) {
        return new BlockPos(x, y, z).toLong();
    }

    private boolean inBounds(int x, int y, int z) {
        return ReachRange26.inRange(this.center.getX(), this.center.getY(), this.center.getZ(),
                this.radius, this.yRange, x, y, z);
    }

    @Override
    public void close() {
        this.finished = true;
        this.queue.clear();
        this.visited.clear();
    }
}
