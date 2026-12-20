package com.github.tartaricacid.touhoulittlemaid.client;

import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

import java.nio.FloatBuffer;

/** 两条绘制路径共用的 GL 状态边界。绑定本次纹理后进入，退出时恢复入口纹理。 */
public final class MaidRenderState {
    private static final boolean flatLight = "1".equals(System.getenv("TLM_NATIVE_FLAT_LIGHT"));

    private static final java.util.ArrayDeque<MaidRenderState> ACTIVE = new java.util.ArrayDeque<>();
    private boolean wasDepth, wasRescale;
    private boolean nativeModel;
    private static final boolean CHECK = "1".equals(System.getenv("TLM_CHECK_RENDER_STATE"));
    private static int verifiedGeo, verifiedNative, failures;
    private float blockLight, skyLight;
    private int matrixDepth;

    private MaidRenderState() {}

    /** 只在渲染线程调用。外层装备或预览触发嵌套渲染时各自拥有独立的快照。 */
    public static void beginCutout() { begin(true); }

    public static void beginGeo() { begin(false); }

    private static void begin(boolean nativeModel) {
        MaidRenderState state = new MaidRenderState();
        state.nativeModel = nativeModel;
        state.capture();
        ACTIVE.push(state);
        try {
            state.apply();
        } catch (RuntimeException | Error failure) {
            endCutout();
            throw failure;
        }
    }

    public static boolean lit() {
        MaidRenderState s = ACTIVE.element();
        return s.wasLighting && !(s.nativeModel && flatLight);
    }

    private boolean wasCull, wasLighting, wasTexture2D, wasAlpha, wasBlend, wasDepthMask;
    private int wasCullFace, wasAlphaFunc, wasBlendSrc, wasBlendDst;
    private int wasBlendSrcAlpha, wasBlendDstAlpha;
    private float wasAlphaRef;
    private float wasColorR = 1.0F, wasColorG = 1.0F, wasColorB = 1.0F, wasColorA = 1.0F;
    // 两条路径均采用点采样，离开时恢复绑定纹理原有的过滤参数。
    private int textureUnit, textureId;
    private int wasMinFilter, wasMagFilter;
    private boolean wasPolyOffset;
    private float wasPolyFactor, wasPolyUnits;
    private int wasFrontFace;
    private int wasDepthFunc;

    /**
     * 读 {@code GL_CURRENT_COLOR} 用的复用缓冲（build206）。
     * 与 {@code LayerMaidEquipment.MATRIX_BUF} 同理：每次 beginCutout 都
     * {@code BufferUtils.createFloatBuffer(4)} 会持续产生 DirectByteBuffer，
     * 直接内存要等 GC 才回收。渲染线程唯一，静态复用一块即可。
     */
    private static final FloatBuffer COLOR_BUF = BufferUtils.createFloatBuffer(4);

    /** 快照入口状态，退出时精确复原。 */
    private void capture() {
        wasDepth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        wasRescale = GL11.glIsEnabled(org.lwjgl.opengl.GL12.GL_RESCALE_NORMAL);
        wasCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        wasCullFace = GL11.glGetInteger(GL11.GL_CULL_FACE_MODE);
        wasLighting = GL11.glIsEnabled(GL11.GL_LIGHTING);
        wasTexture2D = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        wasAlpha = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
        wasAlphaFunc = GL11.glGetInteger(GL11.GL_ALPHA_TEST_FUNC);
        wasAlphaRef = GL11.glGetFloat(GL11.GL_ALPHA_TEST_REF);
        wasBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        wasBlendSrc = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        wasBlendDst = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        // build206：separate blending 的 alpha 分量也要快照。此前只存 RGB 两项，
        // 退出时用 blendFunc(src,dst) 复原会把 alpha 因子一并覆盖成 RGB 的值，
        // 污染后续用了 tryBlendFuncSeparate 的 GUI/半透明渲染。
        wasBlendSrcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        wasBlendDstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        wasDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        // build228：快照纹理过滤并强制 NEAREST（对齐 RenderMaidBed 真机验证设置）。
        textureUnit = GL11.glGetInteger(org.lwjgl.opengl.GL13.GL_ACTIVE_TEXTURE);
        textureId = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        wasMinFilter = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER);
        wasMagFilter = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER);
        // build229：快照真机敏感状态（polygonOffset / frontFace / depthFunc）。
        wasPolyOffset = GL11.glIsEnabled(GL11.GL_POLYGON_OFFSET_FILL);
        wasPolyFactor = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_FACTOR);
        wasPolyUnits = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_UNITS);
        wasFrontFace = GL11.glGetInteger(GL11.GL_FRONT_FACE);
        wasDepthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);

        // build206：color(1,1,1,1) 会改全局 GL_CURRENT_COLOR，退出必须复原，
        // 否则同帧后续实体的受伤闪红 / 半透明调制会被钉死成白色。
        COLOR_BUF.clear();
        GL11.glGetFloat(GL11.GL_CURRENT_COLOR, COLOR_BUF);
        // LWJGL 的 glGetFloat 不移动 position。flip() 会把 limit 设为 0。
        wasColorR = COLOR_BUF.get(0);
        wasColorG = COLOR_BUF.get(1);
        wasColorB = COLOR_BUF.get(2);
        wasColorA = COLOR_BUF.get(3);
        if (CHECK) {
            blockLight = net.minecraft.client.renderer.OpenGlHelper.lastBrightnessX;
            skyLight = net.minecraft.client.renderer.OpenGlHelper.lastBrightnessY;
            matrixDepth = GL11.glGetInteger(GL11.GL_MODELVIEW_STACK_DEPTH);
        }

    }

    private void apply() {
        GlStateManager.enableDepth();
        GlStateManager.enableRescaleNormal();
        // 上游 Gecko 使用双面 entityCutout。原生路径维持已验证的厚块剔除模式。
        if (nativeModel && !"0".equals(System.getenv("TLM_NATIVE_CULL"))) {
            GlStateManager.enableCull();
            GlStateManager.cullFace(GlStateManager.CullFace.BACK);
        } else {
            GlStateManager.disableCull();
        }
        if (!lit()) GlStateManager.disableLighting();
        GlStateManager.enableTexture2D();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.enableAlpha();
        GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1F);
        GlStateManager.disableBlend();
        GlStateManager.depthMask(true);
        // build229 真机加固：显式正向绕序与默认深度函数，消除驱动默认差异。
        // 上游顶点绕序已验证朝外（6 面叉积均为外法线），frontFace 必须是 CCW；
        // 真机若残留 GL_CW（如别的渲染器改过没恢复）会把正面全剔掉 → 缺手缺腿。
        GL11.glFrontFace(GL11.GL_CCW);
        String df = System.getenv("TLM_NATIVE_DEPTHFUNC");
        if (nativeModel && "LESS".equals(df)) {
            GL11.glDepthFunc(GL11.GL_LESS);
        } else {
            GL11.glDepthFunc(GL11.GL_LEQUAL);
        }
        // 共面的装饰层依赖稳定的深度顺序，调试开关只用于原生路径。
        String polyOff = System.getenv("TLM_NATIVE_POLYOFF");
        if (nativeModel && polyOff != null && !polyOff.isEmpty() && !"0".equals(polyOff)) {
            GlStateManager.enablePolygonOffset();
            float factor = readFloatEnv("TLM_NATIVE_POLYFACTOR", -1.0F);
            float units = readFloatEnv("TLM_NATIVE_POLYUNITS", -1.0F);
            GlStateManager.doPolygonOffset(factor, units);
        } else if (wasPolyOffset) {
            GlStateManager.disablePolygonOffset();
        }
        // build228：NEAREST 采样 Bedrock atlas，避免真机 GPU 上 LINEAR/mipmap
        // 把透明/相邻像素混进可见区造成白渗色（软渲染不复现）。
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
    }

    /** 对称复原入口前快照的全部 GL 状态，避免污染同帧后续渲染。 */
    public static void endCutout() {
        MaidRenderState frame = ACTIVE.pop();
        frame.restore();
        if (CHECK) frame.verify();
    }

    /** 仅在测试时回读驱动，核对两条路径的状态边界。 */
    private void verify() {
        MaidRenderState after = new MaidRenderState();
        after.capture();
        boolean valid = wasDepth == after.wasDepth && wasRescale == after.wasRescale
                && wasCull == after.wasCull && wasCullFace == after.wasCullFace
                && wasLighting == after.wasLighting && wasTexture2D == after.wasTexture2D
                && wasAlpha == after.wasAlpha && wasAlphaFunc == after.wasAlphaFunc && wasAlphaRef == after.wasAlphaRef
                && wasBlend == after.wasBlend && wasBlendSrc == after.wasBlendSrc && wasBlendDst == after.wasBlendDst
                && wasBlendSrcAlpha == after.wasBlendSrcAlpha && wasBlendDstAlpha == after.wasBlendDstAlpha
                && wasDepthMask == after.wasDepthMask && wasDepthFunc == after.wasDepthFunc
                && textureUnit == after.textureUnit && textureId == after.textureId
                && wasMinFilter == after.wasMinFilter && wasMagFilter == after.wasMagFilter
                && wasPolyOffset == after.wasPolyOffset && wasPolyFactor == after.wasPolyFactor
                && wasPolyUnits == after.wasPolyUnits && wasFrontFace == after.wasFrontFace
                && wasColorR == after.wasColorR && wasColorG == after.wasColorG
                && wasColorB == after.wasColorB && wasColorA == after.wasColorA
                && blockLight == after.blockLight && skyLight == after.skyLight && matrixDepth == after.matrixDepth;
        if (nativeModel) verifiedNative++; else verifiedGeo++;
        if (!valid) failures++;
        if ((!valid && failures <= 3) || (verifiedNative + verifiedGeo) % 100 == 1) {
            System.out.printf("[TLM/state] native=%d geo=%d mismatches=%d%n", verifiedNative, verifiedGeo, failures);
        }
    }

    private void restore() {
        if (wasDepth) GlStateManager.enableDepth();
        else GlStateManager.disableDepth();
        if (wasRescale) GlStateManager.enableRescaleNormal();
        else GlStateManager.disableRescaleNormal();
        // 嵌套绘制可能切换纹理。先回到原单元和原对象，再写过滤参数。
        GlStateManager.setActiveTexture(textureUnit);
        GlStateManager.bindTexture(textureId);
        // build228：纹理过滤必须精确复原，否则之后所有纹理被强制 NEAREST（全场景锯齿）。
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, wasMinFilter);
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, wasMagFilter);
        // build229：对称复原真机加固状态。frontFace/depthFunc 必须走 GL11 精确写回
        // 进入前的值（不是写死 CCW/LEQUAL），否则污染同帧后续 GUI/实体的绕序与深度。
        GlStateManager.doPolygonOffset(wasPolyFactor, wasPolyUnits);
        if (wasPolyOffset) {
            GlStateManager.enablePolygonOffset();
        } else {
            GlStateManager.disablePolygonOffset();
        }
        GL11.glFrontFace(wasFrontFace);
        GL11.glDepthFunc(wasDepthFunc);
        GlStateManager.depthMask(wasDepthMask);
        // build206：separate blend 四分量对称复原。原实现只复原 RGB 两项，
        // 且 blendFunc(src,dst) 在 GL 层会一并覆盖 alpha 因子 —— 后续用了
        // tryBlendFuncSeparate 的半透明 GUI 会被悄悄改坏。
        GlStateManager.tryBlendFuncSeparate(
                wasBlendSrc, wasBlendDst, wasBlendSrcAlpha, wasBlendDstAlpha);
        if (wasBlend) {
            GlStateManager.enableBlend();
        } else {
            GlStateManager.disableBlend();
        }
        GlStateManager.alphaFunc(wasAlphaFunc, wasAlphaRef);
        if (wasAlpha) {
            GlStateManager.enableAlpha();
        } else {
            GlStateManager.disableAlpha();
        }
        if (wasLighting) {
            GlStateManager.enableLighting();
        } else {
            GlStateManager.disableLighting();
        }
        if (wasTexture2D) GlStateManager.enableTexture2D();
        else GlStateManager.disableTexture2D();
        // build206：对称复原 beginCutout 里 color(1,1,1,1) 覆盖掉的全局颜色。
        GlStateManager.color(wasColorR, wasColorG, wasColorB, wasColorA);
        // 按 mode 精确映射（支持 GL_FRONT_AND_BACK），必须走 GlStateManager
        // 的枚举以免其内部 cullFaceMode 缓存与 GL 实际值脱节 —— 与 RenderMaidBed
        // build173 的结论一致。
        GlStateManager.cullFace(cullFaceFromGl(wasCullFace));
        if (wasCull) {
            GlStateManager.enableCull();
        } else {
            GlStateManager.disableCull();
        }
    }

    /** 把 GL_CULL_FACE_MODE 的整数值映射回 GlStateManager 枚举（对齐其缓存）。 */
    public static GlStateManager.CullFace cullFaceFromGl(int mode) {
        for (GlStateManager.CullFace f : GlStateManager.CullFace.values()) {
            if (f.mode == mode) {
                return f;
            }
        }
        return GlStateManager.CullFace.BACK;
    }

    /** build230：读取浮点型取证开关环境变量，缺省时返回默认值。 */
    private static float readFloatEnv(String key, float def) {
        String v = System.getenv(key);
        if (v == null || v.isEmpty()) return def;
        try {
            return Float.parseFloat(v);
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
