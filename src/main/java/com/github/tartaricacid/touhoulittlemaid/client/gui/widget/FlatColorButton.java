package com.github.tartaricacid.touhoulittlemaid.client.gui.widget;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.renderer.GlStateManager;

/**
 * <b>平色按钮</b> —— 对齐 26.1
 * {@code client/gui/widget/button/FlatColorButton}。
 *
 * <p>上游用 {@code fillGradient} 画深灰底 + 四边高亮描边，文字固定
 * {@code 0xFFF3EFE0}。1.12.2 没有 {@code fillGradient} 的 1:1 等价物，
 * 改用 {@link Gui#drawRect} 画实色，观感一致。
 */
public class FlatColorButton extends GuiButton {

    /** 26.1 的选中蓝／底色／描边／文字色。 */
    private static final int COLOR_SELECTED = 0xFF1E90FF;
    private static final int COLOR_BASE = 0xFF434242;
    private static final int COLOR_BORDER = 0xFFF3EFE0;
    private static final int COLOR_TEXT = 0xFFF3EFE0;

    private boolean selected;

    public FlatColorButton(int id, int x, int y, int w, int h, String text) {
        super(id, x, y, w, h, text);
    }

    public void setSelected(boolean value) { this.selected = value; }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
        if (!this.visible) return;
        this.hovered = mouseX >= this.x && mouseY >= this.y
                && mouseX < this.x + this.width && mouseY < this.y + this.height;

        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        Gui.drawRect(this.x, this.y, this.x + this.width, this.y + this.height,
                this.selected ? COLOR_SELECTED : COLOR_BASE);

        if (this.hovered) {
            Gui.drawRect(this.x, this.y + 1, this.x + 1, this.y + this.height - 1, COLOR_BORDER);
            Gui.drawRect(this.x, this.y, this.x + this.width, this.y + 1, COLOR_BORDER);
            Gui.drawRect(this.x + this.width - 1, this.y + 1,
                    this.x + this.width, this.y + this.height - 1, COLOR_BORDER);
            Gui.drawRect(this.x, this.y + this.height - 1,
                    this.x + this.width, this.y + this.height, COLOR_BORDER);
        }
        GlStateManager.disableBlend();

        // 分类按钮只有 52px 宽，长文案（尤其英文）居中画会左右溢出按钮边框，
        // 因此先按可用宽度截断再居中——坐标与颜色不变。
        String text = mc.fontRenderer.trimStringToWidth(this.displayString,
                Math.max(8, this.width - 4));
        this.drawCenteredString(mc.fontRenderer, text,
                this.x + this.width / 2, this.y + (this.height - 8) / 2, COLOR_TEXT);
    }
}
