package com.github.tartaricacid.touhoulittlemaid.skin;

import java.util.Locale;

/**
 * <b>皮肤包类型</b> —— 逐字对齐 26.1
 * {@code client/download/pojo/DownloadInfo.TypeEnum}。
 *
 * <p>上游 {@code getName()} 返回小写名用于 {@code type} JSON 数组里的字符串匹配；
 * 这里用 {@link #serializedName()} 保持同样语义。26.1 的 {@code getTypeByIndex}
 * 用了 {@code Mth.clamp}，属于 MC 依赖；这里改为纯 Java 的 {@link #byIndex(int)}，
 * 越界时回落到 {@link #MAID}（上游 DEFAULT 分支也是 MAID）。
 */
public enum SkinPackType {
    /** 女仆模型 / 皮肤包。 */
    MAID,
    /** 椅子模型包。 */
    CHAIR,
    /** 语音包。 */
    SOUND;

    public String serializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** 对齐上游 {@code InfoGetManager.getTypedDownloadInfoList} 的 default → MAID。 */
    public static SkinPackType fromSerialized(String value) {
        if (value == null) return MAID;
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "chair" -> CHAIR;
            case "sound" -> SOUND;
            default -> MAID;
        };
    }

    public static SkinPackType byIndex(int index) {
        if (index < 0 || index >= values().length) return MAID;
        return values()[index];
    }
}
