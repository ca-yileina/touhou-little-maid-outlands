package com.github.tartaricacid.touhoulittlemaid.ai;

/**
 * <b>引爆规避的纯决策</b>（r16，零 MC 依赖，可离线单测）。
 *
 * <p><b>为什么要这一层</b>：上游 26.1 的苦力怕会躲开女仆（{@code EntityJoinWorldEvent}
 * 挂 AvoidEntityGoal）；本工程 r17 按用户要求移除了那条规则，苦力怕只按原版规则躲
 * 猫/豹猫。而 1.12.2 的苦力怕只在<b>它的攻击目标（玩家）</b>贴近 3 格时
 * 点燃引信，与女仆无关；女仆冲上去贴脸挥剑，1.5 秒后就和怪一起被炸飞。
 * 实机日志里两次「女仆被爬行者炸死了」正是这条路径。
 *
 * <p>本类只回答三个问题：多近算危险、该先躲哪一只、躲到哪里算安全。
 * 实体与导航留在 {@code entity.ai.MaidCreeperFuse}。
 */
public final class BlastSense {

    /**
     * 普通苦力怕的爆炸半径。1.12.2 威力 3，伤害按 {@code 1 - d/(2*威力)} 衰减，
     * 6 格外为零。
     */
    public static final double BLAST_RADIUS = 6.0D;

    /** 高压苦力怕（被闪电击中，威力翻倍）的爆炸半径。 */
    public static final double POWERED_BLAST_RADIUS = 12.0D;

    /** 爆炸半径外再留的余量（格）：爆炸中心是苦力怕脚下，女仆身高与碰撞箱都占地方。 */
    public static final double MARGIN = 1.0D;

    /** 1.12.2 {@code EntityCreeper.fuseTime}：引信点燃后 30 tick 爆炸。 */
    public static final int FUSE_TICKS = 30;

    /**
     * 「能秒杀就不跑」的时间余量（tick）。首次观测到引信可能比真正点燃晚 1~2 tick，
     * 实体更新顺序也有先后，留 4 tick 保证这一刀一定落在爆炸之前。
     */
    public static final int FINISH_MARGIN = 4;

    private BlastSense() {}

    /** 该苦力怕的杀伤圈半径（含余量）。 */
    public static double dangerRadius(boolean powered) {
        return (powered ? POWERED_BLAST_RADIUS : BLAST_RADIUS) + MARGIN;
    }

    /**
     * 是否必须撤离。
     *
     * <p>没在引信状态（{@code getCreeperState() != 1}）的苦力怕不会爆炸，
     * 交给正常的战斗 / 恐慌逻辑处理，不在这里抢。
     */
    public static boolean mustDodge(double distanceSq, boolean swelling, boolean powered) {
        return swelling && distanceSq < dangerRadius(powered) * dangerRadius(powered);
    }

    /** 是否已经撤到杀伤圈之外（含余量）。 */
    public static boolean isClear(double distanceSq, boolean powered) {
        return distanceSq >= dangerRadius(powered) * dangerRadius(powered);
    }

    /**
     * 候选里最该躲的一只：需要躲的里面<b>离得最近</b>的 —— 它最致命，撤离方向也以它为准。
     * 三个数组等长、下标对应；没有需要躲的候选返回 {@code -1}。
     */
    public static int mostUrgent(double[] distanceSq, boolean[] swelling, boolean[] powered) {
        int best = -1;
        for (int i = 0; i < distanceSq.length; i++) {
            if (!mustDodge(distanceSq[i], swelling[i], powered[i])) continue;
            if (best < 0 || distanceSq[i] < distanceSq[best]) best = i;
        }
        return best;
    }

    /**
     * 索敌时的「别往刀口上撞」判定：正在引信的苦力怕不作为追击目标。
     * 等它炸完或引信熄灭（玩家拉开距离）后，下一轮扫描自然会重新选中。
     */
    public static boolean isUntouchable(boolean swelling) {
        return swelling;
    }

    /**
     * <b>能秒杀就不跑</b>：这一刀现在就能落下、落下就死、引信也来得及 —— 与其后撤
     * 让它炸，不如直接砍死（爆炸不会发生）。
     *
     * <p>四个条件缺一不可，全部要求「现在」成立：够得着（距离平方 < 触及²）、
     * 一刀致死（伤害 ≥ 目标剩余血量）、挥击冷却已就绪、引信剩余时间大于安全余量。
     * 用 {@code >=} / {@code <} 比较并把 NaN 一律判否，极端数值下宁可多躲一次。
     */
    public static boolean canFinish(double distanceSq, double reach, float damage, float targetHealth,
                                    int fuseAge, int cooldownRemaining) {
        if (!(distanceSq < reach * reach) || distanceSq < 0.0D) return false;
        if (!(damage >= targetHealth) || damage <= 0.0F) return false;
        if (cooldownRemaining > 0) return false;
        return FUSE_TICKS - Math.max(0, fuseAge) >= FINISH_MARGIN;
    }

    /**
     * <b>护主拦截（r32，接受偏离上游的用户要求）</b>：主人（或女仆自己）是否处在某只
     * <b>已点燃</b>苦力怕的杀伤圈内——是则值得把它推离。
     *
     * <p>刻意要求 {@code swelling}（引信已烧）：没点燃的苦力怕推了也没意义，正常战斗流程
     * 会处理。{@code ownerDistSq} 是「苦力怕→受保护者」的平方距离；用与自保撤离相同的
     * {@link #dangerRadius} 判据，保持两处一致。
     */
    public static boolean interceptForOwner(double ownerDistSq, boolean swelling, boolean powered) {
        return mustDodge(ownerDistSq, swelling, powered);
    }

    /**
     * 拦截击退后，苦力怕是否应被推「至少」到受保护者的杀伤圈之外（含余量）。
     * 纯数值，可离线单测：给出当前距离与所需安全距离，返回本次冲量后是否已达标。
     */
    public static boolean pushClearsOwner(double currentDistSq, double newDistSq, boolean powered) {
        return isClear(newDistSq, powered) && newDistSq > currentDistSq;
    }
}
