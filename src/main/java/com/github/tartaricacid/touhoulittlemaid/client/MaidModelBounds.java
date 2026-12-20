package com.github.tartaricacid.touhoulittlemaid.client;

import software.bernie.geckolib3.geo.render.built.GeoModel;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/** 在提交顶点时记录实际高度，避免把旋转轴当成方块原点。仅由渲染线程访问。 */
public final class MaidModelBounds {
    private static final Map<GeoModel, Float> TOP_CACHE = new WeakHashMap<>();
    private static final float FALLBACK_TOP = 44.0F;

    /** r19：按 modelId 记录 GECKO 模型的显示包围盒（像素）：最高点与水平旋转直径。 */
    private record Bounds(float topPx, float turnWidthPx) {}
    private static final Map<String, Bounds> BY_ID = new HashMap<>();

    private MaidModelBounds() {}

    static void recordTop(GeoModel model, float topBlocks) {
        float pixels = topBlocks * 16;
        if (pixels > 1 && Float.isFinite(pixels)) TOP_CACHE.put(model, pixels);
        else TOP_CACHE.remove(model);
    }

    public static float topPx(GeoModel model) {
        return TOP_CACHE.getOrDefault(model, FALLBACK_TOP);
    }

    /** r19：GECKO 路径（SauriaLib）提交顶点时记录显示包围盒，供 GUI 预览适配。 */
    static void recordById(String modelId, float topBlocks, float maxHorizBlocks) {
        if (modelId == null) return;
        float topPx = topBlocks * 16.0F;
        float turnWidthPx = maxHorizBlocks * 32.0F; // 半径 -> 直径
        if (!(topPx > 1.0F) || !Float.isFinite(topPx) || !(turnWidthPx > 0.0F) || !Float.isFinite(turnWidthPx)) return;
        BY_ID.put(modelId, new Bounds(topPx, turnWidthPx));
    }

    public static float topPx(String modelId, float fallback) {
        Bounds b = modelId == null ? null : BY_ID.get(modelId);
        return b == null ? fallback : b.topPx();
    }

    /** 以脚底为旋转轴的预览直径（像素）；还没渲染过该模型时为 0（不参与适配）。 */
    public static float turnWidthPx(String modelId) {
        Bounds b = modelId == null ? null : BY_ID.get(modelId);
        return b == null ? 0.0F : b.turnWidthPx();
    }
}
