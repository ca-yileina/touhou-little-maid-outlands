package com.github.tartaricacid.touhoulittlemaid.client.bedrock;

import java.util.Map;
import java.util.function.Function;

/** 关键帧写回的纯逻辑；普通选片和控制器层共用同一套权重与变换规则。 */
public final class BedrockClipPlayer {
    private static final float DEG = (float) (Math.PI / 180.0);

    private BedrockClipPlayer() {}

    public static void apply(BedrockClip clips, String name, float seconds, float layerWeight,
                             Map<String, Double> vars, Function<String, ? extends AnimBone> bones,
                             boolean positionEnabled, float positionToPixels) {
        if (clips == null || bones == null || !Float.isFinite(seconds) || !Float.isFinite(layerWeight)) return;
        // r45：扩展语义关闭时片段权重恒为 1、缩放轨道不写回（r43 旧行为）；
        // 旋转 / 位置仍按层权重混合，控制器层权重照常生效
        float clipWeight = BedrockClip.isExtended() ? clips.weight(name, vars) : 1f;
        float weight = Math.max(0, Math.min(1, layerWeight)) * clipWeight;
        if (weight <= 0) return;
        for (var entry : clips.sample(name, seconds, vars, seconds).entrySet()) {
            AnimBone bone = bones.apply(entry.getKey());
            if (bone == null) continue;
            var sample = entry.getValue();
            if (sample.rotDeg != null) {
                bone.rotX(finiteOr(bone.rotX() + sample.rotDeg[0] * DEG * weight, bone.rotX()));
                bone.rotY(finiteOr(bone.rotY() + sample.rotDeg[1] * DEG * weight, bone.rotY()));
                bone.rotZ(finiteOr(bone.rotZ() + sample.rotDeg[2] * DEG * weight, bone.rotZ()));
            }
            if (sample.pos != null && positionEnabled) {
                bone.posX(finiteOr(bone.posX() + sample.pos[0] * positionToPixels * weight, bone.posX()));
                bone.posY(finiteOr(bone.posY() + sample.pos[1] * positionToPixels * weight, bone.posY()));
                bone.posZ(finiteOr(bone.posZ() + sample.pos[2] * positionToPixels * weight, bone.posZ()));
            }
            if (sample.scale != null && BedrockClip.isExtended()) {
                // 缩放从单位值 1 混合，多层相乘；零权重不会将模型压扁。
                bone.scaleX(scale(bone.scaleX(), sample.scale[0], weight));
                bone.scaleY(scale(bone.scaleY(), sample.scale[1], weight));
                bone.scaleZ(scale(bone.scaleZ(), sample.scale[2], weight));
            }
        }
    }

    private static float scale(float current, float target, float weight) {
        return finiteOr(current * (1 + (target - 1) * weight), current);
    }

    private static float finiteOr(float value, float fallback) {
        return Float.isFinite(value) ? value : fallback;
    }
}
