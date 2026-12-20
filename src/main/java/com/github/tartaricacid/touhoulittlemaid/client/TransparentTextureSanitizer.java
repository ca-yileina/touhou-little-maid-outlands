package com.github.tartaricacid.touhoulittlemaid.client;

import java.awt.image.BufferedImage;

/**
 * <b>运行期透明像素 RGB 净化</b> —— 与构建期 {@code tools/tlm_image_clean.py}
 * 完全同构的 Java 实现，专供<b>下载来的第三方模型贴图</b>使用。
 *
 * <p><b>为什么需要</b>：内置 234 张贴图已在构建期由
 * {@code tools/sanitize_model_textures.py} 净化过，但用户下载的第三方包
 * 不可能在构建期处理，只能在运行期 {@link SkinTextureBinder#bind} 绑定成
 * {@code DynamicTexture} 前就地净化。两条路径算法一致，保证「内置能用、
 * 下载也能用」不会出现灵异差异。
 *
 * <p><b>根因（对照上游 26.1）</b>：上游用 {@code entityCutout} 开 alpha test，
 * alpha=0 的片元被直接丢弃；1.12.2 的 SauriaLib 只开 {@code GL_BLEND}，
 * <b>没有 alpha test</b>。上游模型贴图里 77.8% 是 alpha=0 的透明像素，
 * 其 RGB 却残留着蓝白格子、青绿色块、人物轮廓等编辑占位色。GUI 把模型
 * 缩到 ~100px 时，mipmap / 双线性过滤把 a=0 的杂色与相邻 a=255 的不透明
 * 像素平均成半透明杂色片元，blend 下就被画出来 —— 即用户截图里
 * 「帽子蓝白格子、肩膀手臂青绿色块」。
 *
 * <p><b>做法</b>：把 {@code alpha < 8} 的像素 RGB 替换成空间上最近的不透明
 * 像素颜色（多轮 4 邻域传播），扩散不到的孤立透明区用全图不透明平均色兜底。
 * <b>alpha 通道与所有不透明像素逐字节不变</b>：在上游 alpha test 下画面完全
 * 一致，在 1.12.2 blend 下 mipmap 平均出的也是邻近正常色，不再渗出杂色块。
 *
 * <p>纯 JDK 实现、无第三方依赖、单次 O(w·h·rounds)，在换肤时执行一次，
 * 不进入每帧渲染路径。
 */
public final class TransparentTextureSanitizer {

    private static final int ALPHA_THRESHOLD = 8;
    private static final int ROUNDS = 24;

    private TransparentTextureSanitizer() {}

    /**
     * @param src 任意类型的 {@link BufferedImage}（PNG 解码结果）
     * @return 新的 {@code TYPE_INT_ARGB} 图；不透明像素与 alpha 通道保持不变
     */
    public static BufferedImage sanitize(BufferedImage src) {
        if (src == null) return null;
        int w = src.getWidth();
        int h = src.getHeight();
        int n = w * h;
        int[] argb = src.getRGB(0, 0, w, h, null, 0, w);

        boolean[] opaque = new boolean[n];
        long sumR = 0, sumG = 0, sumB = 0;
        int opaqueCount = 0;
        for (int i = 0; i < n; i++) {
            int a = (argb[i] >>> 24) & 0xFF;
            if (a >= ALPHA_THRESHOLD) {
                opaque[i] = true;
                sumR += (argb[i] >> 16) & 0xFF;
                sumG += (argb[i] >> 8) & 0xFF;
                sumB += argb[i] & 0xFF;
                opaqueCount++;
            }
        }
        // 全图不透明平均色：孤立透明区的兜底（整张图都透明时用中性灰）
        int fbR = opaqueCount > 0 ? (int) (sumR / opaqueCount) : 128;
        int fbG = opaqueCount > 0 ? (int) (sumG / opaqueCount) : 128;
        int fbB = opaqueCount > 0 ? (int) (sumB / opaqueCount) : 128;
        if (opaqueCount == 0 || opaqueCount == n) {
            // 全透明：统一填兜底色；全不透明：无需任何处理
            if (opaqueCount == n) return toArgb(w, h, argb);
            for (int i = 0; i < n; i++) {
                argb[i] = (argb[i] & 0xFF000000) | (fbR << 16) | (fbG << 8) | fbB;
            }
            return toArgb(w, h, argb);
        }

        int[] accR = new int[n], accG = new int[n], accB = new int[n];
        int[] cnt = new int[n];
        boolean[] colored = new boolean[n];
        for (int i = 0; i < n; i++) {
            if (opaque[i]) {
                accR[i] = (argb[i] >> 16) & 0xFF;
                accG[i] = (argb[i] >> 8) & 0xFF;
                accB[i] = argb[i] & 0xFF;
                cnt[i] = 1;
                colored[i] = true;
            }
        }

        for (int round = 0; round < ROUNDS; round++) {
            boolean any = false;
            for (int y = 0; y < h; y++) {
                int row = y * w;
                for (int x = 0; x < w; x++) {
                    int i = row + x;
                    if (colored[i]) continue;
                    int sumR2 = 0, sumG2 = 0, sumB2 = 0, c2 = 0;
                    if (x > 0 && colored[i - 1]) {
                        sumR2 += accR[i - 1]; sumG2 += accG[i - 1]; sumB2 += accB[i - 1]; c2 += cnt[i - 1];
                    }
                    if (x + 1 < w && colored[i + 1]) {
                        sumR2 += accR[i + 1]; sumG2 += accG[i + 1]; sumB2 += accB[i + 1]; c2 += cnt[i + 1];
                    }
                    if (y > 0 && colored[i - w]) {
                        sumR2 += accR[i - w]; sumG2 += accG[i - w]; sumB2 += accB[i - w]; c2 += cnt[i - w];
                    }
                    if (y + 1 < h && colored[i + w]) {
                        sumR2 += accR[i + w]; sumG2 += accG[i + w]; sumB2 += accB[i + w]; c2 += cnt[i + w];
                    }
                    if (c2 > 0) {
                        // 暂存到累加器；本轮新着色的像素用「快照」语义，避免同轮
                        // 已更新的邻居继续传播（与 Python 版 new_acc 隔离一致）
                        accR[i] = sumR2; accG[i] = sumG2; accB[i] = sumB2; cnt[i] = c2;
                        // 用负 cnt 标记「本轮新填」，轮末统一转正，防止同轮串色
                        cnt[i] = -c2;
                        any = true;
                    }
                }
            }
            if (!any) break;
            for (int i = 0; i < n; i++) {
                if (cnt[i] < 0) { cnt[i] = -cnt[i]; colored[i] = true; }
            }
        }

        for (int i = 0; i < n; i++) {
            if (opaque[i]) continue; // 可见像素逐字节不动
            int r, g, b;
            if (colored[i] && cnt[i] > 0) {
                r = accR[i] / cnt[i]; g = accG[i] / cnt[i]; b = accB[i] / cnt[i];
            } else {
                r = fbR; g = fbG; b = fbB;
            }
            // 只替换 RGB，保留原始 alpha
            argb[i] = (argb[i] & 0xFF000000)
                    | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
        }
        return toArgb(w, h, argb);
    }

    private static int clamp(int v) { return v < 0 ? 0 : (v > 255 ? 255 : v); }

    private static BufferedImage toArgb(int w, int h, int[] argb) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        out.setRGB(0, 0, w, h, argb, 0, w);
        return out;
    }
}
