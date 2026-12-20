package com.github.tartaricacid.touhoulittlemaid.emote;

import java.util.List;
import java.util.Random;

/**
 * 女仆表情气泡的颜文字表 —— 对齐上游 {@code KaomojiData} 的五分类语义。
 *
 * <p>上游 26.1 从数据包 {@code kaomoji} 加载 core/work/idle/sleep/hurt 五组文本，
 * 并按当前活动选组：REST→sleep、IDLE/空闲任务→idle、WORK→work（含 core），
 * 受伤→hurt。1.12.2 没有对应的数据包重载机制，这里内嵌等价的默认表，
 * 让「女仆时不时冒表情」开箱即用，而不是依赖外部资源。
 *
 * <p>纯数据 + 纯函数，无 Minecraft 依赖，便于门禁逐条断言。
 */
public final class MaidKaomoji {

    public static final String CORE = "core";
    public static final String WORK = "work";
    public static final String IDLE = "idle";
    public static final String SLEEP = "sleep";
    public static final String HURT = "hurt";

    /** 通用日常表情（合并进 work / idle，对齐上游 merge() 把 core 并入两组的语义）。 */
    private static final List<String> CORE_LIST = List.of(
            "(´∀｀)", "(◕‿◕)", "(｀・ω・´)", "(=^･ω･^=)", "(￣▽￣)",
            "(*´▽｀*)", "(⁄ ⁄•⁄ω⁄•⁄ ⁄)", "(＾▽＾)", "✧*｡٩(ˊᗜˋ*)و✧*｡", "(｡◕‿◕｡)"
    );

    private static final List<String> WORK_LIST = List.of(
            "( ｀ー´)ノ", "٩(๑❛ᴗ❛๑)۶", "(ง •̀_•́)ง", "(๑•̀ㅂ•́)و✧", "(*´꒳`*)", "(∩´∀｀)∩"
    );

    private static final List<String> IDLE_LIST = List.of(
            "(￣o￣) zzZ", "(｡･ω･｡)ﾉ♡", "(´･ω･`)", "(￣ω￣)", "(〜￣△￣)〜", "( ; ω ; )"
    );

    private static final List<String> SLEEP_LIST = List.of(
            "(－ω－) zzZ", "zZ zZ (｡˘•ε•˘｡)", "(∩_∩)O zzz", "(～˘▾˘)~ zZ", "(￣o￣) Zzz…"
    );

    private static final List<String> HURT_LIST = List.of(
            "(╯°Д°)╯", "(つ﹏⊐)", "(；ω；｀)", "(>﹏<)", "(；▽；)", "(×_×;)", "(/ω＼)"
    );

    private MaidKaomoji() {}

    /**
     * 按活动取一组颜文字。活动字符串来自 {@code MaidActivity#name()}。
     * 语义对齐上游 KaomojiData.showRoutineKaomoji：
     * REST/RIDE_REST→sleep，IDLE/RIDE_IDLE 或空任务→idle，其余工作态→work。
     */
    public static List<String> forActivity(String activity) {
        if (activity == null) return routine(CORE_LIST);
        return switch (activity) {
            case "REST", "RIDE_REST" -> SLEEP_LIST;
            case "IDLE", "RIDE_IDLE" -> routine(IDLE_LIST);
            case "WORK", "RIDE_WORK" -> routine(WORK_LIST);
            default -> routine(CORE_LIST);
        };
    }

    /** 上游 merge() 语义：work / idle 组要并入 core。返回新列表，不改原始常量。 */
    private static List<String> routine(List<String> group) {
        var merged = new java.util.ArrayList<String>(group.size() + CORE_LIST.size());
        merged.addAll(group);
        merged.addAll(CORE_LIST);
        return List.copyOf(merged);
    }

    /** 受伤表情，不并入 core（对齐上游 hurt 独立组）。 */
    public static List<String> hurt() {
        return HURT_LIST;
    }

    /** 从列表随机取一条；空列表返回空串（对齐上游 getRandomEmoji 的空安全）。 */
    public static String random(List<String> list, Random rng) {
        if (list == null || list.isEmpty()) return "";
        return list.get(rng.nextInt(list.size()));
    }

    /** 门禁用：返回某组的条数，验证表非空且分类齐全。 */
    public static int size(String group) {
        return switch (group) {
            case CORE -> CORE_LIST.size();
            case WORK -> WORK_LIST.size() + CORE_LIST.size();
            case IDLE -> IDLE_LIST.size() + CORE_LIST.size();
            case SLEEP -> SLEEP_LIST.size();
            case HURT -> HURT_LIST.size();
            default -> 0;
        };
    }
}
