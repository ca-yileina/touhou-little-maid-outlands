package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;

/**
 * <b>全局寻路卡住自救</b> —— 对齐 26.1 {@code MaidTeleportManager} 的正交定位。
 *
 * <p>上游的卡住处理不挂在某个具体 task 上，而是 {@code MaidNavigationManager}/
 * {@code MaidTeleportManager} 每 tick 观察「有导航意图但长时间没位移」后统一兜底。
 * 本地此前只在 {@link MaidGoals.FollowGoal} 内写了一份 40 tick 的 {@code stuckTimer}
 * —— 战斗追击、回家、工作移动、漫游这些场景一旦卡在墙角/栅栏/台阶前，
 * 就没有任何自救，玩家眼里就是「女仆对着墙发呆直到仇恨消失」。
 *
 * <p>本类把它提成正交层（与 {@code MaidDoors}、举盾同级），由
 * {@code MaidBrainAi.updateTask} 每 tick 驱动一次，覆盖所有导航场景。三段式：
 * <ol>
 *   <li><b>门控</b>：只在服务端、有导航意图（{@code noPath()==false} 或 MoveHelper 在跑）、
 *       且非坐/非骑乘/非睡觉时监控。站桩攻击、待机、坐下不进入，避免误跳。</li>
 *   <li><b>一级自救</b>：连续 {@link #STUCK_TICKS} tick 位移不足 {@link #MIN_MOVEMENT}
 *       就跳跃 + 清路径，让 A* 重算（大多数台阶/栅栏卡死在这一步解开）。</li>
 *   <li><b>二级兜底</b>：{@link #MAX_RECOVERIES} 次一级自救都无效，且当前是跟随场景、
 *       主人已在 {@link #TELEPORT_DISTANCE} 格外，才传送回主人 —— 与上游
 *       {@code MaidTeleportManager.teleportToOwner} 的触发条件一致。</li>
 * </ol>
 *
 * <p><b>为什么传送只给 FOLLOW</b>：战斗/工作/回家场景的「卡住」多半是目标本身不可达
 * （墙后的怪、被围住的方块），此时传送回主人等于放弃当前行为，还会在主人身边反复
 * 拉扯。这些场景的正确解是「一级自救 + 重选目标」，由调用方配合
 * {@link MaidMovement#canReach} 完成，而不是把女仆拽走。
 *
 * <p>状态（计时/上次坐标）存在实例字段而非实体 NBT：卡住自救是纯运行时行为，
 * 重启/读档不需要恢复「已经卡了几 tick」。
 */
public final class MaidStuckRecovery {

    /** 一个检测窗口的 tick 数：与 FollowGoal 原有的 40 tick 一致。 */
    public static final int STUCK_TICKS = 40;
    /** 一个窗口内的最小位移（曼哈顿距离），低于此值判为卡住。 */
    public static final double MIN_MOVEMENT = 0.5D;
    /** 连续自救多少次后考虑二级兜底（传送）。 */
    public static final int MAX_RECOVERIES = 3;
    /**
     * 连续自救多少次后考虑二级兜底（传送）。
     *
     * <p>build159：从 12.0 下调到 6.0。旧值让二级兜底成为 100% 死代码——FOLLOW 场景
     * 在 {@code dist > startDistance+4}（默认约 10 格）就由 FollowGoal 即时传送，
     * dist 根本到不了 12；而本类的全局二级兜底又被 MaidBrainAi 在 FOLLOW 时整个排除。
     * 两条互斥条件叠加，传送分支从未执行。6.0 是「确实需要移动」的下限：FOLLOW 触发时
     * 主人至少在 startDistance（最小 4 格）外，6 格卡住 2 秒即可合理传送，补上 dist 6~10
     * 这段「既不即时传送、又解不开」的盲区。
     */
    public static final double TELEPORT_DISTANCE = 6.0D;
    /** 判定「正在跟随」的目标名，与 MaidGoalScheduler.state() 返回值一致。 */
    public static final String FOLLOW_STATE = "FOLLOW";
    /**
     * 判定「正在战斗」的目标名（build160）。COMBAT 场景有独立的卡死处理
     * （{@code AttackTaskExecutor} 的 60 tick 放弃重选），且挥击阶段本就每 tick
     * {@code clearPath()} 站着不动，不能套用通用的「有意图无位移」判据，否则
     * 站桩撸怪会被误判卡住、每 40 tick 强制跳一下。见 MaidBrainAi 的 INTENT 分支。
     */
    public static final String COMBAT_STATE = "COMBAT";
    /**
     * 判定「正在乞食」的目标名（build165）。{@code BegGoal.tick} 在主人进入
     * 2 格后主动 {@code clearPath()} 站定做乞食姿态（MaidGoals），位移本就为零；
     * 与 COMBAT 站桩同理，不能套用「有意图无位移」判据，否则每 40 tick 跳一下。
     */
    public static final String BEG_STATE = "BEG";

    private int stuckTimer;
    private int recoveries;
    private double lastX;
    private double lastY;
    private double lastZ;
    private boolean initialized;
    private String lastGoalState;

    /**
     * 是否处于「有导航意图」状态 —— 纯函数，便于离线校验。
     *
     * @param hasPath          导航器是否还有未走完的路径
     * @param moveHelperBusy   MoveHelper 是否正在朝某个点推进（寻路失败后的直走兜底）
     */
    public static boolean hasNavigationIntent(boolean hasPath, boolean moveHelperBusy) {
        return hasPath || moveHelperBusy;
    }

    /**
     * 移动意图总判据（build160）—— 纯函数，便于离线校验。
     *
     * <p>通用场景用目标层意图为主（见 {@link MaidGoalScheduler#wantsMovement()}），
     * 导航器状态为辅。但 COMBAT 是例外：挥击阶段 {@code MaidCombatLogic.melee()}
     * 每 tick 故意 {@code clearPath()}、女仆站定输出，位移本就为零；追击不可达
     * 目标时 {@code noPath()==true}，由 {@code AttackTaskExecutor} 的 60 tick
     * 放弃机制接管。这两种都不该触发通用自救。COMBAT 只在「导航器确实握着一条
     * 路径却走不动」（卡台阶/栅栏）时才需要 jump 重算 —— 此时 hasPath 为真。
     *
     * @param goalState      当前 Goal 名
     * @param wantsMovement  目标层是否要求移动
     * @param hasPath        导航器是否有未走完的路径（{@code !noPath()}）
     * @param moveHelperBusy MoveHelper 是否正在直走推进
     */
    public static boolean hasIntent(String goalState, boolean wantsMovement,
                                    boolean hasPath, boolean moveHelperBusy) {
        if (COMBAT_STATE.equals(goalState)) {
            return hasPath || moveHelperBusy;
        }
        // build165：乞食到位后 clearPath 站定，与 COMBAT 站桩同类，
        // 只认「真握着路径 / 直走兜底在推进」，不因 wantsMovement 误跳。
        if (BEG_STATE.equals(goalState)) {
            return hasPath || moveHelperBusy;
        }
        if ("WORK".equals(goalState)) {
            return hasPath || moveHelperBusy;
        }
        return wantsMovement || hasPath || moveHelperBusy;
    }

    /**
     * 门控：当前状态是否允许全局自救介入 —— 纯函数。
     *
     * <p>坐着/骑乘/睡觉时位置由外部决定或本就不该移动，不介入。
     */
    public static boolean canMonitor(boolean hasIntent, boolean sitting, boolean riding, boolean sleeping) {
        return hasIntent && !sitting && !riding && !sleeping;
    }

    /**
     * 二级兜底是否应该传送 —— 纯函数。仅在跟随场景、连续自救超限、
     * 且主人已经足够远时成立；战斗/工作/回家一律返回 false。
     */
    public static boolean shouldTeleport(String goalState, int recoveries, double ownerDistance) {
        return FOLLOW_STATE.equals(goalState)
                && recoveries >= MAX_RECOVERIES
                && ownerDistance > TELEPORT_DISTANCE;
    }

    /** 每 tick 驱动。调用方负责在正确的场景门控后调用（见 canMonitor）。 */
    public void tick(EntityMaid maid, boolean hasIntent, boolean sitting, boolean riding,
                     boolean sleeping, String goalState) {
        if (!canMonitor(hasIntent, sitting, riding, sleeping)) {
            reset();
            lastGoalState = goalState;
            return;
        }

        // 场景切换时清空连续自救计数：FOLLOW 攒到 2 次 → 切 WORK 卡 1 次 → 切回
        // FOLLOW 再卡 1 次就达到 3 次触发传送，比「同一场景连续 3 次」的设计提前。
        // 传送语义要求计数属于同一行为场景，跨场景不累积。
        if (lastGoalState != null && !lastGoalState.equals(goalState)) {
            recoveries = 0;
            initialized = false;
            stuckTimer = 0;
        }
        lastGoalState = goalState;

        if (!initialized) {
            initialized = true;
            lastX = maid.posX;
            lastY = maid.posY;
            lastZ = maid.posZ;
            stuckTimer = 0;
            return;
        }

        if (++stuckTimer < STUCK_TICKS) return;
        stuckTimer = 0;

        double moved = Math.abs(maid.posX - lastX) + Math.abs(maid.posZ - lastZ);
        // 爬梯和水中上浮可只有垂直位移。普通原地跳跃不能清掉顶墙计时。
        if (maid.isOnLadder() || maid.isInWater()) moved += Math.abs(maid.posY - lastY);
        lastX = maid.posX;
        lastY = maid.posY;
        lastZ = maid.posZ;
        if (moved >= MIN_MOVEMENT) {
            // 有位移：之前的重算生效了，清空连续失败计数
            recoveries = 0;
            return;
        }

        // 一级自救：跳跃跨越台阶/栅栏 + 清路径强制 A* 重算。
        // build165：clearPath() 只清 navigator 的 Path，清不掉 MoveHelper 的 MOVE_TO。
        // 寻路失败走「直走兜底」（MaidMovement.moveTo / FollowGoal.walkIfNoPath）时，
        // 女仆正顶着障碍推（腿摆、零位移）——只清路径下一 tick 又会被 Goal 重设回去，
        // 自救形同虚设、表现为「一直原地走」。必须同时撤销直走兜底，跳跃+重算才生效。
        maid.getJumpHelper().setJumping();
        maid.getNavigator().clearPath();
        MaidMovement.stopDirectMove(maid);
        ++recoveries;

        // 二级兜底：只在跟随场景、连续多次无效、主人已远时传送。
        // 传送成功后重置，避免刚落地又立刻进入下一轮计数。
        net.minecraft.entity.EntityLivingBase owner = maid.getOwner();
        if (owner != null && shouldTeleport(goalState, recoveries, maid.getDistance(owner))) {
            if (MaidMovement.teleportToOwner(maid)) {
                recoveries = 0;
                reset();
            }
        }
    }

    /** 场景切换或脱离导航时清空观测状态，防止跨场景误判。 */
    public void reset() {
        stuckTimer = 0;
        recoveries = 0;
        initialized = false;
    }

    /** 自检读取连续自救次数。 */
    public int recoveries() { return recoveries; }
}
