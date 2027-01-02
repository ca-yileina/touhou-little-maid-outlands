package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.List;
import java.util.Locale;

/**
 * <b>全局配置的唯一事实表</b>（build 148，零 MC 依赖）。
 *
 * <p>为什么要有这张表：此前 7 个配置项散落在 {@code TouhouLittleMaid#onPreInit} 的
 * 7 次 {@code cfg.getXxx(...)} 调用里，键名、类别、默认值、注释各写一遍。
 * 想再加一个「改配置」的入口（GUI 或命令），就得把 7 组字符串<b>再抄一遍</b>——
 * 抄错一个字母，读的时候是默认值、写的时候是另一个键，表现是「改了没反应」，
 * 而且不会有任何异常。这张表把「读 / 写 / 展示 / 校验」收敛到同一份数据上，
 * 三处入口都从这里取项，物理上不可能漂移。
 *
 * <p>与 {@code AnimWeights}、{@code ReachRange26} 同样的理由放在 {@code playbook}：
 * 纯数据 + 纯函数，能在 JUnit 里逐条断言（键唯一、越界拒绝、中文布尔值），
 * 不依赖 {@code net.minecraftforge.common.config.Configuration}。
 */
public final class MaidGlobalConfigSpec {

    private MaidGlobalConfigSpec() {}

    /** 配置值类型。整数项单独保留类型，避免用浮点解析器接受 3.0 或精度丢失。 */
    public enum Kind { BOOL, INT, FLOAT, STRING_LIST }

    /**
     * 一个配置项的完整定义。
     *
     * @param key        {@code .cfg} 里的键名，<b>必须与历史版本逐字一致</b>，否则老存档的配置会失效
     * @param category   {@code .cfg} 里的类别（skin / misc / power）
     * @param kind       值类型
     * @param label      给玩家看的中文短名
     * @param comment    写进 {@code .cfg} 的注释，也是 GUI 的悬浮说明
     * @param clientSide 只影响客户端的项：多人游戏里客户端改它是有意义的；
     *                   其余项由服务端逻辑读取，客户端改了不会生效，GUI 必须如实标注
     */
    public record Entry(
            String key,
            String category,
            Kind kind,
            String label,
            String comment,
            boolean clientSide,
            boolean defaultBool,
            int defaultInt,
            float defaultFloat,
            int minInt,
            int maxInt,
            float min,
            float max,
            List<String> defaultList) {

        public static Entry bool(String key, String category, boolean def,
                                 String label, String comment, boolean clientSide) {
            return new Entry(key, category, Kind.BOOL, label, comment, clientSide,
                    def, 0, 0.0F, 0, 0, 0.0F, 0.0F, List.of());
        }

        public static Entry intRange(String key, String category, int def, int min, int max,
                                     String label, String comment, boolean clientSide) {
            return new Entry(key, category, Kind.INT, label, comment, clientSide,
                    false, def, 0.0F, min, max, 0.0F, 0.0F, List.of());
        }

        public static Entry floatRange(String key, String category, float def, float min, float max,
                                       String label, String comment, boolean clientSide) {
            return new Entry(key, category, Kind.FLOAT, label, comment, clientSide,
                    false, 0, def, 0, 0, min, max, List.of());
        }

        public static Entry list(String key, String category, List<String> def,
                                 String label, String comment, boolean clientSide) {
            return new Entry(key, category, Kind.STRING_LIST, label, comment, clientSide,
                    false, 0, 0.0F, 0, 0, 0.0F, 0.0F, List.copyOf(def));
        }

        /** 取值范围的可读描述，用于「输入不合法」时的提示。 */
        public String rangeText() {
            return switch (kind) {
                case BOOL -> "true / false（也接受 on/off、1/0、是/否）";
                case INT -> minInt + " ~ " + maxInt;
                case FLOAT -> trimFloat(min) + " ~ " + trimFloat(max);
                case STRING_LIST -> "逗号或空白分隔的字符串";
            };
        }
    }

    /**
     * 全部配置项，顺序即 GUI 中的显示顺序（build148 起 7 项，build244 补到 12 项，r45 补到 15 项，
     * r61 补到 17 项）。
     *
     * <p>键名、类别、默认值三处必须与 {@code TouhouLittleMaid#applyBool / applyFloat} 的落点
     * 完全一致，门禁脚本 {@code tools/verify_global_config.py} 会核对。
     */
    public static final List<Entry> ENTRIES = List.of(
            Entry.list("ClientPackDownloadUrls", "skin", List.of(),
                    "客户端皮肤包直链",
                    "客户端需要下载的皮肤包 ZIP 直链列表"
                            + "（对齐 26.1 ServerConfig.CLIENT_PACK_DOWNLOAD_URLS）", false),
            Entry.bool("MaidChangeModel", "skin", true,
                    "允许换肤",
                    "是否允许玩家更换女仆模型（对齐 26.1 MaidConfig.MAID_CHANGE_MODEL）", false),
            Entry.bool("AutoFetchInfo", "skin", false,
                    "自动拉取皮肤目录",
                    "启动时是否自动拉取在线 info.json 皮肤目录（离线环境默认关闭）", true),
            Entry.bool("GiveSmartSlab", "misc", true,
                    "开局赠送魂符",
                    "玩家首次加入游戏时是否给予一个魂符"
                            + "（对齐 26.1 MiscConfig.GIVE_SMART_SLAB）", false),
            Entry.bool("GivePatchouliBook", "misc", true,
                    "赠送女仆手册",
                    "安装帕秋莉手册时，玩家首次登录赠送《记忆中的幻想乡》"
                            + "（对齐大佬版 GuideBookGift 的 GIVE_PATCHOULI_BOOK）", false),
            Entry.bool("MaidGomokuOwnerLimit", "misc", true,
                    "棋局仅限主人",
                    "女仆五子棋只与主人对弈；关闭后任何人都能和女仆下棋"
                            + "（对齐大佬版同名配置，默认 true）", false),
            Entry.bool("PowerFromVanillaMobs", "power", false,
                    "敌对生物掉 P 点",
                    "敌对生物死亡是否掉落 P 点（祭坛合成消耗）。"
                            + "对齐上游：默认关闭，只有妖精必掉 P 点；开启后普通怪也有概率掉落", false),
            Entry.floatRange("PowerMobChance", "power", 0.35F, 0.0F, 1.0F,
                    "掉 P 点概率",
                    "敌对生物掉落 P 点的概率", false),
            Entry.floatRange("PowerPerMobHealth", "power", 0.8F, 0.0F, 10.0F,
                    "每点生命折算 P 点",
                    "每点最大生命折算的 P 点（0.8 时僵尸掉 16 P，与上游妖精默认值一致）", false),
            // build244：三项表情配置的表情气泡逻辑跑在服务端（MaidEmote.tick 在
            // EntityMaid 服务端 tick 中调用，读取 TouhouLittleMaid 的静态字段），
            // 必须标为服务端项 false。此前误标 true 导致多人下客户端改了只写本地、
            // 服务端不生效——与大佬版/上游的 false 语义一致。
            Entry.bool("EnableEmoji", "misc", true,
                    "女仆表情气泡",
                    "女仆是否时不时冒表情气泡（对齐 26.1 MaidConfig.ENABLE_EMOJI）", false),
            Entry.floatRange("EmojiCheckRate", "misc", 200.0F, 20.0F, 1200.0F,
                    "表情检查间隔(tick)",
                    "多久检查一次是否冒表情，越小越频繁（对齐 EMOJI_CHECK_RATE，默认 200=10 秒）", false),
            Entry.floatRange("EmojiSymbolWeight", "misc", 50.0F, 0.0F, 1000.0F,
                    "符号表情权重",
                    "符号表情相对颜文字的权重，颜文字固定 100（对齐 IMAGE_EMOJI_WEIGHT）", false),
            // r45：模型引擎开关，都是客户端渲染项（多人游戏里客户端改它才有意义）。
            // 默认值与 r43/r44 一致：控制器、位置轨道仍默认关；关键帧扩展语义默认开，
            // 是收编并发改动时留的应急回退开关。
            Entry.bool("BedrockAnimController", "model", false,
                    "动画控制器",
                    "是否启用 BEDROCK 模型的 .animation_controllers.json 状态机（标准 Bedrock 格式，"
                            + "本工程自研求值，非上游同步）。关闭时只按状态直接选片播放", true),
            Entry.bool("BedrockAnimPosition", "model", false,
                    "动画位置轨道",
                    "是否把 BEDROCK 动画的 position 关键帧写回骨骼。轴向与单位仍待真机核对，"
                            + "部分模型开启后可能整体偏移", true),
            Entry.bool("BedrockClipExtended", "model", true,
                    "关键帧扩展语义",
                    "BEDROCK 动画的关键帧 pre/post 双侧取值、片段混合权重与缩放轨道。"
                            + "关闭即回到 r43/r44 的旧行为（模型部件大小异常时可用来排查）", true),
            // r61：备份由服务端自动任务读取，必须是服务端项。间隔上限按 tick 换算后仍远低于
            // int 溢出边界；数量上限限制单只女仆占用的磁盘份数。
            Entry.intRange("MaidBackupIntervalSeconds", "misc",
                    MaidBackupPolicy.DEFAULT_INTERVAL_SECONDS,
                    MaidBackupPolicy.MIN_INTERVAL_SECONDS,
                    MaidBackupPolicy.MAX_INTERVAL_SECONDS,
                    "女仆备份间隔(秒)",
                    "已加载且有主人的女仆多久保存一次备份（5~86400 秒，默认 180 秒）", false),
            Entry.intRange("MaidBackupMaxCount", "misc",
                    MaidBackupPolicy.DEFAULT_MAX_COUNT,
                    MaidBackupPolicy.MIN_MAX_COUNT,
                    MaidBackupPolicy.MAX_MAX_COUNT,
                    "每只女仆保留备份数",
                    "每只女仆最多保留多少份备份；超出的最旧备份会被清理（1~64，默认 3）", false));

    /**
     * 一次解析的结果。
     *
     * <p>{@code value} 是<b>归一化后</b>要写进 {@code .cfg} 的文本：
     * 布尔一律 {@code "true"/"false"}，浮点去掉多余的尾零，列表用逗号连接。
     * 写回与回读都用这一个值，避免「GUI 显示 0.35000002、文件里是 0.35」。
     */
    public record Result(boolean ok, String value, String message) {

        public static Result ok(String value) {
            return new Result(true, value, null);
        }

        public static Result fail(String message) {
            return new Result(false, null, message);
        }
    }

    /** 按键名查找（大小写不敏感，容忍首尾空格）；找不到返回 {@code null}。 */
    public static Entry byKey(String key) {
        if (key == null) return null;
        String k = key.trim();
        if (k.isEmpty()) return null;
        for (Entry e : ENTRIES) {
            if (e.key().equalsIgnoreCase(k)) return e;
        }
        return null;
    }

    /**
     * 把用户输入解析成归一化文本；不合法时返回 {@code ok=false} 与能直接显示给玩家的原因。
     *
     * <p>浮点越界<b>拒绝</b>而不是 clamp：clamp 会让玩家以为「填 5 被接受」，
     * 实际值却悄悄变成 1.0，下次打开配置对不上。宁可让他重填。
     */
    public static Result parse(Entry entry, String raw) {
        String text = raw == null ? "" : raw.trim();
        return switch (entry.kind()) {
            case BOOL -> parseBool(text);
            case INT -> parseInteger(entry, text);
            case FLOAT -> parseFloat(entry, text);
            case STRING_LIST -> Result.ok(joinList(splitList(text)));
        };
    }

    private static Result parseBool(String text) {
        return switch (text.toLowerCase(Locale.ROOT)) {
            case "true", "on", "yes", "1", "是", "开" -> Result.ok("true");
            case "false", "off", "no", "0", "否", "关" -> Result.ok("false");
            default -> Result.fail("需要一个布尔值：" + "true/false、on/off、1/0、是/否");
        };
    }

    private static Result parseFloat(Entry entry, String text) {
        float v;
        try {
            v = Float.parseFloat(text);
        } catch (NumberFormatException ex) {
            return Result.fail("需要一个数字，收到 \"" + text + "\"");
        }
        if (Float.isNaN(v) || Float.isInfinite(v)) {
            return Result.fail("数值必须是有限数");
        }
        if (v < entry.min() || v > entry.max()) {
            return Result.fail(entry.label() + " 的范围是 " + entry.rangeText()
                    + "，收到 " + trimFloat(v));
        }
        return Result.ok(trimFloat(v));
    }

    private static Result parseInteger(Entry entry, String text) {
        int v;
        try {
            v = Integer.parseInt(text);
        } catch (NumberFormatException ex) {
            return Result.fail("需要一个整数，收到 \"" + text + "\"");
        }
        if (v < entry.minInt() || v > entry.maxInt()) {
            return Result.fail(entry.label() + " 的范围是 " + entry.rangeText() + "，收到 " + v);
        }
        return Result.ok(Integer.toString(v));
    }

    /**
     * 去掉浮点尾巴：{@code 0.35} 而不是 {@code 0.34999999}，
     * 整数写成 {@code 1} 而不是 {@code 1.0}（{@code .cfg} 里更好读）。
     */
    public static String trimFloat(float v) {
        if (v == Math.round(v) && Math.abs(v) < 1.0E7F) {
            return Integer.toString(Math.round(v));
        }
        return Float.toString(v);
    }

    /** 列表输入按逗号 / 分号 / 空白分隔，过滤空项。 */
    public static List<String> splitList(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        return java.util.Arrays.stream(raw.split("[,;\\s]+"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    public static String joinList(List<String> items) {
        return String.join(",", items);
    }

    /** 供命令补全与「未知键」提示使用：{@code key1, key2, ...}。 */
    public static String keyList() {
        StringBuilder sb = new StringBuilder();
        for (Entry e : ENTRIES) {
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(e.key());
        }
        return sb.toString();
    }
}
