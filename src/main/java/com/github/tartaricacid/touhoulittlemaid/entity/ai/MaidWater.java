package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidPathNavigate;
import net.minecraft.block.material.Material;
import net.minecraft.pathfinding.Path;
import net.minecraft.pathfinding.PathPoint;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;

/**
 * <b>水中行为正交层</b> —— 对齐 26.1 {@code MaidSwimJumpTask} /
 * {@code MaidSwimManager} / {@code MaidClimbManager} 的 1.12.2 等价实现。
 *
 * <p>旧版在 {@code MaidBrainAi} 里对任何 {@code isInWater()} 的女仆每 tick
 * 直接 {@code motionY += 0.045D}。1.12.2 的 {@code isInWater()} 连脚踝浅水都算，
 * 于是浅水行走/站立会持续被向上顶，水面上下弹跳；同时渲染层的
 * {@code isInWater() && !onGround} 把「浮在水面/踩水」也当成主动游泳，
 * 女仆一漂起来就整只横躺。
 *
 * <p>现在改成三件和上游一致的事：
 * <ol>
 *   <li><b>主动游泳判定</b>：只有正在沿水路前进（路径前方连续水格）且离地
 *       才进入游泳姿态；静止踩水/浅水走路保持 {@code swim_stand}。</li>
 *   <li><b>浮水与出水</b>：眼睛入水时持续蹬水；路径要上岸（下一节点高于脚下）
 *       时主动蹬水；水面漂浮按上游 {@code Swim(0.8)} 的概率蹬水，不再对浅水
 *       站立无条件加竖直速度。</li>
 *   <li><b>同步</b>：主动游泳标志写入实体 dataManager，客户端渲染/动画读同一
 *       份状态，服务端与客户端不会一个躺平一个站立。</li>
 * </ol>
 */
public final class MaidWater {

    /** 对齐上游 {@code MaidSwimJumpTask(0.8f)} 的蹬水概率。 */
    public static final double SURFACE_JUMP_CHANCE = 0.8D;

    /**
     * 判断「前方是否是一段水路」时向前看的路径节点数。
     * 上游 {@code shouldStartOrStopSwim(5)} 用 5；1.12.2 的路径在浅水/短河
     * 场景节点更少，取 2 既能过滤单格水洼，又不会让短河完全游不起来。
     */
    public static final int WATER_PATH_LOOKAHEAD = 2;

    private MaidWater() {}

    /** 眼睛是否浸在水里（真正的潜水/溺水风险判据，排除骑船）。 */
    public static boolean eyeUnderwater(EntityMaid maid) {
        return maid != null && maid.isInWater()
                && maid.isInsideOfMaterial(Material.WATER);
    }

    /** 该女仆是否正处于「需要横向游泳」的状态。 */
    public static boolean wantsToSwim(EntityMaid maid) {
        if (maid == null || !maid.isInWater() || maid.onGround
                || maid.isRiding() || maid.isSitting() || maid.isInBed()) {
            return false;
        }
        Path path = maid.getNavigator() == null ? null : maid.getNavigator().getPath();
        if (path == null || path.isFinished()) return false;
        return hasWaterAhead(maid.world, path, path.getCurrentPathIndex(), WATER_PATH_LOOKAHEAD);
    }

    /** 路径从 from 起连续 count 个节点是否都是水格/水面格（纯函数，便于校验）。 */
    public static boolean hasWaterAhead(World world, Path path, int from, int count) {
        if (world == null || path == null) return false;
        int start = Math.max(0, from);
        int end = Math.min(path.getCurrentPathLength(), start + Math.max(1, count));
        int checked = 0;
        for (int i = start; i < end; i++) {
            PathPoint point = path.getPathPointFromIndex(i);
            if (!isWaterCell(world, new BlockPos(point.x, point.y, point.z))) return false;
            checked++;
        }
        return checked > 0;
    }

    /** 路径点是否对应水路：所在格是水，或所在格是水面空气且下方是水。 */
    public static boolean isWaterCell(World world, BlockPos pos) {
        if (world == null || pos == null) return false;
        return world.getBlockState(pos).getMaterial() == Material.WATER
                || world.getBlockState(pos.down()).getMaterial() == Material.WATER;
    }

    /** 当前路径下一节点是不是要迈上岸（非水格且高于脚下）。 */
    public static boolean pathNeedsStepUp(EntityMaid maid) {
        if (maid.getNavigator() == null) return false;
        Path path = maid.getNavigator().getPath();
        if (path == null || path.isFinished()) return false;
        int index = path.getCurrentPathIndex();
        if (index < 0 || index >= path.getCurrentPathLength()) return false;
        PathPoint point = path.getPathPointFromIndex(index);
        BlockPos pos = new BlockPos(point.x, point.y, point.z);
        if (isWaterCell(maid.world, pos)) return false;
        return point.y > MathHelper.floor(maid.posY) + 0.01D;
    }

    /**
     * 每 tick 正交调用。服务端维护同步标志并决定是否蹬水；客户端读同步结果。
     */
    public static void tick(EntityMaid maid) {
        if (maid == null || maid.world == null || maid.world.isRemote) return;

        boolean inWater = maid.isInWater();
        boolean pathDriven = maid.getNavigator() instanceof MaidPathNavigate nav && nav.tickWaterFollow(maid);
        boolean swimming = pathDriven || wantsToSwim(maid);
        maid.setWaterSwimming(swimming);

        if (!inWater || maid.isRiding() || maid.isSitting() || maid.isInBed()) {
            return;
        }

        // 水下三维路线正在驱动时，竖直速度完全交给路线节点，不再每 tick 顶向水面，
        // 避免有顶盖水下跟随/追击被无条件上浮压死在顶盖下。
        if (pathDriven) return;

        // 眼睛入水：没有水下路线时持续蹬水上升（上游 MaidClimbManager 在水下给上浮输入）。
        if (eyeUnderwater(maid)) {
            maid.getJumpHelper().setJumping();
            return;
        }

        // 路径下一节点是岸上高格：主动蹬水上岸，避免在岸边反复撞墙。
        if (pathNeedsStepUp(maid)) {
            maid.getJumpHelper().setJumping();
            return;
        }

        // 水面漂浮/横渡：按上游 Swim 行为的 0.8 概率蹬水。
        // onGround（浅水站立/行走）完全不施加；有普通地面路径时不乱跳，
        // 只有主动横渡水路或空闲漂浮（上游 Swim 要求 navigation.isDone）才蹬水。
        boolean swimmingOrIdle = swimming || maid.getNavigator().noPath();
        if (!maid.onGround && swimmingOrIdle
                && maid.getRNG().nextFloat() < SURFACE_JUMP_CHANCE) {
            maid.getJumpHelper().setJumping();
        }
    }
}
