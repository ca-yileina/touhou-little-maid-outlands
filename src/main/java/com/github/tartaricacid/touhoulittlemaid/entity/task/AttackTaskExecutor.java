package com.github.tartaricacid.touhoulittlemaid.entity.task;

import com.github.tartaricacid.touhoulittlemaid.ai.CombatMemory;
import com.github.tartaricacid.touhoulittlemaid.ai.CombatPositioning;
import com.github.tartaricacid.touhoulittlemaid.ai.ShotMemory;
import com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidCombatLogic;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidMovement;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception;
import com.github.tartaricacid.touhoulittlemaid.playbook.CombatRange26;
import com.github.tartaricacid.touhoulittlemaid.playbook.WorkRange26;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;

/**
 * <b>战斗执行器</b> —— 5 个攻击任务的共同实现（v42 起区分近战/远程）。
 *
 * <p>对齐 26.1 {@code MaidAttackTask} 的骨架：扫描 → 追击 → 到达攻击距离 → 攻击 → 冷却。
 *
 * <p><b>v42 的实质变化</b>：此前 5 个攻击任务全部塌缩成「走到 2.6 格内砍一刀」，
 * 导致 {@code ranged_attack} 的女仆会贴脸、{@code danmaku_attack} 的女仆用剑砍。
 * 现在按任务 id 分派四条真实弹道：
 * <table border="1">
 *   <tr><th>任务</th><th>弹道</th><th>射程 / 走位</th><th>冷却</th></tr>
 *   <tr><td>{@code ranged_attack}</td><td>真实箭矢（无弹药回退 tipped arrow，20 tick 拉弓）</td><td>48 / 15 格</td><td>25</td></tr>
 *   <tr><td>{@code crossbow_attack}</td><td>真实箭矢·高速（FFD 弩可用时走真实弩）</td><td>64 / 8 格</td><td>35</td></tr>
 *   <tr><td>{@code danmaku_attack}</td><td>无重力弹幕扇形（自机狙/60°/120°）</td><td>64 / 15 格</td><td>15</td></tr>
 *   <tr><td>{@code trident_attack}</td><td>真实箭矢·重击（FFD 三叉戟可用时走真实投掷）</td><td>48 / 8 格</td><td>45</td></tr>
 *   <tr><td>{@code attack}</td><td>近战攻击</td><td>搜索 16 / 触及 2.0 + 好感加成 0/1/3/5 格（对齐上游女仆属性）</td><td>20</td></tr>
 * </table>
 *
 * <p>1.12.2 没有弩/三叉戟，所以「弩」与「三叉戟」用箭矢的初速与伤害区分；
 * 弹幕按敌人数分档发射无重力箭矢扇形（对齐 26.1 TaskDanmakuAttack 的三档弹幕）。
 * 远程分支<b>需要主手持有弓</b>（弹幕除外，弹幕需御币），否则退回近战 —— 不做无中生有的射击。
 */
public final class AttackTaskExecutor implements MaidTaskExecutor {

    /**
     * build181：重新索敌统一走 {@link EntityMaid#tryRefreshAttackTarget()} 单一入口
     * （5 tick 时间戳节流，对齐上游 StartAttacking + sensor 缓存）。
     *
     * <p>过去这里用 {@code SCAN_BASE=20}（20~39 tick）独立重扫，是"攻击欲望低"的
     * 最大延迟源：怪死后要等 1~2 秒才找下一个目标。现在目标一失效就调统一入口，
     * 由它内部的 5 tick 时间戳判据决定是否重扫 —— 既不空等长周期，也不会每 tick
     * 全量 AABB+BFS（三处共用时间戳，整只女仆每 5 tick 最多扫一次）。
     */

    /** 每个模式的远程参数：走位基准距离 / 冷却 / 初速 / 伤害加成；攻击射程由 CombatRange26 按任务给出。 */
    private record Ranged(double strafe, int cooldown, float speed, float bonus) {}

    private static final Ranged NONE = new Ranged(0, 0, 0, 0);
    private static final Ranged RANGED = new Ranged(CombatRange26.BOW_STRAFE, 25, 1.6F, 1.0F);
    private static final Ranged CROSSBOW = new Ranged(CombatRange26.CROSSBOW_STRAFE, 35, 2.4F, 2.0F);
    private static final Ranged DANMAKU = new Ranged(CombatRange26.DANMAKU_STRAFE, 15, 0.0F, 0.0F);
    private static final Ranged TRIDENT = new Ranged(CombatRange26.TRIDENT_STRAFE, 45, 2.6F, 3.0F);

    private final String taskId;
    private final Ranged ranged;

    private int attackCooldown;
    private int lastCombatTick;

    /** build214：FFD 弩/三叉戟分支在 fire() 内已经算了精确冷却，跳过 ranged() 的统一定时覆盖。 */
    private boolean ffdSelfCooldown;

    /**
     * v128：追击不可达计时。目标已锁定但持续算不出靠近路径时累加，
     * 超过 {@link #CHASE_GIVEUP_TICKS} 就放弃重选，避免对着墙打一整局。
     * 对齐上游「目标不再可达则清掉 ATTACK_TARGET」的语义。
     */
    private final ShotMemory shot = new ShotMemory();
    private final CombatMemory pursuit = new CombatMemory();
    private int chaseNoPathTicks;
    private int pursuitId = -1;
    private double bestDistance = Double.POSITIVE_INFINITY;
    private int nextMoveTick;
    private int unseenTicks;
    private long lastUnseenScanTick;
    private static final int CHASE_GIVEUP_TICKS = 60;

    /** 追击时女仆自身的位移锚点：目标在跑时距离可能不缩短，但只要她在前进就不算卡死。 */
    private double progressX;
    private double progressY;
    private double progressZ;

    /** 远程连续侧移（EntityMoveHelper.strafe）是否正在驱动；离开时需复位为 0 速度。 */
    private boolean strafing;
    /** 弓蓄力状态：对齐 MaidShootTargetTask 的 20 tick（quick_charge 每级 -5）。 */
    private boolean drawingBow;
    private int drawTicks;

    /** 弹幕分档时统计附近同类敌人的半径 —— 对齐上游 searchRadius = MaidConfig.DANMAKU_RANGE（默认 64）。 */
    private static final double DANMAKU_SCAN_RADIUS = 64.0D;
    /** r47：64m 同类计数节流间隔（tick）与上次结果。 */
    private static final int DANMAKU_COUNT_INTERVAL = 10;
    private long lastDanmakuCountTick = Long.MIN_VALUE;
    private EntityLivingBase lastDanmakuCountTarget;
    private int lastDanmakuEnemyCount = 1;

    /** build179：弹幕配色改为上游 13 色枚举 + 4 型图集（setRandomColor/Type）。 */

    /** v101：26.1 MaidAttackStrafingTask 的走位状态。 */
    private boolean strafeClockwise;
    private boolean strafeBackwards;
    private int strafeTime = -1;
    /** r40：法杖近战兜底状态与连续挡线无替代目标计时。 */
    private boolean wandMeleeFallback;
    private int wandUnproductiveSince = -1;
    private long wandLastAttemptTick = Long.MIN_VALUE;
    private int blockedLaneTicks;

    public AttackTaskExecutor(String taskId) {
        this.taskId = taskId;
        this.ranged = switch (taskId) {
            case "ranged_attack" -> RANGED;
            case "crossbow_attack" -> CROSSBOW;
            case "danmaku_attack" -> DANMAKU;
            case "trident_attack" -> TRIDENT;
            default -> NONE;
        };
    }

    /** 兼容无参构造（旧调用点 / 自检）。 */
    public AttackTaskExecutor() {
        this("attack");
    }

    @Override
    public String taskId() { return this.taskId; }

    @Override
    public boolean tick(EntityMaid maid) {
        if (maid.world == null || maid.world.isRemote) return false;
        // 离开 COMBAT 时执行器不运行，冷却仍随实体时间流逝。换敌不重置冷却。
        if (attackCooldown > 0) {
            int elapsed = Math.max(0, maid.ticksExisted - lastCombatTick);
            attackCooldown = Math.max(0, attackCooldown - elapsed);
        }
        lastCombatTick = maid.ticksExisted;

        // r38：空手 / 主手没有本任务适用武器时不执行攻击任务 —— 对齐上游
        // TaskAttack 的 StartAttacking / StopAttackingIfTargetInvalid 以
        // hasAssaultWeapon 为前置（弓/弩/三叉戟/弹幕任务同样要求对应武器）。
        // 先从背包里把适用武器换到主手；换完仍没有就放弃目标并退出。
        if (!MaidCombatLogic.ensureTaskWeapon(maid)) {
            stopPursuit(maid);
            if (maid.getAttackTarget() != null) maid.setAttackTarget(null);
            return false;
        }
        EntityLivingBase target = maid.getAttackTarget();
        if (!MaidCombatLogic.isValidTarget(maid, target)) {
            // build181：清掉失效目标，走统一索敌入口（5 tick 时间戳节流）。
            // 目标死后不再空等 20~39 tick，5 tick 内即可锁定下一个敌人 —— 这是
            // "攻击欲望低"的最大延迟源。三处共用时间戳，不会每 tick 全量扫描。
            maid.setAttackTarget(null);
            maid.tryRefreshAttackTarget();
            target = maid.getAttackTarget();
        }
        if (target == null) {
            // build219：目标丢失时主动取消弓/弩/三叉戟蓄力，避免女仆举着蓄满的弩站桩。
            stopPursuit(maid);
            return false;
        }

        if (target.getEntityId() != pursuitId) {
            stopPursuit(maid);
            pursuitId = target.getEntityId();
            rememberProgress(maid);
        }
        maid.getLookHelper().setLookPositionWithEntity(target, 30.0F, 30.0F);

        // （r38：从背包补武器的逻辑已上移到 tick 开头的 ensureTaskWeapon 门控，
        // 空手且背包也没有适用武器时直接退出，不再往下走。）
        // build175 修「无御币弹幕空转」：上游 TaskDanmakuAttack 的 StartAttacking 前置
        // 要求 hasGohei，StopAttackingIfTargetInvalid 也以 !hasGohei 停止。旧版这里对
        // DANMAKU 无条件 canShoot=true，导致无御币的弹幕女仆进入 ranged()→fire()（先
        // swingArm）→fireDanmaku() 第 300 行 if(!isGohei) return 空转；弹幕分支又不设
        // 冷却，于是每 tick 空挥手、零伤害，看上去像「对着怪抽搐却不打」。
        // 现在弹幕同样要求主手御币：无御币则 canShoot=false → 走 melee() 近战，
        // 符合类注释「弹幕需御币，否则退回近战」，也对齐上游 hasGohei 前置。
        boolean canShoot = this.ranged != NONE && usesWeapon(maid.getHeldItemMainhand())
                && !wandFallbackActive(maid);

        double reach = canShoot ? searchRange(maid) : MaidCombatLogic.meleeReach(maid, target);
        double distance = maid.getDistance(target);
        // r44：复用本 tick 视线缓存，近战「够得着」与 meleeTick 同口径（含蜘蛛宽体与跳跃容差）。
        boolean visible = MaidCombatLogic.canSeeCached(maid, target);
        boolean needsRepath = canShoot ? CombatRange26.needsApproach(distance, reach, true, visible)
                : !(MaidCombatLogic.meleeInStrikeRange(maid, target) && visible);
        // 对齐上游 StartAttacking / StopAttackingIfTargetInvalid：只按可见与射程判定。
        // 苦力怕条令（r35）：已点燃时的补刀/撤离由 MaidBrainAi 正交层统一处理；
        // 远程女仆在安全距离外可以继续射杀，见下方 standoff。
        // 短暂遮挡允许绕路。持续半秒看不到旧目标时尝试转向可见敌人。
        if (visible) {
            unseenTicks = 0;
        } else if (++unseenTicks % 10 == 0
                && maid.ticksExisted - lastUnseenScanTick >= 12L) {
            // r44：失明重扫加时间戳下限，避免多只女仆在同一 tick 同步全量扫描+BFS。
            lastUnseenScanTick = maid.ticksExisted;
            EntityLivingBase replacement = MaidCombatLogic.scanNearestVisible(maid);
            if (replacement != null) {
                stopPursuit(maid);
                maid.setAttackTarget(replacement);
                return true;
            }
        }
        // 1.12 部分路径可能只走到墙边；距离不缩短时再看女仆自身有没有真的前进，
        // 追击移动中的敌人不会因为追了 3 秒还没拉近 0.25 格就被误判不可达。
        if (maid.isRiding()) {
            if (needsRepath || (ranged != NONE && !canShoot)
                    || (ranged == NONE && !MaidCombatLogic.isAssaultWeapon(maid.getHeldItemMainhand()))) {
                stopPursuit(maid);
                maid.setAttackTarget(null);
                return false;
            }
        }
        // r40：远程追击进展按「是否还在距离带外接近」判定，后退风筝不算接近进度、也不会误触卡死放弃。
        boolean approaching = canShoot
                ? (needsRepath || distance > CombatPositioning.holdAbove(this.taskId)) : needsRepath;
        if (pursuit.exhausted(visible, !approaching, distance)) {
            maid.forceAttackTargetRescan(target);
            maid.setAttackTarget(null);
            stopPursuit(maid);
            return false;
        }
        if (!approaching) {
            bestDistance = Double.POSITIVE_INFINITY;
            this.chaseNoPathTicks = 0;
            rememberProgress(maid);
        } else if (distance < bestDistance - 0.25D) {
            bestDistance = distance;
            this.chaseNoPathTicks = 0;
            rememberProgress(maid);
        } else if (movedFromProgress(maid)) {
            this.chaseNoPathTicks = 0;
            rememberProgress(maid);
        } else if (++this.chaseNoPathTicks >= CHASE_GIVEUP_TICKS) {
            maid.forceAttackTargetRescan(target);
            maid.setAttackTarget(null);
            stopPursuit(maid);
            return false;
        }

        if (!canShoot || needsRepath) shot.clear();
        return canShoot ? ranged(maid, target) : melee(maid, target);
    }

    /**
     * build219：取消远程蓄力，对齐大佬版 {@code AttackTaskExecutor.cancelDraw}。
     *
     * <p>目标丢失、隔墙、放弃追击时调用：弓走原版 {@code resetActiveHand}，
     * FFD 弩/三叉戟交给 {@link com.github.tartaricacid.touhoulittlemaid.compat.FfdRangedWeapons#cancelCharge}。
     * 不取消的话女仆会一直保持 {@code isHandActive}，表现为「举着蓄满的弩原地抽搐」。
     */
    public static void cancelDraw(EntityMaid maid) {
        if (maid.isHandActive() && maid.getActiveHand() == EnumHand.MAIN_HAND
                && maid.getHeldItemMainhand().getItem() instanceof net.minecraft.item.ItemBow) {
            maid.resetActiveHand();
        } else {
            com.github.tartaricacid.touhoulittlemaid.compat.FfdRangedWeapons.cancelCharge(maid);
        }
    }

    /**
     * 当前任务是否把给定物品视为「可发射武器」。
     *
     * <p>build214 的关键兼容层：弩/三叉戟任务在 FFD 缺席或 API 不兼容时，
     * {@code isXxxAvailable()} 为 false，此时退回 build213 的弓箭语义
     * （{@code item == Items.BOW}），确保没有 FFD 的世界里行为逐字节不变。
     * FFD 在场且武器已注册时，才要求主手真的拿弩/三叉戟。
     */
    private boolean usesWeapon(net.minecraft.item.ItemStack stack) {
        return isTaskWeapon(this.taskId, stack);
    }

    /**
     * r38：某攻击任务视为「适用武器」的主手物品（静态版，供索敌门控与执行器共用）。
     *
     * <p>对齐上游各攻击任务的 StartAttacking 前置：
     * <ul>
     *   <li>{@code attack}：{@code TaskAttack.hasAssaultWeapon} —— 主手带 ATTACK_DAMAGE 属性；</li>
     *   <li>{@code danmaku_attack}：{@code TaskDanmakuAttack.hasGohei} —— 主手御币；</li>
     *   <li>{@code crossbow_attack} / {@code trident_attack}：FFD 可用时要求弩/三叉戟，
     *       缺席时按旧版退化到弓；</li>
     *   <li>{@code ranged_attack}：弓或 Wizardry 法杖。</li>
     * </ul>
     * 空手 / 不匹配的物品一律返回 false —— 空手下女仆不执行攻击任务。
     */
    public static boolean isTaskWeapon(String taskId, net.minecraft.item.ItemStack stack) {
        if (taskId == null || stack == null || stack.isEmpty()) return false;
        switch (taskId) {
            case "attack":
                return MaidCombatLogic.isAssaultWeapon(stack);
            case "danmaku_attack":
                return com.github.tartaricacid.touhoulittlemaid.item.ItemGohei.isGohei(stack);
            case "crossbow_attack":
                if (com.github.tartaricacid.touhoulittlemaid.compat.FfdRangedWeapons.isCrossbowAvailable()) {
                    return com.github.tartaricacid.touhoulittlemaid.compat.FfdRangedWeapons.isCrossbow(stack);
                }
                return stack.getItem() == Items.BOW
                        || com.github.tartaricacid.touhoulittlemaid.compat.WizardryCompat.isWand(stack);
            case "trident_attack":
                if (com.github.tartaricacid.touhoulittlemaid.compat.FfdRangedWeapons.isTridentAvailable()) {
                    return com.github.tartaricacid.touhoulittlemaid.compat.FfdRangedWeapons.isTrident(stack);
                }
                return stack.getItem() == Items.BOW
                        || com.github.tartaricacid.touhoulittlemaid.compat.WizardryCompat.isWand(stack);
            case "ranged_attack":
            default:
                // build214：Wizardry 法杖也算合法远程武器（Mod 缺席时 isWand 恒 false）。
                return stack.getItem() == Items.BOW
                        || com.github.tartaricacid.touhoulittlemaid.compat.WizardryCompat.isWand(stack);
        }
    }

    // ------------------------------------------------------------------
    // 近战
    // ------------------------------------------------------------------

    private boolean melee(EntityMaid maid, EntityLivingBase target) {
        // 统一的近战结算：靠近挥击（冷却记录在女仆身上）
        return MaidCombatLogic.meleeTick(maid, target);
    }

    // ------------------------------------------------------------------
    // 远程：走位 + 发射
    // ------------------------------------------------------------------

    private boolean blockedShot(EntityMaid maid, EntityLivingBase target) {
        abortBowDraw(maid);
        cancelDraw(maid);
        attackCooldown = ShotMemory.RETRY_TICKS;
        if (shot.obstructed(maid.ticksExisted)) {
            EntityLivingBase other = MaidCombatLogic.findClearShot(maid, target, searchRange(maid));
            if (other != null) {
                stopPursuit(maid);
                maid.deferBlockedShot(target);
                maid.setAttackTarget(other);
                return true;
            }
        }
        // r40：没有替代目标且长时间（80 tick）一直挡线/隔墙 → 拉黑放弃当前目标重选，
        // 不再每 4 tick 永久循环站在墙后/队友身后空耗（pursuit 在 visible&&inRange 下不会超时）。
        if (++this.blockedLaneTicks >= 80) {
            this.blockedLaneTicks = 0;
            maid.forceAttackTargetRescan(target);
            maid.setAttackTarget(null);
            stopPursuit(maid);
            return false;
        }
        return true;
    }

    private boolean ranged(EntityMaid maid, EntityLivingBase target) {
        double dist = maid.getDistance(target);
        double searchRange = searchRange(maid);
        boolean visible = maid.canEntityBeSeen(target);

        // r40：超射程 → 寻路接近并取消蓄力；非弓武器或弓超过视线宽限仍看不见 → 寻路接近。
        // 弓短暂被柱/树挡住（unseenTicks < BOW_SIGHT_GRACE）不取消拉弓，进入下方宽限保持逻辑。
        boolean unseenTooLong = !visible && (!usesBowDraw(maid)
                || CombatPositioning.shouldAbortBowDraw(dist, searchRange, unseenTicks));
        if (dist > searchRange || unseenTooLong) {
            if (maid.isRiding()) return false;
            stopStrafe(maid);
            abortBowDraw(maid);
            cancelDraw(maid);
            this.strafeTime = -1;
            if (maid.ticksExisted >= nextMoveTick) {
                maid.getNavigator().tryMoveToEntityLiving(target, 1.15D);
                nextMoveTick = maid.ticksExisted + 5;
            }
            return true;
        }

        ++this.strafeTime;
        if (this.strafeTime >= 20 || (this.ranged == TRIDENT && this.strafeTime >= 10)) {
            if (maid.getRNG().nextFloat() < 0.3F) this.strafeClockwise = !this.strafeClockwise;
            this.strafeTime = 0;
        }

        // 最小保持距离底线：苦力怕圈外缓冲（普通 9 / 高压 15）与引雷三叉戟 6 格。
        double minKeep = 0.0D;
        if (target instanceof net.minecraft.entity.monster.EntityCreeper creeper) {
            minKeep = com.github.tartaricacid.touhoulittlemaid.ai.CreeperDoctrine
                    .blastRadius(creeper.getPowered())
                    + com.github.tartaricacid.touhoulittlemaid.ai.CreeperDoctrine.STANDOFF_BUFFER;
        }
        if (this.ranged == TRIDENT && hasChanneling(maid)) minKeep = Math.max(minKeep, 6.0D);

        float yaw = facingYawToward(maid, target);
        boolean posSafe = lateralSpotSafe(maid, yaw, CombatPositioning.LATERAL_STRAFE);
        boolean negSafe = lateralSpotSafe(maid, yaw, -CombatPositioning.LATERAL_STRAFE);
        var move = CombatPositioning.rangedMove(this.taskId, dist, searchRange, visible, minKeep,
                this.strafeClockwise, posSafe, negSafe);
        boolean backSafe = move.forward() >= 0.0F || vectorSpotSafe(maid, yaw, move.forward(), 0.0F);
        move = CombatPositioning.clampBackSafety(move, backSafe);

        if (maid.isRiding()) {
            turnToward(maid, target, 30.0F);
        } else if (move.pathApproach()) {
            // 距离高于保持带上沿但仍在射程内：用 A* 接近，进带即停（不靠 +0.5 慢蹭，也不站原地硬顶）。
            stopStrafe(maid);
            if (maid.ticksExisted >= nextMoveTick) {
                maid.getNavigator().tryMoveToEntityLiving(target, 1.15D);
                nextMoveTick = maid.ticksExisted + 5;
            }
            turnToward(maid, target, 30.0F);
        } else {
            if (!this.strafing) {
                maid.getNavigator().clearPath();
                this.strafing = true;
            }
            this.strafeBackwards = move.retreating();
            if (move.forward() == 0.0F && move.strafe() == 0.0F) {
                stopStrafe(maid);
            } else {
                float forward = move.forward();
                float side = move.strafe();
                maid.getMoveHelper().strafe(forward, side);
            }
            turnToward(maid, target, 30.0F);
        }

        if (this.attackCooldown > 0) {
            abortBowDraw(maid);
            return true;
        }

        if (maid.isHandActive() && maid.getActiveHand() == EnumHand.OFF_HAND) return true;

        if (shot.waiting()) {
            if (MaidCombatLogic.allyInLine(maid, target)) return blockedShot(maid, target);
            shot.clear();
        }

        // 引雷三叉戟：6 格内不释放（只阻止投掷，不取消已举起的 FFD 三叉戟蓄力，退出 6 格后可立即掷出）。
        if (this.ranged == TRIDENT && dist < 6.0D && hasChanneling(maid)) {
            if (usesBowDraw(maid)) abortBowDraw(maid);
            return true;
        }

        if (usesBowDraw(maid)) {
            int needed = CombatRange26.bowDrawTicks(MaidBowAttack.quickCharge(maid.getHeldItemMainhand()));
            if (needed > 0) {
                if (!this.drawingBow) {
                    abortBowDraw(maid);
                    cancelDraw(maid);
                    this.drawingBow = true;
                    this.drawTicks = 0;
                    maid.setActiveHand(EnumHand.MAIN_HAND);
                }
                ++this.drawTicks;
                if (this.drawTicks < needed) return true;
                // r40 视线宽限：满弓后暂时看不见不泄力（保持在满弓），恢复视线立刻射出；
                // 连续超过 BOW_SIGHT_GRACE 仍不可见时由上方 mustApproach 分支取消拉弓并寻路。
                if (!visible) {
                    this.drawTicks = needed;
                    return true;
                }
                if (MaidCombatLogic.allyInLine(maid, target) || projectilePathBlocked(maid, target)) {
                    return blockedShot(maid, target);
                }
                this.drawingBow = false;
                this.drawTicks = 0;
                maid.resetActiveHand();
            } else {
                abortBowDraw(maid);
                if (!visible) return true;
                if (MaidCombatLogic.allyInLine(maid, target) || projectilePathBlocked(maid, target)) {
                    return blockedShot(maid, target);
                }
            }
            fire(maid, target);
            this.attackCooldown = bowCooldown();
            this.blockedLaneTicks = 0;
            return true;
        }

        if (!visible) return true;
        if (MaidCombatLogic.allyInLine(maid, target) || projectilePathBlocked(maid, target)) {
            return blockedShot(maid, target);
        }
        fire(maid, target);
        // 弹幕分支的 speedy 在 fire 内设了缩短后的冷却，不能再无条件覆盖。
        if (this.ffdSelfCooldown) {
            this.ffdSelfCooldown = false;
        } else if (this.ranged != DANMAKU) {
            int quickCharge = MaidBowAttack.quickCharge(maid.getHeldItemMainhand());
            this.attackCooldown = Math.max(5, this.ranged.cooldown() - quickCharge * 5);
            this.blockedLaneTicks = 0;
        }
        return true;
    }

    private static float facingYawToward(EntityMaid maid, EntityLivingBase target) {
        double dx = target.posX - maid.posX;
        double dz = target.posZ - maid.posZ;
        return (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0D);
    }

    private static boolean lateralSpotSafe(EntityMaid maid, float yaw, float side) {
        return vectorSpotSafe(maid, yaw, 0.0F, side);
    }

    /** 用 CombatPositioning 的世界方向向量探测前方 1.1 格是否安全，且家模式下不出家园。 */
    private static boolean vectorSpotSafe(EntityMaid maid, float yaw, float forward, float strafe) {
        double vx = CombatPositioning.strafeVectorX(yaw, forward, strafe);
        double vz = CombatPositioning.strafeVectorZ(yaw, forward, strafe);
        double len = Math.hypot(vx, vz);
        if (len < 1.0E-6D) return true;
        double x = maid.posX + vx / len * CombatPositioning.STRAFE_PROBE_DISTANCE;
        double z = maid.posZ + vz / len * CombatPositioning.STRAFE_PROBE_DISTANCE;
        net.minecraft.util.math.BlockPos probe = new net.minecraft.util.math.BlockPos(x, maid.posY, z);
        if (maid.isHomeModeEnable() && !MaidPerception.withinHome(maid, probe)) return false;
        return MaidMovement.safeDirectStep(maid, x, z);
    }

    /** 弹丸实际起点（眼高附近）到瞄准点之间是否有方块碰撞（补 canEntityBeSeen 只查视线的漏）。 */
    private static boolean projectilePathBlocked(EntityMaid maid, EntityLivingBase target) {
        var start = new net.minecraft.util.math.Vec3d(maid.posX, maid.posY + maid.getEyeHeight() - 0.15D, maid.posZ);
        var end = new net.minecraft.util.math.Vec3d(target.posX, target.posY + target.height * 0.5D, target.posZ);
        return maid.world.rayTraceBlocks(start, end, false, true, false) != null;
    }

    /** 法杖近战兜底是否生效中（含到期重试窗口重置）。 */
    private boolean wandFallbackActive(EntityMaid maid) {
        if (!com.github.tartaricacid.touhoulittlemaid.compat.WizardryCompat
                .isWand(maid.getHeldItemMainhand())) {
            this.wandMeleeFallback = false;
            this.wandUnproductiveSince = -1;
            return false;
        }
        if (!this.wandMeleeFallback) return false;
        long now = maid.ticksExisted;
        if (WeaponCadence.wandShouldRetry(true, now, this.wandLastAttemptTick)) {
            this.wandMeleeFallback = false;
            this.wandUnproductiveSince = -1;
            this.attackCooldown = 0;
            return false;
        }
        return true;
    }

    /** 当前任务的有效搜索/攻击射程：默认走 CombatRange26，改过工作半径按配置值。 */
    private double searchRange(EntityMaid maid) {
        double meleeRange = WorkRange26.effective(maid.getRestrictRadius(), CombatRange26.MELEE_SEARCH);
        return CombatRange26.searchRadius(this.taskId, maid.getRestrictRadius(), meleeRange);
    }

    private int bowCooldown() {
        return Math.max(5, this.ranged.cooldown() - CombatRange26.BOW_DRAW_BASE);
    }

    private static boolean usesBowDraw(EntityMaid maid) {
        return maid.getHeldItemMainhand().getItem() instanceof net.minecraft.item.ItemBow;
    }

    private static boolean hasChanneling(EntityMaid maid) {
        if (maid.world == null || !maid.world.isThundering() || maid.isInWater()) return false;
        ItemStack held = maid.getHeldItemMainhand();
        for (String id : new String[]{"channeling", "minecraft:channeling",
                "farmers_future_delight:channeling"}) {
            net.minecraft.enchantment.Enchantment enchantment =
                    net.minecraftforge.fml.common.registry.ForgeRegistries.ENCHANTMENTS
                            .getValue(new net.minecraft.util.ResourceLocation(id));
            if (enchantment != null && net.minecraft.enchantment.EnchantmentHelper
                    .getEnchantmentLevel(enchantment, held) > 0) {
                return true;
            }
        }
        return false;
    }

    private void abortBowDraw(EntityMaid maid) {
        if (!this.drawingBow) return;
        this.drawingBow = false;
        this.drawTicks = 0;
        if (maid.isHandActive() && maid.getActiveHand() == EnumHand.MAIN_HAND
                && maid.getActiveItemStack() != null
                && maid.getActiveItemStack().getItem() instanceof net.minecraft.item.ItemBow) {
            maid.resetActiveHand();
        }
    }

    private void stopStrafe(EntityMaid maid) {
        if (!this.strafing) return;
        this.strafing = false;
        maid.getMoveHelper().strafe(0.0F, 0.0F);
    }

    private static void turnToward(EntityMaid maid, EntityLivingBase target, float maxStep) {
        double dx = target.posX - maid.posX;
        double dz = target.posZ - maid.posZ;
        if (dx * dx + dz * dz > 1.0E-6D) {
            float yaw = (float) (Math.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F;
            float delta = net.minecraft.util.math.MathHelper.wrapDegrees(yaw - maid.rotationYaw);
            if (delta > maxStep) delta = maxStep;
            if (delta < -maxStep) delta = -maxStep;
            maid.rotationYaw += delta;
        }
        maid.getLookHelper().setLookPositionWithEntity(target, 30.0F, 30.0F);
    }

    private void rememberProgress(EntityMaid maid) {
        this.progressX = maid.posX;
        this.progressY = maid.posY;
        this.progressZ = maid.posZ;
    }

    private boolean movedFromProgress(EntityMaid maid) {
        double dx = maid.posX - this.progressX;
        double dy = maid.posY - this.progressY;
        double dz = maid.posZ - this.progressZ;
        return dx * dx + dy * dy + dz * dz >= 0.25D;
    }

    private void fire(EntityMaid maid, EntityLivingBase target) {
        // r40：不在入口无条件挥臂。FFD 装填/三叉戟蓄力的 30 tick 步进不再每 tick 空挥抽风；
        // 挥臂分别放在真实击发（FFD 内部/箭矢 spawn 成功/弹幕齐射/法杖 cast 成功）的位置。
        if (this.ranged == DANMAKU) {
            fireDanmaku(maid, target);
            return;
        }

        var held = maid.getHeldItemMainhand();
        // r40：未装填且断粮的 FFD 弩不再调 useCrossbow 死循环空装填，落回下方箭矢弹道（灵力箭兜底）。
        if (this.ranged == CROSSBOW
                && com.github.tartaricacid.touhoulittlemaid.compat.FfdRangedWeapons.isCrossbowAvailable()
                && com.github.tartaricacid.touhoulittlemaid.compat.FfdRangedWeapons.isCrossbow(held)
                && com.github.tartaricacid.touhoulittlemaid.compat.FfdRangedWeapons.canUseCrossbowNow(maid)) {
            this.ffdSelfCooldown = true;
            this.attackCooldown = com.github.tartaricacid.touhoulittlemaid.compat.FfdRangedWeapons
                    .useCrossbow(maid, target);
            return;
        }
        if (this.ranged == TRIDENT
                && com.github.tartaricacid.touhoulittlemaid.compat.FfdRangedWeapons.isTridentAvailable()
                && com.github.tartaricacid.touhoulittlemaid.compat.FfdRangedWeapons.isTrident(held)) {
            this.ffdSelfCooldown = true;
            this.attackCooldown = com.github.tartaricacid.touhoulittlemaid.compat.FfdRangedWeapons
                    .useTrident(maid, target);
            return;
        }

        // Wizardry 法杖施法（任意远程任务拿法杖都走施法，不再误走弓弩箭矢分支耗法杖耐久射箭）。
        // r40：细分冷却/缺蓝/法术不支持；长期打不出伤害切近战兜底，普通冷却期间正常风筝。
        if (com.github.tartaricacid.touhoulittlemaid.compat.WizardryCompat.isWand(held)) {
            this.ffdSelfCooldown = true;
            var result = com.github.tartaricacid.touhoulittlemaid.compat.WizardryCompat
                    .tryCastDetailed(maid, target);
            int now = maid.ticksExisted;
            if (result.status() > 0) {
                this.wandUnproductiveSince = -1;
                this.attackCooldown = result.delayTicks();
            } else if (WeaponCadence.wandIsPlainCooldown(result.status())) {
                this.wandUnproductiveSince = -1;
                this.attackCooldown = Math.min(Math.max(1, result.delayTicks()), 10);
            } else {
                if (this.wandUnproductiveSince < 0) this.wandUnproductiveSince = now;
                int unproductiveTicks = now - this.wandUnproductiveSince;
                if (WeaponCadence.wandShouldMeleeFallback(result.status(), unproductiveTicks)) {
                    this.wandMeleeFallback = true;
                    this.wandLastAttemptTick = now;
                    this.wandUnproductiveSince = -1;
                    this.attackCooldown = 2;
                } else {
                    this.attackCooldown = Math.min(Math.max(1, result.delayTicks()), 10);
                }
            }
            return;
        }

        // build213：真实弹药 + 附魔。弹药来自副手/背包的 ItemArrow，有则消耗并应用
        // 力量/击退/火焰/无限附魔；无弹药时回退 tipped arrow，兼容既有「魔法箭」体验。
        net.minecraft.item.ItemStack bow = held;
        net.minecraft.item.ItemStack ammo = MaidBowAttack.ammunition(maid);
        EntityArrow arrow = MaidBowAttack.createArrow(maid, bow, ammo);
        arrow.setPosition(maid.posX, maid.posY + maid.getEyeHeight() - 0.15D, maid.posZ);
        boolean infinite = MaidBowAttack.applyEnchantments(bow, arrow, damageOf(maid) + this.ranged.bonus());
        // r16：无弹药时回退的「魔法箭」是凭空生成的，不能让玩家捡走 —— 否则一把没有箭
        // 的弓就是无限刷箭机（每 25 tick 一支可拾取的箭）。applyEnchantments 默认给
        // ALLOWED 是为「消耗了真实弹药」准备的；这里只在确实没扣弹药时改为不可拾取。
        // 无限附魔保持原版的 CREATIVE_ONLY（创造模式可捡，与玩家拉无限弓一致）。
        if (ammo.isEmpty() && !infinite) {
            arrow.pickupStatus = EntityArrow.PickupStatus.DISALLOWED;
        }
        // build219：弹药消耗推迟到 spawnEntity 成功之后。旧实现在这里提前 consume，
        // 一旦箭矢生成被取消（实体上限、维度限制等）就白丢一支箭；大佬版
        // MaidBowAttack 也是仅在 spawnEntity 成功时 ammo.shrink(1)。见下方成功分支。
        // build192：对齐上游 TaskBowAttack.java:115 的 setNoGravity(true) ——
        // 上游注释明确「射出的箭忽略重力，从而百发百中」。旧版靠 dy + horiz*0.05
        // 的粗略上抬补偿，但 14 格 / 初速 1.6 时飞行约 8.8 tick、重力下坠约 1.9 格，
        // 补偿 0.7 格后净下坠约 1.2 格，远距离经常擦过目标脚边打空 —— 表现为
        // 「女仆一直射但怪不掉血」，近距离却正常，极易误判成攻击欲望低。
        // 无重力后直线命中，去掉上抬补偿；箭撞方块/实体仍会 setDead，不会泄漏。
        arrow.setNoGravity(true);

        // 直线弹道（无重力）：加入短程线性提前量，减少横移目标走出弹道的空箭。
        double distance = maid.getDistance(target);
        boolean bowLike = this.ranged == RANGED || this.ranged == TRIDENT;
        float velocity = bowLike ? CombatRange26.bowArrowSpeed(distance) : this.ranged.speed();
        var lead = CombatPositioning.linearLead(target.posX - target.prevPosX,
                target.posZ - target.prevPosZ, distance, velocity);
        double dx = target.posX + lead.dx() - maid.posX;
        double dy = target.posY + target.height * 0.5D - arrow.posY;
        double dz = target.posZ + lead.dz() - maid.posZ;
        float inaccuracy = bowLike ? CombatRange26.bowInaccuracy(distance) : 0.5F;
        arrow.shoot(dx, dy, dz, velocity, inaccuracy);
        if (maid.world.spawnEntity(arrow)) {
            maid.swingArm(EnumHand.MAIN_HAND);
            // build219：只有真正射出去了才扣弹药，避免 spawn 失败白丢箭。
            MaidBowAttack.consume(maid, ammo, infinite);
            // build218：对齐大佬版 MaidBowAttack——发射成功后弓要掉 1 点耐久。
            // 旧代码只消耗弹药、不损弓，导致弓永不损坏、耐久附魔形同虚设。
            // 无限附魔只免弹药、不免耐久（与原版玩家一致），故这里无条件执行。
            maid.damageMainHand(1);
            maid.world.playSound(null, maid.posX, maid.posY, maid.posZ,
                    net.minecraft.init.SoundEvents.ENTITY_ARROW_SHOOT,
                    net.minecraft.util.SoundCategory.HOSTILE, 0.7F, 1.0F);
        }
    }

    /**
     * 弹幕攻击 —— 对齐 26.1 {@code TaskDanmakuAttack#performRangedAttack}。
     *
     * <p>按附近<b>同类</b>可攻击目标数量分三档（上游 {@code entityCount}）：
     * <ul>
     *   <li>{@code <=1}：自机狙，单发直射（上游 aimedShot）；</li>
     *   <li>{@code 2~5}：8 发 / 60 度扇形（上游 {@code Math.PI / 3}）；</li>
     *   <li>{@code >5}：16 发 / 120 度扇形（上游 {@code 2 * Math.PI / 3}，
     *       32 发在 1.12.2 无专用弹幕实体下过多，减半以控制实体数量）。</li>
     * </ul>
     *
     * <p>build176：弹丸改用本模组的 {@code EntityDanmaku}（无重力彩色发光弹），
     * 与上游 {@code TaskDanmakuAttack} 发射 {@code EntityDanmaku} 一致，不再拿箭矢
     * 冒充——玩家能明显区分。四个附魔按上游语义：
     * speedy 提升弹速（本类用增大初速表达）、impeding 命中挂缓慢、enders_ender 解锁
     * 末影人、multishot（{@link #MULTISHOT_ID}）给自机狙追加 3 发小扇形。
     */
    private void fireDanmaku(EntityMaid maid, EntityLivingBase target) {
        net.minecraft.item.ItemStack main = maid.getHeldItemMainhand();
        // 对齐上游 hasGohei / isWeapon：只有主手御币才发射弹幕
        if (!com.github.tartaricacid.touhoulittlemaid.item.ItemGohei.isGohei(main)) {
            return;
        }
        int impeding = com.github.tartaricacid.touhoulittlemaid.enchantment.TLMEnchantments
                .impeding(main);
        int speedy = com.github.tartaricacid.touhoulittlemaid.enchantment.TLMEnchantments
                .speedy(main);
        int endersEnder = com.github.tartaricacid.touhoulittlemaid.enchantment.TLMEnchantments
                .endersEnder(main);
        int multishot = com.github.tartaricacid.touhoulittlemaid.enchantment.TLMEnchantments
                .multishot(main);
        // build178：上游自机狙读 MULTISHOT（弩附魔）发 3 发 π/12 小扇形。1.12.2 无弩，
        // 本工程新增御币限定 multishot 附魔（TLMEnchantments.MULTISHOT）对齐同一语义。

        if (target instanceof net.minecraft.entity.monster.EntityEnderman && endersEnder <= 0) {
            // r40：兜底防御——索敌层已不选末影人；若外部直接塞了末影人目标也不无限空挥锁死。
            this.attackCooldown = this.ranged.cooldown();
            maid.deferBlockedShot(target);
            maid.setAttackTarget(null);
            return;
        }
        // build178：删除「发射瞬间给主目标挂缓慢」。上游 DanmakuShoot 把 impedingLevel
        // 写进弹丸、命中时才减速（本工程 EntityDanmaku.onImpact 已实现该逻辑）。旧版在
        // 这里直接 target.addPotionEffect，导致弹幕还没飞到（甚至被墙挡住）目标就先减速，
        // 扇形其余目标也永远吃不到减速 —— 与上游语义不符，且与弹丸命中逻辑重复。
        // impeding 已通过 pellet.setImpedingLevel(impeding) 传给每颗弹丸。

        // 统计附近同类敌人（上游 enemyEntityTest：可攻击 + 同类 + 可见）。
        // build196：上游 enemyEntityTest(shooter, target, test) 只看 canAttack/同类/可见，
        // 并不过滤 test == target —— 而 NEAREST_LIVING_ENTITIES 本就包含当前目标，所以
        // 主目标被计入 entityCount。旧版这里的 `e != target` 把它排除，导致 2 只同类怪
        // 时上游判 2（60° 扇形）、本地判 1（自机狙）；>5 只时上游 120°、本地 60°，
        // 弹幕永远少扩一档。删掉该过滤对齐上游分档阈值。
        // r47：64m AABB + 每候选 LOS 的开销按 tick 节流（每 10 tick 复算一次，怪群分档不需要逐发精确）。
        if (maid.ticksExisted - lastDanmakuCountTick >= DANMAKU_COUNT_INTERVAL
                || lastDanmakuCountTarget != target) {
            lastDanmakuCountTick = maid.ticksExisted;
            lastDanmakuCountTarget = target;
            int count = 0;
            java.util.List<EntityLivingBase> nearby = maid.world.getEntitiesWithinAABB(
                    EntityLivingBase.class,
                    maid.getEntityBoundingBox().grow(DANMAKU_SCAN_RADIUS, DANMAKU_SCAN_RADIUS, DANMAKU_SCAN_RADIUS));
            for (EntityLivingBase e : nearby) {
                if (e != maid && !e.isDead && MaidCombatLogic.isValidTarget(maid, e)
                        && e.getClass() == target.getClass()
                        && MaidCombatLogic.canSeeCached(maid, e)) {
                    count++;
                }
            }
            lastDanmakuEnemyCount = count;
        }
        int enemyCount = lastDanmakuEnemyCount;

        int shots;
        double yawTotal;
        if (enemyCount <= 1) {
            // 自机狙：无 multishot 单发；有则 3 发 / π/12 小扇形（对齐上游）。
            shots = multishot > 0 ? 3 : 1;
            yawTotal = multishot > 0 ? Math.PI / 12 : 0.0D;
        } else if (enemyCount <= 5) {
            shots = 8;
            yawTotal = Math.PI / 3;   // 60 度
        } else {
            // r16：对齐上游 setFanNum(32).setYawTotal(2π/3) —— 旧值 16 让怪群只吃到一半弹幕。
            shots = 32;
            yawTotal = 2 * Math.PI / 3; // 120 度
        }

        double originX = maid.posX;
        double originY = maid.posY + maid.getEyeHeight() - 0.1D;
        double originZ = maid.posZ;
        double targetDistance = maid.getDistance(target);
        int speedLevel = speedy + 1;
        float speed = CombatRange26.danmakuSpeedLevel(speedLevel, targetDistance);
        // r47：弹幕飞行有 20~30 tick 延迟，直瞄移动目标经常打空 —— 加短程线性提前量
        // （与弓相同的 CombatPositioning.linearLead，按弹速与距离估算）。
        var lead = CombatPositioning.linearLead(target.posX - target.prevPosX,
                target.posZ - target.prevPosZ, targetDistance, speed);
        double dirX = target.posX + lead.dx() - originX;
        double dirY = target.posY + target.height * 0.5D - originY;
        double dirZ = target.posZ + lead.dz() - originZ;
        double horiz = Math.max(0.001D, Math.sqrt(dirX * dirX + dirZ * dirZ));
        double baseYaw = Math.atan2(dirZ, dirX);
        double pitch = Math.atan2(dirY, horiz);
        float damage = CombatRange26.danmakuDamage(damageOf(maid) + this.ranged.bonus(),
                enemyCount, multishot > 0);
        float inaccuracy = CombatRange26.danmakuInaccuracy(targetDistance);
        // 上游 TaskDanmakuAttack.java:155-161：enemyCount<=1 且 multiShot>0 的自机狙档用满散布
        // inaccuracy=(1-t)，其余档才 /5。danmakuInaccuracy 已含 /5，故此档 ×5 还原满值。
        if (enemyCount <= 1 && multishot > 0) {
            inaccuracy *= 5.0F;
        }

        maid.swingArm(EnumHand.MAIN_HAND);
        for (int i = 0; i < shots; i++) {
            double angleOffset = shots == 1 ? 0.0D : ((i / (double) (shots - 1)) - 0.5D) * yawTotal;
            double yaw = baseYaw + angleOffset;
            double vx = Math.cos(yaw) * Math.cos(pitch);
            double vy = Math.sin(pitch);
            double vz = Math.sin(yaw) * Math.cos(pitch);
            // build176：改用真正的 EntityDanmaku（无重力彩色发光弹），
            // 不再拿 EntityTippedArrow 冒充 —— 玩家一眼就能看出箭矢 vs 弹幕的差别。
            com.github.tartaricacid.touhoulittlemaid.entity.projectile.EntityDanmaku pellet =
                    new com.github.tartaricacid.touhoulittlemaid.entity.projectile.EntityDanmaku(maid.world, maid);
            pellet.setPosition(originX, originY, originZ);
            pellet.setDamage(damage);
            pellet.setImpedingLevel(impeding);
            // 对齐上游 setRandomColor().setRandomType()：每颗弹随机 13 色 × 4 型。
            pellet.setColor(com.github.tartaricacid.touhoulittlemaid.entity.projectile.DanmakuColor
                    .random(maid.getRNG()));
            pellet.setDanmakuType(com.github.tartaricacid.touhoulittlemaid.entity.projectile.DanmakuType
                    .random(maid.getRNG()));
            pellet.shoot(vx, vy, vz, speed, inaccuracy);
            maid.world.spawnEntity(pellet);
        }
        maid.world.playSound(null, maid.posX, maid.posY, maid.posZ,
                net.minecraft.init.SoundEvents.ENTITY_SHULKER_SHOOT,
                net.minecraft.util.SoundCategory.HOSTILE, 0.7F, 1.2F);

        // 对齐上游 mainHandItem.hurtAndBreak(1)：每次弹幕扣 1 点耐久（走带装备槽回写的接口，防坏御币残留）
        maid.damageMainHand(1);
        this.attackCooldown = Math.max(5, this.ranged.cooldown() - speedy * 2);
    }

    /** 换目标和被抢占都释放导航与蓄力，保留攻击间隔。 */
    public void stopPursuit(EntityMaid maid) {
        cancelDraw(maid);
        stopStrafe(maid);
        maid.getNavigator().clearPath();
        resetPursuit();
    }

    @Override
    public void reset() {
        this.attackCooldown = 0;
        this.ffdSelfCooldown = false;
        resetPursuit();
    }

    private void resetPursuit() {
        shot.clear();
        pursuit.reset();
        pursuitId = -1;
        bestDistance = Double.POSITIVE_INFINITY;
        nextMoveTick = 0;
        unseenTicks = 0;
        this.chaseNoPathTicks = 0;
        // 26.1 MaidAttackStrafingTask.stop()：strafe(0, 0) 并复位走位状态
        this.strafeTime = -1;
        this.strafeClockwise = false;
        this.strafeBackwards = false;
        this.strafing = false;
        this.drawingBow = false;
        this.drawTicks = 0;
        this.wandMeleeFallback = false;
        this.wandUnproductiveSince = -1;
        this.wandLastAttemptTick = Long.MIN_VALUE;
        this.blockedLaneTicks = 0;
    }

    /** 直接取 26.1 好感度分级的攻击力：0/64/192/384 对应 2/3/4/6。 */
    private static float damageOf(EntityMaid maid) {
        return com.github.tartaricacid.touhoulittlemaid.playbook.FavorabilityTiers26
                .tierFor(maid.getFavorability()).attackDamage();
    }
}
