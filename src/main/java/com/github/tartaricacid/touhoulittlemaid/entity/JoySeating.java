package com.github.tartaricacid.touhoulittlemaid.entity;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidTargets;
import com.github.tartaricacid.touhoulittlemaid.block.BlockJoy;
import com.github.tartaricacid.touhoulittlemaid.block.BlockMaidBed;
import com.github.tartaricacid.touhoulittlemaid.block.TileEntityJoy;
import net.minecraft.block.state.IBlockState;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;

/**
 * <b>让女仆自己去坐娱乐方块</b>——对齐 26.1 {@code MaidJoyTask}。
 *
 * <p>为什么单独抽一个类：MaidBrainAi 已经够长，而且「找座位」这段有缓存需求
 * （每 tick 遍历 {@code loadedTileEntityList} 在女仆多的时候会明显掉帧），
 * 抽出来能单独控制节奏。
 *
 * <p>扫的是 {@code world.loadedTileEntityList} 而不是「方块周围的实体」：
 * 娱乐方块分散在基地各处，按实体扫根本找不到还没生成坐垫的方块。
 */
public final class JoySeating {

    /** 搜索半径（格）。上游 MaidJoyTask 的搜索范围也是这个量级。 */
    private static final double SEARCH_RADIUS = 8.0D;

    /** 到这个距离内就直接坐下，不再寻路。 */
    private static final double SIT_DISTANCE_SQ = 4.0D;

    /**
     * 重新扫描的间隔（tick）。每 tick 扫全量 TE 太贵，1 秒一次足够。
     *
     * <p>v121 起「扫描结果为空」同样受这个冷却约束 —— 见 {@link #findTarget}。
     * 只对「缓存失效」额外给一个 5 tick 的短冷却，让刚空出来的座位能被较快发现。
     */
    private static final int RESCAN_INTERVAL = 20;

    private JoySeating() {}

    /**
     * 尝试让女仆坐到一个空闲的娱乐方块上。
     *
     * @return {@code true} 表示「本 tick 已经在处理这件事」（正在走过去 / 已坐下），
     *         调用方不要再安排别的导航，否则会把寻路覆盖掉
     */
    public static boolean trySit(EntityMaid maid) {
        // 已经坐在坐垫上：什么都不做，交给 EntitySit 结算好感度
        if (maid.getRidingEntity() instanceof EntitySit) {
            return true;
        }
        if (maid.isRiding()) {
            return false;
        }

        BlockPos target = findTarget(maid);
        if (target == null) {
            return false;
        }

        IBlockState state = maid.world.getBlockState(target);
        if (!(state.getBlock() instanceof BlockJoy joy)) {
            return false;
        }
        TileEntity te = maid.world.getTileEntity(target);
        if (!(te instanceof TileEntityJoy joyTe) || joyTe.isOccupied(maid.world)) {
            return false;
        }

        if (!MaidTargets.take(maid, target)) return false;
        if (!withinMountReach(maid, target)) {
            maid.getNavigator().tryMoveToXYZ(
                    target.getX() + 0.5D, target.getY(), target.getZ() + 0.5D, 1.0D);
            return true;
        }

        // 到位：生成坐垫并坐下
        EntitySit sit = joy.createSit(maid.world, target, state);
        maid.world.spawnEntity(sit);
        joyTe.setSitId(sit.getUniqueID());
        // v121：骑不上去就把坐垫撤掉。与 MaidSleeping.trySleep 的失败清理一致 ——
        // 留着会让 joy.isOccupied 在 10 tick 内恒为真，这期间同一张椅子谁也坐不了，
        // 而 findFreeSeat 每 5 tick 又会把它当成「已占用」跳过，白白多等一轮。
        if (!maid.startRiding(sit, true)) {
            sit.setDead();
            joyTe.clearSit();
            return false;
        }
        return true;
    }

    /**
     * 床属于睡眠日程（{@link BlockMaidBed} 继承 {@link BlockJoy}）。把床当成普通坐垫
     * 会让空闲女仆整夜坐在床上，占用 {@code TileEntityJoy} 的坐垫状态并阻塞睡觉目标。
     */
    private static boolean isJoyFurniture(IBlockState state) {
        return state.getBlock() instanceof BlockJoy && !(state.getBlock() instanceof BlockMaidBed);
    }

    /** 已在家具旁时也要有清空视线，避免隔墙坐下（A* 没有下一步时尤其需要）。 */
    private static boolean withinMountReach(EntityMaid maid, BlockPos pos) {
        if (maid.getDistanceSqToCenter(pos) > SIT_DISTANCE_SQ) return false;
        Vec3d center = new Vec3d(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D);
        RayTraceResult hit = maid.world.rayTraceBlocks(maid.getPositionEyes(1F), center, false, true, false);
        return hit == null || pos.equals(hit.getBlockPos());
    }

    /**
     * 该坐标是不是一个「还在、且空闲」的娱乐方块。
     *
     * <p>抽出来给缓存命中校验与 {@link #findFreeSeat} 共用：缓存里存的是坐标，
     * 方块可能在 20 tick 内被拆掉、被别的女仆/玩家坐上，命中时必须重新确认。
     */
    private static boolean isFreeSeat(EntityMaid maid, BlockPos pos) {
        if (pos == null || maid.world == null || !maid.world.isBlockLoaded(pos)) {
            return false;
        }
        if (!MaidTargets.available(maid, pos)) return false;
        if (!com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception.withinHome(maid, pos)
                || !isJoyFurniture(maid.world.getBlockState(pos))) {
            return false;
        }
        TileEntity te = maid.world.getTileEntity(pos);
        return te instanceof TileEntityJoy joy && !joy.isOccupied(maid.world);
    }

    /**
     * <b>感知层用的座位查询</b>（v101）—— 返回附近可坐的空闲娱乐方块，没有则 null。
     *
     * <p>对齐 26.1 {@code MaidJoyTask.findJoy()}：从家园范围内的 POI 里挑
     * 「最近且未被占用」的座位。1.12.2 没有 PoiManager，退化为扫
     * {@code loadedTileEntityList}（{@link #findTarget} 已做 20 tick 缓存）。
     *
     * <p><b>为什么单独暴露这个方法</b>：{@code MaidPerception.refresh()} 在
     * 5 tick 扫描时把结果缓存进感知对象，{@code RestGoal.canUse()} 只读这个缓存。
     * 上游 {@code MaidJoyTask} 是「检查条件里找 POI」，但本地仲裁器要求
     * {@code canUse} 必须是纯读（{@code verify_ai_logic.py} 会断言），
     * 因此把查询挪到感知层，语义一致且不在仲裁入口产生副作用。
     */
    public static BlockPos findFreeSeat(EntityMaid maid) {
        if (maid.world == null) return null;
        if (maid.getRidingEntity() instanceof EntitySit) return null;
        BlockPos pos = findTarget(maid);
        return isFreeSeat(maid, pos) ? pos : null;
    }

    /**
     * 找最近的空闲娱乐方块。结果按 {@link #RESCAN_INTERVAL} 缓存，
     * 缓存的是「方块坐标」，命中前会再校验一次是否仍空闲。
     *
     * <p><b>v121 修缓存失效逻辑</b>：旧写法是
     * {@code if (cooldown > 0 && cached != null)} —— 只要<b>没找到座位</b>
     * （{@code cached == null}），条件就不成立，于是每 tick 都会重跑一次全量扫描。
     * 而「玩家基地里没有空闲椅子」是绝大多数时间的常态，等于把「每 20 tick 扫一次」
     * 退化成「每 tick 扫一遍 {@code loadedTileEntityList}，并对每个候选跑一次
     * {@code canReach} 的 A* 探测」。女仆一多就是实打实的卡顿。
     *
     * <p>现在与 {@code MaidSleeping.findBed} 用同一套冷却语义：
     * <b>冷却未到期且没有缓存目标时直接返回 null</b>，只有冷却归零才重扫。
     * 缓存失效时把冷却压到 5 tick 再重扫，兼顾「椅子刚空出来要快点发现」。
     */
    /**
     * 清空女仆的座位/床目标缓存（r48）。
     *
     * <p>正常情况下缓存按 20 tick 自然过期；只有「刚换了位置/刚拆掉一个座位，
     * 想让下一次 trySit 立刻重扫」的显式场景才需要（例如祭坛自检里先测书架再测床）。
     */
    public static void forgetCache(EntityMaid maid) {
        if (maid == null) return;
        maid.joyMemory.forget();
        maid.bedMemory.forget();
    }

    private static BlockPos findTarget(EntityMaid maid) {
        long now = maid.ticksExisted;
        if (!maid.joyMemory.due(now)) {
            BlockPos cached = maid.joyMemory.read(now);
            if (cached == null) return null;
            if (isFreeSeat(maid, cached)) return cached;
            maid.joyMemory.remember(null, now, 5);
            return null;
        }

        BlockPos best = null;
        double bestDist = SEARCH_RADIUS * SEARCH_RADIUS;

        for (TileEntity te : maid.world.loadedTileEntityList) {
            if (!(te instanceof TileEntityJoy joy) || joy.isInvalid()) {
                continue;
            }
            BlockPos pos = te.getPos();
            if (!MaidTargets.available(maid, pos)) continue;
            // 对齐 26.1 MaidJoyTask findJoy() 的 maid.isWithinHome(joyPos)：
            // 从家园范围内的 POI 里挑座位（本方法注释已声明此语义，此前漏判）。
            // 与拾取/偷吃/睡眠/在家餐共用 MaidPerception.withinHome；未设家园时恒 true。
            if (!com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception.withinHome(maid, pos)) {
                continue;
            }
            double dist = maid.getDistanceSqToCenter(pos);
            if (dist > bestDist) {
                continue;
            }
            if (joy.isOccupied(maid.world)) {
                continue;
            }
            if (!isJoyFurniture(maid.world.getBlockState(pos))) {
                continue;
            }
            // 26.1 EntityMaid.canPathReach：过滤「看得见但走不到」的座位。
            // 只在发现更近候选时探测一次，命中即更新 best，避免每候选 A*。
            if (!withinMountReach(maid, pos)
                    && !com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidMovement.canReach(maid, pos)) {
                continue;
            }
            best = pos;
            bestDist = dist;
        }
        maid.joyMemory.remember(best, now, RESCAN_INTERVAL);
        return best;
    }
}
