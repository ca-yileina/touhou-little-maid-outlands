package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.block.TileEntityMaidShrine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.item.ItemStack;

/**
 * <b>地灵龛（神龛）供奉物品的旋转渲染</b> —— 对齐 26.1 {@code ShrineRenderer}。
 *
 * <p>上游 {@code ShrineRenderer.submit} 干两件事：用
 * {@code SimpleBedrockModel} + {@code entityCutout} 画神龛本体，以及当
 * {@code state.hasItem} 时在
 * <pre>
 *   translate(0.5, 1.625, 0.5)
 *   mulPose(Axis.YN.rotationDegrees(itemRotation))   // (gameTime + partialTick) % 360
 *   itemRenderState.submit(..., ItemDisplayContext.GROUND, ...)
 * </pre>
 * 画一枚匀速旋转的供奉胶片。本项目本体已由 {@code shrine.json} +
 * {@code CUTOUT} 层如实还原，这里只补那枚胶片。
 *
 * <p><b>v95 修正（用户指出「放置胶片的位置也错位了」）</b>：v94 有三处硬伤
 * <ol>
 *   <li>直接照抄高版本 pose 的 {@code 1.625}，但本项目神龛本体几何顶是
 *       <b>23/16 = 1.4375 格</b>，上游本体（Z 翻转 180 后）顶是 1.5 格；
 *       直接搬 1.625 会让胶片相对屋顶多飘 0.0625 格。</li>
 *   <li>额外叠了 {@code scale(0.55)}。上游 <b>没有</b> 额外缩放 ——
 *       1.12.2 {@code item/generated} 的 GROUND 变换本身已带
 *       {@code translation [0,2,0]}(= 0.125 格) 与 {@code scale 0.5}，
 *       再乘 0.55 会把物品压到 0.275 倍、并把抬升量缩成 0.069 格，
 *       于是胶片又小又飘，实机截图里还裂成上下两片。</li>
 *   <li>{@code isGlobalRenderer(true)} 在 1.12.2 会绕开视锥剔除，
 *       改为 false 并在 {@link TileEntityMaidShrine#getRenderBoundingBox()}
 *       里给出覆盖 2 格高的真实剔除盒，既不会俯视消失，也避免重复绘制。</li>
 * </ol>
 *
 * <p>现在：高度 {@code 23/16 + 0.125 = 1.5625} 与上游
 * {@code 1.5 + 0.125 = 1.625} 保持同样的「屋顶上方 0.125 格」关系；
 * 不再额外缩放，GROUND 自带 0.5 倍与 0.125 格抬升，物品中心落在
 * 1.6875 格；旋转方向按上游 {@code Axis.YN} 取负。
 */
public class RenderMaidShrine extends TileEntitySpecialRenderer<TileEntityMaidShrine> {

    /**
     * 上游 translate(0.5, 1.625, 0.5) 的等价高度。
     * 上游屋顶 1.5 + 0.125；本项目屋顶 23/16 = 1.4375 + 0.125 = 1.5625。
     */
    private static final double ITEM_HEIGHT = 1.5625D;

    @Override
    public void render(TileEntityMaidShrine te, double x, double y, double z,
                       float partialTicks, int destroyStage, float alpha) {
        ItemStack stored = te.getStored();
        if (stored.isEmpty()) {
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        long gameTime = te.getWorld() == null ? 0L : te.getWorld().getTotalWorldTime();
        // 上游 Axis.YN.rotationDegrees(state.itemRotation) 是负向 Y 旋转
        float rotation = (float) -((gameTime + partialTicks) % 360.0D);

        GlStateManager.pushMatrix();
        GlStateManager.translate(x + 0.5D, y + ITEM_HEIGHT, z + 0.5D);
        GlStateManager.rotate(rotation, 0.0F, 1.0F, 0.0F);
        // 不再 scale：item/generated 的 GROUND 自带 0.5 倍缩放与 0.125 格抬升，
        // 额外缩放会让胶片偏小、位置偏移。
        GlStateManager.enableRescaleNormal();
        RenderHelper.enableStandardItemLighting();
        try {
            mc.getRenderItem().renderItem(stored,
                    ItemCameraTransforms.TransformType.GROUND);
        } finally {
            RenderHelper.disableStandardItemLighting();
            GlStateManager.disableRescaleNormal();
        }
        GlStateManager.popMatrix();
    }

    /**
     * v94 用 {@code isGlobalRenderer(true)} 绕开剔除，实机截图里胶片被画成
     * 上下两片。现在改回常规剔除，由
     * {@link TileEntityMaidShrine#getRenderBoundingBox()} 给出覆盖 2 格高
     * 的真实剔除盒，既能完整显示又不会被重复绘制。
     */
    @Override
    public boolean isGlobalRenderer(TileEntityMaidShrine te) {
        return false;
    }
}
