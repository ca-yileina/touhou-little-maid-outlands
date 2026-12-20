package com.github.tartaricacid.touhoulittlemaid.domain;

/**
 * <b>经验修补公式</b>（零 MC 依赖，可单测）—— 对齐上游
 * {@code MaidItemManager#pickupXPOrb / pickupPowerPoint} 与 1.12.2 原版
 * {@code EntityXPOrb} 被玩家拾取时的 mending 结算。
 *
 * <p>1.12.2 语义：1 点经验修 2 点耐久，但只消耗修补量的一半经验：
 * <pre>
 *   repair = min(xp * 2, damage)
 *   spent  = repair / 2          （整除）
 *   left   = xp - spent
 * </pre>
 * 例：xp=5、damage=30 → repair=10、spent=5、left=0；
 * xp=5、damage=6 → repair=6、spent=3、left=2。
 */
public final class XpRepair {

    private XpRepair() {}

    /** 本次实际修掉的耐久点数。 */
    public static int repairAmount(int xp, int damage) {
        if (xp <= 0 || damage <= 0) return 0;
        return Math.min(xp * 2, damage);
    }

    /** 修补后消耗的经验（整除）。 */
    public static int spentXp(int xp, int damage) {
        return repairAmount(xp, damage) / 2;
    }

    /** 修补后剩余、可折算进女仆经验的经验。 */
    public static int leftoverXp(int xp, int damage) {
        return Math.max(0, xp - spentXp(xp, damage));
    }
}
