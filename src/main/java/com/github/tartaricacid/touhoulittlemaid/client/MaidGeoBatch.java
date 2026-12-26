package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.opengl.GL11;
import software.bernie.geckolib3.geo.render.built.GeoBone;
import software.bernie.geckolib3.geo.render.built.GeoCube;
import software.bernie.geckolib3.geo.render.built.GeoModel;
import software.bernie.geckolib3.geo.render.built.GeoQuad;
import software.bernie.geckolib3.geo.render.built.GeoVertex;
import software.bernie.geckolib3.util.MatrixStack;

import javax.vecmath.Matrix4f;
import javax.vecmath.Vector3f;

/**
 * SauriaLib 提供几何、动画和骨骼坐标系。一次遍历当前姿态，按光照和透明度分批。
 * 独立顶点缓冲令异常中断的帧不会破坏 Minecraft 共用的 Tessellator。
 */
final class MaidGeoBatch {
    static final int GLOW = 1;
    static final int TRANSLUCENT = 2;
    /** 任一轴缩放绝对值小于它视为「塌缩骨」（动画用 scale=0 隐藏的骨骼）。 */
    static final float COLLAPSED_SCALE = 1e-4F;
    private final Tessellator[] buffers = new Tessellator[4];
    private int pending;
    private final MatrixStack pose = new MatrixStack();
    private final Vector3f normal = new Vector3f();
    private float red, green, blue, top, maxHoriz;

    void draw(GeoModel model, float r, float g, float b, float alpha) {
        draw(model, null, 0.0F, r, g, b, alpha);
    }

    /**
     * r19：带女仆的绘制入口 —— 在遍历骨骼时补上「头看目标」与模型包围盒记录。
     *
     * <p>上游 26.1 {@code GeckoMaidEntity.codeAnimation} 每帧把
     * {@code headPitch}/{@code netHeadYaw} 叠加到 HEAD locator 骨骼（{@code Head}、
     * {@code Head2}…）的 rotationX/Y 上；本工程此前只给 BEDROCK 原生路径的动画脚本
     * 做了转头，GECKO（SauriaLib）路径的 27 个模型全程盯着正前方。这里在
     * {@code pose.rotate(bone)} 前临时把增量加到该骨骼的欧拉角上、转完立即还原，
     * 与上游改 {@code GeoBone.rotation} 的合成顺序一致，也不会把增量残留到下一帧。
     *
     * <p>同时在提交顶点时记录最高点与最大水平半径（单位：格），供 GUI 预览按模型
     * 实际尺寸缩放（r19 起 GECKO 预览也不再顶出裁剪框）。
     */
    void draw(GeoModel model, EntityMaid maid, float partialTicks, float r, float g, float b, float alpha) {
        if (model == null || model.topLevelBones == null) return;
        top = 0;
        maxHoriz = 0;
        red = r;
        green = g;
        blue = b;
        float headYaw = 0.0F;
        float headPitch = 0.0F;
        String modelId = null;
        if (maid != null) {
            headYaw = headYawRad(maid, partialTicks);
            headPitch = headPitchRad(maid, partialTicks);
            modelId = maid.getModelId();
        }
        try {
            visit(model, pose, alpha, headYaw, headPitch, this::emit);
            if (pending == 0) return;
            MaidModelBounds.recordTop(model, top);
            if (modelId != null) MaidModelBounds.recordById(modelId, top, maxHoriz);
            MaidRenderState.beginGeo();
            try {
                flush();
            } finally {
                MaidRenderState.endCutout();
            }
        } finally {
            // begin 后抛异常时丢弃未完成的缓冲，下一实体可正常开始新的一批。
            if (pending != 0) {
                for (int i = 0; i < buffers.length; i++) {
                    if ((pending & (1 << i)) != 0) buffers[i] = null;
                }
                pending = 0;
            }
        }
    }

    interface CubeSink {
        void accept(MatrixStack pose, GeoCube cube, int pass, float alpha);
    }

    static void visit(GeoModel model, MatrixStack pose, float alpha, CubeSink sink) {
        visit(model, pose, alpha, 0.0F, 0.0F, sink);
    }

    static void visit(GeoModel model, MatrixStack pose, float alpha, float headYawRad, float headPitchRad, CubeSink sink) {
        for (GeoBone bone : model.topLevelBones) {
            visitBone(bone, pose, alpha, sink, 0, headYawRad, headPitchRad);
        }
    }

    private static void visitBone(GeoBone bone, MatrixStack pose, float parentAlpha, CubeSink sink, int depth,
                                  float headYawRad, float headPitchRad) {
        if (bone == null || depth > 256) return;
        float alpha = Math.min(1, parentAlpha * bone.getAlpha());
        if (!(alpha > 0)) return;
        // r19：任一轴缩放为 0 的骨骼（动画用 scale=0 隐形的装饰件，如 winefox_magical
        // 的 witchcap3）几何全部塌缩到轴线上，画不出东西，但它的顶点会被计入
        // 「最高点」，把聊天气泡锚点顶到 150 多像素高。整棵子树一起跳过。
        if (collapsed(bone)) return;
        pose.push();
        try {
            pose.translate(bone);
            pose.moveToPivot(bone);
            boolean head = isHeadLocator(bone.getName()) && (headPitchRad != 0.0F || headYawRad != 0.0F);
            float oldRotX = 0.0F, oldRotY = 0.0F;
            if (head) {
                oldRotX = bone.getRotationX();
                oldRotY = bone.getRotationY();
                bone.setRotationX(oldRotX + headPitchRad);
                bone.setRotationY(oldRotY + headYawRad);
            }
            try {
                pose.rotate(bone);
            } finally {
                if (head) {
                    bone.setRotationX(oldRotX);
                    bone.setRotationY(oldRotY);
                }
            }
            pose.scale(bone);
            pose.moveBackFromPivot(bone);
            if (!bone.isHidden() && !bone.cubesAreHidden() && bone.childCubes != null) {
                // 上游 GeoBone.glow 属于当前骨骼，透明度则向下传递。
                boolean glow = bone.getName() != null && bone.getName().startsWith("ysmGlow");
                int pass = (glow ? GLOW : 0) | (alpha < 1 ? TRANSLUCENT : 0);
                for (GeoCube cube : bone.childCubes) {
                    if (cube == null || cube.quads == null) continue;
                    Vector3f rot = cube.rotation;
                    if (rot == null || (rot.x == 0 && rot.y == 0 && rot.z == 0)) {
                        sink.accept(pose, cube, pass, alpha);
                        continue;
                    }
                    pose.push();
                    try {
                        if (cube.pivot != null) pose.moveToPivot(cube);
                        pose.rotate(cube);
                        if (cube.pivot != null) pose.moveBackFromPivot(cube);
                        sink.accept(pose, cube, pass, alpha);
                    } finally {
                        pose.pop();
                    }
                }
            }
            if (!bone.childBonesAreHiddenToo() && bone.childBones != null) {
                for (GeoBone child : bone.childBones) {
                    visitBone(child, pose, alpha, sink, depth + 1, headYawRad, headPitchRad);
                }
            }
        } finally {
            pose.pop();
        }
    }

    /** r19：骨骼缩放是否塌缩（任一轴近似为 0）。纯函数，供门禁/单测核对。 */
    static boolean collapsed(GeoBone bone) {
        return Math.abs(bone.getScaleX()) < COLLAPSED_SCALE
                || Math.abs(bone.getScaleY()) < COLLAPSED_SCALE
                || Math.abs(bone.getScaleZ()) < COLLAPSED_SCALE;
    }

    /**
     * r19：骨骼名是否是 HEAD locator。对齐上游 {@code RawGeometryTree.stripNumSuffix} +
     * {@code GeoLocatorType.HEAD="Head"}：{@code Head} 或 {@code Head<数字>}。
     */
    static boolean isHeadLocator(String name) {
        if (name == null || !name.startsWith("Head")) return false;
        for (int i = 4; i < name.length(); i++) {
            if (!Character.isDigit(name.charAt(i))) return false;
        }
        return true;
    }

    /**
     * r19：头部偏航增量（弧度）—— 对齐上游 {@code AnimatableEntity}：
     * {@code netHeadYaw = -(头部相对躯干的偏航)}，{@code GeckoMaidEntity.codeAnimation}
     * 把 {@code toRadians(netHeadYaw)} 加到 HEAD 骨骼 rotationY。
     */
    static float headYawRad(EntityMaid maid, float partial) {
        float head = maid.prevRotationYawHead
                + MathHelper.wrapDegrees(maid.rotationYawHead - maid.prevRotationYawHead) * partial;
        float body = maid.prevRenderYawOffset
                + MathHelper.wrapDegrees(maid.renderYawOffset - maid.prevRenderYawOffset) * partial;
        return (float) Math.toRadians(-MathHelper.wrapDegrees(head - body));
    }

    /**
     * r19：头部俯仰增量（弧度）—— 上游 {@code entityModelData.headPitch = -rawHeadPitch}
     * （Minecraft 的 xRot 向下为正，骨骼取反后向上为正）。
     */
    static float headPitchRad(EntityMaid maid, float partial) {
        float pitch = maid.prevRotationPitch + (maid.rotationPitch - maid.prevRotationPitch) * partial;
        return (float) Math.toRadians(-pitch);
    }

    /**
     * r16：只跳过「缺面占位」。{@link GeoCompat} 给没声明的面补
     * {@code uv:[0,0], uv_size:[0,0]}，四角 UV 同为贴图原点，不能展开成整面纯色。
     *
     * <p>旧实现跳过所有「四角 UV 相同」的面。但作者声明的 {@code uv_size:[0,0]}
     * 面正是靠四角同点表达「整面取该像素的颜色」，上游 vendored geckolib3
     * {@code GeoMesh.Builder.addCube} 对声明的面一律设位照画。内置 {@code geckolib/geo}
     * 有 1985 个这种面被丢掉，444 个落在不透明像素上（{@code winefox_tactics} 424 个），
     * 实机就是「GECKO 模型只显示一部分」。Bedrock 来源的零尺寸面上游同样跳过，
     * 已在 {@code GeoCompat.settleFlatFaces} 里改写成占位签名，这里一并隐藏。
     *
     * <p>调用方保证四个顶点非 null。
     */
    static boolean isFillFace(GeoVertex[] v) {
        return v[0].textureU == v[2].textureU && v[0].textureV == v[2].textureV
                && v[0].textureU == 0 && v[0].textureV == 0;
    }

    private BufferBuilder buffer(int pass) {
        if (buffers[pass] == null) buffers[pass] = new Tessellator(32768);
        BufferBuilder buffer = buffers[pass].getBuffer();
        if ((pending & (1 << pass)) == 0) {
            pending |= 1 << pass;
            buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR_NORMAL);
        }
        return buffer;
    }

    private void emit(MatrixStack pose, GeoCube cube, int pass, float alpha) {
        Matrix4f m = pose.getModelMatrix();
        for (GeoQuad face : cube.quads) {
            if (face == null || face.normal == null || face.vertices == null || face.vertices.length != 4) continue;
            GeoVertex[] v = face.vertices;
            if (v[0] == null || v[1] == null || v[2] == null || v[3] == null) continue;
            if (isFillFace(v)) continue;
            normal.set(face.normal.getX(), face.normal.getY(), face.normal.getZ());
            pose.getNormalMatrix().transform(normal);
            BufferBuilder buf = buffer(pass);
            for (GeoVertex vertex : v) {
                Vector3f p = vertex.position;
                float x = m.m00 * p.x + m.m01 * p.y + m.m02 * p.z + m.m03;
                float y = m.m10 * p.x + m.m11 * p.y + m.m12 * p.z + m.m13;
                float z = m.m20 * p.x + m.m21 * p.y + m.m22 * p.z + m.m23;
                if (y > top) top = y;
                float horiz = (float) Math.sqrt(x * x + z * z);
                if (horiz > maxHoriz) maxHoriz = horiz;
                buf.pos(x, y, z)
                        .tex(vertex.textureU, vertex.textureV).color(red, green, blue, alpha)
                        .normal(normal.x, normal.y, normal.z).endVertex();
            }
        }
    }

    /** r43：纯判定——某 pass 是否需要 alpha 混合（含 pass 3 = GLOW|TRANSLUCENT）。 */
    public static boolean needsBlend(int pass) {
        return (pass & TRANSLUCENT) != 0;
    }

    private void flush() {
        float block = OpenGlHelper.lastBrightnessX;
        float sky = OpenGlHelper.lastBrightnessY;
        for (int pass = 0; pass < buffers.length; pass++) {
            // r43：pass 3 = GLOW | TRANSLUCENT，同样需要开混合并关闭深度写入，
            // 否则「发光且半透明」的骨骼不混合且会遮挡后续半透明/装备。
            if (needsBlend(pass) && (pending >> TRANSLUCENT) != 0) {
                GlStateManager.depthMask(false);
                GlStateManager.enableBlend();
                GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                        GL11.GL_ONE, GL11.GL_ZERO);
            }
            if ((pending & (1 << pass)) == 0) continue;
            boolean glow = (pass & GLOW) != 0;
            try {
                if (glow) OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240, 240);
                buffers[pass].draw();
                pending &= ~(1 << pass);
            } finally {
                if (glow) OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, block, sky);
            }
        }
    }
}
