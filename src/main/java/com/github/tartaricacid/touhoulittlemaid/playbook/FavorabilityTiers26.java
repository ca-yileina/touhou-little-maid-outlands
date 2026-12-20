package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.List;

/**
 * 对齐 26.1 {@code entity/favorability/FavorabilityManager} 与 {@code Type} 的真实数值。
 *
 * <p>注意：26.1 源码里 {@code WCHESS_WIN} 与 {@code CCHESS_WIN} 都用了
 * {@code "CChessWin"} 这个名字（真实存在的重复键，后者会覆盖前者在 TYPES 中的值）。
 * 这里如实保留两条常量并标注，不擅自「修好」上游，避免移植时行为与 26.1 不一致。
 *
 * <p>26.1 自己在类注释里写了「FIXME：这个好感度机制太落伍了，未来需要重新设计」，
 * 所以本类只做<b>忠实蓝本记录</b>：后续可在此之上重构，但先保证数值对齐。
 */
public final class FavorabilityTiers26 {

    /** 等级 / 累计好感度阈值 / 最大生命 / 攻击力 / 攻击距离加成 / 横扫范围。 */
    public record Tier(int level, int points, int health, int attackDamage,
                        int attackDistancePlus, double sweepRange) {}

    public static final List<Tier> TIERS = List.of(
            new Tier(0, 0, 20, 2, 0, 1),
            new Tier(1, 64, 30, 3, 1, 2),
            new Tier(2, 192, 40, 4, 3, 3),
            new Tier(3, 384, 80, 6, 5, 4)
    );

    /** 一次好感度事件的规则：名称、点数、冷却 tick、是否为扣减。 */
    public record Type(String name, int point, int cooldown, boolean reduce) {}

    public static final List<Type> TYPES = List.of(
            new Type("BookShelf", 2, 24000, false),
            new Type("Computer", 2, 24000, false),
            new Type("Keyboard", 2, 24000, false),
            new Type("Gomoku", 2, 24000, false),
            new Type("Sleep", 2, 24000, false),
            new Type("GomokuWin", 8, 12000, false),
            new Type("CChessWin", 4, 18000, false),
            new Type("CChessWin(WCHESS_WIN)", 4, 18000, false),
            new Type("WorkMeal", 1, 3600, false),
            new Type("OnHomeMeal", 1, 24000, false),
            new Type("HomeMeal", 1, 1200, false),
            new Type("StealEdibleBlock", 1, 3600, false),
            new Type("Death", 2, 12000, true)
    );

    public static final int LEVEL_3_POINT = 384;

    private FavorabilityTiers26() {}

    /** 按累计点数取所处等级（0 起，最高 3），与 26.1 的四级判定一致。 */
    public static Tier tierFor(int favorability) {
        int points = Math.max(0, favorability);
        Tier result = TIERS.get(0);
        for (Tier tier : TIERS) {
            if (points >= tier.points()) result = tier;
            else break;
        }
        return result;
    }

    public static int healthFor(int favorability) {
        return tierFor(favorability).health();
    }

    public static int attackDamageFor(int favorability) {
        return tierFor(favorability).attackDamage();
    }

    /**
     * 横扫攻击的扩散半径（格）—— 对齐 26.1
     * {@code FavorabilityManager.getSweepRange} 的 LEVEL_0..3_SWEEP_RANGE = 1/2/3/4。
     * v120 之前该字段在 {@link Tier#sweepRange()} 里定义了却从未被读取，是半成品。
     */
    public static double sweepRangeFor(int favorability) {
        return tierFor(favorability).sweepRange();
    }
}
