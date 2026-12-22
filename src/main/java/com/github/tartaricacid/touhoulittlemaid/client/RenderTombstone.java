package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityTombstone;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.fml.client.registry.IRenderFactory;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

/**
 * <b>女仆墓碑渲染器</b>（对齐 26.1 {@code EntityTombstoneRenderer}）。
 *
 * <p>模型是 Bedrock 1.12 几何，由 {@code tools/compile_bedrock_quads.py}
 * 按上游 {@code scale(-1,-1,1); translate(0,-1.501,0)} 姿态编译到
 * {@code models/bedrock_entity/tombstone.json}，贴图按维度选择
 * {@code textures/bedrock/entity/tombstone/tombstone_*.png}。
 *
 * <p>名字标签：金 + 下划线「在此长眠」位于 y=1.6，女仆显示名位于 y=1.85，
 * 64 格内可见（与上游一致）。
 */
public class RenderTombstone extends Render<EntityTombstone> {

    private static final ResourceLocation OVERWORLD =
            new ResourceLocation("touhou_little_maid", "textures/bedrock/entity/tombstone/tombstone_overworld.png");
    private static final ResourceLocation NETHER =
            new ResourceLocation("touhou_little_maid", "textures/bedrock/entity/tombstone/tombstone_the_nether.png");
    private static final ResourceLocation END =
            new ResourceLocation("touhou_little_maid", "textures/bedrock/entity/tombstone/tombstone_the_end.png");
    private static final ResourceLocation TWILIGHT =
            new ResourceLocation("touhou_little_maid", "textures/bedrock/entity/tombstone/tombstone_twilight_forest.png");
    private static final ResourceLocation AETHER =
            new ResourceLocation("touhou_little_maid", "textures/bedrock/entity/tombstone/tombstone_aether.png");

    private static final int NAME_SHOW_DISTANCE = 64;
    private static final double DISPLAY_TAG_Y = 1.6D;
    private static final double MAID_NAME_Y = 1.85D;

    private BedrockFurnitureModel model;

    public RenderTombstone(RenderManager renderManager) {
        super(renderManager);
        this.shadowSize = 0.4F;
    }

    /** 供 ClientProxy 注册时使用。 */
    public static final IRenderFactory<EntityTombstone> FACTORY = RenderTombstone::new;

    @Override
    public void doRender(EntityTombstone entity, double x, double y, double z,
                         float entityYaw, float partialTicks) {
        BedrockFurnitureModel m = model();
        if (m != null && !m.quads.isEmpty()) {
            ResourceLocation texture = getEntityTexture(entity);
            boolean wasCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
            int wasCullFace = GL11.glGetInteger(GL11.GL_CULL_FACE_MODE);
            boolean wasLighting = GL11.glIsEnabled(GL11.GL_LIGHTING);
            boolean wasTexture2D = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
            boolean wasAlpha = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
            int wasAlphaFunc = GL11.glGetInteger(GL11.GL_ALPHA_TEST_FUNC);
            float wasAlphaRef = GL11.glGetFloat(GL11.GL_ALPHA_TEST_REF);
            boolean wasBlend = GL11.glIsEnabled(GL11.GL_BLEND);
            int wasBlendSrc = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
            int wasBlendDst = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
            boolean wasPolygonOffset = GL11.glIsEnabled(GL11.GL_POLYGON_OFFSET_FILL);
            float wasOffsetFactor = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_FACTOR);
            float wasOffsetUnits = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_UNITS);
            boolean wasDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);

            bindTexture(texture);
            int oldMinFilter = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER);
            int oldMagFilter = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER);

            GlStateManager.pushMatrix();
            try {
                GlStateManager.enableCull();
                GlStateManager.cullFace(GlStateManager.CullFace.BACK);
                GlStateManager.disableLighting();
                GlStateManager.enableTexture2D();
                GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
                GlStateManager.enableAlpha();
                GlStateManager.disableBlend();
                GlStateManager.depthMask(true);
                GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1F);
                GlStateManager.enablePolygonOffset();
                GlStateManager.doPolygonOffset(-1.0F, -1.0F);
                GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);

                // 编译产物已在实体局部坐标（scale(-1,-1,1); translate(0,-1.501,0)），
                // 直接平移到实体位置 + 平滑 y（墓碑不动，不需要插值）。
                GlStateManager.translate(x, y, z);

                int packedLight = entity.getBrightnessForRender();
                int skyLight = (packedLight >> 20) & 0xF;
                int blockLight = (packedLight >> 4) & 0xF;
                float worldBrightness = 0.30F + 0.70F * (Math.max(skyLight, blockLight) / 15.0F);

                Tessellator tess = Tessellator.getInstance();
                BufferBuilder buf = tess.getBuffer();
                buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
                for (BedrockFurnitureModel.Quad q : m.quads) {
                    float l = Math.min(1.0F, q.light * worldBrightness);
                    for (int i = 0; i < 4; i++) {
                        buf.pos(q.v[i][0], q.v[i][1], q.v[i][2])
                                .tex(q.uv[i][0], q.uv[i][1])
                                .color(l, l, l, 1.0F)
                                .endVertex();
                    }
                }
                tess.draw();
            } finally {
                GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, oldMinFilter);
                GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, oldMagFilter);
                GlStateManager.doPolygonOffset(wasOffsetFactor, wasOffsetUnits);
                if (wasPolygonOffset) GlStateManager.enablePolygonOffset();
                else GlStateManager.disablePolygonOffset();
                GlStateManager.depthMask(wasDepthMask);
                GlStateManager.blendFunc(wasBlendSrc, wasBlendDst);
                if (wasBlend) GlStateManager.enableBlend();
                else GlStateManager.disableBlend();
                GlStateManager.alphaFunc(wasAlphaFunc, wasAlphaRef);
                if (wasAlpha) GlStateManager.enableAlpha();
                else GlStateManager.disableAlpha();
                if (wasLighting) GlStateManager.enableLighting();
                if (!wasTexture2D) GlStateManager.disableTexture2D();
                GlStateManager.cullFace(cullFaceFromGl(wasCullFace));
                if (!wasCull) GlStateManager.disableCull();
                GlStateManager.popMatrix();
            }
        }
        renderCustomNameTags(entity, x, y, z);
        super.doRender(entity, x, y, z, entityYaw, partialTicks);
    }

    private BedrockFurnitureModel model() {
        if (this.model == null) {
            this.model = BedrockFurnitureModel.get("entity/tombstone");
        }
        return this.model;
    }

    private static void renderCustomNameTags(EntityTombstone entity, double x, double y, double z) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.getRenderViewEntity() == null || mc.player == null) {
            return;
        }
        double distSq = entity.getDistanceSq(mc.getRenderViewEntity());
        if (distSq >= (double) (NAME_SHOW_DISTANCE * NAME_SHOW_DISTANCE)) {
            return;
        }
        ITextComponent maidName = entity.getMaidName();
        String maidText = maidName == null ? "" : maidName.getUnformattedText();
        if (maidText.isEmpty()) {
            return;
        }
        FontRenderer font = mc.fontRenderer;
        if (font == null) {
            return;
        }
        RenderManager rm = mc.getRenderManager();
        float viewerYaw = rm.playerViewY;
        float viewerPitch = rm.playerViewX;
        boolean thirdPersonFrontal = rm.options != null && rm.options.thirdPersonView == 2;
        String display = new TextComponentTranslation("entity.touhou_little_maid.tombstone.display")
                .getFormattedText();
        String goldUnderline = TextFormatting.GOLD.toString() + TextFormatting.UNDERLINE + display
                + TextFormatting.RESET;
        EntityRenderer.drawNameplate(font, goldUnderline,
                (float) x, (float) (y + DISPLAY_TAG_Y), (float) z,
                0, viewerYaw, viewerPitch, thirdPersonFrontal, false);
        EntityRenderer.drawNameplate(font, maidText,
                (float) x, (float) (y + MAID_NAME_Y), (float) z,
                0, viewerYaw, viewerPitch, thirdPersonFrontal, false);
    }

    @Override
    protected ResourceLocation getEntityTexture(EntityTombstone entity) {
        int dim = entity.dimension;
        if (dim == -1) {
            return NETHER;
        }
        if (dim == 1) {
            return END;
        }
        String dimName = entity.world == null ? null : entity.world.provider.getDimensionType().getName();
        if (dimName != null) {
            String path = dimName.toLowerCase(java.util.Locale.ROOT);
            if (path.contains("twilight")) {
                return TWILIGHT;
            }
            if (path.contains("aether")) {
                return AETHER;
            }
        }
        return OVERWORLD;
    }

    private static GlStateManager.CullFace cullFaceFromGl(int glMode) {
        return glMode == GL11.GL_FRONT ? GlStateManager.CullFace.FRONT
                : glMode == GL11.GL_FRONT_AND_BACK ? GlStateManager.CullFace.FRONT_AND_BACK
                : GlStateManager.CullFace.BACK;
    }
}
