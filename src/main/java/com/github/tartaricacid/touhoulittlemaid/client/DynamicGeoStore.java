package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import net.minecraft.util.ResourceLocation;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * <b>下载模型包的几何仓库</b>（内存）。
 *
 * <p>上游用 {@code ZipResourceAccessor} 直接从 ZIP 读 {@code models/entity/*.json}；
 * 1.12.2 的 GeckoLib 只认 {@link ResourceLocation}，而下载来的包不在资源包目录里。
 * 这里把 geo JSON 的字节留在内存，映射成一个虚构的 {@code tlm_dynamic:geo/<id>.json}，
 * 由 {@link MaidGeoModel#getModel(ResourceLocation)} 覆写后直接解析，
 * 从而<b>无需重启游戏、无需把文件写进 assets</b> 就能渲染新下载的模型。
 *
 * <p>只在物理客户端加载。
 */
public final class DynamicGeoStore {

    public static final String NAMESPACE = "tlm_dynamic";

    private static final class Holder {
        static final DynamicGeoStore INSTANCE = new DynamicGeoStore();
    }

    private record Geometry(byte[] bytes, boolean bedrock, int width, int height) {}
    private final Map<String, Geometry> byPath = new ConcurrentHashMap<>();
    private final Map<String, ResourceLocation> locations = new ConcurrentHashMap<>();
    /**
     * build203：记录动态模型的 Bedrock/Gecko 类型。
     * 只有「下载的 Bedrock 包」需要 X/Z 旋转补偿；Gecko 下载包与内置模型本来就是
     * SauriaLib 语义，补偿会破坏它们（实测内置 marisa 辫子甩飞、双臂错乱）。
     */
    /** 已解析的 GeoModel 缓存，避免每帧重新解析 JSON。 */
    private final Map<String, Object> parsed = new ConcurrentHashMap<>();

    private DynamicGeoStore() {}

    public static DynamicGeoStore get() { return Holder.INSTANCE; }

    /** 兼容旧调用点：按 26.1 缺省（非 Gecko）处理。 */
    public ResourceLocation register(String modelId, byte[] geometryJson) {
        return register(modelId, geometryJson,
                com.github.tartaricacid.touhoulittlemaid.skin.SkinPack.ModelKind.BEDROCK);
    }

    /**
     * 注册一个模型的几何，返回可供 GeckoLib 使用的 {@link ResourceLocation}。
     *
     * <p>26.1 的包普遍是 format_version 1.21.0 / 带 uv_rotation / 缺面，
     * 直接喂给 GeckoLib3 会抛异常或崩渲染线程，注册时先做等价降级
     * （结构归一 + 版本号 + 删 uv_rotation + Box UV 展开 + 补贴图尺寸 + 补缺面，
     * 见 {@link GeoCompat#adapt(byte[], boolean)}）。
     */
    public ResourceLocation register(String modelId, byte[] geometryJson,
                                     com.github.tartaricacid.touhoulittlemaid.skin.SkinPack.ModelKind kind) {
        return register(modelId, geometryJson, kind, 0, 0);
    }

    /**
     * 同上，并带上贴图的真实像素尺寸。
     *
     * @param texW/texH PNG 实际宽高；{@code <=0} 表示未知，不参与校正。
     *                  用于修「包里的 texture_width/height 与贴图不符、
     *                  导致 UV 整体采到空白区」这一类通用问题。
     */
    public ResourceLocation register(String modelId, byte[] geometryJson,
                                     com.github.tartaricacid.touhoulittlemaid.skin.SkinPack.ModelKind kind,
                                     int texW, int texH) {
        String path = pathOf(modelId);
        boolean bedrock = kind != com.github.tartaricacid.touhoulittlemaid.skin.SkinPack.ModelKind.GECKO;
        byPath.put(path, new Geometry(geometryJson.clone(), bedrock, texW, texH));
        parsed.remove(path);
        return locations.computeIfAbsent(path, p -> new ResourceLocation(NAMESPACE, p));
    }

    /**
     * build203：该动态模型是否 Bedrock 来源。只有下载 Bedrock 包需要 X/Z 旋转补偿；
     * Gecko 下载包与内置模型不在本 store 里 / 不需要补偿，返回 false。
     */
    private Geometry geometry(ResourceLocation location) {
        if (location == null || !NAMESPACE.equals(location.getNamespace())) return null;
        return byPath.get(location.getPath());
    }

    public boolean isBedrock(ResourceLocation location) {
        Geometry source = geometry(location);
        return source != null && source.bedrock();
    }

    /** 仅在对应引擎首次编译时适配，互不覆盖源数据。 */
    public byte[] bytesOf(ResourceLocation location) {
        Geometry source = geometry(location);
        return source == null ? null : GeoCompat.adapt(source.bytes(), source.bedrock(), source.width(), source.height());
    }

    public byte[] nativeBytesOf(ResourceLocation location) {
        Geometry source = geometry(location);
        if (source == null || !source.bedrock()) return null;
        return GeoCompat.forNative(source.bytes(), source.width(), source.height());
    }

    public String jsonOf(ResourceLocation location) {
        byte[] data = bytesOf(location);
        return data == null ? null : new String(data, StandardCharsets.UTF_8);
    }

    public Object cached(ResourceLocation location) {
        return location == null ? null : parsed.get(location.getPath());
    }

    public void cache(ResourceLocation location, Object model) {
        if (location != null) parsed.put(location.getPath(), model);
    }

    public int size() { return byPath.size(); }

    public void clear() {
        byPath.clear();
        locations.clear();
        parsed.clear();
    }

    private static String pathOf(String modelId) {
        return "geo/" + modelId.replace("_", "__").replace(":", "_c") + ".json";
    }

    /** 启动自检用：失败只记日志，不影响渲染。 */
    public static void logSummary() {
        TouhouLittleMaid.LOGGER.info("[TLM/gecko] 运行时几何仓库: {} 个模型", get().size());
    }
}
