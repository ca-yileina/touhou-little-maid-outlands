package com.github.tartaricacid.touhoulittlemaid.client.hud;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.RenderItem;
import net.minecraft.item.ItemStack;

/**
 * <b>r45：HUD 里画物品图标</b>（与 {@code GuiContainer#drawItemStack} 同一套 GL 状态）。
 *
 * <p>物品渲染依赖调用方先开 alpha 测试与 GUI 物品光照；漏掉任何一步，图标要么
 * 整块发黑、要么透明像素变成白块。{@code zLevel} 抬到 200 与原版快捷栏提示同层，
 * 画完恢复原值，不影响同一帧里后画的 HUD 元素。
 */
final class HudItems {

    private HudItems() { }

    static void drawItem(Minecraft mc, ItemStack stack, int x, int y) {
        RenderItem renderer = mc.getRenderItem();
        float prevZ = renderer.zLevel;
        renderer.zLevel = 200.0F;
        GlStateManager.enableAlpha();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        RenderHelper.enableGUIStandardItemLighting();
        try {
            renderer.renderItemAndEffectIntoGUI(stack, x, y);
        } finally {
            RenderHelper.disableStandardItemLighting();
            GlStateManager.disableAlpha();
            renderer.zLevel = prevZ;
        }
    }
}
