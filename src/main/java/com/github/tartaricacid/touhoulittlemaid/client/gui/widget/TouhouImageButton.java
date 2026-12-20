package com.github.tartaricacid.touhoulittlemaid.client.gui.widget;

import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiSprite;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.util.ResourceLocation;

/**
 * <b>贴图按钮</b> —— 逐字对齐 26.1
 * {@code client/gui/widget/button/TouhouImageButton}。
 *
 * <p>三态取自同一张图集的相邻行：正常 {@code v}、悬停 {@code v+diff}、
 * 禁用 {@code v+diff*2}。这正是上游 {@code renderTexture} 的取图逻辑。
 */
public class TouhouImageButton extends GuiButton {

    protected final ResourceLocation texture;
    protected final int u;
    protected final int v;
    protected final int vDiff;
    protected final int texW;
    protected final int texH;

    public TouhouImageButton(int id, int x, int y, int w, int h,
                             int u, int v, int vDiff, ResourceLocation texture) {
        this(id, x, y, w, h, u, v, vDiff, texture, GuiSprite.ATLAS, GuiSprite.ATLAS);
    }

    public TouhouImageButton(int id, int x, int y, int w, int h,
                             int u, int v, int vDiff, ResourceLocation texture,
                             int texW, int texH) {
        super(id, x, y, w, h, "");
        this.texture = texture;
        this.u = u;
        this.v = v;
        this.vDiff = vDiff;
        this.texW = texW;
        this.texH = texH;
    }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
        if (!this.visible) return;
        this.hovered = mouseX >= this.x && mouseY >= this.y
                && mouseX < this.x + this.width && mouseY < this.y + this.height;

        int vv = this.v;
        if (!this.enabled) {
            vv = this.v + this.vDiff * 2;
        } else if (this.hovered) {
            vv = this.v + this.vDiff;
        }
        GuiSprite.blit(this.texture, this.x, this.y, this.u, vv,
                this.width, this.height, this.texW, this.texH);
    }
}
