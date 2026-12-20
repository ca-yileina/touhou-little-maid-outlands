package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.projectile.MaidFishingHook;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/** Vanilla float sprite, with the line terminating at the maid's main hand. */
public final class RenderMaidFishingHook extends Render<MaidFishingHook> {
    private static final ResourceLocation ATLAS = new ResourceLocation("textures/particle/particles.png");

    public RenderMaidFishingHook(RenderManager manager) { super(manager); }

    @Override protected ResourceLocation getEntityTexture(MaidFishingHook hook) { return ATLAS; }

    @Override
    public void doRender(MaidFishingHook hook, double x, double y, double z, float yaw, float partial) {
        bindEntityTexture(hook);
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, z);
        GlStateManager.rotate(180.0F - renderManager.playerViewY, 0, 1, 0);
        GlStateManager.rotate(-renderManager.playerViewX, 1, 0, 0);
        GlStateManager.disableLighting();
        GlStateManager.color(1, 1, 1, 1);
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        buf.pos(-0.17, -0.17, 0).tex(0.0625, 0.1875).endVertex();
        buf.pos( 0.17, -0.17, 0).tex(0.1250, 0.1875).endVertex();
        buf.pos( 0.17,  0.17, 0).tex(0.1250, 0.1250).endVertex();
        buf.pos(-0.17,  0.17, 0).tex(0.0625, 0.1250).endVertex();
        tess.draw();
        GlStateManager.popMatrix();
        EntityMaid maid = hook.getMaidOwner();
        if (maid != null) {
            double angle = Math.toRadians(maid.renderYawOffset);
            double dx = maid.lastTickPosX - hook.lastTickPosX
                    + ((maid.posX - maid.lastTickPosX) - (hook.posX - hook.lastTickPosX)) * partial
                    - 0.28 * Math.cos(angle) - 0.30 * Math.sin(angle);
            double dz = maid.lastTickPosZ - hook.lastTickPosZ
                    + ((maid.posZ - maid.lastTickPosZ) - (hook.posZ - hook.lastTickPosZ)) * partial
                    - 0.28 * Math.sin(angle) + 0.30 * Math.cos(angle);
            double dy = maid.lastTickPosY - hook.lastTickPosY
                    + ((maid.posY - maid.lastTickPosY) - (hook.posY - hook.lastTickPosY)) * partial + 0.65 * maid.height;
            GlStateManager.disableTexture2D();
            buf.begin(GL11.GL_LINE_STRIP, DefaultVertexFormats.POSITION_COLOR);
            for (int i = 0; i <= 16; i++) {
                double t = i / 16.0;
                buf.pos(x + dx * t, y + dy * t - 0.48 * t * (1 - t), z + dz * t)
                        .color(35, 35, 35, 255).endVertex();
            }
            tess.draw();
            GlStateManager.enableTexture2D();
        }
        GlStateManager.enableLighting();
    }
}
