package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.BlastSense;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.EntityCreeper;
import net.minecraft.util.math.Vec3d;

import java.util.List;

/** 上游避让目标不能阻止已点燃的爆炸。由女仆自身处理引信，独立于任务的恐慌开关。 */
public final class MaidCreeperFuse {
    /** 起步冲量（格/tick）：与原版击退同量级，让「后撤」在引信点燃的当 tick 就看得见。 */
    public static final double DODGE_IMPULSE = 0.3D;

    /** 护主拦截推苦力怕的冲量（格/tick），略强于自保后撤，一 tick 就能把它挪出主人脚下。 */
    public static final double SHOVE_IMPULSE = 0.5D;

    /** 拦截开关（r32，接受偏离上游）：默认开；置环境变量 {@code TLM_CREEPER_INTERCEPT=0} 关闭。 */
    private static final boolean INTERCEPT_ENABLED =
            !"0".equals(System.getenv("TLM_CREEPER_INTERCEPT"));

    private MaidCreeperFuse() {}

    private static boolean armed(EntityCreeper creeper) {
        return creeper != null && creeper.isEntityAlive()
                && (creeper.hasIgnited() || creeper.getCreeperState() > 0);
    }

    /**
     * r25 补刀判定（接回 r24 摘掉的这条）：苦力怕只剩一刀、且这一刀现在就能落下 —— 不撤，
     * 直接砍死，爆炸不会发生（玩家/地形也免灾）。刻意收得很窄：近战攻击任务、工作时段、
     * 够得着且看得见、挥击冷却就绪、引信剩余时间大于安全余量。非攻击/远程一律返回 false
     * （它们只做撤离）。纯数值在 {@link BlastSense#canFinish}。
     *
     * @param fuseAge 首次观测到该苦力怕引信点燃至今的 tick 数
     */
    public static boolean canFinish(EntityMaid maid, EntityCreeper creeper, int fuseAge) {
        if (maid == null || creeper == null || maid.world == null || maid.world.isRemote) return false;
        if (!MaidCombatLogic.isCombatTask(maid)
                || com.github.tartaricacid.touhoulittlemaid.playbook.CombatRange26.isRangedTask(maid.getTaskId())) {
            return false;
        }
        if (maid.isSitting() || maid.isRiding() || maid.isInBed() || maid.getLeashed()) return false;
        if (!MaidGoals.CombatGoal.working(maid) || maid.isAbandonedTarget(creeper)) return false;
        if (!maid.canEntityBeSeen(creeper)) return false;
        return BlastSense.canFinish(maid.getDistanceSq(creeper), MaidCombatLogic.meleeReach(maid),
                MaidCombatLogic.attackDamage(maid, creeper), creeper.getHealth(), fuseAge,
                maid.meleeCooldownTicks());
    }

    public static boolean stillArmed(EntityMaid maid, EntityCreeper creeper) {
        if (!armed(creeper) || creeper.world != maid.world || maid.getLeashed() || maid.isInBed()
                || (maid.isRiding() && !maid.shouldLeaveMountOrSitForDanger())) return false;
        // 引信尚在燃烧时不要因为跑过边界一两格就折返。离开感知范围后释放引用。
        double limit = 24.0D;
        return maid.getDistanceSq(creeper) < limit * limit;
    }

    /**
     * 当前必须撤离的苦力怕；没有则 {@code null}。
     *
     * <p>不参与的情形：客户端、拴绳、睡在床上（位置不由导航决定）、与玩家同乘载具。
     * 不判视线 —— 一堵薄墙挡不住爆炸伤害，宁可多躲一次。
     */
    public static EntityCreeper danger(EntityMaid maid) {
        if (maid == null || maid.world == null || maid.world.isRemote) return null;
        if (maid.getLeashed() || maid.isInBed()) return null;
        if (maid.isRiding() && !maid.shouldLeaveMountOrSitForDanger()) return null;

        double reach = BlastSense.dangerRadius(true);
        List<EntityCreeper> creepers = maid.world.getEntitiesWithinAABB(EntityCreeper.class,
                maid.getEntityBoundingBox().grow(reach));
        if (creepers.isEmpty()) return null;

        double[] distanceSq = new double[creepers.size()];
        boolean[] swelling = new boolean[creepers.size()];
        boolean[] powered = new boolean[creepers.size()];
        for (int i = 0; i < creepers.size(); i++) {
            EntityCreeper creeper = creepers.get(i);
            distanceSq[i] = maid.getDistanceSq(creeper);
            swelling[i] = armed(creeper);
            powered[i] = creeper.getPowered();
        }
        int pick = BlastSense.mostUrgent(distanceSq, swelling, powered);
        return pick < 0 ? null : creepers.get(pick);
    }

    /**
     * 朝远离该苦力怕的方向撤离一步。每 tick 调用；已在沿背离方向撤离时不重设路径。
     *
     * @return 本 tick 是否仍在撤离（ false 表示苦力怕已不在杀伤圈内）
     */
    public static boolean retreat(EntityMaid maid, EntityCreeper creeper) {
        if (maid == null || creeper == null || !creeper.isEntityAlive()) return false;
        double clearRadius = BlastSense.dangerRadius(creeper.getPowered());
        if (BlastSense.isClear(maid.getDistanceSq(creeper), creeper.getPowered())) return false;
        MaidMovement.dodgeAwayFrom(maid, creeper, clearRadius);
        return true;
    }

    /** 撤离起步：给一个背离冲量，让躲避在引信点燃的当 tick 就开始位移。 */
    public static void kick(EntityMaid maid, Entity creeper) {
        if (maid == null || creeper == null) return;
        Vec3d away = new Vec3d(maid.posX - creeper.posX, 0.0D, maid.posZ - creeper.posZ);
        if (away.lengthSquared() < 1.0E-8D) {
            double yaw = Math.toRadians(maid.rotationYaw);
            away = new Vec3d(Math.sin(yaw), 0.0D, -Math.cos(yaw));
        }
        away = away.normalize().scale(DODGE_IMPULSE);
        if (!MaidMovement.safeDirectStep(maid, maid.posX + away.x * 4, maid.posZ + away.z * 4)) return;
        maid.motionX += away.x;
        maid.motionZ += away.z;
    }

    /**
     * <b>护主拦截（r32）</b>：扫描受保护者（主人）周围的<b>已点燃</b>苦力怕，返回最紧迫的一只；
     * 没有则 {@code null}。与 {@link #danger} 不同——那里以<b>女仆自己</b>为中心，
     * 这里以<b>主人</b>为中心，用于「苦力怕逼近主人、女仆替主人挡」的场景。
     *
     * <p>不参与：客户端、关闭开关、无主人或主人已死、女仆被拴住/在床上。
     */
    public static EntityCreeper ownerThreat(EntityMaid maid) {
        if (!INTERCEPT_ENABLED) return null;
        if (maid == null || maid.world == null || maid.world.isRemote) return null;
        if (maid.getLeashed() || maid.isInBed()) return null;
        EntityLivingBase owner = maid.getOwner();
        if (owner == null || !owner.isEntityAlive()) return null;

        double reach = BlastSense.dangerRadius(true);
        List<EntityCreeper> creepers = maid.world.getEntitiesWithinAABB(EntityCreeper.class,
                owner.getEntityBoundingBox().grow(reach));
        if (creepers.isEmpty()) return null;

        double[] distanceSq = new double[creepers.size()];
        boolean[] swelling = new boolean[creepers.size()];
        boolean[] powered = new boolean[creepers.size()];
        for (int i = 0; i < creepers.size(); i++) {
            EntityCreeper creeper = creepers.get(i);
            distanceSq[i] = owner.getDistanceSq(creeper);
            swelling[i] = armed(creeper);
            powered[i] = creeper.getPowered();
        }
        int pick = BlastSense.mostUrgent(distanceSq, swelling, powered);
        return pick < 0 ? null : creepers.get(pick);
    }

    /**
     * 把已点燃的苦力怕沿「远离主人」的水平方向推一步。爆炸仍会发生，但爆炸点被挪出主人脚下。
     * 只对<b>已点燃</b>的苦力怕生效（没点燃推了无意义）。不判视线——薄墙挡不住爆炸。
     *
     * @param protectee 受保护者（通常是主人）；以它为原点把苦力怕推离
     * @return 本 tick 是否施加了推力
     */
    public static boolean shoveAwayFrom(EntityMaid maid, EntityCreeper creeper, EntityLivingBase protectee) {
        if (!INTERCEPT_ENABLED || maid == null || creeper == null || protectee == null) return false;
        if (maid.world == null || maid.world.isRemote || !armed(creeper)) return false;
        if (!BlastSense.interceptForOwner(protectee.getDistanceSq(creeper), true, creeper.getPowered()))
            return false;
        Vec3d away = new Vec3d(creeper.posX - protectee.posX, 0.0D, creeper.posZ - protectee.posZ);
        if (away.lengthSquared() < 1.0E-8D) {
            // 苦力怕与主人重叠时，朝女仆→苦力怕方向推，避免零向量推不动。
            away = new Vec3d(creeper.posX - maid.posX, 0.0D, creeper.posZ - maid.posZ);
        }
        if (away.lengthSquared() < 1.0E-8D) return false;
        away = away.normalize().scale(SHOVE_IMPULSE);
        creeper.motionX += away.x;
        creeper.motionZ += away.z;
        return true;
    }
}
