package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.MaidActivity;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.SchedulePosState;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedulePosPolicy;
import net.minecraft.util.math.BlockPos;

/**
 * 三槽岗位日程的运行时调度器：按当前活动档位切换家园中心与半径，并处理超远回岗。
 *
 * <p>所有「家模式」既有判据（{@code MaidPerception.withinHome}、寻路边界、任务过滤）
 * 都直接读 {@code getRestrictCenter()} 与 {@code getRestrictRadius()}，这里按当前
 * 活动同步这两个字段即可复用全部既有家园逻辑，不需要改现有 16 个 Goal。
 */
public final class MaidScheduleHome {

    private long lastScheduleTick = Long.MIN_VALUE;
    private MaidSchedulePosPolicy.Slot lastSlot = null;
    private BlockPos lastTargetPos = null;
    private int approachStartTick = -1;
    private int lastProgressDist = Integer.MAX_VALUE;

    public MaidScheduleHome() {
    }

    public static void scheduleCleared(EntityMaid maid) {
        // 状态缓存挂在每个实体实例的 scheduleHome 上，没有全局静态缓存，这里仅清理节流时钟。
    }

    private record ActiveTarget(BlockPos center, int radius, MaidSchedulePosPolicy.Slot slot) {
    }

    /** 立即按当前日程刷新家园中心与半径；未开家模式/未配置/跨维度时返回 null。 */
    public static BlockPos applyCurrentTarget(EntityMaid maid) {
        if (maid == null || maid.world == null) return null;
        SchedulePosState sp = maid.getSchedulePos();
        if (!maid.isHomeModeEnable() || sp == null || !sp.isConfigured()) return null;
        if (maid.dimension != sp.dimension) return null;
        MaidSchedulePosPolicy.Target t = sp.targetFor(maid.getScheduleMode(), maid.world.getWorldTime());
        if (t == null) return null;
        BlockPos center = new BlockPos(t.x(), t.y(), t.z());
        if (!center.equals(maid.getRestrictCenter())) {
            maid.setRestrictCenter(center);
        }
        if (maid.getRestrictRadius() != t.radius()) {
            maid.setRestrictRadius(t.radius());
        }
        return center;
    }

    private static ActiveTarget activeFor(EntityMaid maid, long dayTime) {
        SchedulePosState sp = maid.getSchedulePos();
        if (!maid.isHomeModeEnable() || sp == null || !sp.isConfigured()) return null;
        if (maid.dimension != sp.dimension) return null;
        MaidSchedulePosPolicy.Target t = sp.targetFor(maid.getScheduleMode(), dayTime);
        if (t == null) return null;
        return new ActiveTarget(new BlockPos(t.x(), t.y(), t.z()), t.radius(), t.slot());
    }

    /** 每 tick 从 MaidBrainAi.updateTask 调用；内部按 20 tick 节流回岗判断。 */
    public void tick(EntityMaid maid) {
        if (maid == null || maid.world == null || maid.world.isRemote) return;
        long now = maid.world.getTotalWorldTime();
        if (now == lastScheduleTick) return;
        lastScheduleTick = now;

        ActiveTarget active = activeFor(maid, maid.world.getWorldTime());
        BlockPos center = applyCurrentTarget(maid);
        if (active == null || center == null) {
            lastSlot = null;
            lastTargetPos = null;
            resetApproach();
            return;
        }

        if (!active.slot().equals(lastSlot)) {
            lastSlot = active.slot();
            lastTargetPos = center;
            resetApproach();
            return;
        }
        if (!center.equals(lastTargetPos)) {
            lastTargetPos = center;
            resetApproach();
        }

        if (maid.ticksExisted % 20 != 0) return;
        if (isBusy(maid)) {
            resetApproach();
            return;
        }

        double dSq = maid.getDistanceSqToCenter(center);
        if (!MaidSchedulePosPolicy.needsReturn(dSq, active.radius())) {
            resetApproach();
            return;
        }

        double threshold = MaidSchedulePosPolicy.teleportThreshold(active.radius());
        if (dSq > threshold * threshold
                || (approachStartTick >= 0 && maid.ticksExisted - approachStartTick > 120)) {
            if (tryTeleportHome(maid, center)) {
                resetApproach();
                return;
            }
        }

        MaidMovement.moveTo(maid, center.getX() + 0.5D, center.getY(), center.getZ() + 0.5D, 0.7D);
        int currentDist = (int) Math.sqrt(dSq);
        if (approachStartTick < 0) {
            approachStartTick = maid.getEntityTick();
            lastProgressDist = currentDist;
        } else if (currentDist < lastProgressDist - 1) {
            approachStartTick = maid.getEntityTick();
            lastProgressDist = currentDist;
        }
    }

    private boolean isBusy(EntityMaid maid) {
        if (maid.brain() != null && maid.brain().lastDecision() != null) {
            if (maid.brain().lastDecision().panicking()) return true;
            MaidActivity act = maid.brain().lastDecision().activity();
            if (act == MaidActivity.PANIC
                    || act == MaidActivity.RIDE_IDLE || act == MaidActivity.RIDE_WORK) {
                return true;
            }
        }
        if (maid.getAttackTarget() != null || !maid.canBrainMovingForSchedule()) return true;
        return maid.brainAi() != null
                && (maid.brainAi().isSeekingAir() || maid.brainAi().evadingBlast());
    }

    private boolean tryTeleportHome(EntityMaid maid, BlockPos center) {
        for (int attempt = 0; attempt < 10; attempt++) {
            int ox = maid.getRNG().nextInt(7) - 3;
            int oz = maid.getRNG().nextInt(7) - 3;
            int oy = maid.getRNG().nextInt(4);
            BlockPos cand = new BlockPos(center.getX() + ox, center.getY() + oy, center.getZ() + oz);
            if (TeleportSafety.canStandAt(maid.world, cand) && TeleportSafety.safeTeleport(maid, cand)) {
                maid.getNavigator().clearPath();
                return true;
            }
        }
        return false;
    }

    private void resetApproach() {
        approachStartTick = -1;
        lastProgressDist = Integer.MAX_VALUE;
    }
}
