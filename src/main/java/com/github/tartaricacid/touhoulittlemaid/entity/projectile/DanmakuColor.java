package com.github.tartaricacid.touhoulittlemaid.entity.projectile;

import java.util.Random;

/**
 * 弹幕颜色 —— 逐字对齐上游 26.1 {@code entity/projectile/DanmakuColor}。
 *
 * <p>顺序即图集列号（{@code ordinal()} 映射到 {@code danmaku.png} 的第几列），
 * 13 列顺序不可改动，否则弹幕渲染取错色。色值取上游定义。
 */
public enum DanmakuColor {
    RED(0xff0000),
    ORANGE(0xff7f00),
    YELLOW(0xfeff00),
    LIME(0x7fff00),
    LIGHT_GREEN(0x00ff00),
    GREEN(0x00ff7f),
    CYAN(0x1dfeff),
    LIGHT_BLUE(0x007fff),
    BLUE(0x0000ff),
    PURPLE(0x7f00ff),
    MAGENTA(0xff00fe),
    PINK(0xff007f),
    GRAY(0x8c8c8c);

    private final int rgb;

    DanmakuColor(int rgb) {
        this.rgb = rgb;
    }

    public static DanmakuColor getColor(int index) {
        if (index < 0 || index >= values().length) {
            return RED;
        }
        return values()[index];
    }

    public static DanmakuColor random(Random random) {
        return getColor(random.nextInt(getLength()));
    }

    public static int getLength() {
        return values().length;
    }

    public int getRgb() {
        return rgb;
    }
}
