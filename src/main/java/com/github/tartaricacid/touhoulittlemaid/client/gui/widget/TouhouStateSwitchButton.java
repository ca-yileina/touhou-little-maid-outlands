package com.github.tartaricacid.touhoulittlemaid.client.gui.widget;

import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiSprite;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.util.ResourceLocation;

/**
 * <b>状态开关按钮</b> —— 对齐 26.1
 * {@code client/gui/widget/button/TouhouStateSwitchButton}。
 *
 * <p>与普通贴图按钮的区别：开/关不是「正常/禁用」，而是 u 偏移；
 * 悬停只在 v 上偏移。主界面的「家/拾取/骑乘」三个开关就是它。
 */
public class TouhouStateSwitchButton extends GuiButton {

    private boolean triggered;
    private final int u;
    private final int v;
    private final int uDiff;
    private final int vDiff;
    private final ResourceLocation texture;

    public TouhouStateSwitchButton(int id, int x, int y, int w, int h, boolean triggered,
                                   int u, int v, int uDiff, int vDiff,
                                   ResourceLocation texture) {
        super(id, x, y, w, h, "");
        this.triggered = triggered;
        this.u = u;
        this.v = v;
        this.uDiff = uDiff;
        this.vDiff = vDiff;
        this.texture = texture;
    }

    public boolean isTriggered() { return triggered; }

    public void setTriggered(boolean value) { this.triggered = value; }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
        if (!this.visible) return;
        this.hovered = mouseX >= this.x && mouseY >= this.y
                && mouseX < this.x + this.width && mouseY < this.y + this.height;

        int uu = this.triggered ? this.u + this.uDiff : this.u;
        int vv = this.hovered ? this.v + this.vDiff : this.v;
        GuiSprite.blit(this.texture, this.x, this.y, uu, vv, this.width, this.height);
    }
}
