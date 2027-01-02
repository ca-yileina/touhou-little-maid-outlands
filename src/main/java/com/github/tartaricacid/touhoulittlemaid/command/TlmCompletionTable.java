package com.github.tartaricacid.touhoulittlemaid.command;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * <b>r45：{@code /tlm} 的 Tab 补全候选表</b>（零 MC 依赖，JUnit 直测）。
 *
 * <p>此前 {@code /tlm} 没有任何补全：本模组 71 个物品的注册名、几十个皮肤 id、
 * 语音事件键都得手打，打错一个字母就是「没找到」。这里只做「光标在第几个参数
 * → 该给哪一组候选」的纯查表；需要运行期数据的候选（物品名、皮肤 id、实体 id…）
 * 通过 {@link Sources} 由命令类提供，前缀过滤交给原版
 * {@code CommandBase#getListOfStringsMatchingLastWord}。
 *
 * <p>只做「当前参数」的候选，不预判后面的参数——原版补全协议每次只问一个词。
 */
public final class TlmCompletionTable {

    /** 一级子命令（与 {@code CommandMaidSkin#execute} 的分发分支一一对应）。 */
    public static final List<String> ROOT = List.of("altar", "attack", "backup", "config", "give", "power", "sit", "skin", "sound");
    public static final List<String> ALTAR = List.of("info", "recipes", "recipe", "test");
    public static final List<String> POWER = List.of("get", "set", "add");
    public static final List<String> SIT = List.of("on", "off");
    public static final List<String> SKIN = List.of("list", "refresh", "download", "urls", "set", "gui");
    public static final List<String> SOUND = List.of("list", "set", "play");
    public static final List<String> ATTACK = List.of("list", "set", "clear", "entity");
    public static final List<String> ATTACK_TYPES = List.of("friendly", "neutral", "hostile");
    public static final List<String> CONFIG = List.of("list", "get", "set", "reload");
    public static final List<String> BACKUP = List.of("get");
    public static final List<String> BOOLEANS = List.of("true", "false");

    /** 需要运行期数据的候选来源；由命令类实现，测试里用假数据。 */
    public interface Sources {
        List<String> itemPaths();

        List<String> modelIds();

        List<String> soundPacks();

        List<String> soundEvents();

        List<String> configKeys();

        /** 某配置项的合法取值候选；自由文本项返回空表。 */
        List<String> configValues(String key);

        List<String> entityIds();

        /** 目标女仆当前已配置的实体 id（{@code /tlm attack clear} 用）。 */
        List<String> configuredEntityIds();

        /** 祭坛配方 id（{@code /tlm altar recipe} 用）。 */
        List<String> recipeIds();
    }

    private TlmCompletionTable() { }

    /**
     * 给出光标所在参数的候选。
     *
     * @param args 不含 {@code tlm} 本身的参数；光标处的词可能是空串
     * @return 候选（未做前缀过滤）；没有可补的返回空表
     */
    public static List<String> candidates(String[] args, Sources src) {
        if (args == null || args.length == 0 || src == null) return Collections.emptyList();
        if (args.length == 1) return ROOT;
        String sub = lower(args[0]);
        switch (sub) {
            case "altar":
                if (args.length == 2) return ALTAR;
                if (args.length == 3 && "recipe".equals(lower(args[1]))) return src.recipeIds();
                return Collections.emptyList();
            case "power":
                return args.length == 2 ? POWER : Collections.emptyList();
            case "sit":
                return args.length == 2 ? SIT : Collections.emptyList();
            case "give":
                return args.length == 2 ? src.itemPaths() : Collections.emptyList();
            case "skin":
                if (args.length == 2) return SKIN;
                if (args.length == 3 && "set".equals(lower(args[1]))) return src.modelIds();
                return Collections.emptyList();
            case "sound":
                if (args.length == 2) return SOUND;
                if (args.length == 3 && "set".equals(lower(args[1]))) return src.soundPacks();
                if (args.length == 3 && "play".equals(lower(args[1]))) return src.soundEvents();
                return Collections.emptyList();
            case "attack":
                if (args.length == 2) return ATTACK;
                String op = lower(args[1]);
                if (args.length == 3 && "set".equals(op)) return src.entityIds();
                if (args.length == 3 && "clear".equals(op)) return src.configuredEntityIds();
                if (args.length == 4 && "set".equals(op)) return ATTACK_TYPES;
                return Collections.emptyList();
            case "config":
                if (args.length == 2) return CONFIG;
                boolean valued = "get".equals(lower(args[1])) || "set".equals(lower(args[1]));
                if (args.length == 3 && valued) return src.configKeys();
                if (args.length == 4 && "set".equals(lower(args[1]))) return src.configValues(args[2]);
                return Collections.emptyList();
            case "backup":
                return args.length == 2 ? BACKUP : Collections.emptyList();
            default:
                return Collections.emptyList();
        }
    }

    /** 布尔配置项的取值候选；其它类型没有固定候选。 */
    public static List<String> booleanValues() { return BOOLEANS; }

    private static String lower(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }

    /** 供测试与门禁核对：所有一级子命令都有据可查。 */
    public static List<String> allStaticWords() {
        List<String> all = new ArrayList<>(ROOT);
        all.addAll(ALTAR);
        all.addAll(POWER);
        all.addAll(SIT);
        all.addAll(SKIN);
        all.addAll(SOUND);
        all.addAll(ATTACK);
        all.addAll(ATTACK_TYPES);
        all.addAll(CONFIG);
        all.addAll(BACKUP);
        return all;
    }
}
