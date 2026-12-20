package com.github.tartaricacid.touhoulittlemaid.sound;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * <b>语音包目录（零 MC 依赖，单一数据来源）</b> —— 对齐 26.1
 * {@code client/sound/CustomSoundLoader.CACHE} 与 {@code SoundPackInfo}。
 *
 * <p>上游的语音包选择界面（{@code MaidSoundPackGui}）右侧列表来自
 * {@code CustomSoundLoader.getSoundCache(packId).buffers().keySet()}，
 * 也就是「这个包实际带 ogg 的事件」，而不是全事件表。1.12.2 的
 * {@code sounds.json} 是静态的，所以这里把同一份事实以常量表落地，
 * 并由 {@code tools/verify_v31.py} 逐项与 {@code sounds.json} 核对，
 * 防止改了资源忘了改表。
 *
 * <p><b>为什么单独抽一个类</b>：v31 之前 {@code CommandMaidSkin} 里硬编码了
 * 2 个包和 16 个事件，{@link MaidSounds} 里又有一份事件键常量，两处漂移时
 * 命令能列出、GUI 点了却没声音。现在命令、GUI、声音解析、校验脚本全部
 * 指向这里，任何一处改动都只有这一个来源。
 *
 * <p>本类不 import 任何 {@code net.minecraft} 类，可在无 MC 依赖的环境里
 * 直接 {@code javac} 编译并跑自测。
 */
public final class MaidSoundCatalog {

    // ---- 模式音（mode）----
    public static final String MODE_IDLE = "maid.mode.idle";
    public static final String MODE_ATTACK = "maid.mode.attack";
    public static final String MODE_RANGE_ATTACK = "maid.mode.range_attack";
    public static final String MODE_DANMAKU_ATTACK = "maid.mode.danmaku_attack";
    public static final String MODE_FARM = "maid.mode.farm";
    public static final String MODE_FEED = "maid.mode.feed";
    public static final String MODE_SHEARS = "maid.mode.shears";
    public static final String MODE_MILK = "maid.mode.milk";
    public static final String MODE_TORCH = "maid.mode.torch";
    public static final String MODE_FEED_ANIMAL = "maid.mode.feed_animal";
    public static final String MODE_EXTINGUISHING = "maid.mode.extinguishing";
    public static final String MODE_SNOW = "maid.mode.snow";
    public static final String MODE_BREAK = "maid.mode.break";
    public static final String MODE_FURNACE = "maid.mode.furnace";
    public static final String MODE_BREWING = "maid.mode.brewing";

    // ---- AI 反馈音（ai）----
    public static final String AI_FIND_TARGET = "maid.ai.find_target";
    public static final String AI_HURT = "maid.ai.hurt";
    public static final String AI_HURT_FIRE = "maid.ai.hurt_fire";
    public static final String AI_HURT_PLAYER = "maid.ai.hurt_player";
    public static final String AI_TAMED = "maid.ai.tamed";
    public static final String AI_ITEM_GET = "maid.ai.item_get";
    public static final String AI_DEATH = "maid.ai.death";
    public static final String AI_GAME_WIN = "maid.ai.game_win";
    public static final String AI_GAME_LOST = "maid.ai.game_lost";

    // ---- 环境音（environment）----
    public static final String ENV_HOT = "maid.environment.hot";
    public static final String ENV_COLD = "maid.environment.cold";
    public static final String ENV_RAIN = "maid.environment.rain";
    public static final String ENV_SNOW = "maid.environment.snow";
    public static final String ENV_MORNING = "maid.environment.morning";
    public static final String ENV_NIGHT = "maid.environment.night";

    /**
     * {@code sounds.json} 里的<b>全部基础事件键</b>（30 个静音占位）。
     * 与 {@link MaidSounds} 的常量一一对应，校验脚本会核对两边不漂移。
     */
    public static final List<String> ALL_EVENTS = List.of(
            MODE_IDLE, MODE_ATTACK, MODE_RANGE_ATTACK, MODE_DANMAKU_ATTACK,
            MODE_FARM, MODE_FEED, MODE_SHEARS, MODE_MILK, MODE_TORCH,
            MODE_FEED_ANIMAL, MODE_EXTINGUISHING, MODE_SNOW, MODE_BREAK,
            MODE_FURNACE, MODE_BREWING,
            AI_FIND_TARGET, AI_HURT, AI_HURT_FIRE, AI_HURT_PLAYER, AI_TAMED,
            AI_ITEM_GET, AI_DEATH, AI_GAME_WIN, AI_GAME_LOST,
            ENV_HOT, ENV_COLD, ENV_RAIN, ENV_SNOW, ENV_MORNING, ENV_NIGHT);

    /**
     * r18：是否是环境音事件（{@code maid.mode.*}）。环境音在 {@code tickAmbientSound}
     * 里已经用「100/freq 拉长播放间隔」体现频率；其余交互语音（受伤/死亡/驯服/拾取…）
     * 走 {@link #passesFrequency} 的概率抑制 —— 对齐上游 {@code MaidSoundFreqEvent}。
     */
    public static boolean isAmbientEvent(String baseKey) {
        return baseKey != null && baseKey.startsWith("maid.mode.");
    }

    /**
     * r18：对齐上游 {@code MaidSoundFreqEvent.onPlaySoundEvent} 的概率抑制。
     * {@code soundFreq} 取 0..100：100% 必播、0% 不放，其余 {@code roll ∈ [0,1)} 落在
     * {@code [0, freq/100)} 才播放（上游：{@code Math.random() > freq} 丢弃）。
     */
    public static boolean passesFrequency(int soundFreq, float roll) {
        if (soundFreq >= 100) return true;
        if (soundFreq <= 0) return false;
        return roll * 100.0F < soundFreq;
    }

    /**
     * 命令 {@code /tlm sound play} 的试听事件表。
     *
     * <p>刻意与 v31 之前 {@code CommandMaidSkin} 里的列表<b>逐项、逐序一致</b>：
     * {@code /tlm sound play <序号>} 是已有调试入口，插入新项会让老序号错位。
     * 表中部分事件在默认包里其实是静音占位（{@code range_attack / farm / torch /
     * furnace / hurt_fire}），这是上游资源本身的覆盖差异，不是缺陷；
     * {@code GuiMaidSoundPack} 会改用 {@link #eventsFor(String)} 按包显示真实覆盖。
     */
    public static final List<String> SAMPLE_EVENTS = List.of(
            MODE_IDLE, MODE_ATTACK, MODE_RANGE_ATTACK, MODE_FARM, MODE_FEED,
            MODE_TORCH, MODE_FURNACE,
            AI_FIND_TARGET, AI_HURT, AI_HURT_FIRE,
            AI_TAMED, AI_ITEM_GET, AI_DEATH,
            ENV_MORNING, ENV_NIGHT);

    /** 内置语音包 id，顺序即 {@code /tlm sound set <序号>} 的序号。 */
    public static final List<String> PACKS = List.of(
            "touhou_little_maid", "littlemaid_peco");

    /** 上游内置默认语音包 id（{@code tlm_custom_pack/touhou_little_maid-1.0.0}）。 */
    public static final String DEFAULT_PACK = "touhou_little_maid";

    /**
     * 每个语音包在 {@code sounds.json} 里<b>真实存在</b>的事件键。
     * 键的拼法见 {@link MaidSounds#resolve(String, String)}：{@code baseKey + "." + packId}。
     * 数据与 {@code tools/port_sound_pack.py} 的产物一致，由 {@code tools/verify_v31.py} 校验。
     */
    private static final Map<String, List<String>> COVERAGE = Map.of(
            "touhou_little_maid", List.of(
                    MODE_IDLE, MODE_ATTACK, MODE_FEED,
                    AI_FIND_TARGET, AI_HURT, AI_HURT_PLAYER, AI_TAMED,
                    AI_ITEM_GET, AI_DEATH, ENV_MORNING, ENV_NIGHT),
            "littlemaid_peco", List.of(
                    MODE_IDLE, MODE_ATTACK, MODE_RANGE_ATTACK, MODE_FARM,
                    MODE_FEED, MODE_TORCH, MODE_FURNACE,
                    AI_FIND_TARGET, AI_HURT, AI_HURT_FIRE, AI_TAMED,
                    AI_ITEM_GET, AI_DEATH, ENV_MORNING, ENV_NIGHT));

    private static final Map<String, String> PACK_NAMES = Map.of(
            "touhou_little_maid", "车万女仆（默认）",
            "littlemaid_peco", "小女仆 Peco");

    private static final Map<String, String> PACK_DESC = Map.of(
            "touhou_little_maid", "上游内置包：11 个事件，39 段 idle 语音",
            "littlemaid_peco", "Peco 配音包：15 个事件，78 段 idle 语音");

    /**
     * 声音包卡片的展示元数据（v90）——逐项对齐上游 26.1 各资源包里的
     * {@code maid_sound.json}：版本、作者、日期。
     * 上游 {@code SoundPackButton} 会把这三项画在包名下方，本工程照此复刻。
     *
     * <p>注意：这里曾用 {@code tlm_custom_pack/星号/maid_sound.json} 的 glob 写法，
     * 但 Javadoc 中的「斜杠+星号+斜杠」会提前闭合块注释，导致整段中文变成裸代码
     * 触发编译错误，故改用中文「星号」代替路径通配符。
     */
    private static final Map<String, String> PACK_VERSION = Map.of(
            "touhou_little_maid", "1.0.0",
            "littlemaid_peco", "1.0.0");

    private static final Map<String, String> PACK_AUTHORS = Map.of(
            "touhou_little_maid", "Amitaro",
            "littlemaid_peco", "秋野かえで (CV), Tamemaru");

    private static final Map<String, String> PACK_DATE = Map.of(
            "touhou_little_maid", "2020-03-14",
            "littlemaid_peco", "2023-11-23");

    /**
     * 每个包、每个事件在 {@code sounds.json} 里挂了多少段 ogg（上游
     * {@code SoundElementButton} 右侧的「39♫」就是它）。数据与
     * {@code tools/verify_v31.py} 校验的资源表一致；缺项返回 0。
     */
    private static final Map<String, Map<String, Integer>> SAMPLE_COUNTS = Map.of(
            "touhou_little_maid", Map.ofEntries(
                    Map.entry(MODE_IDLE, 39), Map.entry(MODE_ATTACK, 7),
                    Map.entry(MODE_FEED, 7),
                    Map.entry(AI_FIND_TARGET, 3), Map.entry(AI_HURT, 9),
                    Map.entry(AI_HURT_PLAYER, 7), Map.entry(AI_TAMED, 5),
                    Map.entry(AI_ITEM_GET, 1), Map.entry(AI_DEATH, 2),
                    Map.entry(ENV_MORNING, 8), Map.entry(ENV_NIGHT, 2)),
            "littlemaid_peco", Map.ofEntries(
                    Map.entry(MODE_IDLE, 78), Map.entry(MODE_ATTACK, 14),
                    Map.entry(MODE_RANGE_ATTACK, 29), Map.entry(MODE_FARM, 6),
                    Map.entry(MODE_FEED, 15), Map.entry(MODE_TORCH, 28),
                    Map.entry(MODE_FURNACE, 23),
                    Map.entry(AI_FIND_TARGET, 18), Map.entry(AI_HURT, 13),
                    Map.entry(AI_HURT_FIRE, 12), Map.entry(AI_TAMED, 15),
                    Map.entry(AI_ITEM_GET, 15), Map.entry(AI_DEATH, 25),
                    Map.entry(ENV_MORNING, 23), Map.entry(ENV_NIGHT, 18)));

    private static final Map<String, String> EVENT_LABELS = eventLabels();

    /** 语音包 id 允许的字符集：与上游资源目录名一致，防止伪造出奇怪路径。 */
    private static final Pattern PACK_ID = Pattern.compile("[a-z0-9_.-]{1,64}");

    private MaidSoundCatalog() {}

    /** 服务端 / 客户端共用的语音包 id 合法性检查（不校验包是否真的存在）。 */
    public static boolean isValidPackId(String packId) {
        return packId != null && PACK_ID.matcher(packId).matches();
    }

    /** 是否是本工程随包附带、确定能出声的语音包。 */
    public static boolean isKnownPack(String packId) {
        return COVERAGE.containsKey(packId);
    }

    public static String defaultPack() { return DEFAULT_PACK; }

    public static List<String> packs() { return PACKS; }

    public static String packAt(int index) {
        return index >= 0 && index < PACKS.size() ? PACKS.get(index) : DEFAULT_PACK;
    }

    public static int indexOfPack(String packId) { return PACKS.indexOf(packId); }

    /** 该包真实可播放的事件键；未知包返回空表（GUI 会提示「无可用事件」）。 */
    public static List<String> eventsFor(String packId) {
        List<String> events = COVERAGE.get(packId);
        return events == null ? List.of() : events;
    }

    /** 该包覆盖的事件数，用于列表标题。 */
    public static int coverageCount(String packId) { return eventsFor(packId).size(); }

    /** 该事件在这个包里是否有 ogg；没有就静音，GUI 不提供试听按钮。 */
    public static boolean hasEvent(String packId, String baseKey) {
        return eventsFor(packId).contains(baseKey);
    }

    public static String packName(String packId) {
        return PACK_NAMES.getOrDefault(packId, packId == null ? "" : packId);
    }

    public static String packDescription(String packId) {
        return PACK_DESC.getOrDefault(packId, "自定义语音包（需自行提供 sounds.json 条目）");
    }

    /** 声音包版本号（卡片上青色带下划线的 {@code v1.0.0}）。 */
    public static String packVersion(String packId) {
        return PACK_VERSION.getOrDefault(packId, "");
    }

    /** 声音包作者（卡片上黄色的「作者」行）。 */
    public static String packAuthors(String packId) {
        return PACK_AUTHORS.getOrDefault(packId, "");
    }

    /** 声音包日期（卡片上绿色的「日期」行）。 */
    public static String packDate(String packId) {
        return PACK_DATE.getOrDefault(packId, "");
    }

    /** 该包该事件挂了多少段 ogg；用于事件行右侧的「N♫」。没有则返回 0。 */
    public static int sampleCount(String packId, String baseKey) {
        Map<String, Integer> perEvent = SAMPLE_COUNTS.get(packId);
        return perEvent == null ? 0 : perEvent.getOrDefault(baseKey, 0);
    }

    /**
     * 事件键的中文短名；未知键原样返回，不抛异常。
     * 命名与 {@code lang/zh_cn.lang} 的 {@code gui.touhou_little_maid.sound.*} 键风格一致。
     */
    public static String eventLabel(String baseKey) {
        return EVENT_LABELS.getOrDefault(baseKey, baseKey == null ? "" : baseKey);
    }

    private static Map<String, String> eventLabels() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put(MODE_IDLE, "待机");
        m.put(MODE_ATTACK, "攻击模式");
        m.put(MODE_RANGE_ATTACK, "远程攻击模式");
        m.put(MODE_DANMAKU_ATTACK, "弹幕攻击模式");
        m.put(MODE_FARM, "耕作模式");
        m.put(MODE_FEED, "喂食模式");
        m.put(MODE_SHEARS, "剪毛模式");
        m.put(MODE_MILK, "挤奶模式");
        m.put(MODE_TORCH, "插火把模式");
        m.put(MODE_FEED_ANIMAL, "喂动物模式");
        m.put(MODE_EXTINGUISHING, "灭火模式");
        m.put(MODE_SNOW, "扫雪模式");
        m.put(MODE_BREAK, "破坏模式");
        m.put(MODE_FURNACE, "熔炉模式");
        m.put(MODE_BREWING, "酿造模式");
        m.put(AI_FIND_TARGET, "发现目标");
        m.put(AI_HURT, "受伤");
        m.put(AI_HURT_FIRE, "被火烧");
        m.put(AI_HURT_PLAYER, "被玩家攻击");
        m.put(AI_TAMED, "被驯服");
        m.put(AI_ITEM_GET, "拾取物品");
        m.put(AI_DEATH, "死亡");
        m.put(AI_GAME_WIN, "小游戏获胜");
        m.put(AI_GAME_LOST, "小游戏失败");
        m.put(ENV_HOT, "炎热");
        m.put(ENV_COLD, "寒冷");
        m.put(ENV_RAIN, "下雨");
        m.put(ENV_SNOW, "下雪");
        m.put(ENV_MORNING, "早晨");
        m.put(ENV_NIGHT, "夜晚");
        return Map.copyOf(m);
    }
}
