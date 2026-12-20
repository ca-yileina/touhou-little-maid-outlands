package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.Objects;

/**
 * 对齐 26.1 {@code entity/data/ProfileData} 的女仆外观档案。
 *
 * <p>26.1 是 {@code record ProfileData(String modelId, String soundPackId)}，
 * 默认模型 {@code touhou_little_maid:hakurei_reimu}，音效包有 75% 概率取
 * {@code littlemaid_peco}。1.12.2 用 {@code NBTTagCompound} 存同名字段即可，
 * 模型资源由 L3（SauriaLib / GeckoLib 3 ABI）消费。
 */
public record ProfileData26(String modelId, String soundPackId) {

    public static final String DEFAULT_MODEL_ID = "touhou_little_maid:hakurei_reimu";
    public static final String DEFAULT_SOUND_PACK_ID = "touhou_little_maid";
    public static final String PECO_SOUND_PACK_ID = "littlemaid_peco";
    public static final double PECO_CHANCE = 0.75;

    public ProfileData26 {
        Objects.requireNonNull(modelId, "modelId");
        Objects.requireNonNull(soundPackId, "soundPackId");
        if (modelId.isBlank() || soundPackId.isBlank())
            throw new IllegalArgumentException("modelId/soundPackId 不能为空串");
    }

    public static ProfileData26 defaults() {
        return new ProfileData26(DEFAULT_MODEL_ID, DEFAULT_SOUND_PACK_ID);
    }

    public ProfileData26 withModelId(String id) {
        return new ProfileData26(id, soundPackId);
    }

    public ProfileData26 withSoundPackId(String id) {
        return new ProfileData26(modelId, id);
    }

    /** 模型 id 的 namespace 部分，用于定位资源包。 */
    public String modelNamespace() {
        int colon = modelId.indexOf(':');
        return colon < 0 ? "touhou_little_maid" : modelId.substring(0, colon);
    }
}
