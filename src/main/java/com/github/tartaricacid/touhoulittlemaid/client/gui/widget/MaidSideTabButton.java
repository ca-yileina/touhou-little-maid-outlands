package com.github.tartaricacid.touhoulittlemaid.client.gui.widget;

import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiSprite;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;

import java.util.List;

/**
 * <b>右侧边栏按钮</b> —— 对齐 26.1
 * {@code client/gui/widget/button/MaidSideTabButton}。
 *
 * <p>上游常量：尺寸 {@code 26×24}；{@code V_OFFSET = 107}；
 * 按钮位于 {@code (leftPos + 251, topPos + 28 + 9 + index * 25)}；
 * 背景只在 {@code !active} 时画 {@code blit(x + 2, y, 209, 107 + top, 26, 24)}，
 * 图标始终画 {@code blit(x + 6, y + 4, 193, 107 + top + 4, 16, 16)}。
 *
 * <p>{@code top} 在 26.1 里传的是 {@code index * SPACING}（0 / 25），
 * 所以两档图标的 v 分别是 {@code 107+4=111} 与 {@code 107+25+4=136}。
 * 侧边栏底部另有一块装饰图 {@code blit(leftPos+256, topPos+37, 235, 107, 21, 50)}，
 * 由界面本体绘制，不在本控件里。
 */
public class MaidSideTabButton extends GuiButton {

    private static final int V_OFFSET = 107;

    private final int top;
    private final List<String> tooltips;
    private final boolean selected;

    public MaidSideTabButton(int buttonId, int x, int y, int index, boolean selected,
                             List<String> tooltips) {
        super(buttonId, x, y, 26, 24, "");
        this.top = V_OFFSET + index * 25;
        this.selected = selected;
        this.tooltips = tooltips == null ? List.of() : List.copyOf(tooltips);
    }

    public List<String> tooltips() { return tooltips; }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
        if (!this.visible) return;
        this.hovered = mouseX >= this.x && mouseY >= this.y
                && mouseX < this.x + this.width && mouseY < this.y + this.height;

        // 上游语义：只有「非当前页」才画高亮底图，当前页保持凹陷观感
        if (!this.selected) {
            GuiSprite.blit(GuiSprite.MAID_GUI_SIDE, this.x + 2, this.y, 209, this.top,
                    this.width, this.height);
        }
        GuiSprite.blit(GuiSprite.MAID_GUI_SIDE, this.x + 6, this.y + 4, 193, this.top + 4, 16, 16);
    }
}
