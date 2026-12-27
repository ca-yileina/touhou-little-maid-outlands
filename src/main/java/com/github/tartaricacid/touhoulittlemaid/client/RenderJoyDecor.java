package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.block.BlockBookshelf;
import com.github.tartaricacid.touhoulittlemaid.block.BlockComputer;
import com.github.tartaricacid.touhoulittlemaid.block.BlockKeyboard;
import com.github.tartaricacid.touhoulittlemaid.block.TileEntityJoy;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

/**
 * <b>书架 / 电脑 / 键盘的 3D 模型 TESR</b>（对齐上游 JoyRenderer）。
 *
 * <p>此前这三个方块只有 1~4 个轴对齐长方体占位（原版木板/铁块/羊毛贴图），
 * 与上游 26.1.2 的完整 Bedrock 模型相比是「只有方块轮廓、没有建模」。
 * 模型由 tools/compile_bedrock_quads.py 从上游 geo 编译，与马桶/神龛的
 * 纹理 UV 完全一致（256x256 图集、像素级 UV）。
 *
 * <p>上游 JoyRenderer 的 pose：
 * <pre>
 *   translate(0.5, 1.5, 0.5)
 *   mulPose(Axis.ZN.rotationDegrees(180))
 *   mulPose(Axis.YN.rotationDegrees(180 - facing.get2DDataValue() * 90))
 * </pre>
 * 编译阶段已把 ZN 180 折叠进顶点坐标（{@code compile_bedrock_quads.py} 的
 * joy pose = T(0.5,1.5,0.5)·Rz(180)），这里只需补朝向旋转。
 *
 * <p>朝向角度：26.1 的 {@code Direction.get2DDataValue()} 与 1.12.2 的
 * {@code EnumFacing.getHorizontalIndex()} 数值相同（SOUTH=0 / WEST=1 /
 * NORTH=2 / EAST=3，已用 26.1.2 客户端 jar 的 Direction 字节码核对）。
 * 上游 {@code Axis.YN.rotationDegrees(180 - d*90)} 是绕 -Y 旋转，等价于 GL
 * {@code rotate(180 - d*90, 0, 1, 0)}；而编译产物已折叠 Rz(180)，两者相差
 * 一个共轭的符号翻转（Ry(yaw)·Rz(180) = Rz(180)·Ry(-yaw)），最终本地 GL 角
 * 恰为 {@code 180 - d*90}：南 180 / 西 90 / 北 0 / 东 -90。
 */
public class RenderJoyDecor extends TileEntitySpecialRenderer<TileEntityJoy> {

    @Override
    public void render(TileEntityJoy te, double x, double y, double z,
                       float partialTicks, int destroyStage, float alpha) {
        World world = te.getWorld();
        if (world == null) {
            return;
        }
        IBlockState state = world.getBlockState(te.getPos());
        String id = joyId(state);
        if (id == null) {
            return; // 棋盘/床等其他共用 TileEntityJoy 的方块由各自 TESR 画
        }
        BedrockFurnitureModel model = BedrockFurnitureModel.get("joy/" + id);
        if (model.quads.isEmpty()) {
            return;
        }
        ResourceLocation texture = model.texture;

        // 上游 JoyRenderer: T(0.5,1.5,0.5) · Rz(180) · YN(180 - d*90)，
        // d = facing.get2DDataValue()（与 1.12.2 getHorizontalIndex 同值：
        // 南0 / 西1 / 北2 / 东3）。编译产物已折叠 T·Rz(180)，本地环绕方块中心
        // 的 GL 角 = 180 - d*90：南 180 / 西 90 / 北 0 / 东 -90。
        float yaw = switch (state.getValue(
                com.github.tartaricacid.touhoulittlemaid.block.BlockJoy.FACING)) {
            case NORTH -> 0.0F;
            case SOUTH -> 180.0F;
            case WEST -> 90.0F;
            case EAST -> -90.0F;
            default -> 0.0F;
        };

        // ---- GL 状态快照（与 RenderMaidBed / RenderBedrockFurniture 同构）----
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
        // r47：separate blending 的 alpha 分量也要快照，退出时 blendFunc 会覆盖 alpha 因子
        int wasBlendSrcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        int wasBlendDstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        boolean wasPolygonOffset = GL11.glIsEnabled(GL11.GL_POLYGON_OFFSET_FILL);
        float wasOffsetFactor = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_FACTOR);
        float wasOffsetUnits = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_UNITS);
        boolean wasDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);

        Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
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

            // 模型编译时已在「方块原点」坐标系里（顶面 1.5 - y/16），绕 (0.5,0,0.5) 转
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
            GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, oldMinFilter);
            GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, oldMagFilter);
            GlStateManager.doPolygonOffset(wasOffsetFactor, wasOffsetUnits);
            if (wasPolygonOffset) GlStateManager.enablePolygonOffset();
            else GlStateManager.disablePolygonOffset();
            GlStateManager.depthMask(wasDepthMask);
            GlStateManager.tryBlendFuncSeparate(
                wasBlendSrc, wasBlendDst, wasBlendSrcAlpha, wasBlendDstAlpha);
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

    /** 这三个模型高 2~3 格、宽 2~3 格（模型本身按上游比例），必须全局渲染。 */
    @Override
    public boolean isGlobalRenderer(TileEntityJoy te) {
        return true;
    }

    private static String joyId(IBlockState state) {
        net.minecraft.block.Block b = state.getBlock();
        if (b instanceof BlockBookshelf) return "bookshelf";
        if (b instanceof BlockComputer) return "computer";
        if (b instanceof BlockKeyboard) return "keyboard";
        return null;
    }

    private static GlStateManager.CullFace cullFaceFromGl(int glMode) {
        return glMode == GL11.GL_FRONT ? GlStateManager.CullFace.FRONT
                : glMode == GL11.GL_FRONT_AND_BACK ? GlStateManager.CullFace.FRONT_AND_BACK
                : GlStateManager.CullFace.BACK;
    }
}
