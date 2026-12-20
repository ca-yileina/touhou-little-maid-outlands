package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityFairy;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.ai.EntityAIBase;
import net.minecraft.entity.player.EntityPlayer;

/**
 * <b>妖精专用远程攻击目标</b> —— 1:1 对齐上游 26.1.2
 * {@code entity/ai/goal/FairyAttackGoal} 的语义（build 131）。
 *
 * <p>此前本地退化成 vanilla {@link net.minecraft.entity.ai.EntityAIAttackRanged}：
 * 32 格射程、贴脸追击、无蓄力、无目标类型过滤，表现是「妖精一路贴到脸上无脑连射」，
 * 与上游「保持 6 格距离、进入射程后悬停蓄力 20 tick 再开火」的弹幕手感完全不同。
 * 本类把上游 {@code canUse / start / tick / canContinueToUse / stop} 五段逻辑逐条映射到
 * 1.12.2 的 {@code EntityAIBase}：
 * <ol>
 *   <li>{@code shouldExecute}：目标存活且 {@code getPathToEntityLiving} 可达
 *       （对齐上游 {@code createPath(target, 0) != null}）；路径直接交给 {@code start} 使用，
 *       不是「探测后丢弃」，因此不会污染当前导航；</li>
 *   <li>{@code updateTask}：有视线且距离 ≥ minDistance 才追；进入 minDistance 后停步、
 *       清竖直速度、悬停蓄力，累计 20 tick 才调用 {@code attackEntityWithRangedAttack}；
 *       {@code distanceFactor = 1 - distance / minDistance} 与上游一致（越近伤害越高）；</li>
 *   <li>{@code shouldContinueExecuting / resetTask}：旁观或创造模式玩家不再被追击，
 *       且立即清除目标（对齐上游 {@code canContinueToUse / stop}）。</li>
 * </ol>
 *
 * <p>纯数值部分（伤害档、蓄力阈值、distanceFactor）抽到 {@link EntityFairy} 的静态纯函数，
 * 供离线契约校验，不依赖 Minecraft 运行时。
 */
public final class FairyAttackGoal extends EntityAIBase {

    /** 上游 {@code MAX_WITH_IN_RANGE_TIME}：进入射程后蓄力 tick 数。 */
    public static final int MAX_WITH_IN_RANGE_TIME = 20;
    /** 上游 {@code registerGoals} 里的 {@code new FairyAttackGoal(this, 6.0, 1.0)}。 */
    public static final double DEFAULT_MIN_DISTANCE = 6.0D;
    public static final double DEFAULT_SPEED = 1.0D;

    private final EntityFairy fairy;
    private final double minDistance;
    private final double speed;
    private int withInRangeTime;
    /** build169：连续无视线 tick 数，超过阈值放弃目标，避免隔墙顶墙永久卡住。 */
    private int noSightTicks;

    /** 与实体 FOLLOW_RANGE 一致：超过这个距离就不启动攻击目标，先游荡。 */
    private static final double LEASH_RANGE = 32.0D;
    /** build169：连续这么多 tick 看不到目标就放弃（对齐上游"寻不到路就不启动"的意图）。 */
    private static final int NO_SIGHT_GIVEUP_TICKS = 40;

    public FairyAttackGoal(EntityFairy fairy, double minDistance, double speed) {
        this.fairy = fairy;
        this.minDistance = minDistance;
        this.speed = speed;
        // 上游 setFlags(EnumSet.of(Flag.TARGET))。1.12.2 的互斥位是位掩码，
        // 1=MOVE、2=LOOK、4=JUMP、8=TARGET。这里取 1（MOVE）是有意的：
        // 攻击目标自己写 MoveHelper，必须挡住 EntityAIWander 同时改导航，
        // 否则两者每 tick 互相覆盖、妖精原地抽搐。注释此前写成「TARGET」是错的。
        this.setMutexBits(1);
    }

    @Override
    public boolean shouldExecute() {
        EntityLivingBase target = this.fairy.getAttackTarget();
        if (target == null || !target.isEntityAlive()) {
            return false;
        }
        if (isUntargetablePlayer(target)) {
            return false;
        }
        float distance = this.fairy.getDistance(target);
        if (distance > LEASH_RANGE) {
            return false;
        }
        // <b>不再用 getPathToEntityLiving 当门槛。</b>妖精是 noGravity 飞行体，
        // 挂的却是 1.12.2 唯一的 PathNavigateGround：目标站在半空、台阶另一侧、
        // 或隔着水面时它经常直接返回 null。旧实现于是「目标明明就在 10 格内、
        // 还看得见，妖精却完全不进入攻击状态」—— 实机表现就是妖精站着不动。
        // 对飞行怪，视线才是合理门槛。
        // build169 修隔墙顶墙：旧版 `canSee || distance <= minDistance*2` 让隔墙
        // 近距(<=12格)也启动，而 updateTask 无视线时用 MoveHelper 纯水平推进不绕障，
        // 妖精顶墙卡住且 mutex=1 挡住漫游。去掉裸距离绕过，隔墙就由游荡目标处理。
        return this.fairy.getEntitySenses().canSee(target);
    }

    @Override
    public void startExecuting() {
        // 清掉可能残留的地面路径：后续移动全部交给 MoveHelper，
        // 免得 onUpdateNavigation 每 tick 又把它写回去。
        this.fairy.getNavigator().clearPath();
        this.withInRangeTime = 0;
        this.noSightTicks = 0;
    }

    @Override
    public boolean shouldContinueExecuting() {
        EntityLivingBase target = this.fairy.getAttackTarget();
        if (target == null || !target.isEntityAlive()) {
            return false;
        }
        if (isUntargetablePlayer(target)) {
            return false;
        }
        // build169：即使启动后目标躲到墙后（视线缓存过期），也不能无限顶墙追击。
        // 连续无视线超阈值就清目标重选，等价于上游"寻不到路 stop"。
        if (!this.fairy.getEntitySenses().canSee(target)) {
            if (++this.noSightTicks >= NO_SIGHT_GIVEUP_TICKS) {
                this.fairy.setAttackTarget(null);
                this.noSightTicks = 0;
                return false;
            }
        } else {
            this.noSightTicks = 0;
        }
        return true;
    }

    @Override
    public void updateTask() {
        EntityLivingBase target = this.fairy.getAttackTarget();
        if (target == null || !target.isEntityAlive()) {
            return;
        }
        this.fairy.getLookHelper().setLookPositionWithEntity(target, 30.0F, 30.0F);

        float distance = this.fairy.getDistance(target);
        boolean canSee = this.fairy.getEntitySenses().canSee(target);
        if (canSee && distance >= this.minDistance) {
            // 有视线且还太远：继续逼近（对齐上游 moveTo(target, speed)）。
            // 用 MoveHelper 而不是 PathNavigate：1.12.2 只有地面导航，给悬空实体
            // 算出来的路径要么为 null、要么贴地绕行，用它追会在空中「原地踏步」。
            // MoveHelper 只做水平位移 + 碰撞滑动，高度由 EntityFairy#onUpdate 收敛。
            moveTowards(target);
            this.withInRangeTime = 0;
        } else if (canSee && distance < this.minDistance) {
            // 有视线且进入射程：停步、悬停、蓄力；
            // 对齐上游 setDeltaMovement(x, 0, z) + setNoGravity(true)。
            stopMoving();
            this.fairy.motionY = 0.0D;
            this.fairy.setNoGravity(true);
            this.withInRangeTime++;
            if (this.withInRangeTime > MAX_WITH_IN_RANGE_TIME) {
                float factor = EntityFairy.distanceFactor(distance, (float) this.minDistance);
                this.fairy.attackEntityWithRangedAttack(target, factor);
                this.withInRangeTime = 0;
            }
        } else {
            // 无视线：不累积蓄力，绝不隔墙开火（旧版 distance<minDistance 分支漏检
            // canSee，玩家隔墙站 6 格内妖精仍射箭，箭撞墙还播错误音效）；
            // 距离够时继续水平追击，重新靠近后再由视线分支接管。
            this.withInRangeTime = 0;
            if (distance >= this.minDistance) {
                moveTowards(target);
            } else {
                stopMoving();
            }
        }
    }

    /**
     * 朝目标水平投影推进。
     *
     * <p>Y 传妖精自己的 {@code posY}：{@code EntityMoveHelper} 在目标高度差超过
     * 1 格时会直接把动作置为 WAIT（爬坡判定），传目标真实 Y 会让妖精对着高处/
     * 低处的目标一动不动。竖直方向交给 {@code EntityFairy#onUpdate} 的高度收敛。
     */
    private void moveTowards(EntityLivingBase target) {
        this.fairy.getNavigator().clearPath();
        this.fairy.getMoveHelper().setMoveTo(
                target.posX, this.fairy.posY, target.posZ, this.speed);
    }

    /** 原地悬停：把 MoveHelper 目标收回脚下、速度归零。 */
    private void stopMoving() {
        this.fairy.getNavigator().clearPath();
        this.fairy.getMoveHelper().setMoveTo(
                this.fairy.posX, this.fairy.posY, this.fairy.posZ, 0.0D);
    }

    @Override
    public void resetTask() {
        EntityLivingBase target = this.fairy.getAttackTarget();
        if (isUntargetablePlayer(target)) {
            this.fairy.setAttackTarget(null);
        }
        // 停步 + 清路径：MoveHelper 里残留的 MOVE_TO 会继续推着妖精，
        // 与 build165 女仆自救那次是同一类问题。
        stopMoving();
        this.withInRangeTime = 0;
    }

    /** 对齐上游：旁观 / 创造模式玩家不作为攻击目标。 */
    private static boolean isUntargetablePlayer(EntityLivingBase target) {
        if (!(target instanceof EntityPlayer)) {
            return false;
        }
        EntityPlayer player = (EntityPlayer) target;
        return player.isSpectator() || player.isCreative();
    }
}
