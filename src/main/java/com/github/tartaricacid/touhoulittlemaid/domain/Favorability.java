package com.github.tartaricacid.touhoulittlemaid.domain;

import java.util.Arrays;

/**
 * 好感度 / 经验 / 等级换算（纯 Java，零 MC 依赖）。
 *
 * <p><b>为什么单独抽出</b>：老项目把等级、好感度、经验的换算散落在 Entity、
 * GUI、网络包里，同一条曲线被复制了好几遍。这里收敛成一处纯函数，
 * 便于单元测试，也便于 L2 的 NekoJS 脚本层直接复用。
 *
 * <p>这是「借 26.1 的组织方式、重写实现」的第一块：26.1 用 DataComponent +
 * Attachment 存这些数据，1.12.2 没有等价物，但<b>换算规则本身</b>与引擎无关，
 * 可以原样现代化。
 */
public final class Favorability {

    public static final int MIN = 0;
    public static final int MAX = 100_000;

    /** 每级所需累计经验，下标 = 等级 - 1；有序，供二分查找。 */
    private static final int[] LEVEL_THRESHOLDS = {
            0, 100, 300, 700, 1_500, 3_100, 6_300, 12_700, 25_500, 51_100, 102_300
    };

    public static final int MAX_LEVEL = LEVEL_THRESHOLDS.length;

    private Favorability() {}

    /** 把任意输入收敛到合法区间，替代旧项目各处手写 if/else 夹逼。 */
    public static int clamp(int raw) {
        return raw < MIN ? MIN : Math.min(raw, MAX);
    }

    /**
     * 累计经验 → 等级（1 起）。
     * 用 {@code Arrays.binarySearch}：命中阈值返回 {@code idx+1}；
     * 未命中时插入点为 {@code -idx-1}，恰好等于「已跨过的阈值个数」，即等级。
     */
    public static int levelFor(int experience) {
        int exp = Math.max(0, experience);
        int idx = Arrays.binarySearch(LEVEL_THRESHOLDS, exp);
        return idx >= 0 ? idx + 1 : -idx - 1;
    }

    /** 当前等级内的进度，0.0 ~ 1.0；满级恒为 1.0。 */
    public static double progressToNextLevel(int experience) {
        int level = levelFor(experience);
        if (level >= MAX_LEVEL) return 1.0;
        int lo = LEVEL_THRESHOLDS[level - 1];
        int hi = LEVEL_THRESHOLDS[level];
        if (hi <= lo) return 1.0;
        return (double) (Math.max(0, experience) - lo) / (hi - lo);
    }

    /** 心情系数作用于好感度增量；供脚本层调用，避免脚本各自实现一套倍率。 */
    public static int applyMood(int delta, MaidMood mood) {
        return (int) Math.round(delta * mood.favorMultiplier());
    }
}
