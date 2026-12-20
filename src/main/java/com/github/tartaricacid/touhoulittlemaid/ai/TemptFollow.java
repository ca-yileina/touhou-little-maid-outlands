package com.github.tartaricacid.touhoulittlemaid.ai;

/**
 * <b>动物被女仆引诱的纯判定</b>（r17，零 MC 依赖，可离线单测）。
 *
 * <p>上游 26.1 {@code EntityJoinWorldEvent.onAnimalJoinWorld} 会给有
 * {@code TemptGoal} 的动物补挂 {@code MaidTemptGoal}：动物不只跟着拿食物的玩家走，
 * 也会跟着拿着它爱吃的东西的女仆走。1.12.2 侧由 {@code entity.ai.MaidTemptGoal}
 * 做实体扫描与寻路，这里只放可单测的数值规则（与 1.12.2 原版
 * {@code EntityAITempt} 的字节码逐条对应）：
 * <ul>
 *   <li>搜索半径 10 格；</li>
 *   <li>走到 2.5 格（{@code 6.25} 平方）以内停下；</li>
 *   <li>「被吓到」：距目标 6 格内，目标移动超过 0.1 格（平方 &gt; 0.01）
 *       或转向超过 5° 就放弃。</li>
 * </ul>
 */
public final class TemptFollow {
    /** 寻找被引诱女仆的半径（格）：原版 {@code EntityAITempt} 的 10.0D。 */
    public static final double FOLLOW_RANGE = 10.0D;
    /** 搜索半径平方。 */
    public static final double FOLLOW_RANGE_SQ = FOLLOW_RANGE * FOLLOW_RANGE;
    /** 跟到这么近就停下（平方）：原版 {@code 6.25D} = 2.5 格。 */
    public static final double STOP_DISTANCE_SQ = 6.25D;
    /** 进入「会因目标突然移动/转头而被吓退」的距离（平方）：原版 {@code 36.0D} = 6 格。 */
    public static final double SCARE_DISTANCE_SQ = 36.0D;
    /** 目标移动判据（平方）：原版 {@code 0.01D} = 0.1 格。 */
    public static final double SCARE_MOVE_SQ = 0.01D;
    /** 目标转头判据（度）：原版 {@code 5.0D}。 */
    public static final double SCARE_ANGLE = 5.0D;

    private TemptFollow() {}

    /**
     * 在候选里挑最近的一只「手里拿着诱饵」的女仆。
     *
     * @param distanceSq 每只候选到动物的距离平方
     * @param tempting   该候选主手/副手是否拿着诱饵
     * @param maxSq      搜索半径平方（{@link #FOLLOW_RANGE_SQ}）
     * @return 命中的下标；没有则 -1
     */
    public static int nearest(double[] distanceSq, boolean[] tempting, double maxSq) {
        int best = -1;
        double bestSq = maxSq;
        for (int i = 0; i < distanceSq.length; i++) {
            if (!tempting[i]) continue;
            if (distanceSq[i] > maxSq) continue;
            if (best < 0 || distanceSq[i] < bestSq) {
                best = i;
                bestSq = distanceSq[i];
            }
        }
        return best;
    }

    /**
     * 原版 {@code EntityAITempt#shouldContinueExecuting} 的「被吓到」分支：
     * 距离小于 6 格时，目标突然移动超过 0.1 格或转头超过 5° 就放弃跟随。
     * 距离不小于 6 格时只记录目标的新位置/朝向，不放弃。
     *
     * @param distanceSq 动物到目标的距离平方
     * @param movedSq    目标相对上次记录位置的位移平方
     * @param pitchDelta 目标俯仰变化（度）
     * @param yawDelta   目标偏航变化（度）
     */
    public static boolean scaredAway(double distanceSq, double movedSq, double pitchDelta, double yawDelta) {
        if (distanceSq >= SCARE_DISTANCE_SQ) return false;
        return movedSq > SCARE_MOVE_SQ
                || Math.abs(pitchDelta) > SCARE_ANGLE
                || Math.abs(Math.IEEEremainder(yawDelta, 360.0D)) > SCARE_ANGLE;
    }
}
