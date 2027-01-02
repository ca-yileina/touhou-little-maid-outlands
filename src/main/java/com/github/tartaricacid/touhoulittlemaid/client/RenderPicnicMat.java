package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.block.BlockPicnicMat;
import com.github.tartaricacid.touhoulittlemaid.block.TileEntityPicnicMat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import org.lwjgl.opengl.GL11;

/** 5×5 野餐垫 TESR：只在 CENTER 格画整张垫子并平铺非空食物物品。 */
public class RenderPicnicMat extends TileEntitySpecialRenderer<TileEntityPicnicMat> {

    private static final float[][] SLOT_POSITIONS = {
            {0.0F, 0.0F},
            {-0.55F, -0.55F}, {0.0F, -0.62F}, {0.58F, -0.52F},
            {-0.58F, 0.08F}, {0.62F, 0.1F}, {-0.1F, 0.35F},
            {-0.55F, 0.62F}, {0.5F, 0.6F}
    };

    @Override
    public void render(TileEntityPicnicMat te, double x, double y, double z,
                       float partialTicks, int destroyStage, float alpha) {
        if (te.getWorld() == null) return;
        net.minecraft.block.state.IBlockState state = te.getWorld().getBlockState(te.getPos());
        if (!(state.getBlock() instanceof BlockPicnicMat)
                || !state.getValue(BlockPicnicMat.CENTER)) return;
        EnumFacing facing = state.getValue(BlockPicnicMat.FACING);
        float yaw = 0.0F;
        switch (facing) {
            case NORTH: yaw = 0.0F; break;
            case WEST: yaw = 90.0F; break;
            case SOUTH: yaw = 180.0F; break;
            case EAST: yaw = -90.0F; break;
            default: break;
        }

        MaidRenderState.beginCutout();
        try {
            // 网格编译产物 x ∈ [-1.73, 2.81]，中心在 0.54，5×5 中心格应以中心格中心对齐：
            // 上游 PicnicMatRender 把已编译到跨格坐标的网格按中心格原点平移 x, y, z 绘制；
            // 这里网格范围中心约为 0.54，平移 x-0.04 使其精确居中到中心格中心 (x+0.5)。
            BedrockFurnitureModel model =
                    BedrockFurnitureModel.get("picnic_basket");
            if (!model.quads.isEmpty()) {
                GlStateManager.pushMatrix();
                try {
                    GlStateManager.translate(x - 0.04D, y, z);
                    Minecraft.getMinecraft().getTextureManager().bindTexture(model.texture);
                    float brightness = 1.0F;
                    int packedLight = te.getWorld().getCombinedLight(te.getCenterPos(), 0);
                    int sky = (packedLight >> 20) & 0xF;
                    int blk = (packedLight >> 4) & 0xF;
                    brightness = Math.max(sky, blk) / 15.0F;
                    net.minecraft.client.renderer.Tessellator tess = net.minecraft.client.renderer.Tessellator.getInstance();
                    net.minecraft.client.renderer.BufferBuilder buf = tess.getBuffer();
                    buf.begin(GL11.GL_QUADS, net.minecraft.client.renderer.vertex.DefaultVertexFormats.POSITION_TEX_COLOR);
                    for (BedrockFurnitureModel.Quad q : model.quads) {
                        float l = Math.min(1.0F, q.light * (0.35F + 0.65F * brightness));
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
                }
            }
        } finally {
            try { MaidRenderState.endCutout(); } catch (RuntimeException ignored) {}
        }

        Minecraft mc = Minecraft.getMinecraft();
        RenderHelper.enableStandardItemLighting();
        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(x + 0.5D, y + 0.11D, z + 0.5D);
            GlStateManager.rotate(yaw, 0.0F, 1.0F, 0.0F);
            for (int i = 0; i < 9; i++) {
                ItemStack stack = te.getStackInSlot(i);
                if (stack.isEmpty() || i == 0) continue;
                int idx = Math.min(i, SLOT_POSITIONS.length - 1);
                GlStateManager.pushMatrix();
                GlStateManager.translate(SLOT_POSITIONS[idx][0], 0.0D, SLOT_POSITIONS[idx][1]);
                GlStateManager.scale(0.42F, 0.42F, 0.42F);
                mc.getRenderItem().renderItem(stack, ItemCameraTransforms.TransformType.GROUND);
                GlStateManager.popMatrix();
            }
        } finally {
            GlStateManager.popMatrix();
            RenderHelper.disableStandardItemLighting();
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    @Override
    public boolean isGlobalRenderer(TileEntityPicnicMat te) {
        return true;
    }
}
