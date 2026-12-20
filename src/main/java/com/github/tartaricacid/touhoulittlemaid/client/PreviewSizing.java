package com.github.tartaricacid.touhoulittlemaid.client;

/** 预览缩放和视角换算，输入尺寸均为 GUI 逻辑像素。 */
final class PreviewSizing {
    private PreviewSizing() {}

    static int fit(int base, float itemScale, float entityScale, float widthPx, float topPx, int width, int height) {
        if (!Float.isFinite(itemScale) || itemScale <= 0) itemScale = 1;
        int desired = Math.max(1, (int) (base * Math.min(itemScale, 4.0F)));
        if (!(widthPx > 0 && topPx > 0)) return desired;
        float limit = Math.min(width / widthPx, height / topPx) * 16.0F / entityScale;
        return Math.clamp((int) limit, 1, desired);
    }

    // 1.12.2 同时旋转视图和头部。鼠标移到物品栏时，限制合成俯角，避免帽檐盖住脸。
    static float pitchInput(int dy) {
        return Math.clamp(dy * 0.15F, -7.0F, 7.0F);
    }
}
