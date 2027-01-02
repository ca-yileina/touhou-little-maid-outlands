package com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26;
import net.minecraft.entity.EntityLivingBase;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidMovement;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.pathfinding.Path;
import net.minecraft.pathfinding.PathFinder;
import net.minecraft.pathfinding.PathNavigateGround;
import net.minecraft.pathfinding.PathPoint;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * <b>女仆专用导航器</b> —— 对齐 26.1 {@code MaidPathNavigation}。
 *
 * <p>此前工程直接沿用 {@link PathNavigateGround}，有三个玩家能直接看到的硬伤：
 * <ol>
 *   <li><b>不跨水</b>：1.12.2 的 {@code PathNodeType.WATER} 默认代价是
 *       {@code 8.0F}（每格），A* 会绕开任意宽度的水域；且 {@code canSwim}
 *       为 false 时 {@code canNavigate()} 要求 {@code onGround}，女仆一浮在
 *       水里整个寻路就停摆 —— 表现是「站在浅水/河边一动不动」。</li>
 *   <li><b>算不出路就发呆</b>：关着的门、Board 里的目标点都会让
 *       {@code tryMoveToXYZ} 返回 false，实体原地不动。</li>
 *   <li><b>不绕危险地形</b>：{@code MAGMA} 在寻路里是 {@code WALKABLE}，
 *       {@code FIRE} 是 {@code OPEN}，A* 会把女仆直接带上去。</li>
 * </ol>
 *
 * <p>对应到 26.1，上游是三处配合：
 * {@code MaidPathNavigation#createPathFinder} 开 {@code setCanFloat(true)}、
 * {@code MaidSwimManager} 把 {@code WATER} 代价设为 0、
 * {@code MaidNodeEvaluator} 把危险方块改判为 {@code DAMAGING}。
 * 1.12.2 没有 NodeEvaluator / MoveControl，等价落点是：
 * <ul>
 *   <li>{@link #getPathFinder()} 换上 {@link MaidWalkNodeProcessor}；</li>
 *   <li>{@link #setCanSwim(boolean)}（构造里开）= 上游 {@code setCanFloat}；</li>
 *   <li>{@code EntityMaid} 里 {@code setPathPriority(WATER, 0)} 与
 *       {@code stepHeight = 1.0F}（见该类的注释）；</li>
 *   <li>{@code MaidMovement.moveTo} 统一承载「寻路失败→直走」兜底。</li>
 * </ul>
 *
 * <p><b>v145：门与栅栏门终于能穿过去了。</b>{@code PathNavigateGround} 的两个
 * 开关在命名上极具误导性：
 * <ul>
 *   <li>{@code setEnterDoors(true)} → {@code nodeProcessor.setCanEnterDoors}，
 *       只表示「门洞不是墙」，<b>不</b>允许穿过关闭的门板；</li>
 *   <li>{@code setBreakDoors(true)} → {@code nodeProcessor.setCanOpenDoors}，
 *       才是「允许把关闭的木门当作可通行」的真开关（原版僵尸/村民用它）。</li>
 * </ul>
 * v144 之前只调了前者，于是 {@code MaidDoors} 那套开门逻辑（含
 * {@code openedCount} 自检）从来没有执行机会：A* 从一开始就把关闭的门
 * 判成 {@code BLOCKED}，路径根本不会经过门格。玩家看到的是女仆在屋里
 * 贴着墙来回走，或者干脆绕远路。{@link #setEnterDoors} 现在同时下发
 * {@code setBreakDoors} 与栅栏门放行，三者随同一个「开门」配置联动。
 *
 * <p><b>v145：{@link #canReach} 与主寻路共用配置。</b>旧版的探测每次都
 * {@code new PathFinder} + {@code new MaidWalkNodeProcessor}，新处理器是
 * 出厂默认（{@code canOpenDoors=false}）—— 于是「主寻路能穿过门，探测却
 * 说不可达」，战斗索敌会把门后的怪判成打不到。现在探测用持久化的
 * {@link #probeFinder()}，配置变更时置空重建。
 *
 * <p><b>构造期约束</b>：{@code getPathFinder()} 在 {@code EntityLiving} 的
 * 构造函数里执行，那时子类字段还没初始化，所以那里只能写死默认值
 * （{@code canEnterDoors=true / canSwim=true / 栅栏门放行}），与 v144 的
 * 行为一致；真实配置由 {@code EntityMaid.ensureDoorConfigApplied()} 在
 * 首个 tick 覆盖。
 */
public final class MaidPathNavigate extends PathNavigateGround {

    /** 与 {@code PathNavigateGround#getPathFinder} 的构造期默认值一致。 */
    private boolean enterDoors = true;
    private boolean breakDoors = false;
    private boolean canSwim = true;
    private boolean openFenceGate = true;
    private final com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidWaterNav.Runner waterRunner =
            new com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidWaterNav.Runner();
    private boolean waterFollowMode;
    private BlockPos waterFollowGoal;
    private double waterFollowSpeed = 1.0D;
    /** r44：统计主寻路 A* 调用次数与 clearPath 次数（供自检量化验证近战不再每 tick 清路径/重算路）。 */
    private static long pathSearchCalls;
    private static long pathClearCalls;

    public static long pathSearchCount() { return pathSearchCalls; }
    public static long pathClearCount() { return pathClearCalls; }

    @Override
    public net.minecraft.pathfinding.Path getPathToPos(net.minecraft.util.math.BlockPos pos) {
        pathSearchCalls++;
        return super.getPathToPos(pos);
    }

    /** 探测专用 PathFinder —— 只被 {@link #canReach} 使用，配置与主寻路一致。 */
    private PathFinder probeFinder;
    private final PathRetry retry = new PathRetry();

    public MaidPathNavigate(EntityLiving entity, World worldIn) {
        super(entity, worldIn);
        // 26.1 MaidPathNavigation: nodeEvaluator.setCanFloat(true)
        // 1.12.2 等价开关，同时解决三件事：
        //   1) canNavigate(): 水里浮着 (onGround=false) 时仍沿路径走，不再停摆；
        //   2) WalkNodeProcessor#getStart(): 起点落在水面而不是水底；
        //   3) 节点判定把水格纳入可行走区域。
        this.setCanSwim(true);
    }

    /** 原版 clearPath 只置空 currentPath，延迟的地形更新会重新寻向旧目标。 */
    @Override
    public void clearPath() {
        pathClearCalls++;
        tryUpdatePath = false;
        retry.clear();
        waterRunner.reset();
        waterFollowMode = false;
        super.clearPath();
    }

    @Override
    public boolean setPath(Path path, double speed) {
        waterFollowMode = false;
        if (path == null) tryUpdatePath = false;
        else retry.clear();
        return super.setPath(path, speed);
    }

    @Override
    public boolean tryMoveToEntityLiving(Entity target, double speed) {
        return moveTo(new BlockPos(target), target.getEntityId(), speed);
    }

    @Override
    public boolean tryMoveToXYZ(double x, double y, double z, double speed) {
        return moveTo(new BlockPos(x, y, z), Integer.MIN_VALUE, speed);
    }

    /** 1.12.2 地面导航的两种入口都以目标脚下 BlockPos 调用 getPathToPos。 */
    private boolean moveTo(BlockPos goal, int id, double speed) {
        // 跳跃途中暂时无法寻路，保留台阶路径。水中、梯上和有路径时不限制重算。
        if (!canNavigate()) return false;
        // 女仆眼睛入水且目标也在水中时，走三维水下路线，避免地面 A* 起点抬到水面/只沿水底走。
        EntityLivingBase target = goalEntityRef(id);
        if (entity.isInWater() && entity instanceof EntityMaid maid) {
            BlockPos goalPos = target != null
                    ? new BlockPos(target.posX, target.getEntityBoundingBox().minY, target.posZ) : goal;
            if ((target != null && target.isInWater() || goalIsSubmerged(goalPos))
                    && tryMoveToWaterTarget(maid, goalPos, speed, target != null)) {
                return true;
            }
            // 目标在岸上或水下路线不可达：退出水下接管，走常规地面/跨水 A*。
            if (waterFollowMode) {
                waterFollowMode = false;
                waterFollowGoal = null;
                waterRunner.reset();
                super.clearPath();
            }
        }
        boolean ground = entity.onGround && !entity.isInWater() && !entity.isOnLadder();
        long start = entity.getPosition().toLong();
        if (ground && noPath() && retry.waiting(start, goal.toLong(), id, entity.ticksExisted)) return false;
        // 原版换实体时若 A* 返回 null 会沿用旧路径，下一次还可能误命中新目标缓存。
        // 与方块目标一样把 null 交给 setPath，同步清掉旧路径和排队的重算。
        if (setPath(getPathToPos(goal), speed)) return true;
        if (ground) retry.record(start, goal.toLong(), id, entity.ticksExisted);
        return false;
    }

    private EntityLivingBase goalEntityRef(int id) {
        if (id == Integer.MIN_VALUE || entity.world == null) return null;
        Entity found = entity.world.getEntityByID(id);
        return found instanceof EntityLivingBase living ? living : null;
    }

    private boolean goalIsSubmerged(BlockPos goal) {
        return goal != null && entity.world.getBlockState(goal).getMaterial()
                == net.minecraft.block.material.Material.WATER;
    }

    @Override
    protected PathFinder getPathFinder() {
        // 构造期：子类字段尚未初始化，只能给与 v144 相同的默认值。
        MaidWalkNodeProcessor processor = new MaidWalkNodeProcessor();
        processor.setCanEnterDoors(true);
        processor.setCanSwim(true);
        processor.setOpenFenceGate(true);
        this.nodeProcessor = processor;
        return new PathFinder(processor);
    }

    /**
     * 按当前导航配置新建一个节点处理器 —— 供可达性 BFS 与探测复用。
     *
     * <p>必须复制全部四个开关。{@link PathFinder} 每次算路都会
     * {@code nodeProcessor.init(...)}，因此新实例不会污染正在执行的路径。
     */
    public MaidWalkNodeProcessor newNodeProcessor() {
        MaidWalkNodeProcessor processor = new MaidWalkNodeProcessor();
        processor.setCanEnterDoors(this.enterDoors);
        processor.setCanOpenDoors(this.breakDoors);
        processor.setCanSwim(this.canSwim);
        processor.setOpenFenceGate(this.openFenceGate);
        return processor;
    }

    public boolean getOpenFenceGate() {
        return this.openFenceGate;
    }

    /** 栅栏门放行开关。由女仆配置中的独立 FENCE_GATE 位下发，不跟随木门开关。 */
    public void setOpenFenceGate(boolean open) {
        this.openFenceGate = open;
        if (this.nodeProcessor instanceof MaidWalkNodeProcessor processor) {
            processor.setOpenFenceGate(open);
        }
        this.probeFinder = null;
    }

    /**
     * 是否处于「主动爬梯」状态：开启 CLIMBING 配置且女仆正挂在梯子上。
     *
     * <p>build212 只在导航层（{@link MaidWalkNodeProcessor}）生成了梯子垂直边，
     * 但原版 {@code MoveHelper} 只会推水平速度；女仆爬梯时受重力下滑、卡死。
     * 这里是缺失的<b>执行层</b>：让爬梯中的女仆即便 {@code onGround=false}
     * 也能继续沿路径走，并对纯垂直节点注入竖直速度。
     */
    private boolean activeLadder() {
        return entity instanceof EntityMaid maid
                && maid.getConfigData().enabled(MaidConfigData26.Flag.CLIMBING)
                && entity.isOnLadder();
    }

    @Override
    protected boolean canNavigate() {
        return super.canNavigate() || activeLadder();
    }

    /**
     * 显式发起水下三维移动（供跟随、近战追击或工作层调用）。目标在水里时直接接管，
     * 不生成地面 {@code Path}；返回 false 表示无法沿水路到达或已不适用。
     */
    public boolean tryMoveToWaterTarget(EntityMaid maid, BlockPos goal, double speed, boolean goalInWater) {
        if (maid == null || goal == null || !maid.isInWater() || !canNavigate()) return false;
        boolean sameGoal = waterFollowMode && waterFollowGoal != null
                && waterFollowGoal.distanceSq(goal) <= 4.0D;
        if (sameGoal && waterRunner.isActive()) {
            waterFollowGoal = goal;
            waterFollowSpeed = speed;
            return waterRunner.isActive();
        }
        super.clearPath();
        MaidMovement.stopDirectMove(maid);
        boolean active = waterRunner.tick(maid, goal, speed);
        waterFollowMode = active || waterRunner.isReached();
        waterFollowGoal = waterFollowMode ? goal : null;
        waterFollowSpeed = speed;
        return waterFollowMode;
    }

    /** 本 tick 是否已由水下路线驱动（供 {@code MaidWater.tick} 设置姿态与蹬水）。 */
    public boolean isWaterPathDriven() { return waterFollowMode && waterRunner.isActive(); }

    /** 若女仆有水下三维目标（由上层设置），每 tick 前驱进一次；未接管返回 false。 */
    public boolean tickWaterFollow(EntityMaid maid) {
        if (!waterFollowMode || !maid.isInWater() || waterFollowGoal == null) {
            waterFollowMode = false;
            waterRunner.reset();
            return false;
        }
        // 水下路线由本方法推进，原版地面 currentPath 若同时存在会清掉。
        if (currentPath != null && !currentPath.isFinished()) super.clearPath();
        boolean active = waterRunner.tick(maid, waterFollowGoal, waterFollowSpeed);
        if (!active && !waterRunner.isReached()) {
            waterFollowMode = false;
            maid.setWaterSwimming(false);
            return false;
        }
        if (waterRunner.isReached()) maid.setWaterSwimming(true);
        return active;
    }

    /** 水下跟随已推进到目标附近（对应上层 FollowGoal 的停距语义）。 */
    public boolean isWaterGoalReached() { return waterFollowMode && waterRunner.isReached(); }

    /** 女仆沿水下路线游动时是否有真实前进意图（含相邻目标直游阶段）。 */
    public boolean isWaterFollowMode() { return waterFollowMode; }

    @Override
    public boolean noPath() {
        return super.noPath() && !waterFollowMode;
    }

    @Override
    public void onUpdateNavigation() {
        if (waterFollowMode) {
            // 水下路线由上层 tickWaterFollow 逐 tick 驱动 motion，这里只保证地面路径已清空。
            if (currentPath != null && !currentPath.isFinished()) super.clearPath();
            return;
        }
        super.onUpdateNavigation();
        if (noPath() || !activeLadder()) return;
        PathPoint next = currentPath.getPathPointFromIndex(currentPath.getCurrentPathIndex());
        BlockPos feet = entity.getPosition();
        // 只处理纯垂直节点（x/z 与脚下同格、y 不同）：水平移动交给原版 MoveHelper。
        if (feet.getX() != next.x || feet.getZ() != next.z || next.y == feet.getY()) return;
        // 对齐梯格中心，避免女仆卡在梯子边缘。
        entity.motionX = Math.max(-0.1, Math.min(0.1, next.x + 0.5 - entity.posX));
        entity.motionZ = Math.max(-0.1, Math.min(0.1, next.z + 0.5 - entity.posZ));
        entity.motionY = next.y > feet.getY() ? 0.21 : -0.15;
        entity.fallDistance = 0;
    }

    @Override
    public void setEnterDoors(boolean enterDoors) {
        super.setEnterDoors(enterDoors);
        this.enterDoors = enterDoors;
        // 栅栏门使用独立配置位，由 EntityMaid 在 setEnterDoors 后单独下发。
        this.probeFinder = null;
    }

    @Override
    public void setBreakDoors(boolean breakDoors) {
        super.setBreakDoors(breakDoors);
        this.breakDoors = breakDoors;
        this.probeFinder = null;
    }

    @Override
    public void setCanSwim(boolean canSwim) {
        super.setCanSwim(canSwim);
        this.canSwim = canSwim;
        this.probeFinder = null;
    }

    private PathFinder probeFinder() {
        if (this.probeFinder == null) {
            this.probeFinder = new PathFinder(this.newNodeProcessor());
        }
        return this.probeFinder;
    }

    /**
     * 纯探测：目标是否存在一条走得过去、且终点落在目标附近的路径。
     *
     * <p>对齐上游 {@code EntityMaid.canPathReach}（{@code createPath(pos,0)!=null
     * && path.canReach()}）。1.12.2 的 {@code Path} 没有 {@code canReach()}，
     * 用「终点非空且与目标相邻」等价替代。
     *
     * <p><b>关键：无副作用</b> —— 用独立的 {@link #probeFinder()} 直接算，
     * 不碰 {@code currentPath} / {@code targetPos}，因此探测不会打断女仆
     * 正在执行的跟随/逃跑导航。单个目标的探测成本仍是一次 A*，
     * 多目标场景请改用 {@link MaidReachability}（一次 BFS 覆盖整片区域）。
     */
    public boolean canReach(BlockPos target) {
        if (target == null || this.entity == null || this.world == null) return false;
        // 1.12.2 的 findPath 第 4 参是「搜索半径」，不是上游 createPath(pos, 0)
        // 里的到达判定范围。传 0.0F 会让 findPathOptions 的
        // `neighbor.distanceTo(target) < maxDistance` 剪枝恒假 —— 所有邻居都被
        // 丢弃，findPath 恒返回 null，canReach 永远 false。后果：溺水找不到空气块、
        // 在家餐找不到储物箱、娱乐座位可达性全失败。改用与主寻路一致的搜索半径。
        Path path = this.probeFinder().findPath(this.world, this.entity, target, this.getPathSearchRange());
        if (path == null || path.isFinished()) return false;
        net.minecraft.pathfinding.PathPoint end = path.getFinalPathPoint();
        if (end == null) return false;
        // 终点须落在目标水平相邻格内（允许站在方块上/旁边），过滤「看得见走不到」。
        int dx = Math.abs(end.x - target.getX());
        int dz = Math.abs(end.z - target.getZ());
        int dy = end.y - target.getY();
        return dx <= 1 && dz <= 1 && dy >= 0 && dy <= 1;
    }
}
