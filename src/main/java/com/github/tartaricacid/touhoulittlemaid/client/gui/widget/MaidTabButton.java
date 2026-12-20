package com.github.tartaricacid.touhoulittlemaid.client.gui.widget;

import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiSprite;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;

/**
 * <b>主界面页签按钮</b> —— 对齐 26.1
 * {@code client/gui/widget/button/MaidTabButton}。
 *
 * <p>贴图 {@code maid_gui_side.png}：未选中的页签画 24×26 的选中态底图，
 * 图标固定画在 {@code (u, 47, 16, 16)}。三个页签的 u 分别是
 * 107 / 132 / 157（主界面 / 任务配置 / 女仆配置），与上游 {@code MaidTabs} 一致。
 */
public class MaidTabButton extends GuiButton {

    private final int u;
    /**
     * 是否是当前页。
     *
     * <p>v42 之前借用 {@code enabled=false} 表示选中（上游写法），但 1.12.2 的
     * {@code GuiScreen} 会在多处置位 / 读取 {@code enabled}，配置页实测出现
     * 「当前页高亮跑到第一个页签」的错位。改成独立布尔值，渲染与点击彻底解耦：
     * 选中页照样可点（点了只是重开同一页），不会再影响底图。
     */
    private boolean selected;
    private static boolean LOGGED;

    public MaidTabButton(int id, int x, int y, int u) {
        super(id, x, y, 24, 26, "");
        this.u = u;
    }

    public MaidTabButton setSelected(boolean selected) {
        this.selected = selected;
        return this;
    }

    public boolean isSelected() { return this.selected; }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
        if (!this.visible) return;
        this.hovered = mouseX >= this.x && mouseY >= this.y
                && mouseX < this.x + this.width && mouseY < this.y + this.height;

        // 一次性渲染日志：定位「高亮画到第一个页签」的问题
        if (!LOGGED) {
            LOGGED = true;
            com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.LOGGER.info(
                    "[TLM/gui] draw tab u={} x={} y={} selected={} enabled={} visible={}",
                    this.u, this.x, this.y, this.selected, this.enabled, this.visible);
        }
        // 当前页签用「按下」底图表示选中
        if (this.selected) {
            GuiSprite.blit(GuiSprite.MAID_GUI_SIDE, this.x, this.y,
                    this.u, 21, this.width, this.height);
        }
        GuiSprite.blit(GuiSprite.MAID_GUI_SIDE, this.x + 4, this.y + 6,
                this.u, 47, 16, 16);
    }
}
