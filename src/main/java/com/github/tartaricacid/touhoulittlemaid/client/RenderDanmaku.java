package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.entity.projectile.DanmakuType;
import com.github.tartaricacid.touhoulittlemaid.entity.projectile.EntityDanmaku;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.opengl.GL11;

/**
 * <b>弹幕渲染 —— 对齐上游 {@code EntityDanmakuRenderer}</b>（build179）。
 *
 * <p>上游用专用图集 {@code textures/entity/danmaku.png}（416×128 = 13 列颜色 ×
 * 4 行类型，每格 32px），按 {@code color.ordinal()} 定列、{@code type.ordinal()}
 * 定行取 UV，尺寸乘 {@code DanmakuType.getSize()}（0.3~0.6）。
 *
 * <p>build178 曾用「64×64 白底图 + 顶点色染色」——贴图是本项目自造的一团白光，
 * 与上游 13 色 4 型的东方弹幕完全不同，正是用户反馈「图标和上游不一样」的根因。
 * 本版直接复制上游原版贴图到资源目录，渲染规则逐字对齐：UV 取格 + 白色顶点 +
 * additive 混合保留发光感。仍走 {@link DefaultVertexFormats#POSITION_TEX_COLOR}
 * 这条已验证可行的路径，GL 状态在 finally 精确复原。
 */
@SideOnly(Side.CLIENT)
public final class RenderDanmaku extends Render<EntityDanmaku> {

    /** 上游原版弹幕图集。 */
    private static final ResourceLocation TEXTURE = new ResourceLocation(
            "touhou_little_maid", "textures/entity/danmaku.png");
    private static final int TEX_WIDTH = 416;
    private static final int TEX_HEIGHT = 128;
    private static final int CELL_SIZE = 32;

    public RenderDanmaku(RenderManager renderManager) {
        super(renderManager);
        this.shadowSize = 0.0F;
    }

    @Override
    public void doRender(EntityDanmaku entity, double x, double y, double z,
                         float entityYaw, float partialTicks) {
        int colorIndex = entity.getColor();
        DanmakuType type = entity.getDanmakuType();
        // 对齐上游：startU=CELL*color.ordinal, startV=CELL*type.ordinal, size=type.getSize()
        double startU = CELL_SIZE * colorIndex;
        double startV = CELL_SIZE * type.ordinal();
        double size = type.getSize();
        float u1 = (float) (startU / TEX_WIDTH);
        float u2 = (float) ((startU + CELL_SIZE) / TEX_WIDTH);
        float v1 = (float) (startV / TEX_HEIGHT);
        float v2 = (float) ((startV + CELL_SIZE) / TEX_HEIGHT);

        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(x, y, z);
            // billboard：面向相机
            GlStateManager.rotate(this.renderManager.playerViewY, 0.0F, 1.0F, 0.0F);
            GlStateManager.rotate(-this.renderManager.playerViewX, 1.0F, 0.0F, 0.0F);
            // 上游 poseStack.translate(0, 0.1, 0)：轻微上浮
            GlStateManager.translate(0.0F, 0.1F, 0.0F);
            GlStateManager.scale((float) size, (float) size, (float) size);

            GlStateManager.enableBlend();
            GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA,
                    GlStateManager.DestFactor.ONE);
            GlStateManager.disableLighting();
            GlStateManager.depthMask(false);
            GlStateManager.disableCull();
            Minecraft.getMinecraft().getTextureManager().bindTexture(TEXTURE);
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);

            Tessellator tess = Tessellator.getInstance();
            BufferBuilder buf = tess.getBuffer();
            buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
            // 上游顶点：(-size,-size)→(startU,startV) ... 贴图自带颜色，顶点白
            vertex(buf, -1.0F, -1.0F, u1, v1);
            vertex(buf, -1.0F, 1.0F, u1, v2);
            vertex(buf, 1.0F, 1.0F, u2, v2);
            vertex(buf, 1.0F, -1.0F, u2, v1);
            tess.draw();
        } finally {
            GlStateManager.enableCull();
            GlStateManager.depthMask(true);
            GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA,
                    GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            GlStateManager.disableBlend();
            GlStateManager.enableLighting();
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.popMatrix();
        }
    }

    private static void vertex(BufferBuilder buf, float px, float py, float u, float v) {
        buf.pos(px, py, 0.0D).tex(u, v).color(255, 255, 255, 255).endVertex();
    }

    @Override
    protected ResourceLocation getEntityTexture(EntityDanmaku entity) {
        return TEXTURE;
    }
}
