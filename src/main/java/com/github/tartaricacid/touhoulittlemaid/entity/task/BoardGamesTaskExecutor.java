package com.github.tartaricacid.touhoulittlemaid.entity.task;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidTargets;
import com.github.tartaricacid.touhoulittlemaid.ai.ApproachMemory;
import com.github.tartaricacid.touhoulittlemaid.block.BlockBoardGame;

import com.github.tartaricacid.touhoulittlemaid.block.TileEntityJoy;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntitySit;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidReachability;
import com.github.tartaricacid.touhoulittlemaid.playbook.WorkRange26;
import net.minecraft.block.state.IBlockState;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

/**
 * <b>游戏任务（board_games）</b> —— 对齐 26.1 {@code TaskBoardGames}。
 *
 * <p>上游让女仆走到最近的棋盘旁、坐下，并与玩家对局（五子棋 / 中国象棋 /
 * 国际象棋，每个棋种都有完整 AI 与胜负判定）。build199 只做到「找棋盘 →
 * 走过去 → 坐下 → 按 {@code JoyType} 结算好感度」；<b>build211 起对局本身接通了</b>：
 * 落座后玩家空手右键棋盘落子，方块实体在搜索线程里算应手
 * （见 {@code block/TileEntity*Chess} 与 {@code api/game/**}）。
 *
 * <p>为什么值得先做这一步：{@code board_games} 是 21 个任务里此前唯一
 * <b>连执行器都没有</b>的（GUI 里永久置灰），同时卡住 3 条棋盘配方与
 * 3 个方块。补上后任务列表不再有「点了没用」的项，棋盘也成为可放置、
 * 可坐、可被 AI 使用的内容。
 *
 * <p>与 {@link com.github.tartaricacid.touhoulittlemaid.entity.JoySeating}
 * 的区别：那个是「休息时随便找个娱乐方块」，会坐书架/电脑/键盘；
 * 本执行器只在 {@code board_games} 任务下工作，且<b>只认棋盘</b>，
 * 否则女仆切到游戏任务却跑去敲键盘，行为语义就错了。
 */
public final class BoardGamesTaskExecutor implements MaidTaskExecutor {
    private final ApproachMemory<BlockPos> approach = new ApproachMemory<>();


    /** 搜索半径（格）。上游棋盘任务的范围与休息任务同量级。 */
    private static final double SEARCH_RADIUS = 8.0D;
    /** 到这个距离内直接坐下。 */
    private static final double SIT_DISTANCE_SQ = 4.0D;
    /** 重新扫描间隔（tick）：每 tick 扫 loadedTileEntityList 会掉帧。 */
    private static final int RESCAN_INTERVAL = 20;

    private long scanCooldown;
    private BlockPos target;

    @Override
    public String taskId() { return "board_games"; }

    @Override public boolean hasWorkTarget() { return this.target != null; }

    @Override public long nextIdleWorkTick(long now) {
        return this.target != null ? now : Math.max(this.scanCooldown, now + idleRetryTicks());
    }

    @Override
    public boolean canSitInJoy(EntityMaid maid, String joyType) {
        return "Gomoku".equals(joyType);
    }

    @Override
    public void reset() {
        approach.clear();
        this.target = null;
        this.scanCooldown = 0;
    }

    @Override
    public boolean tick(EntityMaid maid) {
        World world = maid.world;
        if (world == null || world.isRemote) return false;

        // 已经坐在棋盘上：保持姿势，好感度由 EntitySit 每 20 tick 结算
        if (maid.getRidingEntity() instanceof EntitySit sit) {
            String joy = sit.getJoyType();
            if (canSitInJoy(maid, joy)) {
                return true;
            }
            // 坐在书架/电脑上并不是「下棋」：站起来，继续找棋盘
            maid.dismountRidingEntity();
        }
        if (maid.isRiding()) return false;

        if (this.target != null && (!MaidPerception.withinHome(maid, this.target) || !isValidBoard(world, this.target))) {
            this.target = null;
        }
        if (this.target == null) {
            if (maid.ticksExisted < this.scanCooldown) return false;
            this.scanCooldown = (long) maid.ticksExisted + RESCAN_INTERVAL;
            this.target = findBoard(world, maid);
            if (this.target == null) return false;
        }

        if (!MaidTargets.take(maid, this.target)) {
            this.target = null;
            this.scanCooldown = 0;
            return false;
        }

        double distSq = maid.getDistanceSqToCenter(this.target);
        if (distSq > SIT_DISTANCE_SQ) {
            if (!WorkNavigation.walk(maid, this.target, approach, 1.0D)) {
                this.target = null;
                return false;
            }
            // 走过去的过程也算「在干活」，让渲染层切到 WORK 姿态
            return true;
        }

        approach.resetProgress();
        TileEntity te = world.getTileEntity(this.target);
        if (!(te instanceof TileEntityJoy joy) || joy.isOccupied(world)) {
            this.target = null;
            return false;
        }
        IBlockState state = world.getBlockState(this.target);
        if (!(state.getBlock() instanceof BlockBoardGame board)) {
            this.target = null;
            return false;
        }

        EntitySit sit = board.createSit(world, this.target, state);
        world.spawnEntity(sit);
        joy.setSitId(sit.getUniqueID());
        maid.startRiding(sit, true);
        com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.triggerForOwner(
                maid, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.MAID_SIT_JOY);
        return true;
    }

    /** 棋盘还在、没被拆、也没被别人坐。 */
    private static boolean isValidBoard(World world, BlockPos pos) {
        if (!world.isBlockLoaded(pos)) return false;
        if (!(world.getBlockState(pos).getBlock() instanceof BlockBoardGame)) return false;
        TileEntity te = world.getTileEntity(pos);
        return te instanceof TileEntityJoy joy && !joy.isOccupied(world);
    }

    /**
     * 扫描已加载的方块实体，找最近的<b>走得到</b>的空闲棋盘（只认三种棋盘）。
     *
     * <p>26.1 {@code EntityMaid.canPathReach}：看得见但走不到的棋盘不作为目标。
     * v145 之前每个候选棋盘各跑一次 A*（{@code MaidMovement.canReach}），
     * 棋盘一多就是 N 次完整寻路；现在收集候选后共用一次 BFS
     * （{@link MaidReachability#nearest}），并顺带按距离排序。
     */
    private BlockPos findBoard(World world, EntityMaid maid) {
        double range = WorkRange26.effective(maid.getRestrictRadius(), SEARCH_RADIUS);
        double max = range * range;
        List<BlockPos> candidates = new ArrayList<>();
        for (TileEntity te : world.loadedTileEntityList) {
            if (!(te instanceof TileEntityJoy joy) || joy.isInvalid()) continue;
            BlockPos pos = te.getPos();
            if (approach.blocked(pos, maid.ticksExisted) || !MaidTargets.available(maid, pos)) continue;
            if (maid.getDistanceSqToCenter(pos) > max) continue;
            if (!MaidPerception.withinHome(maid, pos)) continue;
            if (!(world.getBlockState(pos).getBlock() instanceof BlockBoardGame)) continue;
            if (joy.isOccupied(world)) continue;
            candidates.add(pos.toImmutable());
        }
        return MaidReachability.nearest(maid, candidates, (int) Math.ceil(range), 4);
    }
}
