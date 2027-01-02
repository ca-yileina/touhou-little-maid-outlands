package com.github.tartaricacid.touhoulittlemaid.ai;

/**
 * r40 战斗模式、目标切换与跟队让位的纯决策（零 Minecraft 依赖，可离线 JUnit）。
 *
 * <p>设计目标（不照搬上游，按玩家手感重订）：
 * <ul>
 *   <li>WORK / RIDE_WORK：战斗任务主动清怪。</li>
 *   <li>IDLE / REST 等非工作时段：不做无差别主动猎杀，但自卫（打女仆的）、护主
 *       （打主人或同主女仆的）、协同护主（主人刚打的）和贴脸未点燃苦力怕会反击，
 *       坐姿/睡床只有遇到这类威胁才起身。</li>
 *   <li>紧急护主事件允许快速覆盖普通目标；同档紧急事件之间设最小交战承诺与距离优势阈值，
 *       防止两只骷髅交叉射击时女仆每箭换一次目标、永远拉不满弓。</li>
 *   <li>远程武器射程不等于允许离主人多远的 leash：主人走远到一定距离就优先跟队，
 *       跟回支援距离带再重新开火，不原地恋战，也不在 2 格与十几格之间来回拉。</li>
 * </ul>
 */
public final class CombatPolicy {

    /** 非工作时段也主动处理的“贴脸未点燃苦力怕”半径（距女仆或主人，格）。 */
    public static final double REACTIVE_CREEPER_RANGE = 6.0D;

    /** 同档紧急目标切换的最小目标保持 tick，以及要求的拉近优势（格）。 */
    public static final int MIN_TARGET_HOLD_TICKS = 15;
    public static final double SAME_CLASS_DISTANCE_ADVANTAGE = 3.0D;

    /** 非紧急普通目标的周期性重评分间隔（tick）。 */
    public static final int ORDINARY_RESCAN_INTERVAL = 12;

    /** 贴身自卫豁免距离：目标已贴到女仆脸前时不因跟随主人把它抛下。 */
    public static final double CLOSE_SELF_THREAT_DISTANCE = 4.5D;

    /** 远程归队起点在 FOLLOW startDistance 基础上的余量，及归队停止距离下限。 */
    public static final double RANGED_REGROUP_EXTRA = 8.0D;
    public static final double RANGED_REGROUP_MIN = 14.0D;
    public static final double COMBAT_SUPPORT_STOP_MIN = 5.0D;

    private CombatPolicy() {}

    public static boolean isWorkActivity(MaidActivity activity) {
        return activity == MaidActivity.WORK || activity == MaidActivity.RIDE_WORK;
    }

    /** 恐慌/核心层不由攻击 Goal 接管；null 同样拒绝。 */
    public static boolean isCombatSuppressed(MaidActivity activity) {
        return activity == null || activity == MaidActivity.PANIC || activity == MaidActivity.CORE;
    }

    /** 战斗任务能否持有交战模式（WORK 主动 + 非 WORK 反应式都由调用方再判目标原因）。 */
    public static boolean canHoldCombatMode(MaidActivity activity) {
        return !isCombatSuppressed(activity);
    }

    /** 工作时段允许主动猎杀普通野怪。 */
    public static boolean proactiveAllowed(MaidActivity activity) {
        return isWorkActivity(activity);
    }

    /** 是否有反应式理由（自卫 / 护主 / 主人协同 / 贴脸未点燃苦力怕）。 */
    public static boolean hasReactiveReason(boolean selfThreat, boolean ownerThreat,
                                            boolean ownerAssist, boolean closeCreeper) {
        return selfThreat || ownerThreat || ownerAssist || closeCreeper;
    }

    /**
     * 当前活动是否允许交战：WORK 任意合法目标；IDLE/REST 仅反应式目标。
     */
    public static boolean mayEngage(MaidActivity activity, boolean reactiveReason) {
        if (isCombatSuppressed(activity)) return false;
        return isWorkActivity(activity) || reactiveReason;
    }

    /** 坐姿或躺床只有在存在合格反应式目标时才起身/离床。 */
    public static boolean shouldWakeForDefense(boolean reactiveTargetValid) {
        return reactiveTargetValid;
    }

    /**
     * 是否在同档紧急目标之间换目标。
     *
     * @param currentValidVisibleLeash 当前目标仍合法、可见、未拉黑且在 leash 内
     * @param currentIsOwnerThreat     当前目标属于打主人的护主事件
     * @param candidateIsOwnerThreat   新候选属于打主人的护主事件
     * @param ticksSinceSwitch         当前目标已持有 tick 数
     * @param candidateDistanceGain    当前目标距离 − 候选距离（正数表示候选更近，单位格）
     */
    public static boolean shouldSwitchUrgentTarget(boolean currentValidVisibleLeash,
                                                   boolean currentIsOwnerThreat,
                                                   boolean candidateIsOwnerThreat,
                                                   long ticksSinceSwitch,
                                                   double candidateDistanceGain) {
        if (!currentValidVisibleLeash) return true;
        if (candidateIsOwnerThreat && !currentIsOwnerThreat) return true;
        return ticksSinceSwitch >= MIN_TARGET_HOLD_TICKS
                && candidateDistanceGain > SAME_CLASS_DISTANCE_ADVANTAGE;
    }

    /** 普通扫描目标之间是否值得换：新候选效用必须超出切换裕度。 */
    public static boolean shouldSwitchOrdinaryTarget(double currentUtility, double candidateUtility) {
        return candidateUtility > currentUtility + TargetScore.UTILITY_SWITCH_MARGIN;
    }

    /** 远程归队阈值（距主人达到该距离且非贴身自卫时让位给 FOLLOW）。 */
    public static double rangedRegroupStart(double startDistance) {
        return Math.max(RANGED_REGROUP_MIN, startDistance + RANGED_REGROUP_EXTRA);
    }

    /** FOLLOW 交战回归途中停在离主人多远（不是无条件拉到 2 格）。 */
    public static double combatFollowStopDistance(double startDistance) {
        return Math.max(COMBAT_SUPPORT_STOP_MIN, startDistance + 2.0D);
    }

    /**
     * 当前 FOLLOW 不应抢占正在进行的战斗时返回 true（即 CombatGoal.busyFighting 语义）。
     *
     * <p>近战保持 r39 已验证规则：ownerDist > meleeLeash 且 >= teleportDist 才让位
     * （兼容 case 27 远距离重聚传送与 case 36 leash 内战斗）。
     */
    public static boolean combatBlocksFollow(boolean rangedTask, boolean closeSelfThreat,
                                             double ownerDistance, double attackLeash,
                                             double teleportDistance, double startDistance) {
        if (ownerDistance > attackLeash && ownerDistance >= teleportDistance) return false;
        if (rangedTask && !closeSelfThreat
                && ownerDistance >= rangedRegroupStart(startDistance)) {
            return false;
        }
        return true;
    }

    /**
     * FOLLOW 正在运行时，这一 tick 是否应继续跟随（返回 false 表示到站，停下交还战斗）。
     */
    public static boolean followShouldContinue(double ownerDistance, double stopDistance) {
        return ownerDistance > stopDistance;
    }

    public static boolean shouldProbeCloseDefense(MaidActivity activity, boolean rangedTask, boolean armed,
                                                   double ownerDistance, double teleportDistance, double attackLeash) {
        return !rangedTask && armed && mayEngage(activity, true)
                && ownerDistance >= teleportDistance && ownerDistance <= attackLeash;
    }

    public static boolean isCloseDefenseCandidate(double distanceSq, boolean valid,
                                                  boolean withinLeash, boolean abandoned) {
        return valid && withinLeash && !abandoned && distanceSq >= 0.0D
                && distanceSq <= CLOSE_SELF_THREAT_DISTANCE * CLOSE_SELF_THREAT_DISTANCE;
    }

    /**
     * FOLLOW 是否应直接传送到主人身边。
     * 无战斗目标时沿用原传送距离；有有效战斗目标时，仅当超出攻击 leash 才传送，
     * 避免远程女仆在归队线附近因为普通传送线（约 10 格）频繁传送打断射击。
     */
    public static boolean followShouldTeleport(double ownerDistance, double teleportDistance,
                                               double attackLeash, boolean hasValidCombatTarget) {
        if (ownerDistance < teleportDistance) return false;
        return !hasValidCombatTarget || ownerDistance > attackLeash;
    }
}
