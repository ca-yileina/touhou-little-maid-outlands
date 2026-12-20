package com.github.tartaricacid.touhoulittlemaid.entity.projectile;

import java.util.Random;

/**
 * 弹幕类型 —— 逐字对齐上游 26.1 {@code entity/projectile/DanmakuType}。
 *
 * <p>顺序即图集行号（{@code ordinal()} 映射到 {@code danmaku.png} 的第几行），
 * {@code size} 是渲染放大倍数，与上游一致。4 行顺序不可改动。
 */
public enum DanmakuType {
    // 点弹
    PELLET(0.6d),
    // 小玉
    BALL(0.5d),
    // 环玉
    ORBS(0.3d),
    // 中玉
    BIG_BALL(0.5d);

    private final double size;

    DanmakuType(double size) {
        this.size = size;
    }

    public static DanmakuType getType(int index) {
        if (index < 0 || index >= values().length) {
            return PELLET;
        }
        return values()[index];
    }

    public static DanmakuType random(Random random) {
        return getType(random.nextInt(getLength()));
    }

    public static int getLength() {
        return values().length;
    }

    public double getSize() {
        return size;
    }
}
