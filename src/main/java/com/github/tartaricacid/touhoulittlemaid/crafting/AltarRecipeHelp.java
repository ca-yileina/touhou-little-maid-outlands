package com.github.tartaricacid.touhoulittlemaid.crafting;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * <b>祭坛配方查询的纯数据层</b>（零 Minecraft 依赖，JUnit 直接可测）。
 *
 * <p>命令侧只负责把 {@link AltarRecipes.Ing#fallbacks()} 解析成 1.12.2 本地化物品名，
 * 过滤、分页与行排版都在这里，避免命令类里堆字符串处理逻辑。
 */
public final class AltarRecipeHelp {

    /** 每页列出的配方条数。 */
    public static final int PAGE_SIZE = 10;

    private AltarRecipeHelp() {}

    /** 按配方 id 或产物 id 做大小写无关的子串匹配；空查询返回全部。 */
    public static boolean matches(AltarRecipes.Entry entry, String query) {
        if (query == null || query.isEmpty()) return true;
        String q = query.toLowerCase(Locale.ROOT);
        return entry.id().toLowerCase(Locale.ROOT).contains(q)
                || entry.resultId().toLowerCase(Locale.ROOT).contains(q);
    }

    /** 过滤并按 id 排序，保证 /tlm altar recipes 的输出稳定。 */
    public static List<AltarRecipes.Entry> search(List<AltarRecipes.Entry> all, String query) {
        List<AltarRecipes.Entry> out = new ArrayList<>();
        for (AltarRecipes.Entry entry : all) {
            if (matches(entry, query)) out.add(entry);
        }
        out.sort(Comparator.comparing(AltarRecipes.Entry::id));
        return out;
    }

    public static int pageCount(int total) {
        return Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    /** 页码从 1 开始；超出范围时钳到最后一页，负数钳到第一页。 */
    public static List<AltarRecipes.Entry> page(List<AltarRecipes.Entry> entries, int page) {
        if (entries.isEmpty()) return List.of();
        int pages = pageCount(entries.size());
        int index = Math.max(1, Math.min(pages, page)) - 1;
        int from = index * PAGE_SIZE;
        return entries.subList(from, Math.min(from + PAGE_SIZE, entries.size()));
    }

    /** 一行摘要：id / 产物 / P 点消耗。 */
    public static String summary(AltarRecipes.Entry entry, String resultName) {
        return String.format("[%s] %s (P: %.2f)", entry.id(), resultName, entry.power());
    }

    /** 配方详情：产物、P 点消耗与 1.12.2 可读材料清单。 */
    public static List<String> detail(AltarRecipes.Entry entry, String resultName,
                                      List<String> ingredientNames) {
        List<String> out = new ArrayList<>();
        out.add(String.format("[TLM] 祭坛配方 %s", entry.id()));
        out.add(String.format("  产物：%s", resultName));
        out.add(String.format("  消耗 P 点：%.2f", entry.power()));
        out.add("  材料：" + String.join("、", ingredientNames));
        return out;
    }

    /** 1.12.2 的 ItemStack 显示名有颜色码，命令输出前统一剥掉。 */
    public static String stripFormatting(String text) {
        return text == null ? "" : text.replaceAll("§.", "");
    }
}
