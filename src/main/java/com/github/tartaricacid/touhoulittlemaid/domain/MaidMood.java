package com.github.tartaricacid.touhoulittlemaid.domain;

/**
 * 女仆心情档位（纯 Java）。
 *
 * <p>用 enum 承载「阈值 + 好感度倍率」两列数据，替代旧项目里散落的字符串
 * 状态名与魔法数字。{@link #fromFavorability(int)} 按声明顺序取最后一个
 * 达到阈值的档位 —— 加档位时只需在这一处插入一行。
 */
public enum MaidMood {
    LONELY(0, 0.8),
    CALM(2_000, 1.0),
    HAPPY(10_000, 1.15),
    DELIGHTED(40_000, 1.3),
    ATTACHED(80_000, 1.5);

    private final int minFavorability;
    private final double favorMultiplier;

    MaidMood(int minFavorability, double favorMultiplier) {
        this.minFavorability = minFavorability;
        this.favorMultiplier = favorMultiplier;
    }

    public int minFavorability() { return minFavorability; }
    public double favorMultiplier() { return favorMultiplier; }

    public static MaidMood fromFavorability(int favorability) {
        int f = Favorability.clamp(favorability);
        MaidMood result = LONELY;
        for (var mood : values()) {
            if (f >= mood.minFavorability) result = mood;
            else break;
        }
        return result;
    }
}
