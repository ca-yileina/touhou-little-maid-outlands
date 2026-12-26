package com.github.tartaricacid.touhoulittlemaid.client.bedrock;

import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import com.github.tartaricacid.touhoulittlemaid.client.MaidRenderState;

import static com.github.tartaricacid.touhoulittlemaid.client.MaidRenderState.cullFaceFromGl;

/**
 * <b>1.12.2 原生 Bedrock 女仆渲染器</b> —— 与上游 26.1.2
 * {@code BedrockPart.render → BedrockCubeBox/BedrockCubePerFace.compile} 同构。
 *
 * <p>逐骨骼应用 {@code translate(pivot/16) → rotationZYX(z,y,x)}，用 Tessellator
 * 直接画 {@code BedrockNativeModel.Quad}（顶点已在骨骼局部空间、UV 已按上游表展开）。
 *
 * <p>26.1.2 的 BedrockPart 在 CPU 上变换位置和法线。这里沿用同一语义，
 * 通过 1.12.2 的固定管线使用场景光源。无光照上下文保留兼容面色。
 */
public final class BedrockNativeRenderer {

    private BedrockNativeRenderer() {}

    private static final boolean thinCullBack = "1".equals(System.getenv("TLM_NATIVE_THIN_CULL"));
    // 零厚度布片的两面可引用不同 UV，甚至一侧全透明。按上游顺序提交两面，
    // 用 alpha test 舍弃透明片元。厚块仍剔除背面，避免露出内部几何。
    // 取证时 THIN_DOUBLE=0 复现旧版 FRONT，THIN_CULL=1 复现 BACK。
    private static final boolean thinDouble = !thinCullBack
            && !"0".equals(System.getenv("TLM_NATIVE_THIN_DOUBLE"));
    /** build229：真机诊断 dump 只打一次，避免刷屏。 */
    private static boolean diagPrinted = false;
    private static Tessellator batch;

    public static void render(BedrockNativeModel model, BedrockNativeModel.Anim tick) {
        if (model == null) return;
        if (tick != null) tick.apply(model);
        // build229：真机取证开关 TLM_NATIVE_DIAG=1 —— 把进入绘制时的关键 GL 状态
        // 与 modelview 矩阵打到日志。用户在真机复现错乱时开这个，一次性拿到确凿数据，
        // 避免再靠截图猜。沙箱/正常游戏默认关闭，零开销。
        if ("1".equals(System.getenv("TLM_NATIVE_DIAG")) && !diagPrinted) {
            diagPrinted = true;
            java.nio.FloatBuffer mv = BufferUtils.createFloatBuffer(16);
            GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, mv);
            StringBuilder sb = new StringBuilder("[TLM/nativeDiag] modelview=");
            for (int i = 0; i < 16; i++) {
                sb.append(String.format("%.3f", mv.get(i))).append(i == 15 ? "" : ",");
            }
            sb.append(" frontFace=").append(GL11.glGetInteger(GL11.GL_FRONT_FACE))
              .append("(CCW=").append(GL11.GL_CCW).append(")")
              .append(" lighting=").append(MaidRenderState.lit())
              .append(" cull=").append(GL11.glIsEnabled(GL11.GL_CULL_FACE))
              .append(" cullFace=").append(GL11.glGetInteger(GL11.GL_CULL_FACE_MODE))
              .append(" depthFunc=").append(GL11.glGetInteger(GL11.GL_DEPTH_FUNC))
              .append(" polyOffset=").append(GL11.glIsEnabled(GL11.GL_POLYGON_OFFSET_FILL))
              .append(" quads=").append(countQuads(model.root))
              .append(" thinQuads=").append(countThinQuads(model.root));
            System.out.println(sb);
        }
        model.updatePose();
        var quads = model.drawOrder;
        boolean hasThin = false;
        for (int i = 0; i < quads.size(); i++) {
            var node = quads.get(i);
            if (node.drawn && node.hasThin) {
                hasThin = true;
                break;
            }
        }
        if (!hasThin) {
            emitQuads(quads, true);  // true=只画厚块，纯厚块模型一次提交
            return;
        }
        emitQuads(quads, true);
        boolean wasCullOn = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        int wasCullFace = GL11.glGetInteger(GL11.GL_CULL_FACE_MODE);
        try {
            if (wasCullOn && !thinDouble) {
                GlStateManager.cullFace(thinCullBack
                        ? GlStateManager.CullFace.BACK : GlStateManager.CullFace.FRONT);
            } else if (wasCullOn) {
                GlStateManager.disableCull();
            }
            emitQuads(quads, false);
        } finally {
            if (wasCullOn && !thinDouble) GlStateManager.cullFace(cullFaceFromGl(wasCullFace));
            else if (wasCullOn) GlStateManager.enableCull();
        }
    }

    /** 一次提交一组相同剔除状态的面。可见性在求姿态时从父节点传给子节点。 */
    private static void emitQuads(java.util.List<BedrockNativeModel.Node> nodes, boolean thickOnly) {
        if (batch == null) batch = new Tessellator(32768);
        try {
            writeQuads(nodes, thickOnly, batch);
        } catch (RuntimeException | Error failure) {
            batch = null;
            throw failure;
        }
    }

    private static void writeQuads(java.util.List<BedrockNativeModel.Node> nodes, boolean thickOnly, Tessellator tess) {
        BufferBuilder buf = tess.getBuffer();
        boolean lit = MaidRenderState.lit();
        boolean started = false;
        for (int i = 0; i < nodes.size(); i++) {
            var node = nodes.get(i);
            if (!node.drawn || (!thickOnly && !node.hasThin)) continue;
            var m = node.pose;
            for (int j = 0; j < node.quads.size(); j++) {
                var q = node.quads.get(j);
                if (q.thin == thickOnly) continue;
                if (!started) {
                    buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR_NORMAL);
                    started = true;
                }
                // BedrockPart.compile 的六个方向依次为 -Y,+Y,-Z,+Z,-X,+X。
                // 非均匀缩放及旋转子骨骼使用逆转置法线矩阵。
                int col = switch (q.faceIndex) { case 0, 1 -> 1; case 2, 3 -> 2; default -> 0; };
                float sign = (q.faceIndex & 1) == 0 ? -1.0F : 1.0F;
                float nx = node.normal.getElement(0, col) * sign;
                float ny = node.normal.getElement(1, col) * sign;
                float nz = node.normal.getElement(2, col) * sign;
                if (node.scaled) {
                    double length = Math.sqrt((double) nx*nx + (double) ny*ny + (double) nz*nz);
                    if (!(length > 0) || !Double.isFinite(length)) continue;
                    nx /= length; ny /= length; nz /= length;
                }
                float baseLight = lit ? 1.0F : q.light;
                for (int vertex = 0; vertex < 4; vertex++) {
                    // 负缩放改变绕序，位置/UV/接触阴影一起反序，保持厚块剔除语义。
                    int k = node.mirrored ? 3 - vertex : vertex;
                    float c = baseLight * q.contactLight(node, k);
                    float[] v = q.v[k];
                    float x = v[0] / 16, y = v[1] / 16, z = v[2] / 16;
                    buf.pos(m.m00 * x + m.m01 * y + m.m02 * z + m.m03,
                            m.m10 * x + m.m11 * y + m.m12 * z + m.m13,
                            m.m20 * x + m.m21 * y + m.m22 * z + m.m23)
                            .tex(q.uv[k][0], q.uv[k][1])
                            .color(c, c, c, 1.0F)
                            .normal(nx, ny, nz).endVertex();
                }
            }
        }
        if (started) tess.draw();
    }

    public static void beginCutout() { MaidRenderState.beginCutout(); }

    public static void endCutout() { MaidRenderState.endCutout(); }

    /** build229：诊断用 quad 计数（仅 TLM_NATIVE_DIAG=1 时调用一次）。 */
    private static int countQuads(BedrockNativeModel.Node n) {
        int c = n.quads.size();
        for (BedrockNativeModel.Node child : n.children) c += countQuads(child);
        return c;
    }

    /** build230：诊断用薄片 quad 计数。 */
    private static int countThinQuads(BedrockNativeModel.Node n) {
        int c = 0;
        for (BedrockNativeModel.Quad q : n.quads) if (q.thin) c++;
        for (BedrockNativeModel.Node child : n.children) c += countThinQuads(child);
        return c;
    }

}
