package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.CreeperDoctrine;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.playbook.CombatRange26;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.EntityCreeper;
import net.minecraft.util.math.Vec3d;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;

/**
 * <b>苦力怕条令的实体层</b>（r35）—— 纯决策见 {@link CreeperDoctrine}。
 *
 * <p>负责读取苦力怕的真实引信状态、选出最紧迫的苦力怕、执行「多刀补死 / 撤离」。
 * 旧版 {@code BlastSense} + {@code MaidCreeperFuse}、速度冲量「踹飞」与「攻击女仆不后撤」
 * 的补丁已整体移除；现在所有女仆共用同一条规则：
 * <b>按剩余血量/伤害/冷却/移动时间算得完就砍死，否则先出杀伤圈</b>。
 * 不再给苦力怕直接加速度（那会让苦力怕瞬移）。
 */
public final class MaidCreeperDefense {
    /** 撤离起步冲量（格/tick）：让「后撤」在引信点燃的当 tick 就看得见。 */
    public static final double DODGE_IMPULSE = 0.3D;

    /** 1.12.2 EntityCreeper 字段；运行期 jar 已 remap 到 SRG，反射必须两个名字都试。 */
    private static final Field TIME_SINCE_IGNITED = findField("timeSinceIgnited", "field_70833_d");
    private static final Field FUSE_TIME = findField("fuseTime", "field_82225_f");

    private MaidCreeperDefense() {}

    private static Field findField(String... names) {
        for (String name : names) {
            try {
                Field field = EntityCreeper.class.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException | RuntimeException ignored) {
                // 尝试下一个名字（MCP / SRG）
            }
        }
        return null;
    }

    private static int readInt(Field field, EntityCreeper creeper, int fallback) {
        if (field == null) return fallback;
        try {
            return field.getInt(creeper);
        } catch (IllegalAccessException | RuntimeException ignored) {
            return fallback;
        }
    }

    /** 苦力怕是否活着且引信已点燃（主动 ignite 或原版膨胀都算）。 */
    public static boolean armed(EntityCreeper creeper) {
        return creeper != null && creeper.isEntityAlive()
                && (creeper.hasIgnited() || creeper.getCreeperState() > 0);
    }

    /**
     * 引信剩余 tick。读不到 {@code timeSinceIgnited} 时返回 0（按「引信快烧完」处理）：
     * 只是放弃补刀、仍然撤离，绝不因为反射失败而赌时间。
     */
    public static int fuseRemaining(EntityCreeper creeper) {
        if (TIME_SINCE_IGNITED == null) return 0;
        int fuse = readInt(FUSE_TIME, creeper, CreeperDoctrine.FUSE_TICKS);
        int elapsed = readInt(TIME_SINCE_IGNITED, creeper, fuse);
        return CreeperDoctrine.remainingFuse(fuse, elapsed);
    }

    /**
     * 女仆自己正处在杀伤圈内的最紧迫苦力怕；没有则 {@code null}。
     *
     * <p>不参与：客户端、拴绳、睡在床上（位置不由导航决定）、与玩家同乘载具。
     * 不判视线 —— 一堵薄墙挡不住爆炸伤害，宁可多躲一次。
     */
    private static final Map<EntityMaid, ThreatSlot> SELF_SLOTS =
            new java.util.WeakHashMap<>();
    private static final Map<EntityMaid, ThreatSlot> OWNER_SLOTS =
            new java.util.WeakHashMap<>();
    private record ThreatSlot(long tick, EntityCreeper creeper) {}

    public static EntityCreeper selfThreat(EntityMaid maid) {
        if (maid == null || maid.world == null || maid.world.isRemote) return null;
        if (maid.getLeashed() || maid.isInBed()) return null;
        if (maid.isRiding() && !maid.shouldLeaveMountOrSitForDanger()) return null;
        // r44：13m 苦力怕 AABB 每 tick 对全员扫两遍开销大；缓存 2 tick（引信 30 tick，1 tick 延迟足够安全，
        // 命中缓存的点燃苦力怕在 Brain 层仍每 tick 做撤离/补刀裁决）。
        ThreatSlot cached = SELF_SLOTS.get(maid);
        if (cached != null && maid.ticksExisted - cached.tick() < 2L) return cached.creeper();

        double reach = CreeperDoctrine.blastRadius(true);
        List<EntityCreeper> creepers = maid.world.getEntitiesWithinAABB(EntityCreeper.class,
                maid.getEntityBoundingBox().grow(reach));
        if (creepers.isEmpty()) {
            SELF_SLOTS.put(maid, new ThreatSlot(maid.ticksExisted, null));
            return null;
        }

        double[] distanceSq = new double[creepers.size()];
        boolean[] swelling = new boolean[creepers.size()];
        boolean[] powered = new boolean[creepers.size()];
        for (int i = 0; i < creepers.size(); i++) {
            EntityCreeper creeper = creepers.get(i);
            distanceSq[i] = maid.getDistanceSq(creeper);
            swelling[i] = armed(creeper);
            powered[i] = creeper.getPowered();
        }
        int pick = CreeperDoctrine.mostUrgent(distanceSq, swelling, powered);
        EntityCreeper best = pick < 0 ? null : creepers.get(pick);
        SELF_SLOTS.put(maid, new ThreatSlot(maid.ticksExisted, best));
        return best;
    }

    /**
     * 主人（受保护者）正处在杀伤圈内的最紧迫苦力怕；没有则 {@code null}。
     * 以主人为中心扫描，供「主人在场时优先锁定」使用。
     */
    public static EntityCreeper ownerThreat(EntityMaid maid) {
        if (maid == null || maid.world == null || maid.world.isRemote) return null;
        if (maid.getLeashed() || maid.isInBed()) return null;
        EntityLivingBase owner = maid.getOwner();
        if (owner == null || !owner.isEntityAlive() || owner.world != maid.world) return null;
        ThreatSlot cached = OWNER_SLOTS.get(maid);
        if (cached != null && maid.ticksExisted - cached.tick() < 3L) return cached.creeper();

        double reach = CreeperDoctrine.blastRadius(true);
        List<EntityCreeper> creepers = maid.world.getEntitiesWithinAABB(EntityCreeper.class,
                owner.getEntityBoundingBox().grow(reach));
        if (creepers.isEmpty()) {
            OWNER_SLOTS.put(maid, new ThreatSlot(maid.ticksExisted, null));
            return null;
        }

        double[] distanceSq = new double[creepers.size()];
        boolean[] swelling = new boolean[creepers.size()];
        boolean[] powered = new boolean[creepers.size()];
        for (int i = 0; i < creepers.size(); i++) {
            EntityCreeper creeper = creepers.get(i);
            distanceSq[i] = owner.getDistanceSq(creeper);
            swelling[i] = armed(creeper);
            powered[i] = creeper.getPowered();
        }
        int pick = CreeperDoctrine.mostUrgent(distanceSq, swelling, powered);
        EntityCreeper best = pick < 0 ? null : creepers.get(pick);
        OWNER_SLOTS.put(maid, new ThreatSlot(maid.ticksExisted, best));
        return best;
    }

    /**
     * 近战攻击女仆能否在引信烧完前、按当前血量/伤害/冷却/距离连续砍死这只苦力怕。
     * 不再要求「下一刀必杀」——铁剑砍 20 血苦力怕需要三刀，只要三刀都来得及就继续打；
     * 算不完（或反射读不到引信）则返回 false，由 Brain 撤离。
     */
    public static boolean canFinish(EntityMaid maid, EntityCreeper creeper) {
        if (maid == null || creeper == null || maid.world == null || maid.world.isRemote) return false;
        if (!armed(creeper)) return false;
        if (!MaidCombatLogic.isCombatTask(maid) || CombatRange26.isRangedTask(maid.getTaskId())) return false;
        // r39：修 r38 过严 —— 只要「能打」（手里有任意物品，或背包摸得出武器）就允许补刀，
        // 不再要求手里正拿本任务理想武器。真正空手（手里+背包都无武器）才不补刀、由 Brain 撤离。
        if (!MaidCombatLogic.canEngage(maid)) return false;
        if (maid.isSitting() || maid.isRiding() || maid.isInBed() || maid.getLeashed()) return false;
        // r40：非工作时段若点燃苦力怕已威胁到女仆自身，仍允许按算得完条件近战补刀。
        if (!com.github.tartaricacid.touhoulittlemaid.ai.CombatPolicy
                .canHoldCombatMode(maid.brain().activity()) || maid.isAbandonedTarget(creeper)) return false;
        if (!maid.canEntityBeSeen(creeper)) return false;
        return CreeperDoctrine.canFinish(maid.getDistanceSq(creeper), MaidCombatLogic.meleeReach(maid, creeper),
                MaidCombatLogic.attackDamage(maid, creeper), creeper.getHealth(),
                maid.meleeCooldownTicks(), MaidCombatLogic.meleeCooldown(maid, creeper), fuseRemaining(creeper));
    }

    /**
     * r47：多苦力怕场景——爆炸圈内每一只已点燃苦力怕都算得完，才允许取消撤离。
     *
     * <p>旧版 {@code selfThreat} 只挑最紧迫的一只，若这只可补刀就直接 {@code endBlastEvade()}，
     * 另一只算不完的苦力怕会在女仆站桩补刀时炸到她。这里只增加一层有界复核，
     * 不改变 {@code selfThreat}/{@code mostUrgent} 主选择器。
     */
    public static boolean allBlastThreatsFinishable(EntityMaid maid) {
        if (maid == null || maid.world == null || maid.world.isRemote) return false;
        double reach = CreeperDoctrine.blastRadius(true);
        List<EntityCreeper> creepers = maid.world.getEntitiesWithinAABB(EntityCreeper.class,
                maid.getEntityBoundingBox().grow(reach));
        for (EntityCreeper creeper : creepers) {
            if (!armed(creeper)) continue;
            if (!CreeperDoctrine.insideBlast(maid.getDistanceSq(creeper), true, creeper.getPowered())) continue;
            if (!canFinish(maid, creeper)) return false;
        }
        return true;
    }

    /** 引信尚在燃烧时不要因为跑过边界一两格就折返；离开感知范围后释放引用。 */
    public static boolean stillArmed(EntityMaid maid, EntityCreeper creeper) {
        if (maid == null || creeper == null) return false;
        if (!armed(creeper) || creeper.world != maid.world || maid.getLeashed() || maid.isInBed()) return false;
        if (maid.isRiding() && !maid.shouldLeaveMountOrSitForDanger()) return false;
        double limit = 24.0D;
        return maid.getDistanceSq(creeper) < limit * limit;
    }

    /** 朝远离该苦力怕的方向撤离一步；已出圈返回 false。 */
    public static boolean evade(EntityMaid maid, EntityCreeper creeper) {
        if (maid == null || creeper == null || !creeper.isEntityAlive()) return false;
        boolean powered = creeper.getPowered();
        if (CreeperDoctrine.clear(maid.getDistanceSq(creeper), powered)) return false;
        MaidMovement.dodgeAwayFrom(maid, creeper, CreeperDoctrine.blastRadius(powered));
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
}
