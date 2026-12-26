package com.github.tartaricacid.touhoulittlemaid.ai;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * <b>r42：女仆食物 / 可偷吃方块的纯数据策略</b>（零 MC 依赖，可离线 JUnit 直测）。
 *
 * <p>旧版把诱惑食物写死成「蛋糕 / 南瓜派 / 饼干」三个原版物品，把可偷吃方块写死成
 * OreDictionary 的 {@code cake} 单标签。这里把两者统一成可注册、可扩充的字符串集合：
 * <ul>
 *   <li>{@link #isTemptation(String)} 接收 {@code Item.REGISTRY} 的资源名（如
 *       {@code minecraft:apple}），决定 {@code BegGoal} / 乞食感知是否触发；</li>
 *   <li>{@link #isEdibleOre(String)} 接收 OreDictionary / 方块标签名，决定
 *       {@code StealEdibleGoal} / {@code HomeMealGoal} 是否把该方块视为可进食目标。</li>
 * </ul>
 *
 * <p>注册接口供附属/内容桥接扩展，不需要改动 Goal 或生成表；未注册的物品/标签
 * 一律按默认集合判定，不依赖任何第三方模组存在。
 */
public final class MaidFoodPolicy {

    /** 原版可触发乞食的食物资源名（对齐上游 {@code MAID_TEMPTATION_ITEM} 的 1.12.2 可用集合）。 */
    private static final Set<String> TEMPTATION_ITEMS = new LinkedHashSet<>(Set.of(
            "minecraft:cake", "minecraft:pumpkin_pie", "minecraft:cookie",
            "minecraft:apple", "minecraft:golden_apple", "minecraft:bread",
            "minecraft:baked_potato", "minecraft:melon_slice", "minecraft:carrot"));

    /** 可偷吃 / 可当工作餐的方块 OreDictionary 标签。 */
    private static final Set<String> EDIBLE_ORES = new LinkedHashSet<>(Set.of(
            "cake", "maid_edible"));

    private MaidFoodPolicy() {}

    public static boolean isTemptation(String registryName) {
        return registryName != null && TEMPTATION_ITEMS.contains(registryName.toLowerCase(Locale.ROOT));
    }

    public static boolean isEdibleOre(String oreName) {
        return oreName != null && EDIBLE_ORES.contains(oreName.toLowerCase(Locale.ROOT));
    }

    /** 注册新的诱惑食物（资源名）；返回 true 表示本次新增。 */
    public static synchronized boolean registerTemptation(String registryName) {
        if (registryName == null || registryName.isEmpty()) return false;
        return TEMPTATION_ITEMS.add(registryName.toLowerCase(Locale.ROOT));
    }

    /** 注册新的可食用方块 OreDictionary 标签；返回 true 表示本次新增。 */
    public static synchronized boolean registerEdibleOre(String oreName) {
        if (oreName == null || oreName.isEmpty()) return false;
        return EDIBLE_ORES.add(oreName.toLowerCase(Locale.ROOT));
    }

    public static Set<String> temptationItems() { return Set.copyOf(TEMPTATION_ITEMS); }

    public static Set<String> edibleOres() { return Set.copyOf(EDIBLE_ORES); }
}
