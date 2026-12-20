// 由 tools/gen_flattening_bridge.py 扫描 TouhouLittleMaid-26.1 源码自动生成。
// 请勿手改：重新运行生成脚本即可与上游同步。
package com.github.tartaricacid.touhoulittlemaid.bridge;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 26.1 任务实现里引用的原版物品，与 1.12.2 的可用性对照。
 *
 * <p>扁平化除了改 ID，还把「metadata 子类型」拆成独立物品（如可可豆
 * 从 dye:3 变成 COCOA_BEANS），并在 1.13~1.20 陆续加入新内容。
 * 这张表把「哪些玩法会被版本差直接卡住」显式化，避免实现阶段才踩坑。
 */
public final class LegacyContentGap {

    public enum Strategy {
        /** 1.12.2 同名常量可用。 */ PASSTHROUGH,
        /** 1.12.2 存在但形状不同（metadata/类名），需垫片。 */ SHIM,
        /** 需按 1.12.2 方块/物品判定重写。 */ REWRITE,
        /** 1.12.2 没有该内容，需自制替代或降级。 */ SUBSTITUTE
    }

    public record Gap(String upstreamItem, String introducedMc, String legacy1122,
                     Strategy strategy, String note) {}

    public static final List<Gap> ALL = List.of(
        new Gap("BOW", "<=1.12.2", "Items.BOW", Strategy.PASSTHROUGH, "1.12.2 已存在同名常量"),
        new Gap("BUCKET", "<=1.12.2", "Items.BUCKET", Strategy.PASSTHROUGH, "1.12.2 已存在同名常量"),
        new Gap("COCOA_BEANS", "1.3.1", "Items.DYE (damage=3)", Strategy.SHIM, "可可豆 1.12.2 存在，但扁平化前是 dye 的 metadata 3，并非独立物品常量 —— 这正是扁平化影响的实例"),
        new Gap("COOKED_BEEF", "<=1.12.2", "Items.COOKED_BEEF", Strategy.PASSTHROUGH, "1.12.2 已存在同名常量"),
        new Gap("CROSSBOW", "1.14", "Items.BOW", Strategy.SUBSTITUTE, "弩在 1.14 加入，可降级为弓或自制弩物品"),
        new Gap("DIAMOND_SWORD", "<=1.12.2", "Items.DIAMOND_SWORD", Strategy.PASSTHROUGH, "1.12.2 已存在同名常量"),
        new Gap("FEATHER", "<=1.12.2", "Items.FEATHER", Strategy.PASSTHROUGH, "1.12.2 已存在同名常量"),
        new Gap("FISHING_ROD", "<=1.12.2", "Items.FISHING_ROD", Strategy.PASSTHROUGH, "1.12.2 已存在同名常量"),
        new Gap("GLASS_BOTTLE", "<=1.12.2", "Items.GLASS_BOTTLE", Strategy.PASSTHROUGH, "1.12.2 已存在同名常量"),
        new Gap("GOLDEN_APPLE", "<=1.12.2", "Items.GOLDEN_APPLE", Strategy.PASSTHROUGH, "1.12.2 已存在同名常量"),
        new Gap("HONEYCOMB", "1.15", "无", Strategy.SUBSTITUTE, "蜜脾是 1.15 内容"),
        new Gap("HONEY_BOTTLE", "1.15", "无", Strategy.SUBSTITUTE, "蜂蜜瓶/蜂巢是 1.15 内容，1.12.2 无对应物"),
        new Gap("IRON_HOE", "<=1.12.2", "Items.IRON_HOE", Strategy.PASSTHROUGH, "1.12.2 已存在同名常量"),
        new Gap("MELON", "<=1.12.2", "Items.MELON", Strategy.PASSTHROUGH, "1.12.2 已存在同名常量"),
        new Gap("MELON_SLICE", "<=1.12.2", "Items.MELON_SLICE", Strategy.PASSTHROUGH, "1.12.2 已存在同名常量"),
        new Gap("MILK_BUCKET", "<=1.12.2", "Items.MILK_BUCKET", Strategy.PASSTHROUGH, "1.12.2 已存在同名常量"),
        new Gap("NETHER_WART", "<=1.12.2", "Items.NETHER_WART", Strategy.PASSTHROUGH, "1.12.2 已存在同名常量"),
        new Gap("SHEARS", "<=1.12.2", "Items.SHEARS", Strategy.PASSTHROUGH, "1.12.2 已存在同名常量"),
        new Gap("SHORT_GRASS", "1.20+", "Blocks.TALLGRASS / double_plant", Strategy.REWRITE, "26.1 用短草判定，1.12.2 需改判 tallgrass/double_plant"),
        new Gap("SNOWBALL", "<=1.12.2", "Items.SNOWBALL", Strategy.PASSTHROUGH, "1.12.2 已存在同名常量"),
        new Gap("SUGAR_CANE", "<=1.12.2", "Items.SUGAR_CANE", Strategy.PASSTHROUGH, "1.12.2 已存在同名常量"),
        new Gap("TORCH", "<=1.12.2", "Items.TORCH", Strategy.PASSTHROUGH, "1.12.2 已存在同名常量"),
        new Gap("TRIDENT", "1.13", "无（可用箭/雪球投掷物替代）", Strategy.SUBSTITUTE, "三叉戟在 1.13 加入，1.12.2 需自制投掷物或整体降级为弓"),
        new Gap("WHEAT", "<=1.12.2", "Items.WHEAT", Strategy.PASSTHROUGH, "1.12.2 已存在同名常量")
    );

    public static final Map<String, Gap> BY_ITEM = ALL.stream().collect(
            Collectors.toMap(Gap::upstreamItem, Function.identity()));

    private LegacyContentGap() {}

    public static long count(Strategy s) {
        return ALL.stream().filter(g -> g.strategy() == s).count();
    }

    /** 明确被 MC 版本差卡住（需替代或重写）的条目数。 */
    public static long blockedCount() {
        return count(Strategy.SUBSTITUTE) + count(Strategy.REWRITE);
    }
}
