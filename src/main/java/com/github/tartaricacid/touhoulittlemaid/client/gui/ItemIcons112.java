package com.github.tartaricacid.touhoulittlemaid.client.gui;

import com.github.tartaricacid.touhoulittlemaid.playbook.MaidTaskIds;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

/**
 * <b>任务图标解析</b> —— 把 26.1 {@code IMaidTask.getIcon()} 的物品 id
 * 落到 1.12.2 真实存在的物品上。
 *
 * <p>26.1 的 21 个任务各自返回一个 {@code ItemStack} 作为图标
 * （见 {@code MaidTaskIds.Spec#iconItem}，该字段由源码扫描生成）。
 * 其中有 4 个原版物品在 1.12.2 <b>不存在</b>：{@code SHORT_GRASS}（1.20 改名）、
 * {@code HONEY_BOTTLE}（1.15）、{@code CROSSBOW}（1.14）、{@code TRIDENT}（1.13）。
 * 另有 {@code GOMOKU / EXTINGUISHER / HAKUREI_GOHEI} 三个模组自建物品——<b>v176 起
 * 它们都已真实注册</b>，图标直接指向真实物品，不再顶替（旧版弹幕任务图标显示成
 * 烈焰棒，就是因为把御币顶替成了 {@code blaze_rod}）。
 *
 * <p>处理原则：<b>能对上原物的绝不换</b>，对不上的用「语义最近且 1.12.2 一定存在」
 * 的原版物品顶替，并在 {@link #SUBSTITUTED} 里登记，方便日后补齐模组物品后替换。
 * 绝不留空图标 —— 26.1 的任务列表每行都有图标，缺一个就是视觉缺口。
 */
public final class ItemIcons112 {

    /** 26.1 物品名 → 1.12.2 注册名（含 meta，写成 {@code name:meta}）。 */
    private static final Map<String, String> MAP = new HashMap<>();

    /** 被顶替的图标（26.1 物品名 → 顶替理由），供文档与自检核对。 */
    public static final Map<String, String> SUBSTITUTED = Map.of(
            "SHORT_GRASS", "1.20 才把 tallgrass 拆成 short_grass，1.12.2 用 tallgrass:1",
            "HONEY_BOTTLE", "1.15 内容，用 glass_bottle 顶替",
            "CROSSBOW", "1.14 内容，用 bow 顶替（远程图标语义一致）",
            "TRIDENT", "1.13 内容，用 arrow 顶替");

    static {
        MAP.put("DIAMOND_SWORD", "minecraft:diamond_sword");
        MAP.put("WHEAT", "minecraft:wheat");
        MAP.put("COCOA_BEANS", "minecraft:dye:3");
        MAP.put("IRON_HOE", "minecraft:iron_hoe");
        MAP.put("SHORT_GRASS", "minecraft:tallgrass:1");
        MAP.put("MELON_SLICE", "minecraft:melon");
        MAP.put("SNOWBALL", "minecraft:snowball");
        MAP.put("SUGAR_CANE", "minecraft:reeds");
        MAP.put("COOKED_BEEF", "minecraft:cooked_beef");
        // v176：GOMOKU / EXTINGUISHER / HAKUREI_GOHEI 三个模组物品如今都已真实注册，
        // 不再用 paper / water_bucket / blaze_rod 顶替（旧版弹幕任务图标显示成烈焰棒
        // 就是这个原因）。直接指向真实物品，图标与物品一致。
        MAP.put("GOMOKU", "touhou_little_maid:gomoku");
        MAP.put("EXTINGUISHER", "touhou_little_maid:extinguisher");
        MAP.put("FISHING_ROD", "minecraft:fishing_rod");
        MAP.put("HONEY_BOTTLE", "minecraft:glass_bottle");
        MAP.put("FEATHER", "minecraft:feather");
        MAP.put("MILK_BUCKET", "minecraft:milk_bucket");
        MAP.put("SHEARS", "minecraft:shears");
        MAP.put("TORCH", "minecraft:torch");
        MAP.put("CROSSBOW", "minecraft:bow");
        MAP.put("HAKUREI_GOHEI", "touhou_little_maid:hakurei_gohei");
        MAP.put("BOW", "minecraft:bow");
        MAP.put("TRIDENT", "minecraft:arrow");
    }

    private ItemIcons112() {}

    /** 按任务 uid 取图标；未知 uid 给纸。 */
    public static ItemStack forTask(String taskUid) {
        MaidTaskIds.Spec spec = MaidTaskIds.BY_ID.get(taskUid);
        return spec == null ? new ItemStack(Items.PAPER) : resolve(spec.iconItem());
    }

    /** 按 26.1 物品名取图标；解析失败回落纸，永不返回 {@code null}（可用 {@code isEmpty()} 判断）。 */
    public static ItemStack resolve(String iconItem) {
        String mapped = MAP.getOrDefault(iconItem, "minecraft:paper");
        String[] parts = mapped.split(":");
        String id = parts.length >= 3 ? parts[0] + ":" + parts[1] : mapped;
        int meta = 0;
        if (parts.length >= 3) {
            try {
                meta = Integer.parseInt(parts[2]);
            } catch (NumberFormatException ignored) {
                meta = 0;
            }
        }
        Item item = Item.getByNameOrId(id);
        return item == null ? new ItemStack(Items.PAPER) : new ItemStack(item, 1, meta);
    }

    /** 自检用：映射表规模与被顶替数量。 */
    public static int mappedCount() { return MAP.size(); }

    public static int substitutedCount() { return SUBSTITUTED.size(); }
}
