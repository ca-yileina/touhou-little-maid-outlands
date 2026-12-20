package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.emote.MaidEmote;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.opengl.GL11;

/**
 * 女仆头顶表情气泡渲染器（1.12.2 适配，对齐上游 ChatBubbleRenderer 的视觉语义）。
 *
 * <p>从 {@code EntityMaid.getEmote()} 读 dataManager 字符串，解码出文字与到期 tick，
 * 在头顶画一个半透明深色圆角背景 + 居中文字。billboard 始终面向玩家，随距离轻微
 * 缩小，最后 2 秒淡出。无气泡时不画、零 GL 状态改动。
 *
 * <p><b>绝不吞异常也不冒泡</b>：整段包在 try/finally 里恢复 GL 状态，渲染失败只记录一次
 * 诊断，不让异常冲到 Minecraft 主循环导致客户端崩溃（与 GeoRenderMaid 的兜底同源）。
 */
public final class MaidEmoteRenderer {

    /** 到期前多少 tick 开始淡出。 */
    private static final int FADE_TICKS = 40;
    private static boolean loggedFailure = false;

    private MaidEmoteRenderer() {}

    /**
     * 在实体渲染完成后调用。x/y/z 是世界坐标，y 建议传实体头顶再抬高一点。
     *
     * @param entity   女仆实体（用于 tick 判断与距离）
     * @param x,y,z    世界坐标（气泡锚点）
     */
    public static void render(Entity entity, double x, double y, double z, String emoteRaw) {
        if (entity instanceof com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid maid
                && !maid.getConfigData().enabled(
                        com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26.Flag.CHAT_BUBBLE)) return;
        MaidEmote.Decoded emote = MaidEmote.decode(emoteRaw);
        if (emote == null) return;
        if (emote.text() == null || emote.text().isEmpty()) return;

        FontRenderer font = Minecraft.getMinecraft().fontRenderer;
        RenderManager rm = Minecraft.getMinecraft().getRenderManager();
        if (font == null || rm == null) return;

        // 客户端本地 tick 与服务端写入的 expireTick 处于同一时间轴（ticksExisted 同步）。
        long now = entity.ticksExisted;
        if (now >= emote.expireTick()) return;
        long remain = emote.expireTick() - now;
        float alpha = remain < FADE_TICKS
                ? MathHelper.clamp((float) remain / FADE_TICKS, 0.0F, 1.0F)
                : 1.0F;

        boolean pushed = false;
        try {
            boolean image = emote.isImage();
            float scale = image ? 0.019F : 0.016F;
            int w = image ? 48 : font.getStringWidth(emote.text());
            float padX = image ? 4.0F : 5.0F;
            float padY = image ? 4.0F : 3.0F;
            float left = -w / 2.0F - padX;
            float right = w / 2.0F + padX;
            float top = (image ? -24.0F : -font.FONT_HEIGHT / 2.0F) - padY;
            float bottom = (image ? 24.0F : font.FONT_HEIGHT / 2.0F) + padY;

            GlStateManager.pushMatrix();
            pushed = true;
            GlStateManager.translate(x, y, z);
            // billboard：抵消玩家视角的 Y/X 旋转，让气泡始终正对屏幕。
            GlStateManager.rotate(-rm.playerViewY, 0.0F, 1.0F, 0.0F);
            GlStateManager.rotate(rm.playerViewX, 1.0F, 0.0F, 0.0F);
            GlStateManager.scale(-scale, -scale, scale);
            // 上游以气泡底边对齐头顶。居中绘制时，图片下半截会遮住模型。
            GlStateManager.translate(0.0F, -bottom - 2.0F, 0.0F);

            GlStateManager.disableLighting();
            // 【必须关剔除】billboard 用 scale(-s,-s,s) 把四边形镜像了，
            // 顶点绕序从正面变背面；图片气泡走的是带纹理的 quad，
            // 默认 GL_CULL_FACE 会把它整个剔掉 —— 实机表现就是
            //「文字气泡能看到、图片表情怎么也出不来」。
            GlStateManager.disableCull();
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA,
                    GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            GlStateManager.disableDepth();
            GlStateManager.depthMask(false);

            if (image) {
                // build178：上游图片表情包气泡 —— 背景框 + 随机 emoji 贴图。
                // encodeImage 存 0..19，资源名 emoji_01..emoji_20，故 +1 并补零。
                int num = emote.imageIndex() + 1;
                String name = String.format("emoji_%02d", num);
                ResourceLocation bubbleBg = new ResourceLocation(
                        "touhou_little_maid", "textures/chat_bubble/entity_chat_bubble/type2.png");
                ResourceLocation emoji = new ResourceLocation(
                        "touhou_little_maid", "textures/chat_bubble/maid_emoji/" + name + ".png");
                drawTexturedQuad(bubbleBg, left, top, right, bottom, alpha);
                drawTexturedQuad(emoji, -24.0F, -24.0F, 24.0F, 24.0F, alpha);
            } else {
                drawBackground(left, top, right, bottom, alpha);
                font.drawString(emote.text(), -w / 2, -font.FONT_HEIGHT / 2,
                        withAlpha(0xFFFFFF, alpha), false);
            }

            GlStateManager.depthMask(true);
            GlStateManager.enableDepth();
            GlStateManager.disableBlend();
            GlStateManager.enableCull();
            GlStateManager.enableLighting();
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.popMatrix();
            pushed = false;
        } catch (Throwable t) {
            // build239：旧代码无条件 popMatrix，但 push 在 try 中段（第 71 行），
            // 若 getStringWidth 等在此前抛异常会 pop 一个未入栈的矩阵 → GL 栈下溢。
            // 用 pushed 标记确保只 pop 已 push 的；并补齐 blend/lighting 复原。
            try {
                if (pushed) GlStateManager.popMatrix();
                GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
                GlStateManager.enableDepth();
                GlStateManager.enableCull();
                GlStateManager.depthMask(true);
                GlStateManager.disableBlend();
                GlStateManager.enableLighting();
            } catch (Throwable ignored) {
                // 恢复本身失败也吞掉，绝不影响主循环。
            }
            if (!loggedFailure) {
                loggedFailure = true;
                System.err.println("[TLM/emote] 气泡渲染失败，已跳过: " + t);
            }
        }
    }

    /** 画半透明深色背景（四顶点 quad）。 */
    private static void drawBackground(float left, float top, float right, float bottom, float alpha) {
        int a = (int) (150 * alpha);
        Tessellator tes = Tessellator.getInstance();
        BufferBuilder buf = tes.getBuffer();
        GlStateManager.color(0.05F, 0.04F, 0.08F, 0.65F * alpha);
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        buf.pos(left, top, 0.0D).color(30, 24, 46, a).endVertex();
        buf.pos(left, bottom, 0.0D).color(30, 24, 46, a).endVertex();
        buf.pos(right, bottom, 0.0D).color(30, 24, 46, a).endVertex();
        buf.pos(right, top, 0.0D).color(30, 24, 46, a).endVertex();
        tes.draw();
    }

    /**
     * 画一张贴图 quad（build178 图片表情包）。
     * uv 覆盖整张图；alpha 通过顶点色调制，配合调用处的 blend 实现淡出。
     */
    private static void drawTexturedQuad(ResourceLocation tex,
                                         float left, float top, float right, float bottom,
                                         float alpha) {
        Minecraft.getMinecraft().getTextureManager().bindTexture(tex);
        int a = (int) (255 * MathHelper.clamp(alpha, 0.0F, 1.0F));
        GlStateManager.color(1.0F, 1.0F, 1.0F, MathHelper.clamp(alpha, 0.0F, 1.0F));
        Tessellator tes = Tessellator.getInstance();
        BufferBuilder buf = tes.getBuffer();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        buf.pos(left, bottom, 0.0D).tex(0.0D, 1.0D).color(255, 255, 255, a).endVertex();
        buf.pos(right, bottom, 0.0D).tex(1.0D, 1.0D).color(255, 255, 255, a).endVertex();
        buf.pos(right, top, 0.0D).tex(1.0D, 0.0D).color(255, 255, 255, a).endVertex();
        buf.pos(left, top, 0.0D).tex(0.0D, 0.0D).color(255, 255, 255, a).endVertex();
        tes.draw();
    }

    /** 把 alpha 并入 0xAARRGGBB 文字颜色。 */
    private static int withAlpha(int rgb, float alpha) {
        int a = (int) (255 * MathHelper.clamp(alpha, 0.0F, 1.0F));
        return (a << 24) | (rgb & 0x00FFFFFF);
    }
}
