package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26;
import net.minecraft.block.Block;
import net.minecraft.block.BlockDoor;
import net.minecraft.block.BlockFenceGate;
import net.minecraft.block.properties.PropertyBool;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.SoundEvents;
import net.minecraft.pathfinding.Path;
import net.minecraft.pathfinding.PathPoint;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * <b>开门 / 关栅栏门</b> —— 对齐 26.1 {@code MaidInteractWithDoor}。
 *
 * <p>1.12.2 的 {@code PathNavigateGround#setEnterDoors(true)} 只让<b>寻路</b>认为
 * 门可以穿过，物理上那扇门还是关的 —— 女仆会一头撞在门板上然后卡住。
 * 上游是在 Brain 里加一个行为，沿着 {@code PATH} 记忆的当前节点与下一节点
 * 主动开关门；这里同样读导航器算出来的 {@link Path}，不重复寻路。
 *
 * <p><b>为什么不做成 {@code MaidGoal}</b>：26.1 的行为是并行运行的
 * {@code BehaviorControl}，而本项目的 {@link MaidGoalScheduler} 是「同一时刻
 * 只有一个目标」的互斥仲裁。把开门塞进仲裁器，会导致「每经过一扇门就抢占
 * 跟随/工作目标一次」，状态机抖动，玩家看到的是女仆在门口一顿一顿。
 * 开门不改变女仆想做什么，它是正交的环境交互，所以放在每 tick 的主循环里。
 *
 * <p>关闭规则与上游一致：自己开的门，走出去 8 格后关上；有人站在门口 2 格内
 * 则不关（避免夹住玩家/其他女仆）。另外加 10 秒强制上限，防止女仆被卡住时
 * 门永远开着。
 */
public final class MaidDoors {

    /** 多久检查一次（tick）。每 tick 读路径节点没必要。 */
    private static final int RECHECK_TICKS = 3;

    /** 走出这个距离就关门（上游 {@code SKIP_CLOSING_DOOR_IF_FURTHER_AWAY_THAN=8}）。 */
    private static final double CLOSE_DISTANCE = 8.0D;

    /** 有人在这个距离内就不关门，免得夹人。 */
    private static final double KEEP_OPEN_FOR_ENTITIES = 2.0D;

    /** 一扇门最多开这么久（tick）—— 10 秒。 */
    private static final int MAX_HOLD_TICKS = 200;

    /** 门坐标 → 打开的 game tick。 */
    private final Map<BlockPos, Integer> opened = new HashMap<>();

    private int cooldown;

    /** 供自检读取：本次会话一共开过几扇门。 */
    private int openedCount;

    public int openedCount() { return openedCount; }

    /**
     * 最近若干次开关门的轨迹（只保留十几条，O(1) 开销）。
     *
     * <p>排查「门明明是开的，计数却是 0」这类问题时，日志里只有结论没有过程，
     * 只能靠猜。把每次判定都记下来，自检失败时一次性打印。
     */
    private final java.util.ArrayDeque<String> trace = new java.util.ArrayDeque<>();

    public String trace() { return String.join(" | ", trace); }

    private void note(String event) {
        if (!trace.isEmpty() && trace.peekLast().equals(event)) return; // 连续重复不记
        if (trace.size() >= 14) trace.removeFirst();
        trace.addLast(event);
    }

    public void tick(EntityMaid maid) {
        if (maid.world == null || maid.world.isRemote) return;
        if (--cooldown > 0) return;
        cooldown = RECHECK_TICKS;

        // 关门与「有没有路径」无关：走完路也要把门带上
        closeDoors(maid);

        // 木门与栅栏门是两条独立配置：任一开启就继续扫描，只有两条都关才跳过。
        // 旧版只看 openDoor，导致「木门关、栅栏门开」时栅栏门永远打不开。
        if (!maid.getConfigData().openDoor()
                && !maid.getConfigData().enabled(MaidConfigData26.Flag.FENCE_GATE)) {
            note("cfgOff");
            return;
        }

        Path path = maid.getNavigator().getPath();
        if (path == null || path.isFinished()) {
            note("noPath,coll=" + maid.collidedHorizontally);
            // 兜底：v145 之前这是开门的主路径 —— A* 把关着的门判成墙，
            // 女仆只能撞上去再扫附近的门。v145 起 applyOpenDoor 补下了
            // setBreakDoors，A* 会直接算穿门路径，这里只用于「门被方块挡住 /
            // 路径暂时超时」等真正没有路径的情况，避免旧场景倒退。
            if (maid.collidedHorizontally) {
                probeNearbyDoors(maid);
            }
            return;
        }
        if (path.getCurrentPathIndex() % 5 == 0) {
            note("path@" + path.getCurrentPathIndex() + "/" + path.getCurrentPathLength());
        }

        int index = path.getCurrentPathIndex();
        int length = path.getCurrentPathLength();
        // 当前节点 + 下一节点：门可能在脚下的格子，也可能在前方一格
        for (int i = index; i <= index + 1 && i < length; i++) {
            PathPoint point = path.getPathPointFromIndex(i);
            BlockPos pos = new BlockPos(point.x, point.y, point.z);
            openAt(maid, pos);
            openAt(maid, pos.up());
        }
    }

    /** 扫女仆周围 3 格（上下各 1 格）内的门并打开。只在撞墙时调用。 */
    private void probeNearbyDoors(EntityMaid maid) {
        note("probe");
        BlockPos base = new BlockPos(maid.posX, maid.posY, maid.posZ);
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -3; dz <= 3; dz++) {
                    openAt(maid, base.add(dx, dy, dz));
                }
            }
        }
    }

    private void openAt(EntityMaid maid, BlockPos pos) {
        IBlockState state = maid.world.getBlockState(pos);
        Block block = state.getBlock();

        // 木门：需 openDoor 配置开启，且排除铁门（原版铁门只能被红石开启）。
        if (block instanceof BlockDoor && maid.getConfigData().openDoor()
                && state.getMaterial() != net.minecraft.block.material.Material.IRON) {
            if (!BlockDoor.isOpen(maid.world, pos)) {
                // 上游同样的调用：toggleDoor 会同时改上下两格并发开门音效
                ((BlockDoor) block).toggleDoor(maid.world, pos, true);
                note("open@" + pos);
                remember(maid, pos);
                this.openedCount++;
            } else {
                note("already@" + pos);
            }
            return;
        }

        // 栅栏门：走独立的 FENCE_GATE 配置位，不受木门开关影响。
        if (block instanceof BlockFenceGate
                && maid.getConfigData().enabled(MaidConfigData26.Flag.FENCE_GATE)) {
            PropertyBool open = BlockFenceGate.OPEN;
            if (!state.getValue(open)) {
                maid.world.setBlockState(pos, state.withProperty(open, true), 10);
                maid.world.playSound(null, pos, SoundEvents.BLOCK_FENCE_GATE_OPEN,
                        SoundCategory.BLOCKS, 1.0F,
                        0.9F + maid.world.rand.nextFloat() * 0.1F);
                note("gate@" + pos);
                remember(maid, pos);
                this.openedCount++;
            }
        }
    }

    /**
     * 记下「这扇门是我开的」，走出去之后要负责带上。
     *
     * <p>{@code openedCount} 不在这里累加 —— 计数要回答的是「开了几次门」，
     * 不该被「同一扇门是否已经记过」影响。
     */
    private void remember(EntityMaid maid, BlockPos pos) {
        this.opened.putIfAbsent(pos.toImmutable(), maid.ticksExisted);
    }

    private void closeDoors(EntityMaid maid) {
        if (this.opened.isEmpty()) return;

        Iterator<Map.Entry<BlockPos, Integer>> it = this.opened.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Integer> entry = it.next();
            BlockPos pos = entry.getKey();
            double distSq = maid.getDistanceSqToCenter(pos);
            boolean tooFar = distSq > CLOSE_DISTANCE * CLOSE_DISTANCE;
            boolean expired = maid.ticksExisted - entry.getValue() > MAX_HOLD_TICKS;
            if (!tooFar && !expired) continue;

            // 有人贴着门就先开着，下一轮再看。
            // v71：旧版这两条 continue 无条件执行，把 expired 的「10 秒
            // 强制上限」也一起挡掉了 —— 女仆卡在门口 2 格内时门会永远开着，
            // 与类注释承诺的行为正好相反。超时是兜底，优先级高于避让。
            if (!expired) {
                if (distSq < KEEP_OPEN_FOR_ENTITIES * KEEP_OPEN_FOR_ENTITIES) continue;
                if (maid.world.isAnyPlayerWithinRangeAt(pos.getX() + 0.5D, pos.getY() + 0.5D,
                        pos.getZ() + 0.5D, KEEP_OPEN_FOR_ENTITIES)) {
                    continue;
                }
            }

            closeAt(maid, pos);
            note("close@" + pos);
            it.remove();
        }
    }

    private void closeAt(EntityMaid maid, BlockPos pos) {
        IBlockState state = maid.world.getBlockState(pos);
        Block block = state.getBlock();
        if (block instanceof BlockDoor) {
            if (BlockDoor.isOpen(maid.world, pos)) {
                ((BlockDoor) block).toggleDoor(maid.world, pos, false);
            }
        } else if (block instanceof BlockFenceGate) {
            PropertyBool open = BlockFenceGate.OPEN;
            if (state.getValue(open)) {
                maid.world.setBlockState(pos, state.withProperty(open, false), 10);
                maid.world.playSound(null, pos, SoundEvents.BLOCK_FENCE_GATE_CLOSE,
                        SoundCategory.BLOCKS, 1.0F,
                        0.9F + maid.world.rand.nextFloat() * 0.1F);
            }
        }
    }
}
