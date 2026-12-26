package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * <b>r45：攻击目标配置的字符串编码</b>（零 MC 依赖，JUnit 直测）。
 *
 * <p>每只女仆的「实体 id → 档位」表原来只是服务端逻辑状态 + NBT 持久化
 * （{@code EntityMaid#attackGroups}），客户端界面读不到。r45 的攻击目标配置页
 * 需要把它同步到客户端：1.12.2 里最省事、也最不容易出错的做法是塞进一个
 * {@code EntityDataManager} 的字符串槽（与工作半径的整数槽同一机制，自动同步）。
 * 这里负责「表 ⇄ 字符串」两个方向，格式 {@code id=TYPE,id=TYPE}（id 升序）。
 *
 * <p>解码必须<b>宽容</b>：字符串来自网络与旧存档，任何一段坏了都只丢那一段，
 * 绝不抛异常把渲染线程或实体加载带崩。
 */
public final class AttackGroupsCodec {

    /** 单只女仆最多配置多少种实体：防止伪造数据包塞进上万条拖慢索敌查表。 */
    public static final int MAX_ENTRIES = 64;

    /** 实体 id 允许的字符（{@code ResourceLocation} 的字符集 + 冒号）。 */
    private static final String ID_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789_.-/:";

    private AttackGroupsCodec() { }

    /** 编码：按 id 升序；空表编码为空串（数据槽的默认值）。 */
    public static String encode(Map<String, MonsterType26> groups) {
        if (groups == null || groups.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, MonsterType26> e : new TreeMap<>(groups).entrySet()) {
            if (e.getKey() == null || e.getValue() == null) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(e.getKey()).append('=').append(e.getValue().name());
        }
        return sb.toString();
    }

    /** 解码：坏片段跳过，重复 id 以靠后者为准，超过上限的部分丢弃。永不抛异常。 */
    public static Map<String, MonsterType26> decode(String text) {
        Map<String, MonsterType26> out = new LinkedHashMap<>();
        if (text == null || text.isEmpty()) return out;
        for (String part : text.split(",")) {
            if (out.size() >= MAX_ENTRIES) break;
            int eq = part.indexOf('=');
            if (eq <= 0 || eq == part.length() - 1) continue;
            String id = part.substring(0, eq).trim();
            MonsterType26 type = MonsterType26.parse(part.substring(eq + 1).trim());
            if (type != null && !id.isEmpty()) out.put(id, type);
        }
        return out;
    }

    /**
     * 规范化玩家输入的实体 id：去首尾空白、转小写；空串或含非法字符返回 {@code null}。
     * 是否真的存在这个实体由服务端对照 {@code EntityList} 再判（本类不依赖 MC）。
     */
    public static String normalizeEntityId(String raw) {
        if (raw == null) return null;
        String id = raw.trim().toLowerCase(Locale.ROOT);
        if (id.isEmpty() || id.length() > 128) return null;
        for (int i = 0; i < id.length(); i++) {
            if (ID_CHARS.indexOf(id.charAt(i)) < 0) return null;
        }
        return id;
    }
}
