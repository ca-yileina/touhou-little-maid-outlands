package com.github.tartaricacid.touhoulittlemaid.emote;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;

import java.util.Random;

/**
 * 女仆表情气泡管理器 —— 对齐上游 {@code ChatBubbleManager} + {@code RandomEmoji} 的核心语义。
 *
 * <p>上游用 {@code EntityData + 自定义序列化 + 网络包 + 客户端 renderer} 同步气泡对象。
 * 1.12.2 适配用一个 {@code DataParameter<String>} 编码当前气泡，格式：
 *
 * <pre>
 *   空串                     → 无气泡
 *   "T|&lt;内容&gt;|&lt;到期tick&gt;"    → T 为 K(颜文字) / S(符号表情)
 * </pre>
 *
 * <p>dataManager 自动把字符串同步到客户端，省去自定义网络包；到期判断服务端写入时就定好，
 * 客户端读到后按本地 ticksExisted 对比即可淡出，不依赖服务端再次通知。
 *
 * <p>触发语义对齐 {@code RandomEmoji.tick}：
 * <ol>
 *   <li>配置开关关闭 → 不冒；</li>
 *   <li>用 UUID 最低位错峰，避免全场女仆同一 tick 一起冒；</li>
 *   <li>每 {@code checkRate} tick 才检查一次；</li>
 *   <li>当前已有气泡 → 不叠加；</li>
 *   <li>按权重随机选「符号表情 / 颜文字」；颜文字再按当前活动分组。</li>
 * </ol>
 */
public final class MaidEmote {

    public static final String NONE = "";
    private static final char SEP = '|';
    private static final String TYPE_KAOMOJI = "K";
    private static final String TYPE_SYMBOL = "S";
    /** build178：图片表情包类型（对齐上游 EmojiChatBubbleData）。内容=贴图序号 0..19。 */
    private static final String TYPE_IMAGE = "I";
    /** 上游 maid_emoji 表情包数量（emoji_01..emoji_20）。 */
    public static final int EMOJI_COUNT = 20;

    /** 符号表情池（S 类型仍保留，兼容旧存档/配置；新表情走 I 图片类型）。 */
    private static final String[] SYMBOLS = {
            "♪", "♡", "✦", "★", "☁", "♫", "✿", "❀", "☀", "✧", "ლ", "✿❀"
    };

    private MaidEmote() {}

    /** 编码一条气泡。 */
    public static String encode(String type, String text, long expireTick) {
        return type + SEP + text + SEP + expireTick;
    }

    /** 解码：返回 {type, text, expireTick}，非法串返回 null。 */
    public static Decoded decode(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        String[] parts = raw.split("\\" + SEP, 3);
        if (parts.length != 3) return null;
        try {
            long expire = Long.parseLong(parts[2]);
            return new Decoded(parts[0], parts[1], expire);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public record Decoded(String type, String text, long expireTick) {
        public boolean isKaomoji() { return TYPE_KAOMOJI.equals(type); }
        public boolean isSymbol() { return TYPE_SYMBOL.equals(type); }
        public boolean isImage() { return TYPE_IMAGE.equals(type); }
        /** 图片表情的贴图序号，非法值回落 0。 */
        public int imageIndex() {
            try {
                int i = Integer.parseInt(text);
                return (i >= 0 && i < EMOJI_COUNT) ? i : 0;
            } catch (NumberFormatException e) {
                return 0;
            }
        }
    }

    /** 编码一条图片表情气泡（build178）。 */
    public static String encodeImage(int index, long expireTick) {
        int safe = ((index % EMOJI_COUNT) + EMOJI_COUNT) % EMOJI_COUNT;
        return encode(TYPE_IMAGE, Integer.toString(safe), expireTick);
    }

    /**
     * 每 tick 调用（服务端）。对齐上游 RandomEmoji.tick + ChatBubbleManager.tick。
     *
     * @param enable      配置开关（TouhouLittleMaid.ENABLE_EMOTE）
     * @param checkRate   检查间隔 tick（TouhouLittleMaid.EMOJI_CHECK_RATE）
     * @param symbolWeight 符号表情权重，其余给颜文字（对齐 IMAGE_EMOJI_WEIGHT）
     */
    public static void tick(EntityMaid maid, boolean enable, int checkRate, int symbolWeight) {
        if (!enable || maid.world == null || maid.world.isRemote) return;
        if (checkRate <= 0) checkRate = 1;

        // 已过期的气泡：清掉，给下一条腾位置（对齐 ChatBubbleDataCollection.update 移除过期项）
        String current = maid.getEmote();
        Decoded decoded = decode(current);
        if (decoded != null && maid.ticksExisted >= decoded.expireTick()) {
            maid.setEmote(NONE);
            current = NONE;
            decoded = null;
        }
        // 当前有气泡 → 不叠加（对齐 RandomEmoji 的 !empty 判断）
        if (decoded != null) return;

        // UUID 最低位错峰：不同女仆在不同 tick 检查，避免整齐划一地一起冒。
        long offset = Math.abs(maid.getUniqueID().getLeastSignificantBits()) % checkRate;
        if ((maid.ticksExisted + offset) % checkRate != 0) return;

        Random rng = maid.getRNG();
        int kaomojiWeight = 100;
        int total = Math.max(1, symbolWeight) + kaomojiWeight;
        int roll = rng.nextInt(total);
        int duration = 15 * 20; // 上游 DEFAULT_EXIST_TICK = 15 秒

        if (roll < Math.max(1, symbolWeight)) {
            // build178：对齐上游 EmojiChatBubbleData.create() —— imageWeight 命中时
            // 冒一张随机表情包图片（上游从 maid_emoji/ 随机取，本工程 20 张），
            // 不再是 Unicode 符号占位。SYMBOLS 仍保留供旧配置/自检兼容。
            int idx = rng.nextInt(EMOJI_COUNT);
            maid.setEmote(encodeImage(idx, maid.ticksExisted + duration));
        } else {
            String activity = maid.brain().activity().name();
            String kaomoji = MaidKaomoji.random(MaidKaomoji.forActivity(activity), rng);
            if (kaomoji.isEmpty()) return;
            maid.setEmote(encode(TYPE_KAOMOJI, kaomoji, maid.ticksExisted + duration));
        }
    }

    /**
     * 受伤冒痛表情 —— 对齐上游 RandomEmoji.addHurtChatText（MaidDamageEvent → showHurtKaomoji）。
     * 只在当前无气泡且冷却结束时触发，避免连续掉血刷屏。
     */
    public static void onHurt(EntityMaid maid, boolean enable) {
        if (!enable || maid.world == null || maid.world.isRemote) return;
        Decoded decoded = decode(maid.getEmote());
        if (decoded != null && maid.ticksExisted < decoded.expireTick()) return;
        Random rng = maid.getRNG();
        String kaomoji = MaidKaomoji.random(MaidKaomoji.hurt(), rng);
        if (kaomoji.isEmpty()) return;
        maid.setEmote(encode(TYPE_KAOMOJI, kaomoji, maid.ticksExisted + 4 * 20));
    }
}
