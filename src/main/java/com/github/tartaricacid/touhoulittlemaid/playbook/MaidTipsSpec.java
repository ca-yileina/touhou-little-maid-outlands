package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * <b>r45：准星指着女仆、手持特定物品时的操作提示映射</b>（零 MC 依赖，JUnit 直测）。
 *
 * <p>对齐 26.1 {@code MaidTipsOverlay} 的 TIPS / SPECIAL_TIPS 两张表，但只收录
 * <b>本工程真正实现</b> 的交互：每一条都对应 {@code EntityMaid#processInteract /
 * applyHeldItem} 或原版 {@code Entity#processInteract}（命名牌、拴绳）里会消费这次
 * 右键的分支。上游有、本工程没有的（剪刀拆背包、调试棒）不提示——提示一个按了
 * 没反应的操作，比不提示更糟。
 *
 * <p>键是物品注册名（{@code namespace:path}），由界面层从 {@code Item#getRegistryName()}
 * 转成字符串后查表；需要额外条件的物品（药水要可饮用、魂符要是空符）由界面层先判，
 * 不满足就传 {@code null}。
 */
public final class MaidTipsSpec {

    private static final String MOD = "touhou_little_maid:";

    /** 只在「这是自己的女仆」时提示的物品。 */
    private static final Map<String, String> OWNED_TIPS = Map.ofEntries(
            Map.entry(MOD + "kappa_compass", "overlay.touhou_little_maid.compass.tips"),
            Map.entry("minecraft:golden_apple", "overlay.touhou_little_maid.golden_apple.tips"),
            Map.entry("minecraft:potionitem", "overlay.touhou_little_maid.potion.tips"),
            Map.entry("minecraft:milk_bucket", "overlay.touhou_little_maid.milk_bucket.tips"),
            Map.entry("minecraft:glass_bottle", "overlay.touhou_little_maid.glass_bottle.tips"),
            Map.entry("minecraft:name_tag", "overlay.touhou_little_maid.name_tag.tips"),
            Map.entry("minecraft:lead", "overlay.touhou_little_maid.lead.tips"),
            Map.entry("minecraft:saddle", "overlay.touhou_little_maid.saddle.tips"),
            Map.entry(MOD + "maid_backpack_small", "overlay.touhou_little_maid.backpack.tips"),
            Map.entry(MOD + "maid_backpack_middle", "overlay.touhou_little_maid.backpack.tips"),
            Map.entry(MOD + "maid_backpack_big", "overlay.touhou_little_maid.backpack.tips"),
            Map.entry(MOD + "smart_slab_empty", "overlay.touhou_little_maid.smart_slab.tips"),
            Map.entry(MOD + "servant_bell", "overlay.touhou_little_maid.servant_bell.tips"),
            Map.entry(MOD + "red_fox_scroll", "overlay.touhou_little_maid.fox_scroll.tips"),
            Map.entry(MOD + "camera", "overlay.touhou_little_maid.camera.tips"),
            Map.entry(MOD + "favorability_tool_add", "overlay.touhou_little_maid.favorability_tool_add.tips"),
            Map.entry(MOD + "favorability_tool_reduce", "overlay.touhou_little_maid.favorability_tool_reduce.tips"),
            Map.entry(MOD + "favorability_tool_full", "overlay.touhou_little_maid.favorability_tool_full.tips"),
            Map.entry(MOD + "substitute_jizo", "overlay.touhou_little_maid.substitute_jizo.tips"));

    /** 只在「这不是自己的女仆」时提示的物品（对齐上游 NTR 工具特判）。 */
    private static final Map<String, String> UNOWNED_TIPS = Map.of(
            MOD + "owner_conversion_tool", "overlay.touhou_little_maid.ntr_item.tips");

    private MaidTipsSpec() { }

    /**
     * 查提示的语言键。
     *
     * @param owned   这是不是当前玩家的女仆（已驯服且主人一致）
     * @param itemKey 主手物品注册名；界面层判定不该提示时传 {@code null}
     * @return 语言键；没有对应提示返回 {@code null}
     */
    public static String tipKey(boolean owned, String itemKey) {
        if (itemKey == null || itemKey.isEmpty()) return null;
        return (owned ? OWNED_TIPS : UNOWNED_TIPS).get(itemKey);
    }

    /** 全部语言键（升序），供测试核对两份语言文件都不缺。 */
    public static Set<String> allTipKeys() {
        Set<String> keys = new TreeSet<>(OWNED_TIPS.values());
        keys.addAll(UNOWNED_TIPS.values());
        return keys;
    }

    /** 已映射的物品注册名（升序）。 */
    public static Set<String> allItemKeys() {
        Set<String> keys = new TreeSet<>(OWNED_TIPS.keySet());
        keys.addAll(UNOWNED_TIPS.keySet());
        return keys;
    }
}
