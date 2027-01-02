package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.BehaviorScope;
import com.github.tartaricacid.touhoulittlemaid.ai.MaidActivity;
import com.github.tartaricacid.touhoulittlemaid.block.TileEntityMaidStorage;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntitySit;
import com.github.tartaricacid.touhoulittlemaid.entity.JoySeating;
import com.github.tartaricacid.touhoulittlemaid.entity.task.MaidTaskExecutor;
import com.github.tartaricacid.touhoulittlemaid.entity.task.MaidItemPickup;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidPathNavigate;
import net.minecraft.block.BlockCake;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.passive.EntityOcelot;
import net.minecraft.entity.passive.EntityParrot;
import net.minecraft.entity.passive.EntityWolf;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntitySnowball;
import net.minecraft.init.Items;
import net.minecraft.init.Blocks;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;

import java.util.List;

/**
 * <b>女仆的全部可执行目标</b>（v49）—— 26.1 Brain 行为表在 1.12.2 的落地。
 *
 * <p>每个目标都自己动手：设路径、改姿势、发攻击。优先级数字直接照抄
 * 26.1 {@code ActivityData.create}（见 {@code playbook/BrainWiring26}），
 * 不再是一份「只是打印出来好看」的类名清单。
 *
 * <p>被有意省略的上游行为：
 * <ul>
 *   <li>{@code MaidUpdateActivityFromSchedule} —— 由 {@code MaidBrainEngine} 承担</li>
 *   <li>{@code MoveToTargetSink / MaidInteractWithDoor} —— 1.12.2 导航器自带开门与寻路；
 *       v73 起空路径由 {@code MaidMovement.moveTo} 统一退化成直走兜底</li>
 *   <li>{@code MaidAwaitTask} —— 并入 WanderGoal / LookGoal</li>
 *   <li>{@code MaidWorkMealTask} —— 工作中进食由 {@code EntityMaid.eatFromBackpack()}
 *       承担（对齐 26.1 {@code DefaultMaidWorkMeal} 的 +好感语义）</li>
 *   <li>{@code MaidFindHomeMealTask / MaidHomeMealTask} —— v119 起由
 *       {@link HomeMealGoal} 落地：女仆在家范围内找含食物的野餐篮 / 零食柜，
 *       走过去取食并触发 {@code HomeMeal} 好感度，替代 26.1 的野餐垫 POI</li>
 *   <li>RIDE_* 系列 —— 骑乘时整个调度器短路，由载具驱动</li>
 *   <li>{@code MaidBreathAirTask / MaidBreathAirStopTask} —— v71 起由
 *       {@code MaidBrainAi} 的正交反射层处理，见 {@link #HANDLED_ELSEWHERE}</li>
 * </ul>
 *
 * <p><b>v70 补齐两个 IDLE 层辨识度行为</b>：{@link BegGoal}（乞食，
 * 对齐 {@code MaidBegTask}）与 {@link StealEdibleGoal}（偷吃，对齐
 * {@code MaidStealEdibleMoveBlockTask} / {@code MaidStealEdibleUseTask}）。
 * 详见各自类注释里的优先级取舍说明。
 *
 * <p><b>v71 逻辑缺陷修复</b>（不是补功能，是修自研调度器本身）：
 * 入水上浮移出仲裁表、{@link WanderGoal} 不再每 tick 重选落点、
 * 所有冷却改为基于 {@code ticksExisted} 的绝对时间戳、
 * {@link PanicGoal} 严格遵守 {@code enablePanic} 门控。
 *
 * <p><b>v100 逐项对齐上游行为判定</b>：{@code BegGoal} 补齐 {@code MaidBegTask}
 * 的可见 / alive / 家园三重过滤；{@code StealEdibleGoal} 检查间隔由写死的
 * 100 tick 改为上游 {@code 45*20 + rand(45*20)}；新增 {@code clearStaleHurt}
 * 落地 {@code MaidClearHurtTask} 的 CORE 层记忆擦除。三处均逐行对照
 * 26.1 源码，不凭猜测补逻辑。
 */
public final class MaidGoals {

    private MaidGoals() {}

    /** 按优先级升序返回全部目标（同优先级按声明顺序）。 */
    public static List<MaidGoal> create() {
        return List.of(
                new HazardGoal(),      // 0  保命：踩火/岩浆/仙人掌/着火
                // v71：SwimGoal 已移出仲裁表。上浮是物理反射，挂在 priority 0
                //      会让 isInWater() 恒真的浅水女仆独占 running，整个 AI 停摆。
                new PanicGoal(),       // 1  恐慌逃跑
                new FollowGoal(),      // 3  跟随主人（26.1 MaidFollowOwnerTask）
                // build192：HealGoal 从 priority 4 移到与战斗同 5、并排在 CombatGoal 之后。
                // 真实回血由 EntityMaid.tickAutoMeal() 在 Goal 仲裁之外完成，本目标只是
                // 「站立进食」表现层；上游 MaidHealSelfTask 是 CORE 层并行 task，不打断
                // WORK 层攻击。旧版用 4 抢占战斗(5)并 clearPath，贴脸近战时每 3 秒站定
                // 1 秒不还手，直接导致掉血/死亡。同级且靠后声明 → 有战斗目标时不会播放
                // 站立进食动画，无目标时才轮到，与上游并行语义一致且不改真实回血。
                new CombatGoal(),      // 5  攻击任务（26.1 注入行为 5~8）
                new HealGoal(),        // 5  自愈进食表现层（26.1 MaidHealSelfTask，CORE 并行）
                new RestGoal(),        // 5  休息睡觉（MaidBedTask）
                new HomeGoal(),        // 6  家模式回岗位
                new WorkGoal(),        // 7  干活（任务执行器）
                new PickupGoal(),      // 10 拾取掉落物
                new BegGoal(),         // 12 乞食（26.1 MaidBegTask）
                new StealEdibleGoal(), // 13 偷吃（26.1 MaidStealEdible*）
                new SnowballGoal(),    // 9  雪地打雪仗（26.1 TaskIdle 的雪球行为）
                new JoyGoal(),         // 15 待机娱乐（26.1 MaidJoyTask / MaidFindSitTask）
                new HomeMealGoal(),    // 19 在家餐（26.1 MaidFindHomeMealTask / MaidHomeMealTask）
                new WanderGoal(),      // 20 待机漫游
                new LookGoal()         // 21 待机注视
        );
    }

    // ------------------------------------------------------------------
    // 移动门控（26.1 EntityMaid.canBrainMoving）
    // ------------------------------------------------------------------

    /**
     * <b>女仆当前是否具备「被大脑指挥移动」的资格</b>（v121）。
     *
     * <p>逐项对齐上游 {@code EntityMaid.canBrainMoving()}：
     * <pre>
     *   !isMaidInSittingPose() &amp;&amp; !isPassenger() &amp;&amp; !isSleeping() &amp;&amp; !isLeashed()
     * </pre>
     * <ul>
     *   <li>{@code isMaidInSittingPose()} → {@link EntityMaid#isSitting()}（原版坐下指令）；</li>
     *   <li>{@code isPassenger()} → {@link EntityMaid#isRiding()}。1.12.2 没有
     *       {@code isPassenger} 名字，{@code isRiding()} 的语义就是「有载具」；</li>
     *   <li>{@code isSleeping()} → {@link EntityMaid#isInBed()}。1.12.2 的
     *       {@code EntityLivingBase.isPlayerSleeping()} 只存在于玩家，女仆的
     *       睡眠是本项目用「Sleep 坐垫 + inBed 标记」近似出来的，判据取标记本身
     *       而不是再判一次载具类型 —— 两者要一致才不会在上下床的瞬间漏一帧；</li>
     *   <li>{@code isLeashed()} → {@link net.minecraft.entity.EntityLiving#getLeashed()}。
     *       1.12.2 的拴绳会物理限制实体移动，女仆在绳子上还去追怪只会把绳子拉直。</li>
     * </ul>
     *
     * <p>调用点在 {@link MaidGoalScheduler}，不在各 Goal 内部 —— 见
     * {@link MaidGoal#requiresMovement()} 的理由说明。
     */
    public static boolean canBrainMoving(EntityMaid maid) {
        return !maid.isSitting() && !maid.isRiding() && !maid.isInBed() && !maid.getLeashed();
    }

    // ------------------------------------------------------------------
    // 0 保命
    // ------------------------------------------------------------------

    /** 站在火/岩浆/仙人掌上或正在燃烧 → 先挪到安全点。对应 MaidSwimJumpTask 之前的生存反射。 */
    public static final class HazardGoal implements MaidGoal {
        /** build174：绝对 tick 时间戳统一用 long，避免 ticksExisted(int) 溢出后退避失效。 */
        private long giveUpAt;
        /** build172：单次逃生的最长占用 tick，防止「找到安全点但走不到」时永久霸占。 */
        private long escapeStartTick = -1;
        private static final int ESCAPE_TIMEOUT = 80;

        @Override public String name() { return "ESCAPE"; }

        @Override public String[] upstreamName() {
            return new String[]{"MaidSwimJumpTask", "MaidClimbTask"};
        }

        @Override public int priority() { return 0; }

        /**
         * 保命必须绕过移动门控：女仆坐在椅子上踩到火堆时，
         * 「先站起来」比「坐着不许动」重要。上游 {@code MaidSwimJumpTask}
         * 同样不经过 {@code canBrainMoving()}。
         */
        @Override public boolean requiresMovement() { return false; }

        @Override public boolean canUse(EntityMaid maid, MaidPerception p) {
            return p.onHazard() && maid.ticksExisted >= giveUpAt;
        }

        @Override public boolean canContinue(EntityMaid maid, MaidPerception p) {
            // build172：除了「还在危险中」，再加运行超时兜底。
            // canReach 让「找到不可达安全点」返回 false，但「安全点可达却因地形变化
            // 反复走不到」仍可能让 onHazard 长期为真；超时后强制让出调度器，
            // 由 giveUpAt 退避后重进，避免 priority 0 永久饿死其他 Goal。
            if (escapeStartTick >= 0
                    && maid.ticksExisted - escapeStartTick >= ESCAPE_TIMEOUT) {
                return false;
            }
            return canUse(maid, p);
        }

        /**
         * 踩火时先离开坐姿 / 坐垫再挪。
         *
         * <p>绕过门控只是「允许它抢到仲裁」，不等于「导航一定生效」：女仆坐在
         * {@code EntitySit} 上时 {@code EntityLivingBase.travel} 走的是
         * {@code updateRidden} 分支，{@code tryMoveToXYZ} 设了路径也不会移动。
         * 不先下车的话，本目标会一直 running、一直空转，女仆就坐在火里烧。
         * 与 {@link PanicGoal#start} 的处理一致。
         */
        @Override public void start(EntityMaid maid, MaidPerception p) {
            this.escapeStartTick = maid.ticksExisted;
            if (maid.isSitting()) maid.setSitting(false);
            if (maid.isRiding()) maid.dismountRidingEntity();
        }

        @Override public void stop(EntityMaid maid, MaidPerception p) {
            // build172：让位时写退避，避免 canContinue 超时后下一 tick 立刻重进。
            // 「找不到安全点」的 tick() 已写 40 tick 退避，这里必须取较大值，
            // 否则 stop() 会把 40 覆盖成 20，被岩浆围死时每 20 tick 重扫 17×7×17。
            this.giveUpAt = Math.max(this.giveUpAt, (long) maid.ticksExisted + 20L);
            this.escapeStartTick = -1;
            // r19：本目标 requiresMovement()==false，调度器不会替它 releasePath；
            // escapeHazard 用 moveTo 设下的 A* 路径/直走若不清掉，停止后仍会把女仆
            // 拖向旧逃生目标（对比 PanicGoal.stop 的 clearPath）。
            maid.getNavigator().clearPath();
            MaidMovement.stopDirectMove(maid);
        }

        @Override public void tick(EntityMaid maid, MaidPerception p) {
            if (!MaidMovement.escapeHazard(maid)) {
                // 找不到可达安全点（被岩浆围死 / 安全点全不可达）：停 40 tick 再试，
                // 别每 tick 扫 17×7×17。giveUpAt 同时被 stop() 使用，二者取较大值语义一致。
                giveUpAt = (long) maid.ticksExisted + 40L;
            }
        }
    }

    // v71：SwimGoal 已删除。原实现把「入水上浮」做成一个 priority 0 的
    //      MaidGoal，只要 MaidPerception.inWater() 为真就独占 running ——
    //      1.12.2 的 isInWater() 连脚踝深的水都算，女仆站在浅水里就再也不
    //      跟随、不工作、不进食、不逃跑，玩家看到的是「AI 突然傻了」。
    //      上浮与开关门同属「不改变女仆想做什么」的物理反射，已移到
    //      MaidBrainAi.updateTask() 的正交层；上游两个行为名由
    //      HANDLED_ELSEWHERE 声明，不再虚报成可执行目标。

    // ------------------------------------------------------------------
    // 1 恐慌
    // ------------------------------------------------------------------

    /**
     * 受伤或苦力怕贴身 → 逃离，选安全落点。
     *
     * <p>26.1 里 {@code enablePanic} 为 false 的任务（5 个攻击 + 灭火）不会慌乱，
     * 这里的开关与之保持一致 —— 否则女仆会在苦力怕面前中断攻击逃跑。
     */
    public static final class PanicGoal implements MaidGoal {
        private int repathCooldown;
        private EntityLivingBase lastThreat;
        private double lastThreatDistSq = -1.0D;
        private int fleeNoProgressTicks;
        private boolean directEscape;

        @Override public String name() { return "FLEE"; }

        @Override public String[] upstreamName() {
            return new String[]{"MaidPanicTask", "MaidRunAwayTask", "MaidClearHurtTask"};
        }

        @Override public int priority() { return 1; }

        /**
         * 恐慌必须绕过移动门控。上游 {@code MaidRunAwayTask} 有专门的
         * {@code shouldLeaveMountOrSitForDanger()}：危险时先下车/起身再逃。
         * 本 Goal 的 {@link #start} 里已经做了这两件事，门控若把它挡掉，
         * 女仆就会坐在椅子上「原地慌乱」。
         */
        @Override public boolean requiresMovement() { return false; }

        @Override public boolean canUse(EntityMaid maid, MaidPerception p) {
            // r41：恐慌状态唯一来源收敛到 MaidBrainEngine 的 panicking 决策（含 20 tick 退出保持窗），
            // panicAllowed 门控仍在最前，保证 FLEE 与 PANIC 活动同帧进出。
            if (!panicAllowed(maid)) return false;
            return enginePanicking(maid);
        }

        private static boolean enginePanicking(EntityMaid maid) {
            return maid.brain().lastDecision() != null && maid.brain().lastDecision().panicking();
        }

        @Override public void start(EntityMaid maid, MaidPerception p) {
            // 对齐 26.1 MaidRunAwayTask.start -> shouldLeaveMountOrSitForDanger：
            // 危险时离开坐姿/载具，但与玩家同乘由玩家控制的载具（船/扫帚）时不解散。
            if (maid.shouldLeaveMountOrSitForDanger()) {
                if (maid.isSitting()) maid.setSitting(false);
                if (maid.isRiding()) maid.dismountRidingEntity();
            }
            // 对齐 26.1 MaidPanicTask：进入 PANIC 时擦除 PATH / WALK_TARGET / LOOK_TARGET。
            maid.getNavigator().clearPath();
            maid.setPanicking(true);
            lastThreat = p.threat();
            this.repathCooldown = 0;
            this.lastThreatDistSq = -1.0D;
            this.fleeNoProgressTicks = 0;
            this.directEscape = false;
        }

        /**
         * 逃出 8 格仍保留短期逃生记忆，计时结束后与活动层使用同一个启动条件。
         * 这个滞回区间就是「不抽搐」的关键。
         */
        @Override public boolean canContinue(EntityMaid maid, MaidPerception p) {
            if (!panicAllowed(maid)) return false;
            EntityLivingBase threat = p.threat();
            if (threat != null && threat != lastThreat) {
                lastThreat = threat;
                repathCooldown = 0;
            }
            return enginePanicking(maid);
        }

        @Override public void tick(EntityMaid maid, MaidPerception p) {
            EntityLivingBase threat = p.threat();
            // 传感器半径 8m 恰等于触发半径：刚逃过 8m 时 threat 会立刻变 null。若引擎仍在恐慌保持窗，
            // 沿用 lastThreat 继续逃到 11m 安全缓冲带再停，避免正好停在 8.0~8.3m 边缘线一转身又触发。
            if ((threat == null || !threat.isEntityAlive()) && enginePanicking(maid)
                    && lastThreat != null && lastThreat.isEntityAlive() && lastThreat.world == maid.world) {
                threat = lastThreat;
            }
            if (threat != null && threat.isEntityAlive()) {
                if (maid.getDistance(threat) >= 11.0D) {
                    if (maid.getMoveHelper().isUpdating() || !maid.getNavigator().noPath()) {
                        maid.getNavigator().clearPath();
                        MaidMovement.stopDirectMove(maid);
                    }
                    return;
                }
                maid.getLookHelper().setLookPositionWithEntity(threat, 30.0F, 30.0F);
                // r41：先走原上游规则 runAwayFrom；workRange<8 或家围栏挡路时回落到可绕开围栏的逃跑兜底。
                double distSq = maid.getDistanceSq(threat);
                if (distSq > this.lastThreatDistSq + 0.5D) this.fleeNoProgressTicks = 0;
                else this.fleeNoProgressTicks++;
                this.lastThreatDistSq = distSq;
                // runAwayFrom 走 A* 受家园围栏约束，moveTo 被家外落点拒绝时仍可能返回 true；
                // 一旦进入 directEscape 兜底模式就保持下去：原版 EntityMoveHelper 每 tick 消费一次
                // MOVE_TO（action 当帧回 WAIT），必须每 tick 重发 walkDirectlyTowards 才能持续位移。
                if (!this.directEscape) {
                    boolean standardMove = MaidMovement.runAwayFrom(maid, threat);
                    if (!standardMove || this.fleeNoProgressTicks >= 4) this.directEscape = true;
                }
                if (this.directEscape) MaidMovement.fleeEscape(maid, threat);
                return;
            }
            if (maid.panicTicks() > 0 && --repathCooldown <= 0) {
                repathCooldown = 15;
                MaidMovement.fleeFrom(maid, null);
            }
        }

        @Override public void stop(EntityMaid maid, MaidPerception p) {
            lastThreat = null;
            this.directEscape = false;
            this.fleeNoProgressTicks = 0;
            // r41：被缺氧/苦力怕正交层 suspend 暂时打断而引擎仍在 panic 时，保留剩余
            // panicTicks 记忆（出安全层后继续逃）；真正退出 panic 才清空记忆。
            if (!enginePanicking(maid)) {
                maid.clearPanic();
            } else {
                maid.setPanicking(false);
            }
            // requiresMovement=false 使调度器不会替它 releasePath：必须同时撤销直走 MoveHelper。
            maid.getNavigator().clearPath();
            MaidMovement.stopDirectMove(maid);
            if (p.threat() == null && !enginePanicking(maid)) {
                maid.setRevengeTarget(null);
                p.forgetThreat();
            }
        }

        /** 26.1 IMaidTask.enablePanic：统一委托，避免与 Brain / 受伤反射漂移。 */
        static boolean panicAllowed(EntityMaid maid) {
            return MaidCombatLogic.panicAllowed(maid);
        }
    }

    /**
     * <b>26.1 {@code MaidClearHurtTask} 的 1.12.2 等价清除</b>（v100）。
     *
     * <p>上游 CORE 层每 tick 跑一次：
     * <pre>
     *   boolean hurtOrHostile = isHurt(maid) || hasHostile(maid);
     *   if (!canPanic(maid) || !hurtOrHostile) {
     *       brain.eraseMemory(HURT_BY);
     *       brain.eraseMemory(HURT_BY_ENTITY);
     *       MaidUpdateActivityFromSchedule.updateActivityFromSchedule(maid);
     *   }
     * </pre>
     * 作用是「攻击 / 灭火任务（enablePanic=false）受击后不残留慌乱记忆」，
     * 以及「威胁消失后立刻擦掉 HURT_BY 并按日程复位活动」。
     *
     * <p>本地映射：{@code EntityMaid.panicTicks} 是 HURT_BY 的可执行等价物
     * （{@code BrainContext.hurtPanic} 直接读它），{@code p.threat() != null}
     * 对应 {@code hasHostile(NEAREST_HOSTILE)}。活动复位由
     * {@code MaidBrainEngine.tick(BrainContext)} 每 tick 按日程重算完成（v100），
     * 无需在这里硬改活动。
     *
     * <p><b>刻意不清 {@code getRevengeTarget()}</b>：上游由 {@code HurtBySensor}
     * 每 tick 重填 HURT_BY_ENTITY，1.12.2 没有该传感器，而
     * {@code MaidCombatLogic.findAttackTarget} 的第一优先反击目标正是它 ——
     * 清掉会让攻击任务女仆丢失反击。这是平台差异，不是遗漏。
     *
     * <p>调用点：{@code MaidBrainAi.updateTask()} 在感知刷新之后、Brain.tick
     * 之前调用，与上游「记忆擦除先于活动调度」的顺序一致；随后
     * {@code applyBrainDecision} 统一写入 PANICKING，不会出现姿态抖动。
     */
    public static void clearStaleHurt(EntityMaid maid, MaidPerception p) {
        // r41：引擎处于 PANIC（含退出保持窗）时不得由本清理层调 clearPanic 擦掉 panicHoldUntil；
        // 纯苦力怕惊吓 panicTicks=0，若按 !hurtOrHostile 每 tick clear 会让保持窗完全失效。
        boolean engineHoldingPanic = maid.brain() != null && maid.brain().activity() == MaidActivity.PANIC;
        boolean hurtOrHostile = maid.panicTicks() > 0 || p.threatNear();
        if (!engineHoldingPanic && (!MaidCombatLogic.panicAllowed(maid) || !hurtOrHostile)) {
            if (maid.panicTicks() > 0 || maid.isRenderPanicking()) {
                maid.clearPanic();
            }
        }
    }

    // ------------------------------------------------------------------
    // 3 跟随
    // ------------------------------------------------------------------

    /**
     * 跟随主人 —— 距离阈值照抄 26.1 {@code MaidFollowOwnerTask}：
     * {@code startDistance = homeRadius - 2}，超出 {@code startDistance + 4} 直接传送。
     *
     * <p>家模式开启时不跟随（上游 {@code maidStateConditions} 明确排除），
     * 由 {@link HomeGoal} 负责「别跑出岗位」。
     *
     * <p><b>build159：卡住自救统一到全局正交层 {@link MaidStuckRecovery}。</b>
     * 此前这里有一份私有 40 tick {@code stuckTimer}，每 40 tick 无条件
     * {@code clearPath()}——即使女仆在正常缓慢挪动，只要某个窗口位移不足 0.5 格
     * 就会把刚设好的路径清掉，反而制造卡顿；且与全局层双重跳跃/双重传送。
     * 现在本类只保留「跟随距离管理」（远近传送 + 寻路失败直走撞门），
     * 卡住后的跳跃重算与传送兜底全部交给覆盖全场景的全局层。
     */
    public static final class FollowGoal implements MaidGoal {

        /** build168：直走兜底连续撞墙 tick / 停止后的冷却 tick（per-maid 实例字段）。 */
        private int directCollideTicks;
        private int directCooldown;
        private long nextTeleportTick;
        private long nextPathTick;
        private static final double STOP_DISTANCE = 2.0D;

        @Override public String name() { return "FOLLOW"; }

        @Override public String[] upstreamName() {
            return new String[]{"MaidFollowOwnerTask", "MaidFollowOwnerVehicleTask"};
        }

        @Override public int priority() { return 3; }

        @Override public boolean canUse(EntityMaid maid, MaidPerception p) {
            if (maid.isSitting() || maid.isHomeModeEnable()) return false;
            if (busyFighting(maid, p)) return false;
            EntityLivingBase owner = p.owner();
            return owner != null && p.ownerDistance() >= startDistance(maid);
        }

        @Override public boolean canContinue(EntityMaid maid, MaidPerception p) {
            if (maid.isSitting() || maid.isHomeModeEnable()) return false;
            EntityLivingBase owner = p.owner();
            if (owner == null) return false;
            // r40 迟滞：一旦进入战斗归队段（ownerDist ≥ regroupStart），要一路走回支援距离带
            // （约 startDistance+2）才交还战斗，不再在 regroupStart 边界每 tick 反复横跳。
            // 贴身正打女仆的威胁除外，允许立即停跟反击。
            EntityLivingBase target = maid.getAttackTarget();
            boolean combatTargetValid = MaidCombatLogic.isCombatTask(maid)
                    && MaidCombatLogic.isValidTarget(maid, target)
                    && MaidCombatLogic.withinAttackLeash(maid, target);
            boolean rangedFollow = com.github.tartaricacid.touhoulittlemaid.playbook.CombatRange26
                    .isRangedTask(maid.getTaskId());
            double tDist = target != null ? maid.getDistance(target) : Double.MAX_VALUE;
            if (closeSelfThreat(maid, target)
                    || com.github.tartaricacid.touhoulittlemaid.ai.CombatFeel
                            .followYieldForCloseMelee(rangedFollow, tDist, combatTargetValid
                            && p.ownerDistance() <= MaidCombatLogic.attackLeashRadius(maid))) return false;
            double stop = combatTargetValid
                    ? com.github.tartaricacid.touhoulittlemaid.ai.CombatPolicy.combatFollowStopDistance(startDistance(maid))
                    : STOP_DISTANCE;
            return com.github.tartaricacid.touhoulittlemaid.ai.CombatPolicy
                    .followShouldContinue(p.ownerDistance(), stop);
        }

        /** 主动感知已在仲裁前完成，仅当 COMBAT 确实能接管时才让位。 */
        private boolean busyFighting(EntityMaid maid, MaidPerception p) {
            if (!MaidCombatLogic.isCombatTask(maid)
                    || !com.github.tartaricacid.touhoulittlemaid.ai.CombatPolicy
                            .canHoldCombatMode(maid.brain().activity())) return false;
            EntityLivingBase target = maid.getAttackTarget();
            if (!MaidCombatLogic.isValidTarget(maid, target)
                    || !MaidCombatLogic.withinAttackLeash(maid, target)) return false;
            boolean ranged = com.github.tartaricacid.touhoulittlemaid.playbook.CombatRange26
                    .isRangedTask(maid.getTaskId());
            boolean closeThreat = closeSelfThreat(maid, target);
            double start = startDistance(maid);
            return com.github.tartaricacid.touhoulittlemaid.ai.CombatPolicy.combatBlocksFollow(
                    ranged, closeThreat, p.ownerDistance(), MaidCombatLogic.attackLeashRadius(maid),
                    teleportDistance(maid), start);
        }

        private boolean closeSelfThreat(EntityMaid maid, EntityLivingBase target) {
            return target != null && maid.getDistance(target)
                    <= com.github.tartaricacid.touhoulittlemaid.ai.CombatPolicy.CLOSE_SELF_THREAT_DISTANCE
                    && MaidCombatLogic.reactiveReasonFor(maid, target);
        }

        @Override public void start(EntityMaid maid, MaidPerception p) {
            // build159：卡住观测状态已统一到 MaidStuckRecovery，这里不再维护私有计时器。
            // build168：直走撞墙自停是跟随专属的即时保护（不同于 40 tick 的全局自救），
            // 进入跟随时从零开始，避免沿用上一次的目标态。
            directCollideTicks = 0;
            directCooldown = 0;
            nextPathTick = 0;
        }

        @Override public void tick(EntityMaid maid, MaidPerception p) {
            EntityLivingBase owner = p.owner();
            if (owner == null) return;
            double dist = p.ownerDistance();

            EntityLivingBase combatTarget = maid.getAttackTarget();
            boolean hasValidCombatTarget = MaidCombatLogic.isCombatTask(maid)
                    && MaidCombatLogic.isValidTarget(maid, combatTarget)
                    && MaidCombatLogic.withinAttackLeash(maid, combatTarget);
            if (com.github.tartaricacid.touhoulittlemaid.ai.CombatPolicy.followShouldTeleport(
                    dist, teleportDistance(maid), MaidCombatLogic.attackLeashRadius(maid), hasValidCombatTarget)
                    && maid.ticksExisted >= nextTeleportTick) {
                if (MaidMovement.teleportToOwner(maid)) return;
                // 主人周围没有安全落点时，继续步行，半秒后再找落点。
                nextTeleportTick = (long) maid.ticksExisted + 10;
            }
            // build168：冷却每 tick 递减；冷却期内不重发直走兜底，给 A* 重算留窗口。
            if (directCooldown > 0) directCooldown--;

            // build159：移除 tickStuck(maid, dist) —— 卡住自救（跳跃重算 + 传送兜底）
            // 已由 MaidBrainAi 每 tick 驱动的 MaidStuckRecovery 统一覆盖，包括 FOLLOW。
            // 目标持续到抵达，按短间隔刷新移动中的主人。避免每 tick 重设路径进度。
            maid.getLookHelper().setLookPositionWithEntity(owner, 30.0F, 30.0F);
            if (maid.ticksExisted >= nextPathTick) {
                maid.getNavigator().tryMoveToEntityLiving(owner, 1.0D);
                nextPathTick = (long) maid.ticksExisted + 5;
            }
            walkIfNoPath(maid, owner, dist);
        }

        @Override public void stop(EntityMaid maid, MaidPerception p) {
            maid.getNavigator().clearPath();
            MaidMovement.stopDirectMove(maid);
        }

        /**
         * 寻路失败时退化成「朝主人直走」。
         *
         * <p>典型场景：主人进了屋、把门带上了。v145 之前，1.12.2 的寻路把
         * 关着的木门当实心方块（{@code setEnterDoors} 只让门洞不算墙，
         * 真正允许穿门的是 {@code setBreakDoors}），女仆只能靠「直走撞门 →
         * {@link MaidDoors} 撞墙扫描开门 → 重新寻路」这条链路硬挤过去，
         * 表现为在门口一顿一顿。
         *
         * <p>v145 起 {@code EntityMaid.applyOpenDoor} 同时下发两个开关，
         * A* 会直接算出穿门路径、走到门边再开。这里保留直走兜底，用于
         * 门被方块挡住、路径超时等真正算不出路的情况。
         */
        private void walkIfNoPath(EntityMaid maid, EntityLivingBase owner, double dist) {
            if (maid.getNavigator() instanceof MaidPathNavigate nav && nav.isWaterFollowMode()) {
                // 水下三维路线已接管（或已到水下目标附近），绝不能用地面直走兜底把女仆拉回水底平面。
                directCollideTicks = 0;
                return;
            }
            if (dist <= STOP_DISTANCE) return;
            if (!maid.getNavigator().noPath()) {
                // 有真实路径：直走撞墙计数失去意义，清零（说明 A* 已接管）。
                directCollideTicks = 0;
                return;
            }
            // 保留撞门窗口：连续撞墙 DIRECT_COLLIDE_LIMIT tick（≈0.6s，够
            // MaidDoors 每 3 tick 扫描 4 轮开门）才停；真撞死墙则停下并冷却，
            // 交给 A* 重算与 MaidStuckRecovery 的跳跃/传送，不再永久顶墙。
            if (directCooldown > 0) return;
            // 撞墙时先累计：达到阈值才自停；未达阈值仍继续推，
            // 保持 collidedHorizontally=true 让 MaidDoors 有机会开门（撞门窗口）。
            if (maid.collidedHorizontally && MaidMovement.shouldStopOnCollision(++directCollideTicks)) {
                MaidMovement.stopDirectMove(maid);
                directCooldown = MaidMovement.DIRECT_COOLDOWN_TICKS;
                directCollideTicks = 0;
                return;
            }
            if (!maid.collidedHorizontally) directCollideTicks = 0;
            MaidMovement.walkDirectlyTowards(maid, owner.posX, owner.posY, owner.posZ, 0.9D);
        }

        // build159：tickStuck 已移除，卡住自救统一到 MaidStuckRecovery（见类注释）。

        static double teleportDistance(EntityMaid maid) {
            return startDistance(maid) + 4.0D;
        }

        /** 26.1：{@code homeRadius - 2}，夹到 [4, 14]，避免默认半径异常时贴身乱转。 */
        public static double startDistance(EntityMaid maid) {
            int range = maid.getWorkRange();
            return Math.max(4.0D, Math.min(14.0D, range - 2.0D));
        }
    }

    // ------------------------------------------------------------------
    // 5 战斗 / 休息
    // ------------------------------------------------------------------

    /** 攻击任务：目标选择、走位、射箭/挥击全部交给 {@code MaidCombatLogic} + 执行器。 */
    public static final class CombatGoal implements MaidGoal {
        // r40：改为 CORE 作用域，由 CombatPolicy 在 canUse/canContinue 内区分 WORK 主动猎杀与
        // 非 WORK 反应式自卫/护主（否则 BehaviorScope.WORK 直接把 IDLE/REST 的反击挡死在仲裁前）。
        @Override public BehaviorScope scope() { return BehaviorScope.CORE; }
        /**
         * build172：无目标时不许霸占调度器。上游 {@code MaidStartSnowballAttacking}
         * 的启动前置明确要求 {@code targetFinder.apply(owner).isPresent() && alive()}，
         * 但旧版 canUse 只判「是战斗任务」，导致战斗女仆即使身边没有敌人也
         * COMBAT(5) 恒 running —— 站定不动、饿死 WORK/PICKUP/BEG/WANDER 等所有
         * 低优先级 Goal，且 COMBAT 的 hasIntent 特判让自救层不介入 → 永不漫游/休息。
         *
         * <p>破死锁要点：目标由 {@code MaidTaskExecutor.tick()} 内部设置，而后者只在
         * COMBAT running 时才 tick。若 canUse 只认 {@code getAttackTarget()!=null}，
         * 就变成「没目标→不进 COMBAT→executor 不跑→永远没目标」的死锁。因此在 canUse
         * 里做主动扫描（对齐上游 targetFinder 前置）：找到才进入。build181 起这个
         * 扫描统一收敛到 {@link EntityMaid#tryRefreshAttackTarget()} 单一入口。
         */
        @Override public String name() { return "COMBAT"; }

        @Override public String[] upstreamName() {
            return new String[]{"StartAttacking", "MaidMeleeAttack", "MaidShootTargetTask",
                    "MaidCrossbowAttack", "MaidAttackTridentTask", "MaidAttackStrafingTask"};
        }

        @Override public int priority() { return 5; }

        @Override public boolean canUse(EntityMaid maid, MaidPerception p) {
            if (!MaidCombatLogic.isCombatTask(maid) || maid.isSitting() || maid.isInBed()) {
                return false;
            }
            // r40：目标由 MaidBrainAi 感知阶段统一刷新，这里纯读判定许可与 leash。
            EntityLivingBase target = maid.getAttackTarget();
            return MaidCombatLogic.isValidTarget(maid, target)
                    && MaidCombatLogic.withinAttackLeash(maid, target)
                    && com.github.tartaricacid.touhoulittlemaid.ai.CombatPolicy
                            .canHoldCombatMode(maid.brain().activity())
                    && com.github.tartaricacid.touhoulittlemaid.ai.CombatPolicy.mayEngage(
                            maid.brain().activity(), MaidCombatLogic.reactiveReasonFor(maid, target));
        }

        @Override public boolean canContinue(EntityMaid maid, MaidPerception p) {
            EntityLivingBase target = maid.getAttackTarget();
            if (maid.isSitting() || maid.isInBed()) return false;
            return MaidCombatLogic.isValidTarget(maid, target)
                    && MaidCombatLogic.withinAttackLeash(maid, target)
                    && com.github.tartaricacid.touhoulittlemaid.ai.CombatPolicy
                            .canHoldCombatMode(maid.brain().activity())
                    && com.github.tartaricacid.touhoulittlemaid.ai.CombatPolicy.mayEngage(
                            maid.brain().activity(), MaidCombatLogic.reactiveReasonFor(maid, target));
        }

        @Override public void tick(EntityMaid maid, MaidPerception p) {
            MaidTaskExecutor executor = maid.taskExecutor();
            boolean busy = executor != null && executor.tick(maid);
            maid.setWorking(busy);
            EntityLivingBase target = maid.getAttackTarget();
            if (target != null && target.isEntityAlive()) {
                maid.getLookHelper().setLookPositionWithEntity(target, 30.0F, 30.0F);
            }
        }

        @Override public void stop(EntityMaid maid, MaidPerception p) {
            maid.setWorking(false);
            if (maid.taskExecutor() instanceof com.github.tartaricacid.touhoulittlemaid.entity.task.AttackTaskExecutor attack) {
                attack.stopPursuit(maid);
            }
            // build182：只清「真正失效」的目标，不再无条件清空。
            // stop 最常见的触发不是目标死了，而是「追怪离主人超过 startDistance，
            // FOLLOW(3) 抢占 COMBAT(5)」。旧版在这里无条件 setAttackTarget(null)，
            // 目标明明有效却被清掉 → FollowGoal.busyFighting 立刻失去让位依据 →
            // 跟随正式接管 → 女仆丢下贴脸僵尸跑回主人 → 下一轮重新发现再被抢，
            // 形成「打一下就跑」的抖动（build183 真机日志逐 tick 证实：
            // t=60 COMBAT ownerD=7.3 → t=80 FOLLOW target=null zombieD=0.9）。
            // 保留有效目标后，follow 的 busyFighting 能持续读到它并让位，
            // COMBAT 下一 tick 立即重新接管。
            // 失效目标由 AttackTaskExecutor 每 tick 的 isValidTarget 清理；
            // 切任务时由 EntityMaid.resetTaskExecutors() 统一清。
            if (!MaidCombatLogic.isValidTarget(maid, maid.getAttackTarget())) {
                maid.setAttackTarget(null);
            }
        }

        static boolean working(EntityMaid maid) {
            MaidActivity a = maid.brain().activity();
            return a == MaidActivity.WORK || a == MaidActivity.RIDE_WORK;
        }
    }

    /**
     * 休息：REST 活动找床睡觉（对齐 26.1 {@code MaidBedTask}(5)）。
     *
     * <p>旧版将 IDLE 娱乐座位也塞在本类，导致 IDLE 活动受 REST 退避影响，
     * 且 REST 找不到床时还会切去娱乐座位、与上游「REST 只找床、IDLE 找 JOY」
     * 的分层不一致。现在拆成两个 Goal：本类只做 REST/RIDE_REST 睡觉；
     * 待机娱乐由独立的 {@link JoyGoal}(15) 负责。
     */
    public static final class RestGoal implements MaidGoal {
        @Override public BehaviorScope scope() { return BehaviorScope.REST; }
        /**
         * build192：REST 时段「既找不到床」后的退避时间戳。
         * 退避期内让出调度器，由 WanderGoal(20)/LookGoal(21) 接管；退避过后重试。
         */
        private long noRestSpotUntil = Long.MIN_VALUE;
        private long walkStartTick;
        private static final long NO_REST_SPOT_COOLDOWN = 40L;

        void resetCooldown() { this.noRestSpotUntil = Long.MIN_VALUE; this.walkStartTick = 0; }

        @Override public String name() { return "REST"; }

        @Override public String[] upstreamName() {
            return new String[]{"MaidBedTask"};
        }

        @Override public int priority() { return 5; }

        @Override public boolean canUse(EntityMaid maid, MaidPerception p) {
            MaidActivity a = maid.brain().activity();
            boolean rest = a == MaidActivity.REST || a == MaidActivity.RIDE_REST;
            if (!rest) return false;
            if (maid.ticksExisted < this.noRestSpotUntil) return false;
            return !maid.isRiding();
        }

        @Override public void start(EntityMaid maid, MaidPerception p) {
            this.walkStartTick = maid.ticksExisted;
        }

        @Override public boolean canContinue(EntityMaid maid, MaidPerception p) {
            MaidActivity a = maid.brain().activity();
            boolean rest = a == MaidActivity.REST || a == MaidActivity.RIDE_REST;
            return rest && maid.ticksExisted >= this.noRestSpotUntil
                    && maid.ticksExisted - this.walkStartTick < 160L;
        }

        @Override public void stop(EntityMaid maid, MaidPerception p) {
            if (!maid.isRiding()) {
                this.noRestSpotUntil = Math.max(this.noRestSpotUntil, (long) maid.ticksExisted + NO_REST_SPOT_COOLDOWN);
            }
        }

        @Override public void tick(EntityMaid maid, MaidPerception p) {
            if (com.github.tartaricacid.touhoulittlemaid.entity.MaidSleeping.trySleep(maid)) {
                this.noRestSpotUntil = Long.MIN_VALUE;
                return;
            }
            maid.getNavigator().clearPath();
            MaidTargets.release(maid);
            // 没床：写退避让出调度器，床可能是后来才放下的。
            this.noRestSpotUntil = (long) maid.ticksExisted + NO_REST_SPOT_COOLDOWN;
        }
    }

    /**
     * 待机娱乐：IDLE / RIDE_IDLE 活动找棋盘 / 坐垫（对齐 26.1 {@code MaidJoyTask}(7)）。
     *
     * <p>优先级 15：低于乞食(12)/偷吃(13)，高于在家餐(19)/漫游(20)，对应上游
     * IDLE 层 MaidJoyTask 与 HomeMeal/LookAndRandomWalk 的相对顺序。检查间隔
     * 沿用 {@code MaidCheckRateTask.setMaxCheckRate(10)}：10 + rand(10) tick。
     */
    public static final class JoyGoal implements MaidGoal {
        @Override public BehaviorScope scope() { return BehaviorScope.IDLE; }
        private long cooldownUntil = Long.MIN_VALUE;
        private long startTick;
        private long nextPathTick;
        private BlockPos targetSeat;

        void resetCooldown() { this.cooldownUntil = Long.MIN_VALUE; this.targetSeat = null; }

        @Override public String name() { return "JOY"; }

        @Override public String[] upstreamName() {
            return new String[]{"MaidJoyTask", "MaidFindSitTask"};
        }

        @Override public int priority() { return 15; }

        @Override public boolean canUse(EntityMaid maid, MaidPerception p) {
            MaidActivity a = maid.brain().activity();
            if (a != MaidActivity.IDLE && a != MaidActivity.RIDE_IDLE) return false;
            if (maid.isBegging() || p.joySeat() == null || maid.isRiding()) return false;
            return maid.ticksExisted >= this.cooldownUntil;
        }

        @Override public boolean canContinue(EntityMaid maid, MaidPerception p) {
            if (maid.isRiding() || this.targetSeat == null) return false;
            if (maid.ticksExisted >= this.cooldownUntil) return false;
            return maid.ticksExisted - this.startTick < 120L;
        }

        @Override public void start(EntityMaid maid, MaidPerception p) {
            this.targetSeat = p.joySeat();
            this.startTick = maid.ticksExisted;
            this.nextPathTick = 0;
            this.cooldownUntil = Long.MIN_VALUE;
        }

        @Override public void tick(EntityMaid maid, MaidPerception p) {
            if (maid.getRidingEntity() instanceof com.github.tartaricacid.touhoulittlemaid.entity.EntitySit) return;
            if (maid.ticksExisted >= this.nextPathTick) {
                this.nextPathTick = (long) maid.ticksExisted + 5L;
                if (!JoySeating.trySit(maid)) {
                    this.cooldownUntil = (long) maid.ticksExisted + 20L;
                }
            }
        }

        @Override public void stop(EntityMaid maid, MaidPerception p) {
            if (!maid.isRiding() && this.targetSeat != null) {
                this.cooldownUntil = Math.max(this.cooldownUntil, (long) maid.ticksExisted + 20L);
            }
            this.targetSeat = null;
        }
    }

    // ------------------------------------------------------------------
    // 4 自愈
    // ------------------------------------------------------------------

    /**
     * <b>受伤了自己找东西吃</b> —— 对齐 26.1 {@code MaidHealSelfTask}。
     *
     * <p>上游的判定很朴素：{@code maxHealth - health >= 2} 且任务允许进食。
     * 满足就从背包里取一份带 FOOD 组件的物品吃掉（先手部、再副手、最后背包）。
     * 1.12.2 侧没有「手部优先」的必要 —— 女仆不会自己做三明治 —— 直接从背包拿。
     *
     * <p>优先级 5：低于跟随（3），与战斗同级、声明在 CombatGoal 之后（build192
     * 从 4 调到 5）。真实回血由 tickAutoMeal 独立完成，本目标只是站立进食表现层，
     * 不该以更高优先级打断战斗。
     */
    public static final class HealGoal implements MaidGoal {
        private int eatTicks;
        /** v71：绝对 tick 时间戳，替代原来在 canUse 里自减的 cooldown。 */
        private long cooldownUntil = Long.MIN_VALUE;

        @Override public String name() { return "HEAL"; }

        @Override public String[] upstreamName() { return new String[]{"MaidHealSelfTask"}; }

        // build192：原 4 → 5（与战斗同级、声明在 CombatGoal 之后）。真实回血由
        // tickAutoMeal 独立完成，本目标只是站立进食表现层，不该以更高优先级打断战斗。
        @Override public int priority() { return 5; }

        /**
         * 进食不需要移动，显式绕过门控。
         *
         * <p>注意这只声明「门控不该管它」，<b>不代表坐着能吃</b> ——
         * {@link #canUse} 自己仍会排除 sitting / riding / inBed 三种状态
         * （比上游更严格：上游 {@code MaidHealSelfTask} 只排除 {@code isSleeping}）。
         * 两条判定叠加后的实际行为是「站着或只被拴绳时能吃，坐着不吃」，
         * 与改动前完全一致。保留这层严格性是既有取舍，不在本轮放宽。
         */
        @Override public boolean requiresMovement() { return false; }

        @Override public boolean canUse(EntityMaid maid, MaidPerception p) {
            if (maid.world == null || maid.world.isRemote) return false;
            if (maid.isSitting() || maid.isRiding() || maid.isInBed()) return false;
            // r17：对齐上游 MaidHealSelfTask.checkExtraStartConditions 的
            // `maid.getTask().enableEating(maid)`。start() 会直接调 eatHealFood()，
            // 缺这道门控时禁用进食的任务仍能借 HealGoal 吃背包食物。
            if (!maid.taskEnableEating()) return false;
            // v71：旧版这里写的是「if (cooldown > 0) { cooldown--; return false; }」。
            // 冷却能否推进取决于仲裁器每 tick 是否恰好遍历到这个 Goal：
            // 高优先级目标在跑时它被短路跳过，冷却就永久冻结；而同一 tick
            // 两次 acquire() 又会让它一 tick 扣两次。改读绝对时间戳后，
            // 冷却严格按游戏时间推进，与调用次数彻底解耦。
            if (maid.ticksExisted < this.cooldownUntil) return false;
            // 26.1 MAX_CHECK_MISSING_HEATH = 2：掉半颗心就开始考虑进食
            if (maid.getMaxHealth() - maid.getHealth() < 2.0F) return false;
            // 背包扫描不便宜，0.5 秒一次足够
            if (maid.ticksExisted % 10 != 0) return false;
            return maid.hasHealFood();
        }

        @Override public void start(EntityMaid maid, MaidPerception p) {
            this.eatTicks = maid.eatHealFood() ? 20 : 0;
        }

        @Override public boolean canContinue(EntityMaid maid, MaidPerception p) {
            return this.eatTicks > 0;
        }

        @Override public void tick(EntityMaid maid, MaidPerception p) {
            if (this.eatTicks > 0) {
                this.eatTicks--;
                // build192：移除 clearPath()。进食动作本身由 start() 的 eatHealFood()
                // 完成、真实回血由 tickAutoMeal() 完成，这里清路径既非必需，又会在
                // 「边走边吃」场景把刚设好的跟随/战斗路径清掉，制造站桩空窗。
                // 上游 MaidHealSelfTask 是 CORE 层并行 task，从不改写 WALK_TARGET。
            }
        }

        @Override public void stop(EntityMaid maid, MaidPerception p) {
            // 两次进食之间留 3 秒，避免血线卡在阈值上时每 tick 吃一个
            this.cooldownUntil = (long) maid.ticksExisted + 60L;
            this.eatTicks = 0;
        }
    }

    // ------------------------------------------------------------------
    // 6 家模式
    // ------------------------------------------------------------------

    /** 家模式：走出岗位半径就回去（26.1 家模式下不跟随主人）。 */
    public static final class HomeGoal implements MaidGoal {
        /** r41：不可达岗位退避与进展/寻路节流（不瞬移，到期再试）。 */
        private long nextRetryTick;
        private long lastProgressTick;
        private double bestDist = Double.MAX_VALUE;
        private long nextPathTick;

        void resetCooldown() { this.nextRetryTick = Long.MIN_VALUE; }

        @Override public boolean allowsIdleLook() { return true; }
        @Override public String name() { return "HOME"; }

        @Override public String[] upstreamName() {
            return new String[]{"MaidFollowOwnerTask"}; // 上游用同一行为反向门控
        }

        @Override public int priority() { return 6; }

        @Override public boolean canUse(EntityMaid maid, MaidPerception p) {
            return maid.isHomeModeEnable() && !maid.isSitting() && outside(maid)
                    && maid.ticksExisted >= this.nextRetryTick;
        }

        @Override public boolean canContinue(EntityMaid maid, MaidPerception p) {
            return maid.isHomeModeEnable() && !maid.isSitting() && outside(maid)
                    && maid.ticksExisted >= this.nextRetryTick;
        }

        @Override public void start(EntityMaid maid, MaidPerception p) {
            this.nextRetryTick = 0;
            this.lastProgressTick = maid.ticksExisted;
            this.nextPathTick = 0;
            BlockPos c = maid.getRestrictCenter();
            this.bestDist = c == null ? Double.MAX_VALUE
                    : Math.sqrt(c.distanceSqToCenter(maid.posX, maid.posY, maid.posZ));
        }

        @Override public void tick(EntityMaid maid, MaidPerception p) {
            BlockPos center = maid.getRestrictCenter();
            if (center == null) return;
            double d = Math.sqrt(center.distanceSqToCenter(maid.posX, maid.posY, maid.posZ));
            if (d < this.bestDist - 0.25D) {
                this.bestDist = d;
                this.lastProgressTick = maid.ticksExisted;
            }
            // r41：家中心不可达且 80 tick 无进展 → 退避让位 80 tick，不瞬移也不永久霸占 priority 6。
            if (com.github.tartaricacid.touhoulittlemaid.ai.DailyBrainPolicy
                    .homeShouldBackOff(maid.ticksExisted, this.lastProgressTick)) {
                this.nextRetryTick = (long) maid.ticksExisted
                        + com.github.tartaricacid.touhoulittlemaid.ai.DailyBrainPolicy.HOME_RETRY_BACKOFF_TICKS;
                maid.getNavigator().clearPath();
                MaidMovement.stopDirectMove(maid);
                return;
            }
            if (maid.ticksExisted >= this.nextPathTick) {
                this.nextPathTick = (long) maid.ticksExisted
                        + com.github.tartaricacid.touhoulittlemaid.ai.DailyBrainPolicy.HOME_REPATH_INTERVAL;
                MaidMovement.moveTo(maid, center.getX() + 0.5D, center.getY(),
                        center.getZ() + 0.5D, 1.0D);
            }
        }

        static boolean outside(EntityMaid maid) {
            BlockPos center = maid.getRestrictCenter();
            if (center == null || center.equals(BlockPos.ORIGIN)) return false;
            // r19：与 MaidPerception.withinHome 用同一条 3D 规则（家模式 / 半径 / 严格 <）。
            // 旧实现只看水平 2D + getWorkRange()：竖直方向离家（掉进洞里、爬上高处）时
            // 这里永远判「在范围内」不回家，而其它按 withinHome(3D) 过滤的系统又全部
            // 拒绝目标 —— 女仆站在原地发呆，永远不回去。
            return !MaidPerception.withinHome(maid, new BlockPos(maid.posX, maid.posY, maid.posZ));
        }
    }

    // ------------------------------------------------------------------
    // 7 工作
    // ------------------------------------------------------------------

    /** 干活：调用当前任务的执行器。攻击任务交给 {@link CombatGoal}，不在这里重复扫描。 */
    public static final class WorkGoal implements MaidGoal {
        @Override public BehaviorScope scope() { return BehaviorScope.WORK; }
        private final WorkRetry<MaidTaskExecutor> retry = new WorkRetry<>();
        void resetRetry() { retry.clear(); }
        @Override public String name() { return "WORK"; }

        @Override public String[] upstreamName() {
            return new String[]{"MaidFarmMoveTask", "MaidShearTask", "MaidMilkTask",
                    "MaidTorchPlaceTask", "MaidExtinguishingTask", "MaidFeedAnimalTask"};
        }

        @Override public int priority() { return 7; }

        @Override public boolean canUse(EntityMaid maid, MaidPerception p) {
            if (maid.isSitting() || MaidCombatLogic.isCombatTask(maid)) return false;
            if (!CombatGoal.working(maid)) return false;
            MaidTaskExecutor executor = maid.taskExecutor();
            if (executor == null || !executor.hasWork()) return false;
            return executor.hasWorkTarget() || retry.ready(executor, maid.ticksExisted);
        }

        @Override public boolean canContinue(EntityMaid maid, MaidPerception p) {
            if (maid.isSitting() || MaidCombatLogic.isCombatTask(maid)) return false;
            if (!CombatGoal.working(maid)) return false;
            MaidTaskExecutor executor = maid.taskExecutor();
            return executor != null && (executor.hasWorkTarget()
                    || (executor.hasWork() && retry.ready(executor, maid.ticksExisted)));
        }

        @Override public void tick(EntityMaid maid, MaidPerception p) {
            MaidTaskExecutor executor = maid.taskExecutor();
            boolean busy = executor != null && executor.tick(maid);
            boolean holdingTarget = executor != null && executor.hasWorkTarget();
            maid.setWorking(busy || holdingTarget);
            if (executor != null) {
                retry.recordAt(executor, maid.ticksExisted, busy || holdingTarget, executor.nextIdleWorkTick(maid.ticksExisted));
            }
            // r41：tick 返回 false 可能只是内部冷却期，只要执行器仍锁目标就不释放预约与路径。
            if (!busy && !holdingTarget) MaidTargets.release(maid);
            if (!busy && !holdingTarget) MaidMovement.releasePath(maid);
        }

        @Override public void stop(EntityMaid maid, MaidPerception p) {
            maid.setWorking(false);
        }
    }


    /** 拾取：先吸脚边 2 格，再走向 8 格内最近的一堆。 */
    public static final class PickupGoal implements MaidGoal {
        @Override public boolean allowsIdleLook() { return true; }
        @Override public String name() { return "PICKUP"; }

        @Override public String[] upstreamName() {
            return new String[]{"MaidPickupEntitiesTask"};
        }

        @Override public int priority() { return 10; }

        @Override public boolean canUse(EntityMaid maid, MaidPerception p) {
            return hasTarget(maid, p);
        }

        static boolean hasTarget(EntityMaid maid, MaidPerception p) {
            var target = p.pickup();
            if (!maid.isPickup() || maid.isSitting() || target == null || target.world != maid.world) return false;
            double range = Math.max(2, maid.getWorkRange()) + 1.0D;
            return !target.isInWater() && maid.getDistanceSq(target) <= range * range
                    && MaidPerception.withinHome(maid, target.getPosition())
                    && MaidTargets.available(maid, target)
                    && MaidItemPickup.isPickupTarget(maid, target);
        }

        @Override public void stop(EntityMaid maid, MaidPerception p) {
            maid.getNavigator().clearPath();
            MaidMovement.stopDirectMove(maid);
            p.forgetPickup();
        }

        @Override public void tick(EntityMaid maid, MaidPerception p) {
            // 脚边近距吸收已提升到 MaidBrainAi 的正交层每 tick 执行（不再受本 Goal
            // 被 FOLLOW/WORK 饿死的影响）。这里只负责「走向稍远的拾取目标」——
            // 这段行为需要独占导航，仍由仲裁器选中本 Goal 时才跑。
            net.minecraft.entity.Entity target = p.pickup();
            if (target == null || target.isDead) {
                p.forgetPickup();
                return;
            }
            if (!MaidTargets.take(maid, target)) {
                p.rejectPickup(target);
                MaidMovement.releasePath(maid);
                return;
            }
            if (!p.trackPickup(maid, target)) {
                p.rejectPickup(target);
                MaidTargets.release(maid);
                MaidMovement.releasePath(maid);
                return;
            }
            if (maid.getDistanceSq(target) > 2.25D) {
                // 目标可能是经验球 / 箭 / P 点，不一定是 EntityLivingBase，
                // 所以走 XYZ；仍通过 MaidMovement 统一入口，保留寻路失败直走兜底。
                MaidMovement.moveTo(maid, target.posX, target.posY, target.posZ, 1.0D);
            }
        }
    }

    // ------------------------------------------------------------------
    // 12 乞食 / 13 偷吃 —— v70 参考 26.1 IDLE 活动补齐的两个辨识度行为
    // ------------------------------------------------------------------

    /**
     * <b>乞食</b> —— 对齐 26.1 {@code MaidBegTask}（IDLE priority 5）
     * 与 {@code MaidRideBegTask}（RIDE_IDLE priority 4）。
     *
     * <p>上游：主人主手拿着 {@code #maid_temptation_item}（蛋糕类）、在 6 格内、
     * 且处于家的范围内时，女仆走到 2 格内、面向主人并 {@code setBegging(true)}
     * 切到乞食姿态。这是女仆模组辨识度最高的互动之一，v49 版把它
     * 「并入 LookGoal」只转头，等于把整个行为删了。
     *
     * <p><b>优先级为什么是 12 而不是上游的 5</b>：上游按 Activity 分组，
     * CORE 层（跟随 3 / 治疗 3 / 拾取 10）常驻且与 IDLE 层互不抢占；
     * 本工程是<b>扁平</b>优先级表，照抄 5 会让「主人拿蛋糕」压过
     * 战斗(5)、家模式(6)、干活(7) —— 女仆会为了讨食丢下工作。
     * 放在拾取(10) 之后、漫游(20) 之前，语义等价于「正事都干完了、
     * 闲下来才凑过来求食」，也保留上游「比随机走动优先」的相对关系。
     *
     * <p>不绑定 IDLE 活动：默认 ALL 日程恒为 WORK，若加活动门控，
     * 默认配置下这个目标永远不会触发，就成了 v48 那种「没人执行的目录」。
     * 上游在 WORK 活动里也注册了 {@code MaidBegTask}(6)，本实现与之相符。
     */
    public static final class BegGoal implements MaidGoal {
        @Override public BehaviorScope scope() { return BehaviorScope.MEAL; }
        private static final double BEG_RANGE = 6.0D;
        private static final double CLOSE_ENOUGH = 2.0D;

        @Override public String name() { return "BEG"; }

        @Override public String[] upstreamName() {
            return new String[]{"MaidBegTask"};
        }

        /** 骑乘时仅更新姿态和视线，不启动地面目标。 */
        public static void tickRiding(EntityMaid maid) {
            EntityLivingBase owner = maid.getOwner();
            boolean beg = owner instanceof EntityPlayer player && !player.isSpectator()
                    && owner.world == maid.world && owner.isEntityAlive()
                    && maid.getDistanceSq(owner) < BEG_RANGE * BEG_RANGE
                    && MaidPerception.isTemptation(owner.getHeldItemMainhand())
                    && MaidPerception.withinHome(maid, new BlockPos(owner))
                    && maid.canEntityBeSeen(owner);
            maid.setBegging(beg);
            if (beg) maid.getLookHelper().setLookPositionWithEntity(owner, 30.0F, 30.0F);
        }

        @Override public int priority() { return 12; }

        @Override public boolean canUse(EntityMaid maid, MaidPerception p) {
            if (maid.isSitting() || maid.isRiding() || maid.isInBed()) return false;
            if (maid.isRenderPanicking()) return false;
            EntityLivingBase owner = p.owner();
            if (owner == null || !owner.isEntityAlive() || p.ownerDistance() > BEG_RANGE) return false;
            // v100：逐项对齐 26.1 MaidBegTask.checkExtraStartConditions 的过滤链：
            //   NEAREST_VISIBLE_LIVING_ENTITIES（可见实体）→ canEntityBeSeen
            //   LivingEntity::isAlive                     → isEntityAlive
            //   closerThan(owner, BEG_DISTANCE=6)          → ownerDistance <= 6
            //   maid.isWithinHome(e.blockPosition())       → MaidPerception.withinHome(玩家所在格)
            // 上游 canStillUse 也是原样重跑同一组条件；本接口 canContinue 默认复用
            // canUse，因此玩家收起食物 / 走远 / 走出家园会立刻结束乞食姿态。
            if (!maid.canEntityBeSeen(owner)) return false;
            if (!MaidPerception.withinHome(maid, new BlockPos(owner))) return false;
            return p.ownerHoldsTemptation();
        }

        private long nextPathTick;
        private boolean begMoving;

        @Override public void start(EntityMaid maid, MaidPerception p) {
            maid.setBegging(true);
            this.nextPathTick = 0;
            this.begMoving = false;
        }

        @Override public void tick(EntityMaid maid, MaidPerception p) {
            EntityLivingBase owner = p.owner();
            if (owner == null) return;
            if (p.ownerDistance() > CLOSE_ENOUGH) {
                this.begMoving = true;
                if (maid.ticksExisted >= this.nextPathTick) {
                    this.nextPathTick = (long) maid.ticksExisted + 5L;
                    maid.getNavigator().tryMoveToEntityLiving(owner, 0.6D);
                }
            } else {
                if (this.begMoving) maid.getNavigator().clearPath();
                this.begMoving = false;
            }
            maid.getLookHelper().setLookPositionWithEntity(owner, 30.0F, 30.0F);
        }

        @Override public void stop(EntityMaid maid, MaidPerception p) {
            maid.setBegging(false);
            this.begMoving = false;
        }
    }

    /**
     * <b>偷吃</b> —— 对齐 26.1 {@code MaidStealEdibleMoveBlockTask}(8) 与
     * {@code MaidStealEdibleUseTask}(8)：女仆会自己走到附近的可食用方块旁，
     * 咬掉一口并结算好感度事件 {@code STEAL_EDIBLE_BLOCK}。
     *
     * <p>1.12.2 没有 {@code PoiManager} / {@code IMaidEdibleBlock} 体系，
     * 因此用原版蛋糕方块（{@link Blocks#CAKE}）作等价物：每咬一口
     * {@code BlockCake.BITES + 1}，第 7 口整块消失，与玩家右键吃蛋糕的
     * 原版语义一致。吃下后回饥饿、加经验、挥臂、播放进食音效。
     *
     * <p>节流（v100 对齐上游）：每次成功偷吃后，下一次检查间隔为
     * {@code 45 * 20 + rand(45 * 20)} tick（45~90 秒），照抄 26.1
     * {@code MaidStealEdibleMoveBlockTask.NEXT_CHECK_TICK_COUNT} 与
     * {@code MaidCheckRateTask} 的 {@code maxCheckRate + random.nextInt(maxCheckRate)}。
     * v99 曾写死 100 tick（5 秒），女仆会在蛋糕堆里连吃不停，与上游节奏差了一个数量级。
     *
     * <p>优先级 13，紧跟乞食、仍高于漫游：先响应主人手里的食物，
     * 再看地上的蛋糕，最后才随机走动。
     */
    public static final class StealEdibleGoal implements MaidGoal {
        @Override public BehaviorScope scope() { return BehaviorScope.MEAL; }
        private static final double REACH_SQ = 2.2D * 2.2D;
        /** 26.1 MaidStealEdibleMoveBlockTask.NEXT_CHECK_TICK_COUNT = 45 * 20 = 900。 */
        private static final int NEXT_CHECK_TICKS = 45 * 20;

        private long cooldownUntil = Long.MIN_VALUE;
        void resetCooldown() { this.cooldownUntil = Long.MIN_VALUE; }
        private BlockPos target;
        /** r19：记录不可达/无进展的蛋糕位置，避免死锁在墙后的蛋糕上。 */
        private final com.github.tartaricacid.touhoulittlemaid.ai.ApproachMemory<BlockPos> approach =
                new com.github.tartaricacid.touhoulittlemaid.ai.ApproachMemory<>();

        @Override public String name() { return "STEAL"; }

        @Override public String[] upstreamName() {
            return new String[]{"MaidStealEdibleMoveBlockTask", "MaidStealEdibleUseTask"};
        }

        @Override public int priority() { return 13; }

        @Override public boolean canUse(EntityMaid maid, MaidPerception p) {
            // v71：旧版首行「if (--cooldown > 0) return false;」一 tick 可被
            // 扣两次，而且 cooldown 从 0 会一路减成负数；冷却推进还依赖
            // 仲裁是否遍历到这里。另外旧版在 canUse 里直接写 this.target，
            // 即使本 tick 没被选中也会留下脏目标。现在 canUse 保持纯读，
            // 目标只在 start() 里落地。
            if (maid.ticksExisted < this.cooldownUntil) return false;
            if (maid.isSitting() || maid.isRiding() || maid.isInBed()) return false;
            if (maid.isRenderPanicking()) return false;
            BlockPos edible = p.edibleBlock();
            return edible != null && !this.approach.blocked(edible, maid.ticksExisted);
        }

        @Override public void start(EntityMaid maid, MaidPerception p) {
            this.target = p.edibleBlock();
            if (this.target != null) {
                double d = this.target.distanceSqToCenter(maid.posX, maid.posY, maid.posZ);
                if (d > REACH_SQ && !p.reachable(maid, this.target)) {
                    // r19：蛋糕在墙后 / 封死的房间里时不要死锁 —— 旧版 tick 每 tick 重发
                    // moveTo 却永不放��，还把 JOY/HOME_MEAL/WANDER/LOOK 全部饿死。
                    this.approach.reject(this.target, maid.ticksExisted);
                    p.rejectEdible(this.target);
                    p.rejectReachable(maid, this.target);
                    this.target = null;
                }
            }
        }

        @Override public boolean canContinue(EntityMaid maid, MaidPerception p) {
            return this.target != null && !maid.isSitting()
                    && maid.world.isBlockLoaded(this.target)
                    && MaidMovement.isWorkSearchTargetAllowed(maid, this.target)
                    && MaidPerception.isEdibleCake(maid.world.getBlockState(this.target));
        }

        @Override public void tick(EntityMaid maid, MaidPerception p) {
            if (this.target == null || maid.world == null || maid.world.isRemote) return;
            double distSq = this.target.distanceSqToCenter(maid.posX, maid.posY, maid.posZ);
            if (distSq > REACH_SQ) {
                // r19：持续追却靠近不了（60 tick 无进展）→ 拉黑该蛋糕，让给低优先级目标。
                if (!this.approach.observe(this.target, Math.sqrt(distSq), maid.ticksExisted)) {
                    p.rejectEdible(this.target);
                    p.rejectReachable(maid, this.target);
                    this.target = null;
                    return;
                }
                MaidMovement.moveTo(maid,
                        this.target.getX() + 0.5D, this.target.getY(), this.target.getZ() + 0.5D, 0.6D);
                return;
            }
            IBlockState state = maid.world.getBlockState(this.target);
            if (!MaidPerception.isEdibleCake(state)) {
                this.target = null;
                return;
            }
            maid.getNavigator().clearPath();
            // 原版蛋糕有 BITES 属性，逐口吃；OreDictionary 里的模组蛋糕没有该
            // 属性，退化为「一口整块移除」，避免 withProperty 抛异常（历史雷区）。
            if (MaidPerception.isBiteCake(state)) {
                int bites = state.getValue(BlockCake.BITES);
                if (bites >= 6) {
                    maid.world.setBlockToAir(this.target);
                } else {
                    maid.world.setBlockState(this.target,
                            state.withProperty(BlockCake.BITES, bites + 1), 3);
                }
            } else {
                maid.world.setBlockToAir(this.target);
            }
            maid.swingArm(EnumHand.MAIN_HAND);
            maid.setHunger(maid.getHunger() + 2);
            // 对齐 26.1 MaidStealEdibleUseTask：偷吃成功结算 STEAL_EDIBLE_BLOCK 好感（3 分钟冷却）。
            // r19：applyJoy 内部已经 +1 经验，这里不再重复加（旧版一次偷吃给 2 点经验）。
            maid.applyJoy("StealEdibleBlock");
            maid.playSound(SoundEvents.ENTITY_GENERIC_EAT, 0.6F, 1.0F);
            // 26.1 MaidCheckRateTask：nextCheckTickCount = maxCheckRate + random.nextInt(maxCheckRate)，
            // 其中 maxCheckRate 被 MaidStealEdibleMoveBlockTask 设为 NEXT_CHECK_TICK_COUNT(900)。
            this.cooldownUntil = (long) maid.ticksExisted + NEXT_CHECK_TICKS
                    + maid.getRNG().nextInt(NEXT_CHECK_TICKS);
            this.target = null;
            p.forgetEdible();
        }

        @Override public void stop(EntityMaid maid, MaidPerception p) {
            this.target = null;
        }
    }

    // ------------------------------------------------------------------
    // 14 雪地打雪仗 / 19 在家餐（26.1 TaskIdle + MaidFindHomeMealTask + MaidHomeMealTask）
    /**
     * <b>雪地打雪仗</b> —— 对齐 26.1 {@code TaskIdle} 里的
     * {@code MaidStartSnowballAttacking} + {@code MaidSnowballTargetTask}。
     *
     * <p>触发条件：空闲任务、未乞食、站在雪层上、寒冷群系；
     * 目标是主人或同主人的另一只女仆（可见、存活、家园内）。找不到目标时
     * 自动结束；每次投掷后冷却 50~99 tick，每 tick 有 1/32 概率结束。
     * 雪球不带投掷者生成，避免雪球命中后把其他生物仇恨引到女仆身上。
     */
    public static final class SnowballGoal implements MaidGoal {
        @Override public BehaviorScope scope() { return BehaviorScope.WORK; }
        private static final double TARGET_RANGE = 16.0D;
        private static final int COOLDOWN_BASE = 50;
        private static final float CHANCE_STOPPING = 1.0F / 32.0F;

        private EntityLivingBase target;
        private int attackTime = -1;
        private boolean canThrow;
        private boolean gaveSnowball;
        private EnumHand gaveSnowballHand;
        /** r42：背包里已有真实雪球时消耗库存，不再凭空造雪球。 */
        private boolean useInventorySnowball;
        private int inventorySnowballSlot = -1;

        @Override public String name() { return "SNOWBALL"; }

        @Override public String[] upstreamName() {
            return new String[]{"MaidStartSnowballAttacking", "MaidSnowballTargetTask"};
        }

        @Override public int priority() { return 9; }

        /** 只站在原地丢雪球，不移动，不能参与「有移动意图但没位移」的卡住自救。 */
        @Override public boolean requiresMovement() { return false; }

        /** r47：上次 canUse 结果缓存（按女仆弱引用，静态表避免在 canUse 里写字段）。 */
        private static final java.util.WeakHashMap<EntityMaid, long[]> CAN_USE_CACHE =
                new java.util.WeakHashMap<>();
        private static final java.util.WeakHashMap<EntityMaid, Boolean> CAN_USE_VALUE =
                new java.util.WeakHashMap<>();

        @Override public boolean canUse(EntityMaid maid, MaidPerception p) {
            if (!canFight(maid) || !CombatGoal.working(maid)) return false;
            if (maid.isSitting() || maid.isRiding() || maid.isInBed()) return false;
            if (!holdingAllowed(maid)) return false;
            // r47：canUse 每 tick 被仲裁器调用，16m AABB + 每候选 LOS 很贵；
            // 用 6 tick 时间片缓存结果（静态弱表，不写本对象字段，保持 canUse 纯读契约）。
            long now = maid.ticksExisted;
            long[] stamp = CAN_USE_CACHE.get(maid);
            if (stamp != null && now - stamp[0] < 6L && now >= stamp[0]) {
                return Boolean.TRUE.equals(CAN_USE_VALUE.get(maid));
            }
            boolean hit = findTarget(maid) != null;
            CAN_USE_CACHE.put(maid, new long[]{now});
            CAN_USE_VALUE.put(maid, hit);
            return hit;
        }

        /** 供 start/tick 在扫描后刷新 canUse 缓存，避免下个 tick 又扫一遍。 */
        private void rememberCanUse(EntityMaid maid, boolean result) {
            CAN_USE_CACHE.put(maid, new long[]{maid.ticksExisted});
            CAN_USE_VALUE.put(maid, result);
        }

        @Override public boolean canContinue(EntityMaid maid, MaidPerception p) {
            if (!canFight(maid) || !CombatGoal.working(maid)) return false;
            if (maid.isSitting() || maid.isRiding() || maid.isInBed()) return false;
            if (!holdingAllowed(maid)) return false;
            return target != null && targetValid(maid, target);
        }

        @Override public void start(EntityMaid maid, MaidPerception p) {
            this.target = findTarget(maid);
            rememberCanUse(maid, this.target != null);
            this.attackTime = -1;
            this.canThrow = false;
            this.gaveSnowball = false;
            this.gaveSnowballHand = null;
            this.useInventorySnowball = false;
            this.inventorySnowballSlot = -1;
            if (this.target == null) return;
            int stock = findInventorySnowball(maid.getMaidInventory());
            if (stock >= 0) {
                this.useInventorySnowball = true;
                this.inventorySnowballSlot = stock;
                return;
            }
            ItemStack main = maid.getHeldItemMainhand();
            if (main.isEmpty()) {
                maid.setHeldItem(EnumHand.MAIN_HAND, new ItemStack(Items.SNOWBALL));
                this.gaveSnowball = true;
                this.gaveSnowballHand = EnumHand.MAIN_HAND;
            } else if (main.getItem() != Items.SNOWBALL && maid.getHeldItemOffhand().isEmpty()) {
                // 对齐上游 MaidStartSnowballAttacking：主手非雪球且副手空时把雪球放副手，
                // 保留主手武器/工具不被替换。
                maid.setHeldItem(EnumHand.OFF_HAND, new ItemStack(Items.SNOWBALL));
                this.gaveSnowball = true;
                this.gaveSnowballHand = EnumHand.OFF_HAND;
            }
        }

        @Override public void tick(EntityMaid maid, MaidPerception p) {
            if (maid.getRNG().nextFloat() <= CHANCE_STOPPING) {
                this.target = null;
                return;
            }
            if (this.target == null || !targetValid(maid, this.target)) {
                this.target = findTarget(maid);
                rememberCanUse(maid, this.target != null);
                if (this.target == null) return;
            }
            maid.getLookHelper().setLookPositionWithEntity(this.target, 30.0F, 30.0F);
            if (this.canThrow && maid.canEntityBeSeen(this.target)) {
                this.canThrow = false;
                EnumHand swing = maid.getHeldItemMainhand().getItem() == Items.SNOWBALL
                        ? EnumHand.MAIN_HAND : EnumHand.OFF_HAND;
                maid.swingArm(swing);
                throwSnowball(maid, this.target);
                if (this.useInventorySnowball) {
                    var inv = maid.getMaidInventory();
                    if (this.inventorySnowballSlot >= 0 && this.inventorySnowballSlot < inv.getSizeInventory()) {
                        ItemStack left = inv.decrStackSize(this.inventorySnowballSlot, 1);
                        if (left.isEmpty()) {
                            this.useInventorySnowball = false;
                            this.inventorySnowballSlot = -1;
                        }
                    } else {
                        this.useInventorySnowball = false;
                        this.inventorySnowballSlot = -1;
                    }
                }
                this.attackTime = COOLDOWN_BASE + maid.getRNG().nextInt(COOLDOWN_BASE);
            } else if (--this.attackTime <= 0) {
                this.canThrow = true;
            }
        }

        @Override public void stop(EntityMaid maid, MaidPerception p) {
            if (this.gaveSnowball && this.gaveSnowballHand != null) {
                ItemStack added = maid.getHeldItem(this.gaveSnowballHand);
                if (!added.isEmpty() && added.getItem() == Items.SNOWBALL && added.getCount() == 1) {
                    net.minecraft.inventory.EntityEquipmentSlot slot =
                            this.gaveSnowballHand == EnumHand.OFF_HAND
                                    ? net.minecraft.inventory.EntityEquipmentSlot.OFFHAND
                                    : net.minecraft.inventory.EntityEquipmentSlot.MAINHAND;
                    maid.setItemStackToSlot(slot, ItemStack.EMPTY);
                }
            }
            this.gaveSnowball = false;
            this.gaveSnowballHand = null;
            this.useInventorySnowball = false;
            this.inventorySnowballSlot = -1;
            this.target = null;
            this.attackTime = -1;
            this.canThrow = false;
        }

        private static boolean canFight(EntityMaid maid) {
            if (maid.world == null || !"idle".equals(maid.getTaskId()) || maid.isBegging()) return false;
            BlockPos pos = maid.getPosition();
            boolean onSnow = maid.world.getBlockState(pos).getBlock() instanceof net.minecraft.block.BlockSnow;
            net.minecraft.world.biome.Biome biome = maid.world.getBiome(pos);
            boolean cold = biome != null && (biome.getEnableSnow() || biome.getTemperature(pos) <= 0.15F);
            // r42：主人手里拿着雪球时，女仆也可在近处陪玩（不必非得站在雪层上）。
            return (onSnow && cold) || ownerHoldsSnowball(maid);
        }

        private static boolean ownerHoldsSnowball(EntityMaid maid) {
            EntityLivingBase owner = maid.getOwner();
            return owner != null && owner.isEntityAlive() && owner.world == maid.world
                    && maid.getDistance(owner) <= 8.0D
                    && (owner.getHeldItemMainhand().getItem() == Items.SNOWBALL
                        || owner.getHeldItemOffhand().getItem() == Items.SNOWBALL);
        }

        /** 背包里第一个雪球槽（至少 2 个才消耗，保留 1 个避免空手退出）。 */
        private static int findInventorySnowball(com.github.tartaricacid.touhoulittlemaid.inventory.MaidInventory inv) {
            if (inv == null) return -1;
            for (int i = 0; i < inv.getSizeInventory(); i++) {
                ItemStack stack = inv.getStackInSlot(i);
                if (!stack.isEmpty() && stack.getItem() == Items.SNOWBALL && stack.getCount() >= 2) return i;
            }
            return -1;
        }

        private static boolean holdingAllowed(EntityMaid maid) {
            ItemStack main = maid.getHeldItemMainhand();
            ItemStack off = maid.getHeldItemOffhand();
            return main.isEmpty() || main.getItem() == Items.SNOWBALL
                    || off.isEmpty() || off.getItem() == Items.SNOWBALL;
        }

        private static boolean targetValid(EntityMaid maid, EntityLivingBase entity) {
            return isSnowballTarget(maid, entity)
                    && MaidPerception.withinHome(maid, entity.getPosition());
        }

        private static boolean isSnowballTarget(EntityMaid maid, EntityLivingBase entity) {
            if (entity == null || entity == maid || !entity.isEntityAlive()
                    || entity.world != maid.world) return false;
            EntityLivingBase owner = maid.getOwner();
            if (owner != null && entity == owner) return true;
            if (entity instanceof EntityMaid other && other != maid) {
                java.util.UUID ownerId = maid.getOwnerId();
                return ownerId != null && ownerId.equals(other.getOwnerId());
            }
            return false;
        }

        private static EntityLivingBase findTarget(EntityMaid maid) {
            AxisAlignedBB box = maid.getEntityBoundingBox().grow(
                    TARGET_RANGE, 6.0D, TARGET_RANGE);
            EntityLivingBase best = null;
            double bestDist = Double.MAX_VALUE;
            for (EntityLivingBase candidate
                    : maid.world.getEntitiesWithinAABB(EntityLivingBase.class, box)) {
                if (!isSnowballTarget(maid, candidate)) continue;
                if (!MaidPerception.withinHome(maid, candidate.getPosition())) continue;
                if (!maid.canEntityBeSeen(candidate)) continue;
                double dist = maid.getDistanceSq(candidate);
                if (dist < bestDist) {
                    best = candidate;
                    bestDist = dist;
                }
            }
            return best;
        }

        private static void throwSnowball(EntityMaid maid, EntityLivingBase target) {
            double dx = target.posX - maid.posX;
            double dy = target.getEntityBoundingBox().minY + target.height / 3.0D - maid.posY;
            double dz = target.posZ - maid.posZ;
            double pitch = Math.sqrt(dx * dx + dz * dz) * 0.15D;
            EntitySnowball snowball = new EntitySnowball(maid.world, maid.posX, maid.posY, maid.posZ);
            snowball.shoot(dx, dy + pitch, dz, 1.6F, 1.0F);
            maid.playSound(SoundEvents.ENTITY_SNOWBALL_THROW, 0.5F,
                    0.4F / (maid.getRNG().nextFloat() * 0.4F + 0.8F));
            maid.world.spawnEntity(snowball);
        }
    }

    // ------------------------------------------------------------------

    /**
     * <b>在家餐</b> —— 对齐 26.1 {@code MaidFindHomeMealTask} +
     * {@code MaidHomeMealTask} + {@code DefaultMaidHomeMeal}。
     *
     * <p>上游让 IDLE 女仆用 POI 找到家园范围内的野餐垫，走过去坐下，从垫子里
     * 取一份食物吃，按营养价值加 {@code HOME_MEAL} 好感（冷却 1200 tick / 60 秒）。
     * 1.12.2 没有多方块野餐垫与 POI，本目标等价落地为：在家范围内扫描含食物的
     * <b>野餐篮 / 零食柜</b>（两者都是 {@link TileEntityMaidStorage}），走过去取一份
     * 食物吃掉，触发 {@code HomeMeal} 好感度。坐垫语义对玩家不可见的差异仅在姿势，
     * 食物被消耗、好感真实增长、饥饿真实回复三条核心闭环完全一致。
     *
     * <p>与 {@link HealGoal}（缺血才吃，加血不加好感）和 {@code eatFromBackpack}
     * （工作中饿了吃自己背包，触发 WorkMeal）三者场景互斥，冷却各自独立。
     */
    public static final class HomeMealGoal implements MaidGoal {
        @Override public BehaviorScope scope() { return BehaviorScope.MEAL; }
        /** 到达餐点的距离阈值（格），略宽于偷吃，避免 2 格高方块判定不到。 */
        private static final double REACH_SQ = 2.4D * 2.4D;
        /** 低于此饥饿值才去找餐点（上限 20），对齐「饿了才在家吃东西」。 */
        private static final int HUNGRY_THRESHOLD = 12;
        /** 找餐点的水平搜索半径，与家园半径取较小值。 */
        private static final double SEARCH_RADIUS = 8.0D;
        /** 两次进食之间的最短间隔（tick）；好感度冷却另由 applyJoy 内部管理。 */
        private static final long EAT_COOLDOWN = 40L;
        /** build169：找不到餐点/餐点失效后的退避（tick）。防止每 tick 全量重扫反复横跳。 */
        private static final long MISS_COOLDOWN = 60L;

        private long cooldownUntil = Long.MIN_VALUE;
        void resetCooldown() { this.cooldownUntil = Long.MIN_VALUE; }
        private BlockPos target;
        private BlockPos picnicTarget;
        private long picnicStartTick;
        private long lastProgressTick;
        private double bestDistSq = Double.MAX_VALUE;

        @Override public String name() { return "HOME_MEAL"; }

        @Override public String[] upstreamName() {
            return new String[]{"MaidFindHomeMealTask", "MaidHomeMealTask"};
        }

        @Override public int priority() { return 19; }

        @Override public boolean canUse(EntityMaid maid, MaidPerception p) {
            // canUse 保持纯读：不写 target、不消耗冷却，任何 tick 被仲裁跳过都无副作用
            if (maid.world == null || maid.world.isRemote) return false;
            if (!maid.isTamed()) return false;
            if (maid.isSitting() || maid.isRiding() || maid.isInBed()) return false;
            if (maid.ticksExisted < this.cooldownUntil) return false;
            if (MaidPicnicSeating.findAvailableMat(maid, MaidPicnicSeating.MAT_SEARCH_RADIUS) != null) {
                return true;
            }
            if (maid.getHunger() >= HUNGRY_THRESHOLD) return false;
            // 对齐上游 checkExtraStartConditions：HomeMeal 好感冷却未过就不启动，
            // 免得女仆兴冲冲走过去却因为 applyJoy 返回 false 白吃一份。
            return maid.canApplyJoy("HomeMeal");
        }

        @Override public void start(EntityMaid maid, MaidPerception p) {
            this.picnicTarget = MaidPicnicSeating.findAvailableMat(maid, MaidPicnicSeating.MAT_SEARCH_RADIUS);
            this.picnicStartTick = maid.ticksExisted;
            if (this.picnicTarget != null) {
                this.target = null;
                this.lastProgressTick = maid.ticksExisted;
                this.bestDistSq = Double.MAX_VALUE;
                return;
            }
            this.target = findMealBlock(maid);
            this.lastProgressTick = maid.ticksExisted;
            this.bestDistSq = this.target == null ? Double.MAX_VALUE : this.target.distanceSqToCenter(maid.posX, maid.posY, maid.posZ);
            if (this.target == null) {
                // build169：找不到餐点也要退避。旧版 target=null 后 canContinue 立即失败、
                // stop 又不写冷却，于是 HOME_MEAL↔LOOK 每 tick 反复抢占，每轮都全量遍历
                // loadedTileEntityList + canReach，既浪费又让女仆原地抽搐。
                this.cooldownUntil = (long) maid.ticksExisted + MISS_COOLDOWN;
            }
        }

        @Override public boolean canContinue(EntityMaid maid, MaidPerception p) {
            if (this.picnicTarget != null) {
                if (MaidPicnicSeating.isPicnicSit(maid.getRidingEntity())) return false;
                return !maid.isRiding() && !maid.isInBed()
                        && MaidPicnicSeating.isValidPicnicTarget(maid, this.picnicTarget);
            }
            return this.target != null && !maid.isSitting()
                    && !maid.isRiding() && !maid.isInBed()
                    && isValidMealBlock(maid, this.target);
        }

        @Override public void tick(EntityMaid maid, MaidPerception p) {
            if (this.picnicTarget != null) {
                if (maid.isRiding()) {
                    // 已成功坐上野餐座位：把生命周期交给 EntitySit(ON_HOME_MEAL) 接管
                    this.cooldownUntil = (long) maid.ticksExisted + EAT_COOLDOWN;
                    this.picnicTarget = null;
                    return;
                }
                if (maid.ticksExisted - this.picnicStartTick > 200L) {
                    this.missAndClearPicnic(maid);
                    return;
                }
                if (!MaidPicnicSeating.tickApproach(maid, this.picnicTarget)) {
                    this.missAndClearPicnic(maid);
                }
                return;
            }
            if (this.target == null || maid.world == null || maid.world.isRemote) return;
            double dSq = this.target.distanceSqToCenter(maid.posX, maid.posY, maid.posZ);
            if (dSq < this.bestDistSq - 0.5D) {
                this.bestDistSq = dSq;
                this.lastProgressTick = maid.ticksExisted;
            }
            if (com.github.tartaricacid.touhoulittlemaid.ai.DailyBrainPolicy
                    .approachStalled(maid.ticksExisted, this.lastProgressTick, 80)) {
                this.missAndClear(maid);
                return;
            }
            if (dSq > REACH_SQ) {
                MaidMovement.moveTo(maid,
                        this.target.getX() + 0.5D, this.target.getY(), this.target.getZ() + 0.5D, 0.7D);
                return;
            }
            // r41：不隔墙/隔箱壁吸食物（命中目标箱体本身算正常视线）
            var hit = maid.world.rayTraceBlocks(maid.getPositionEyes(1.0F),
                    new net.minecraft.util.math.Vec3d(this.target.getX() + 0.5D, this.target.getY() + 0.5D, this.target.getZ() + 0.5D),
                    false, true, false);
            if (hit != null && hit.getBlockPos() != null && !this.target.equals(hit.getBlockPos())) {
                this.missAndClear(maid);
                return;
            }

            TileEntity te = maid.world.getTileEntity(this.target);
            IBlockState mealState = maid.world.getBlockState(this.target);
            ItemStack food = ItemStack.EMPTY;
            if (te instanceof TileEntityMaidStorage storage) {
                int slot = findFoodSlot(storage);
                if (slot >= 0) food = storage.decrStackSize(slot, 1);
            } else if (MaidPerception.isEdibleBlock(mealState)
                    && !p.edibleBlocked(this.target, maid.ticksExisted)) {
                // r42：储物箱没食物时的野餐/可食用方块兜底 —— 直接啃一块蛋糕/可食方块，
                // 与偷吃共享 BITES 语义与黑名单，避免饿着肚子对着空柜子发呆。
                food = new ItemStack(Items.CAKE);
                if (MaidPerception.isBiteCake(mealState)) {
                    int bites = mealState.getValue(BlockCake.BITES);
                    if (bites >= 6) maid.world.setBlockToAir(this.target);
                    else maid.world.setBlockState(this.target,
                            mealState.withProperty(BlockCake.BITES, bites + 1), 3);
                } else {
                    maid.world.setBlockToAir(this.target);
                }
                p.rejectEdible(this.target);
                p.rejectReachable(maid, this.target);
            }
            if (food.isEmpty()) {
                this.missAndClear(maid);
                return;
            }
            maid.getNavigator().clearPath();

            // 吃掉：恢复饥饿（对齐食物营养）+ 少量回血，触发 HomeMeal 好感
            int nutrition = food.getItem() instanceof ItemFood
                    ? ((ItemFood) food.getItem()).getHealAmount(food) : 2;
            maid.setHunger(Math.min(20, maid.getHunger() + Math.max(2, nutrition)));
            maid.heal(1.0F);
            // r19：applyJoy 内部已经 +1 经验，去掉重复的 addMaidExperience(1)。
            maid.applyJoy("HomeMeal");
            // build174：对齐上游「坐上野餐垫那一刻 +1 ON_HOME_MEAL（20 分钟冷却）」的
            // 好感语义。本工程 1.12.2 无多方块野餐垫/POI，女仆是走到餐点取食，
            // 不引入骑乘状态机（EntitySit 会让 canContinue 因 isRiding 失败而打断取食），
            // 故在取食这一刻同时结算 OnHomeMeal，复刻「在家好好吃一顿」的双重奖励。
            // ON_HOME_MEAL 自身有 20 分钟冷却（JoyType），applyJoy 内部保证不会每顿都给。
            maid.applyJoy("OnHomeMeal");
            com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.triggerForOwner(
                    maid, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.MAID_PICNIC_EAT);
            maid.swingArm(EnumHand.MAIN_HAND);
            maid.playSound(SoundEvents.ENTITY_GENERIC_EAT, 0.6F, 1.0F);

            this.cooldownUntil = (long) maid.ticksExisted + EAT_COOLDOWN;
            this.target = null;
            p.forgetEdible();
        }

        @Override public void stop(EntityMaid maid, MaidPerception p) {
            if (this.picnicTarget != null) {
                boolean handedToSeat = MaidPicnicSeating.isPicnicSit(maid.getRidingEntity());
                this.picnicTarget = null;
                if (!handedToSeat) {
                    this.cooldownUntil = (long) maid.ticksExisted + MISS_COOLDOWN;
                }
            }
            // build169：无论吃到还是中途放弃都写退避，避免失败后立刻重新抢占。
            if (this.target != null) {
                this.cooldownUntil = (long) maid.ticksExisted + MISS_COOLDOWN;
            }
            this.target = null;
        }

        private void missAndClearPicnic(EntityMaid maid) {
            this.picnicTarget = null;
            this.cooldownUntil = (long) maid.ticksExisted + MISS_COOLDOWN;
        }

        /** build169 复查补：餐点失效分支写退避并清目标（避免 stop 因 target 已 null 漏写）。 */
        private void missAndClear(EntityMaid maid) {
            this.cooldownUntil = (long) maid.ticksExisted + MISS_COOLDOWN;
            this.target = null;
        }

        /** 方块还在、仍是餐点（含食物储物箱或可食用方块）、且在家园范围内。 */
        private static boolean isValidMealBlock(EntityMaid maid, BlockPos pos) {
            if (!maid.world.isBlockLoaded(pos)) return false;
            if (!MaidPerception.withinHome(maid, pos)) return false;
            TileEntity te = maid.world.getTileEntity(pos);
            if (te instanceof TileEntityMaidStorage storage) return findFoodSlot(storage) >= 0;
            // r42：可食用方块兜底也受 edibleProgress 黑名单约束，避免与 STEAL 抢同一死目标。
            return MaidPerception.isEdibleBlock(maid.world.getBlockState(pos));
        }

        /** 扫描家园范围内最近的含食物餐点（野餐篮 / 零食柜）。 */
        private static BlockPos findMealBlock(EntityMaid maid) {
            BlockPos best = null;
            double bestDist = SEARCH_RADIUS * SEARCH_RADIUS;
            for (TileEntity te : maid.world.loadedTileEntityList) {
                if (!(te instanceof TileEntityMaidStorage storage) || te.isInvalid()) continue;
                BlockPos pos = te.getPos();
                if (!MaidPerception.withinHome(maid, pos)) continue;
                if (findFoodSlot(storage) < 0) continue;
                double d = maid.getDistanceSqToCenter(pos);
                if (d >= bestDist) continue;
                // 26.1 EntityMaid.canPathReach：过滤走不到的餐点储物箱。
                // r19：已经站在取食距离内（贴着储物方块）时不必探测可达性 —— 目标是
                // 实心方块，1.12.2 的 findPath 在「起点即最近节点」时返回 null，旧实现
                // 会把贴着自己身边的储物箱误判成走不到。
                if (d > REACH_SQ && !MaidMovement.canReach(maid, pos)) continue;
                best = pos;
                bestDist = d;
            }
            // r42：储物箱空了时，把数据化的可食用方块当作家园餐点兜底。
            if (best == null) {
                MaidPerception p = maid.brainAi().scheduler().perception();
                BlockPos center = maid.getPosition();
                int r = (int) Math.min(SEARCH_RADIUS, maid.getWorkRange());
                for (BlockPos pos : BlockPos.getAllInBox(
                        center.add(-r, -2, -r), center.add(r, 2, r))) {
                    if (!maid.world.isBlockLoaded(pos)
                            || !MaidPerception.isEdibleBlock(maid.world.getBlockState(pos))) continue;
                    if (p.edibleBlocked(pos, maid.ticksExisted)) continue;
                    if (!MaidPerception.withinHome(maid, pos)) continue;
                    double d = maid.getDistanceSqToCenter(pos);
                    if (d >= bestDist || !p.reachable(maid, pos)) continue;
                    best = pos.toImmutable();
                    bestDist = d;
                }
            }
            return best;
        }

        /** 找第一个可吃的食物槽（ItemFood 即可，1.12.2 无 DataComponents.FOOD）。 */
        private static int findFoodSlot(TileEntityMaidStorage storage) {
            for (int i = 0; i < storage.getSizeInventory(); i++) {
                ItemStack stack = storage.getStackInSlot(i);
                if (EntityMaid.isMaidWorkMeal(stack)) return i;
            }
            return -1;
        }
    }

    // ------------------------------------------------------------------
    // 20/21 待机
    // ------------------------------------------------------------------

    /** 待机漫游：在主人附近（主人在 16 格内）或原地附近挑安全落点。 */
    public static final class WanderGoal implements MaidGoal {
        @Override public boolean allowsIdleLook() { return true; }
        @Override public BehaviorScope scope() { return BehaviorScope.LEISURE; }
        /** v71：绝对 tick 时间戳，替代原来在 canUse 里自减的 cooldown。 */
        private long nextWanderTick = Long.MIN_VALUE;
        /** build171：本轮漫游开始 tick，用于超时兜底（防止不可达点让女仆永久顶墙）。 */
        private long startTick;
        private double startPosX, startPosZ;

        void resetCooldown() { this.nextWanderTick = Long.MIN_VALUE; }
        /** build171：选点时最多试几个候选落点（findSafeSpot 本身已随机 12 次，这里再验可达）。 */
        private static final int WANDER_PICK_TRIES = 6;
        /**
         * build171：一轮漫游的最长 tick（对齐 26.1「路径无效则放弃」的兜底）。
         * 6 格半径的落点在正常步速下 4 秒足够走到；超时仍未到达说明卡住/不可达，
         * 必须放弃并重新排队，而不是每 tick 顶着墙摆腿。
         */
        private static final int WANDER_TIMEOUT = 80;

        @Override public String name() { return "WANDER"; }

        @Override public String[] upstreamName() { return new String[]{"LookAndRandomWalk"}; }

        @Override public int priority() { return 20; }

        @Override public boolean canUse(EntityMaid maid, MaidPerception p) {
            if (maid.isSitting()) return false;
            // v71：删掉原来的「!noPath()」短路。那条检查本意是别打断自己
            // 正在走的路（该职责由 canContinue 承担），但当 WANDER 不是
            // running 时，别的 Goal 留下的残留路径会让它永远启动不了。
            MaidTaskExecutor task = maid.taskExecutor();
            return (task == null || task.enableLookAndRandomWalk(maid))
                    && maid.ticksExisted >= this.nextWanderTick;
        }

        /**
         * 已经在走就继续走完，别因为冷却字段被重置而每 tick 停一次。
         * （v49 初版这里漏了覆写，结果女仆走一步停一步 —— 这是真机验证抓出来的。）
         *
         * <p>build171 修「不可达点卡死」：旧版这里要求 {@code !noPath()}，但
         * {@link MaidMovement#moveTo} 在 A* 算不出路时会退化成直走兜底（只设
         * MoveHelper、没有 A* 路径 → {@code noPath()==true}）。于是选到不可达点的
         * 下一 tick，canContinue 立刻 false → stop → 排队 100~300 tick 冷却，
         * 且残留 MOVE_TO 顶墙摆腿 —— 玩家看到「原地不动十几秒」。
         * 现在改为「未坐下 + 未超时 + 仍想走」：直走兜底期间继续走完，
         * 超时由 {@link #WANDER_TIMEOUT} 兜底强制放弃。
         */
        @Override public boolean canContinue(EntityMaid maid, MaidPerception p) {
            if (maid.isSitting()) return false;
            if (maid.ticksExisted - this.startTick >= WANDER_TIMEOUT) return false;
            // 路径走完且直走兜底也停了 = 已到位（或无意图），结束本轮重新排队。
            // 关键：不能只看 noPath()，否则直走兜底（无 A* 路径、MoveHelper 在推进）
            // 会被误判为「到位」而立刻 stop，女仆顶墙摆腿并进入长冷却（build171 bug）。
            return !maid.getNavigator().noPath() || maid.getMoveHelper().isUpdating();
        }

        @Override public void start(EntityMaid maid, MaidPerception p) {
            this.startTick = maid.ticksExisted;
            this.startPosX = maid.posX;
            this.startPosZ = maid.posZ;
            chooseSpot(maid, p);
        }

        @Override public void tick(EntityMaid maid, MaidPerception p) {
            // v71：有路径就让它走完，什么都不做。
            // 旧版把选点放在 tick() 里，于是只要 canContinue 为真（有路径），
            // 每 tick 都会重算一个全新随机落点并重新寻路 —— 女仆每 tick
            // 朝新方向挪一格、永远走不到任何点，画面上就是原地打转，
            // 而且每 tick 白跑一次 A*。路径走完后 canContinue 自然失效，
            // stop() 排队下一轮冷却，再由 start() 选新点。
        }

        @Override public void stop(EntityMaid maid, MaidPerception p) {
            MaidMovement.stopDirectMove(maid);
            double dx = maid.posX - this.startPosX, dz = maid.posZ - this.startPosZ;
            double movedSq = dx * dx + dz * dz;
            // r41：真正走动过才付 100~299 tick 正常长冷却；选点失败或零位移被取消只付 15 tick 短重试。
            long retryDelay = com.github.tartaricacid.touhoulittlemaid.ai.DailyBrainPolicy
                    .wanderCountsAsWalk(maid.ticksExisted, this.startTick, movedSq)
                    ? 100L + maid.getRNG().nextInt(200)
                    : (long) com.github.tartaricacid.touhoulittlemaid.ai.DailyBrainPolicy.WANDER_FAILED_RETRY_TICKS;
            this.nextWanderTick = (long) maid.ticksExisted + retryDelay;
        }

        private void chooseSpot(EntityMaid maid, MaidPerception p) {
            double cx = maid.posX;
            double cz = maid.posZ;
            EntityLivingBase owner = p.owner();
            if (owner != null && p.ownerDistance() < 16.0D && p.ownerDistance() > 4.0D) {
                cx = (maid.posX + owner.posX) / 2.0D;
                cz = (maid.posZ + owner.posZ) / 2.0D;
            }
            for (int i = 0; i < WANDER_PICK_TRIES; i++) {
                BlockPos spot = MaidMovement.findSafeSpot(maid, cx, cz, maid.posY, null, 6.0D);
                if (spot == null) continue;
                if (!MaidPerception.withinHome(maid, spot)) continue;
                double sx = spot.getX() + 0.5D - maid.posX, sz = spot.getZ() + 0.5D - maid.posZ;
                if (!com.github.tartaricacid.touhoulittlemaid.ai.DailyBrainPolicy.wanderSpotFarEnough(sx * sx + sz * sz)) continue;
                boolean ok = MaidMovement.canReach(maid, spot)
                        || (Math.abs(spot.getY() - maid.posY) <= 1.0D
                            && MaidMovement.safeDirectStep(maid, spot.getX() + 0.5D, spot.getZ() + 0.5D));
                p.recordReachable(maid, spot, ok);
                if (!ok) continue;
                MaidMovement.moveTo(maid, spot.getX() + 0.5D, spot.getY(),
                        spot.getZ() + 0.5D, 0.7D);
                return;
            }
        }
    }

    /** 待机注视。随机走动仍由 WanderGoal 独立仲裁。 */
    public static final class LookGoal implements MaidGoal {
        @Override public BehaviorScope scope() { return BehaviorScope.LEISURE; }
        private EntityLivingBase target;
        private int remaining;

        @Override public String name() { return "LOOK"; }
        @Override public String[] upstreamName() { return new String[]{"Look", "LookAtTargetSink"}; }
        @Override public int priority() { return 21; }
        @Override public boolean requiresMovement() { return false; }

        @Override public boolean canUse(EntityMaid maid, MaidPerception p) {
            MaidTaskExecutor task = maid.taskExecutor();
            return !maid.isInBed()
                    && (task == null || task.enableLookAndRandomWalk(maid));
        }

        private static IdleLookChoices.Kind kind(EntityLivingBase entity) {
            if (entity instanceof EntityPlayer) return IdleLookChoices.Kind.PLAYER;
            if (entity instanceof EntityMaid) return IdleLookChoices.Kind.MAID;
            if (entity instanceof EntityWolf) return IdleLookChoices.Kind.WOLF;
            // 1.12.2 家猫与野生豹猫共用 EntityOcelot。
            if (entity instanceof EntityOcelot cat && cat.isTamed()) return IdleLookChoices.Kind.CAT;
            if (entity instanceof EntityParrot) return IdleLookChoices.Kind.PARROT;
            return null;
        }

        private static boolean visible(EntityMaid maid, EntityLivingBase entity) {
            return entity != maid && entity.world == maid.world && entity.isEntityAlive()
                    && !(entity instanceof EntityPlayer player && player.isSpectator())
                    && !entity.isInvisible() && IdleLookChoices.inRange(maid.getDistanceSq(entity))
                    && maid.canEntityBeSeen(entity);
        }

        @Override public void start(EntityMaid maid, MaidPerception p) {
            IdleLookChoices<EntityLivingBase> choices = new IdleLookChoices<>();
            for (EntityLivingBase entity : maid.world.getEntitiesWithinAABB(EntityLivingBase.class,
                    maid.getEntityBoundingBox().grow(IdleLookChoices.RANGE))) {
                IdleLookChoices.Kind type = kind(entity);
                if (type != null && visible(maid, entity)) {
                    choices.offer(type, entity, maid.getDistanceSq(entity));
                }
            }
            target = choices.choose(maid.getRNG());
            remaining = 30 + maid.getRNG().nextInt(31);
        }

        @Override public boolean canContinue(EntityMaid maid, MaidPerception p) {
            return remaining > 0 && canUse(maid, p) && (target == null || visible(maid, target));
        }

        @Override public void tick(EntityMaid maid, MaidPerception p) {
            remaining--;
            if (target != null) maid.getLookHelper().setLookPositionWithEntity(target, 30.0F, 30.0F);
        }

        @Override public void stop(EntityMaid maid, MaidPerception p) {
            target = null;
            remaining = 0;
        }
    }

    /** 供自检读取：所有目标的 upstream 名集合。 */
    public static java.util.Set<String> coveredUpstreamNames() {
        java.util.Set<String> set = new java.util.HashSet<>();
        for (MaidGoal goal : create()) {
            for (String name : goal.upstreamName()) {
                set.add(name);
            }
        }
        return set;
    }

    /**
     * <b>契约校验</b>：26.1 常驻层（CORE + PANIC）的每个上游行为，
     * 要么有对应的可执行目标，要么在 {@link #HANDLED_ELSEWHERE} 里写明由谁承担。
     *
     * <p>这是对 v48 那种「数量相等就算通过」的自检的替代：那时
     * {@code validate()} 只比较 {@code 41 == 41}，名字全对不上也照样启动。
     * 现在逐个类名比对，缺一个就在启动日志里点名。
     */
    public static java.util.List<String> validateCoverage() {
        java.util.Set<String> covered = coveredUpstreamNames();
        java.util.List<String> missing = new java.util.ArrayList<>();
        for (var behavior : com.github.tartaricacid.touhoulittlemaid.playbook.BrainWiring26.BEHAVIORS) {
            var activity = behavior.activity();
            boolean alwaysOn = activity == com.github.tartaricacid.touhoulittlemaid.playbook
                    .BrainWiring26.ActivityKey.CORE
                    || activity == com.github.tartaricacid.touhoulittlemaid.playbook
                    .BrainWiring26.ActivityKey.PANIC;
            if (!alwaysOn) continue;
            String name = behavior.upstreamClass();
            if (covered.contains(name) || HANDLED_ELSEWHERE.contains(name)) continue;
            missing.add(name);
        }
        return missing;
    }

    /** 明确由调度器之外承担的上游行为（避免「覆盖率」变成自欺欺人）。 */
    public static final java.util.Set<String> HANDLED_ELSEWHERE = java.util.Set.of(
            "MaidUpdateActivityFromSchedule", // MaidBrainEngine 每 20 tick 切活动
            "MoveToTargetSink",               // 1.12.2 PathNavigate 自带
            "MaidInteractWithDoor",           // MaidDoors：沿导航路径开关门（正交于目标仲裁）
            "MaidClearSleepTask",             // 活动切换时 EntitySit 自动下车，无独立睡眠记忆
            "MaidAwaitTask",                  // 并入 WanderGoal / LookGoal
            // v71：入水上浮是物理反射，不该占着 priority 0 锁死整个仲裁。
            //      移到 MaidBrainAi.updateTask() 的正交层后，在这里显式声明，
            //      避免 validateCoverage() 把 CORE 层这两个行为报成缺失。
            "MaidBreathAirTask",              // MaidBrainAi 正交层：入水上浮 + 缺氧求生（v101）
            "MaidBreathAirStopTask"           // 同上：离开水面即停
    );

    /** 坐垫/娱乐方块上的女仆仍需跑调度器（{@code EntitySit} 会自行判断是否站起）。 */
    public static boolean keepTickingWhileRiding(EntityMaid maid) {
        return maid.getRidingEntity() instanceof EntitySit;
    }
}
