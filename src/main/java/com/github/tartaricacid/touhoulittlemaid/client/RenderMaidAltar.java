package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.block.TileEntityMaidAltar;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

/**
 * <b>祭坛 TESR：上游 220-cube Bedrock 祭坛本体模型 + 6 件柱顶漂浮物</b>。
 *
 * <p>对齐上游 26.1.2 {@code AltarRenderer}：
 * <ul>
 *   <li>本体用 {@code models/bedrock_furniture/altar.json}（由
 *       {@code tools/compile_bedrock_quads.py --altar} 从上游
 *       {@code models/bedrock/block/altar.json} 精确编译，坐标已换算为相对
 *       结构包围盒最小角 {@code origin} 的局部方块坐标）与原版贴图
 *       {@code textures/bedrock/block/altar.png}。</li>
 *   <li>四个朝向的相对旋转已由数值验证：h=0/1/2/3 对应绕 {@code (4, y, 4)}
 *       旋转 {@code 0 / 90 / 180 / 270} 度（与上游 {@code AltarRenderer#setTranslateAndPose}
 *       的 SOUTH/EAST/WEST/NORTH 分支 + {@code Rz(180)} 一一对应，误差 &lt; 3e-15）。</li>
 *   <li>38 格原木/红羊毛在建造时已替换为不可见的 {@code BlockMaidAltar} 替身，
 *       所以本模型就是玩家看到的全部外观，不会与原木/羊毛叠面 z-fight。</li>
 *   <li>漂浮物位置、浮动幅度（1.25 ± 0.1，周期 1800）与转速（time/10°）对齐上游
 *       {@code AltarRenderer} 的 {@code ItemDisplayContext.GROUND} 摆放。</li>
 * </ul>
 */
public class RenderMaidAltar extends TileEntitySpecialRenderer<TileEntityMaidAltar> {

    private static final double FLOAT_HEIGHT = 1.25D;
    private static final double FLOAT_AMPLITUDE = 0.10D;
    private static final float MODEL_YAW_STEP = 90.0F;

    @Override
    public void render(TileEntityMaidAltar te, double x, double y, double z,
                       float partialTicks, int destroyStage, float alpha) {
        BlockPos core = te.getPos();
        World world = te.getWorld();

        BedrockFurnitureModel model = BedrockFurnitureModel.get("altar");
        if (!model.quads.isEmpty()) {
            renderAltarBody(te, model, world, x, y, z);
        }

        // ---- 6 个柱顶上的漂浮物品（在干净的 GL 状态下用原版物品光照绘制） ----
        BlockPos[] tops = te.topPositions();
        if (tops.length == 0) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        long now = System.currentTimeMillis();

        GlStateManager.pushMatrix();
        GlStateManager.enableRescaleNormal();
        RenderHelper.enableStandardItemLighting();
        try {
            for (int i = 0; i < tops.length; i++) {
                ItemStack stack = te.getItem(i);
                if (stack.isEmpty()) {
                    continue;
                }
                BlockPos top = tops[i];
                double time = Math.floorMod(now + top.toLong(), 3600L);
                double dx = (top.getX() - core.getX()) + 0.5D;
                double dy = (top.getY() - core.getY()) + FLOAT_HEIGHT
                        + Math.sin(time / 1800.0D * Math.PI) * FLOAT_AMPLITUDE;
                double dz = (top.getZ() - core.getZ()) + 0.5D;
                float rotation = (float) (time / 10.0D);

                GlStateManager.pushMatrix();
                GlStateManager.translate(x + dx, y + dy, z + dz);
                GlStateManager.rotate(rotation, 0.0F, 1.0F, 0.0F);
                mc.getRenderItem().renderItem(stack, ItemCameraTransforms.TransformType.GROUND);
                GlStateManager.popMatrix();
            }
        } finally {
            RenderHelper.disableStandardItemLighting();
            GlStateManager.disableRescaleNormal();
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.popMatrix();
        }
    }

    private void renderAltarBody(TileEntityMaidAltar te, BedrockFurnitureModel model,
                                 World world, double x, double y, double z) {
        BlockPos core = te.getPos();
        BlockPos origin = te.getOrigin();
        int horizontal = Math.floorMod(te.getHorizontalIndex(), 4);

        // ---- GL 状态快照（含 separate blend 的 alpha 因子，r47 教训）----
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
        int wasBlendSrcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        int wasBlendDstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        boolean wasDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);

        Minecraft.getMinecraft().getTextureManager().bindTexture(model.texture);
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
            // 上游 entityTranslucent：绝大部分像素 alpha=0 或 255，仅法阵光效有少量半透明像素
            GlStateManager.alphaFunc(GL11.GL_GREATER, 0.01F);
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(
                    GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                    GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
            GlStateManager.depthMask(true);
            GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);

            // 核心方块在 origin + (3,4,3)，先平移到 origin，再绕 (4,0,4) 旋转当前朝向
            GlStateManager.translate(x + (origin.getX() - core.getX()),
                    y + (origin.getY() - core.getY()),
                    z + (origin.getZ() - core.getZ()));
            GlStateManager.translate(4.0D, 0.0D, 4.0D);
            GlStateManager.rotate(horizontal * MODEL_YAW_STEP, 0.0F, 1.0F, 0.0F);
            GlStateManager.translate(-4.0D, 0.0D, -4.0D);

            int packedLight = world != null
                    ? world.getCombinedLight(origin.add(3, 2, 3), 0)
                    : (15 << 20);
            int skyLight = (packedLight >> 20) & 0xF;
            int blockLight = (packedLight >> 4) & 0xF;
            float worldBrightness = 0.45F + 0.55F * (Math.max(skyLight, blockLight) / 15.0F);

            Tessellator tess = Tessellator.getInstance();
            BufferBuilder buf = tess.getBuffer();
            buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
            for (BedrockFurnitureModel.Quad q : model.quads) {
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
            GlStateManager.popMatrix();
            GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, oldMinFilter);
            GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, oldMagFilter);
            GlStateManager.depthMask(wasDepthMask);
            GlStateManager.tryBlendFuncSeparate(wasBlendSrc, wasBlendDst, wasBlendSrcAlpha, wasBlendDstAlpha);
            if (wasBlend) GlStateManager.enableBlend();
            else GlStateManager.disableBlend();
            GlStateManager.alphaFunc(wasAlphaFunc, wasAlphaRef);
            if (wasAlpha) GlStateManager.enableAlpha();
            else GlStateManager.disableAlpha();
            if (wasLighting) GlStateManager.enableLighting();
            if (!wasTexture2D) GlStateManager.disableTexture2D();
            GlStateManager.cullFace(wasCullFace == GL11.GL_FRONT
                    ? GlStateManager.CullFace.FRONT : GlStateManager.CullFace.BACK);
            if (!wasCull) GlStateManager.disableCull();
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    /** 结构宽 8 格，关闭剔除盒限制并用 getRenderBoundingBox 覆盖整座结构，防止走到边缘消失。 */
    @Override
    public boolean isGlobalRenderer(TileEntityMaidAltar te) {
        return true;
    }
}
