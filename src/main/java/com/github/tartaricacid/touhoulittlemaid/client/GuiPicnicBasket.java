package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiSprite;
import com.github.tartaricacid.touhoulittlemaid.inventory.ContainerPicnicBasket;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.inventory.Slot;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** 野餐篮 / 野餐垫 9 格食物屏（布局与缩放链路照抄 {@link GuiMaidStorage}）。 */
@SideOnly(Side.CLIENT)
public class GuiPicnicBasket extends GuiContainer {

    private float uiScale = 1.0F;
    private int baseW = -1;
    private int baseH = -1;

    public GuiPicnicBasket(ContainerPicnicBasket container) {
        super(container);
        this.xSize = 176;
        this.ySize = 132;
    }

    @Override
    public void setWorldAndResolution(net.minecraft.client.Minecraft mc, int w, int h) {
        this.baseW = w;
        this.baseH = h;
        super.setWorldAndResolution(mc, w, h);
    }

    @Override
    public void initGui() {
        int physW = Math.max(1, this.baseW > 0 ? this.baseW : this.width);
        int physH = Math.max(1, this.baseH > 0 ? this.baseH : this.height);
        this.uiScale = Math.min(1.0F, Math.min((physW - 8.0F) / this.xSize, (physH - 8.0F) / this.ySize));
        this.uiScale = Math.max(0.35F, this.uiScale);
        this.width = Math.max(this.xSize, Math.round(physW / this.uiScale));
        this.height = Math.max(this.ySize, Math.round(physH / this.uiScale));
        super.initGui();
    }

    private int uiX(int x) { return Math.round(x / this.uiScale); }
    private int uiY(int y) { return Math.round(y / this.uiScale); }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        boolean scaled = this.uiScale < 0.999F;
        if (scaled) {
            GlStateManager.pushMatrix();
            GlStateManager.scale(this.uiScale, this.uiScale, 1.0F);
        }
        try {
            super.drawScreen(uiX(mouseX), uiY(mouseY), partialTicks);
        } finally {
            if (scaled) GlStateManager.popMatrix();
        }
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int mouseX, int mouseY) {
        drawDefaultBackground();
        drawRect(this.guiLeft, this.guiTop,
                this.guiLeft + this.xSize, this.guiTop + this.ySize, 0xFFC6C6C6);
        drawRect(this.guiLeft + 2, this.guiTop + 2,
                this.guiLeft + this.xSize - 2, this.guiTop + this.ySize - 2, 0xFF8B8B8B);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        for (Slot slot : this.inventorySlots.inventorySlots) {
            GuiSprite.blit(GuiSprite.MAID_GUI_SLOT,
                    this.guiLeft + slot.xPos - 1, this.guiTop + slot.yPos - 1, 0, 0, 18, 18);
        }
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        this.fontRenderer.drawString(I18n.format("container.touhou_little_maid.picnic_mat"), 8, 6, 0x404040);
        this.fontRenderer.drawString(I18n.format("container.inventory"), 8, 35, 0x404040);
    }
}
