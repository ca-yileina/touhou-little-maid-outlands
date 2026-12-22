package com.github.tartaricacid.touhoulittlemaid.ai;

import java.util.UUID;

/**
 * <b>索敌评分的纯数学</b>（r16，零 MC 依赖，可离线单测）。
 *
 * <p>扫描到的可见候选按 {@code 距离平方 - 加权} 升序取第一个。此前的加权只有
 * 「敌对生物 -4」一条，结果是「谁近打谁」：骷髅正在十格外瞄准主人，女仆却先去追
 * 两格外一只只是路过的蜘蛛 —— 打完回头，主人已经中了两箭。
 *
 * <p>护主加权让「此刻正把主人或同主人女仆当作攻击目标」的生物被看成近了
 * {@code sqrt(DEFEND_BONUS)} 格。只在距离相近时改变选择，贴脸的怪仍然优先。
 */
public final class TargetScore {

    /** 敌对生物（{@code IMob}）的距离平方加权，沿用 v145 的数值。 */
    public static final double HOSTILE_BONUS = 4.0D;

    /**
     * 护主加权：9 = 3² 格。4 格外打主人的怪（16-9=7）会赢过 3 格外的路怪（9），
     * 但赢不过 2 格外的（4）—— 不会为了远处的目标放跑眼前的。
     */
    public static final double DEFEND_BONUS = 9.0D;

    /**
     * r35 苦力怕先手加权：未点燃、进入 {@code CreeperDoctrine.PROACTIVE_RADIUS}
     * 的苦力怕额外减 6（约 2.4 格），让战斗女仆在它贴近主人/自己之前先清掉。
     */
    public static final double CREEPER_BONUS = 6.0D;

    private TargetScore() {}

    /**
     * 候选生物此刻的攻击目标是否算「自己人」。
     *
     * @param victimIsOwner   攻击目标就是女仆的主人
     * @param victimOwnerId   攻击目标是女仆时，那只女仆的主人 UUID（否则传 null）
     * @param maidOwnerId     本女仆的主人 UUID（可为 null，未驯服时不算护主）
     */
    public static boolean threatensAlly(boolean victimIsOwner, UUID victimOwnerId, UUID maidOwnerId) {
        if (victimIsOwner) return true;
        return victimOwnerId != null && maidOwnerId != null && maidOwnerId.equals(victimOwnerId);
    }

    /** 最终分值，越小越优先。 */
    public static double score(double distanceSq, boolean hostile, boolean threatensAlly) {
        double score = distanceSq;
        if (hostile) score -= HOSTILE_BONUS;
        if (threatensAlly) score -= DEFEND_BONUS;
        return score;
    }
}
