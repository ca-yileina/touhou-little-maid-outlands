package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.block.TileEntityMaidAltar;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;

/**
 * <b>祭坛的 6 个漂浮物品</b>。
 *
 * <p>上游 {@code AltarRenderer} 干两件事：画 220 个 bedrock 立方体组成的祭坛本体，
 * 以及画可放置位上的漂浮物品。本项目<b>只做后者</b>，原因写在
 * {@link TileEntityMaidAltar} 的类注释里：结构本身是玩家搭的原木与羊毛，
 * 不需要再叠一层模型。
 *
 * <p>漂浮参数对齐上游 AltarRenderer：高度 1.25 格、上下 ±0.1 的浮动、
 * 绕 Y 轴按 {@code time/10} 度旋转。
 * 相位用方块坐标做偏移，相邻格子的物品不会同步摆动。
 */
public class RenderMaidAltar extends TileEntitySpecialRenderer<TileEntityMaidAltar> {

    private static final double FLOAT_HEIGHT = 1.25D;
    private static final double FLOAT_AMPLITUDE = 0.10D;
    private static final float SCALE = 0.55F;

    @Override
    public void render(TileEntityMaidAltar te, double x, double y, double z,
                       float partialTicks, int destroyStage, float alpha) {
        BlockPos[] tops = te.topPositions();
        if (tops.length == 0) {
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        long time = System.currentTimeMillis();
        BlockPos core = te.getPos();

        GlStateManager.pushMatrix();
        GlStateManager.enableRescaleNormal();
        RenderHelper.enableStandardItemLighting();

        for (int i = 0; i < tops.length; i++) {
            ItemStack stack = te.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            BlockPos top = tops[i];
            // 相对核心方块的位置，再叠 x/y/z 的区块内偏移
            double dx = (top.getX() - core.getX()) + 0.5D;
            double dy = (top.getY() - core.getY()) + FLOAT_HEIGHT
                    + Math.sin((time + top.toLong() % 3600L) / 900.0D * Math.PI) * FLOAT_AMPLITUDE;
            double dz = (top.getZ() - core.getZ()) + 0.5D;

            // 对齐上游 AltarRenderer：rotation = (time % 3600) / 10 度
            float rotation = ((time + Math.abs(top.toLong()) % 3600L) % 3600L) / 10.0F;

            GlStateManager.pushMatrix();
            GlStateManager.translate(x + dx, y + dy, z + dz);
            GlStateManager.rotate(rotation, 0.0F, 1.0F, 0.0F);
            GlStateManager.scale(SCALE, SCALE, SCALE);
            mc.getRenderItem().renderItem(stack, ItemCameraTransforms.TransformType.GROUND);
            GlStateManager.popMatrix();
        }

        RenderHelper.disableStandardItemLighting();
        GlStateManager.disableRescaleNormal();
        GlStateManager.popMatrix();
    }

    /** 结构有 8 格宽，默认的 1×1×1 剔除盒会让物品走到边缘就消失。 */
    @Override
    public boolean isGlobalRenderer(TileEntityMaidAltar te) {
        return true;
    }
}
