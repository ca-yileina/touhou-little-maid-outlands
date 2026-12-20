package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityPowerPoint;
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
 * <b>P 点渲染 —— 对齐上游 {@code EntityPowerPointRenderer} 的发光片</b>。
 *
 * <p>旧版用 {@code RenderSnowball} 拿物品图标当球（一个红底"P"字方块），
 * 既没有上游的分档图标，也没有 billboard 光晕。上游是 4×4 图集 +
 * 朝向相机的半透明发光片（alpha=128）+ scale 0.3 + y 偏移 0.1。
 *
 * <p>1.12.2 适配：用 {@link Tessellator} 画一张 billboard quad，顶点色 alpha
 * 控制半透明，UV 按 {@code iconIndex%4 / iconIndex/4} 从 64×64 图集取格。
 * billboard 用 {@code renderManager.playerViewY/X}（1.12.2 等价于上游
 * {@code camera.orientation}）。所有 GL 状态在 finally 中精确复原，异常不冒泡。
 */
@SideOnly(Side.CLIENT)
public final class RenderPowerPoint extends Render<EntityPowerPoint> {

    private static final ResourceLocation TEXTURE = new ResourceLocation(
            TouhouLittleMaid.MOD_ID, "textures/entity/power_point.png");

    /** 与上游一致的半透明强度（上游顶点色 alpha=128）。 */
    private static final int ALPHA = 128;
    /** 与上游 scale 0.3 等价的半尺寸。 */
    private static final float SCALE = 0.3F;

    public RenderPowerPoint(RenderManager renderManager) {
        super(renderManager);
    }

    @Override
    public void doRender(EntityPowerPoint entity, double x, double y, double z,
                         float entityYaw, float partialTicks) {
        // 上游 getIcon() 返回 0..10，图集 4×4 共 16 格；不再把 0 钳成 1。
        int iconIndex = Math.max(0, Math.min(15, entity.getIconIndex()));
        int remainder = iconIndex % 4;
        int quotient = iconIndex / 4;
        // 图集 64×64，每格 16。上游公式：texPos = remainder*16/64 .. +16/64
        float u1 = remainder * 16 / 64.0F;
        float u2 = (remainder * 16 + 16) / 64.0F;
        float v1 = quotient * 16 / 64.0F;
        float v2 = (quotient * 16 + 16) / 64.0F;

        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(x, y, z);
            // build180 对齐上游 EntityPowerPointRenderer.submit：上浮 translate(0,0.1,0)
            // 必须在 scale 之前（世界坐标偏移 0.1），旧版放在 scale 之后实际只有 0.03，
            // 小 P 点几乎贴地 —— 与上游「悬浮光点」观感不同。
            GlStateManager.translate(0.0F, 0.1F, 0.0F);
            // billboard：面向相机（1.12.2 RenderManager 的 playerViewX/Y）
            GlStateManager.rotate(this.renderManager.playerViewY, 0.0F, 1.0F, 0.0F);
            GlStateManager.rotate(-this.renderManager.playerViewX, 1.0F, 0.0F, 0.0F);
            GlStateManager.scale(SCALE, SCALE, SCALE);

            this.bindEntityTexture(entity);
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA,
                    GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            // 发光光点：关闭 GL 光照，用白色顶点色 + alpha=128 还原上游半透明发光片。
            // 1.12.2 的 POSITION_TEX_COLOR 无独立 lightmap 字段，无法逐字节照搬上游的
            // setLight(lightCoords)；P 点本身是自发光道具，全亮是可靠且观感一致的近似。
            GlStateManager.disableLighting();
            GlStateManager.depthMask(false);

            Tessellator tess = Tessellator.getInstance();
            BufferBuilder buf = tess.getBuffer();
            // 顶点坐标对齐上游：x=-1~1、y=-0.25~1.75（2×2 格，旧版 ±0.5 只有上游一半大）
            buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
            quad(buf, -1.0F, -0.25F, u1, v2);   // 左下
            quad(buf, 1.0F, -0.25F, u2, v2);    // 右下
            quad(buf, 1.0F, 1.75F, u2, v1);     // 右上
            quad(buf, -1.0F, 1.75F, u1, v1);    // 左上
            tess.draw();
        } finally {
            GlStateManager.depthMask(true);
            GlStateManager.enableLighting();
            GlStateManager.disableBlend();
            GlStateManager.popMatrix();
        }
    }

    private static void quad(BufferBuilder buf, float px, float py, float u, float v) {
        buf.pos(px, py, 0.0D).tex(u, v).color(255, 255, 255, ALPHA).endVertex();
    }

    @Override
    protected ResourceLocation getEntityTexture(EntityPowerPoint entity) {
        return TEXTURE;
    }
}
