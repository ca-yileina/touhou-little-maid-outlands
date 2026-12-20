package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks;
import com.github.tartaricacid.touhoulittlemaid.block.TileEntityMaidStorage;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.EnumFacing;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

/**
 * <b>家具方块 3D 网格 TESR</b>（对齐上游 26.1 的 Bedrock 家具建模）。
 *
 * <p>garage_kit / picnic_basket / snack_cabinet 三个方块共用 {@link TileEntityMaidStorage}；
 * 本渲染器根据方块实例选择对应的 Bedrock 网格：手办展台 / 野餐垫 / 零食柜。
 * 网格来自 {@link BedrockFurnitureModel}，由 {@code tools/gen_bedrock_furniture.py}
 * 从上游 26.1.2 Bedrock geo 编译。此前这三个方块是 {@code block/cube_all} 单图立方体，
 * 正是用户所说「只有贴图、放出来没有建模」。
 *
 * <p>GL 状态快照/恢复与 {@link RenderMaidBed} 同构——TESR 与世界渲染共享 GL 状态，
 * 任何一项不对称恢复都会污染同帧后续渲染（参见 RenderMaidBed 的 build137/144/173 注释）。
 */
public class RenderBedrockFurniture extends TileEntitySpecialRenderer<TileEntityMaidStorage> {

    @Override
    public void render(TileEntityMaidStorage te, double x, double y, double z,
                       float partialTicks, int destroyStage, float alpha) {
        World world = te.getWorld();
        if (world == null) {
            return;
        }
        IBlockState state = world.getBlockState(te.getPos());
        String id = furnitureId(state);
        if (id == null) {
            return;  // 其他共用 TileEntityMaidStorage 的方块不画
        }
        BedrockFurnitureModel model = BedrockFurnitureModel.get(id);
        if (model.quads.isEmpty()) {
            return;
        }

        // 方块朝向：零食柜/展台按玩家放置朝向旋转（上游 rotateAround Y）
        float yaw = 0.0F;
        net.minecraft.block.Block block = state.getBlock();
        if (block instanceof net.minecraft.block.BlockHorizontal) {
            EnumFacing facing = state.getValue(net.minecraft.block.BlockHorizontal.FACING);
            yaw = -facing.getHorizontalIndex() * 90.0F;
        }

        // ---- GL 状态快照（必须与退出恢复一一对应）----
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
            GlStateManager.disableBlend();
            GlStateManager.depthMask(true);
            GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1F);  // entityCutout
            GlStateManager.enablePolygonOffset();
            GlStateManager.doPolygonOffset(-1.0F, -1.0F);
            // 图集 NEAREST，避免 UV 边界渗色
            GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);

            // 绕方块中心旋转 + 平移到世界位置
            GlStateManager.translate(x + 0.5D, y, z + 0.5D);
            GlStateManager.rotate(yaw, 0.0F, 1.0F, 0.0F);
            GlStateManager.translate(-0.5D, 0.0D, -0.5D);

            int packedLight = world.getCombinedLight(te.getPos(), 0);
            int skyLight = (packedLight >> 20) & 0xF;
            int blockLight = (packedLight >> 4) & 0xF;
            float worldBrightness = 0.30F + 0.70F * (Math.max(skyLight, blockLight) / 15.0F);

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
            // ---- 对称恢复全部 GL 状态 ----
            GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, oldMinFilter);
            GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, oldMagFilter);
            GlStateManager.doPolygonOffset(wasOffsetFactor, wasOffsetUnits);
            if (wasPolygonOffset) {
                GlStateManager.enablePolygonOffset();
            } else {
                GlStateManager.disablePolygonOffset();
            }
            GlStateManager.depthMask(wasDepthMask);
            GlStateManager.blendFunc(wasBlendSrc, wasBlendDst);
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
            }
            if (!wasTexture2D) {
                GlStateManager.disableTexture2D();
            }
            GlStateManager.cullFace(cullFaceFromGl(wasCullFace));
            if (!wasCull) {
                GlStateManager.disableCull();
            }
            GlStateManager.popMatrix();
        }
    }

    /**
     * 野餐垫模型宽约 5 格、零食柜高约 2.5 格，远超单格剔除盒。与祭坛同样标记为
     * 全局渲染，避免玩家视线离开方块中心时整张网格被错误剔除而「放出来看不见」。
     * 家具数量通常很少，性能影响可忽略。
     */
    @Override
    public boolean isGlobalRenderer(TileEntityMaidStorage te) {
        return true;
    }

    /** 只对三个家具方块画网格；其余共用 TileEntity 的方块返回 null。 */
    private static String furnitureId(IBlockState state) {
        net.minecraft.block.Block b = state.getBlock();
        if (b == MaidBlocks.GARAGE_KIT) {
            return "garage_kit";
        }
        if (b == MaidBlocks.PICNIC_BASKET) {
            return "picnic_basket";
        }
        if (b == MaidBlocks.SNACK_CABINET) {
            return "snack_cabinet";
        }
        return null;
    }

    private static GlStateManager.CullFace cullFaceFromGl(int glMode) {
        return glMode == GL11.GL_FRONT ? GlStateManager.CullFace.FRONT
                : glMode == GL11.GL_FRONT_AND_BACK ? GlStateManager.CullFace.FRONT_AND_BACK
                : GlStateManager.CullFace.BACK;
    }
}
