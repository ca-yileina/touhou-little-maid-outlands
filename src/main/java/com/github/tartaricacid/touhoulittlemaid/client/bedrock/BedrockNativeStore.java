package com.github.tartaricacid.touhoulittlemaid.client.bedrock;

import com.github.tartaricacid.touhoulittlemaid.client.DynamicGeoStore;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 原生 Bedrock 模型的解析 + 缓存中心。
 *
 * <p>数据源与 {@code MaidGeoModel} 一致：下载包走 {@link DynamicGeoStore}（内存字节），
 * 内置包走资源管理器。但解析走 {@link BedrockNativeModel#parse}（上游算法），
 * 不再经过 SauriaLib 的 Converter/GeoBuilder。
 */
public final class BedrockNativeStore {

    private static final Logger LOG = LogManager.getLogger("TLM/BedrockNative");
    private static final Map<String, BedrockNativeModel> CACHE = new ConcurrentHashMap<>();
    private static final Set<String> BROKEN = ConcurrentHashMap.newKeySet();

    private BedrockNativeStore() {}

    /**
     * 取模型；命中缓存直接返回。优先下载包字节，其次类路径资源。
     * 解析失败返回 null（调用方使用备用模型）。
     */
    public static BedrockNativeModel get(ResourceLocation location) {
        if (location == null) return null;
        String key = location.toString();
        BedrockNativeModel cached = CACHE.get(key);
        if (cached != null) return cached;
        if (BROKEN.contains(key)) return null;

        String json = null;
        byte[] bytes = DynamicGeoStore.get().nativeBytesOf(location);
        if (bytes != null) {
            json = new String(bytes, StandardCharsets.UTF_8);
        } else {
            try {
                var res = Minecraft.getMinecraft().getResourceManager().getResource(location);
                try (var in = res.getInputStream()) {
                    json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            } catch (Exception ignored) {
            }
        }
        if (json == null) {
            BROKEN.add(key);
            return null;
        }

        try {
            BedrockNativeModel model = BedrockNativeModel.parse(json, key);
            if (!model.hasGeometry()) throw new IllegalArgumentException("模型没有可绘制面");
            CACHE.put(key, model);
            return model;
        } catch (Throwable t) {
            if (BROKEN.add(key)) {
                LOG.warn("[TLM/native] 解析失败 {}，使用备用模型: {}", key, t.toString());
            }
            return null;
        }
    }

    /** 换肤包热加载时清缓存。 */
    public static void clearDynamicCache() {
        String ns = DynamicGeoStore.NAMESPACE + ":";
        CACHE.keySet().removeIf(k -> k.startsWith(ns));
        BROKEN.removeIf(k -> k.startsWith(ns));
    }

    public static int cachedCount() {
        return CACHE.size();
    }
}
