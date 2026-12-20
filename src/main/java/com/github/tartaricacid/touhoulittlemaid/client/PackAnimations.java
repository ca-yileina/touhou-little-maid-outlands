package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPack;
import com.google.gson.JsonParser;
import software.bernie.geckolib3.core.builder.Animation;
import software.bernie.geckolib3.resource.GeckoLibCache;
import software.bernie.geckolib3.util.json.JsonAnimationUtils;

import java.util.LinkedHashMap;
import java.util.Map;

/** 使用 SauriaLib 的 Molang 上下文，按上游清单顺序覆盖同名片段。 */
final class PackAnimations {
    private PackAnimations() {}

    static Map<String, Animation> compile(SkinPack.SkinEntry entry) {
        var clips = new LinkedHashMap<String, Animation>();
        var parser = GeckoLibCache.getInstance().parser;
        for (var source : entry.animations()) {
            try {
                var file = JsonParser.parseString(source.json()).getAsJsonObject();
                for (var clip : JsonAnimationUtils.getAnimations(file)) {
                    try {
                        var animation = JsonAnimationUtils.deserializeJsonToAnimation(clip, parser);
                        if (animation != null) clips.put(clip.getKey(), animation);
                    } catch (RuntimeException e) {
                        TouhouLittleMaid.LOGGER.warn("[TLM/gecko] 跳过动画 {} {} {}: {}",
                                entry.modelId(), source.id(), clip.getKey(), e.toString());
                    }
                }
            } catch (RuntimeException e) {
                TouhouLittleMaid.LOGGER.warn("[TLM/gecko] 跳过动画文件 {} {}: {}",
                        entry.modelId(), source.id(), e.toString());
            }
        }
        TouhouLittleMaid.LOGGER.info("[TLM/gecko] model={} files={} clips={}",
                entry.modelId(), entry.animations().size(), clips.size());
        return Map.copyOf(clips);
    }
}
