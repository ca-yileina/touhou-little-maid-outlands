package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiSprite;
import com.github.tartaricacid.touhoulittlemaid.inventory.ContainerMaidStorage;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.inventory.Slot;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * <b>家具储物屏</b> —— 三个家具共用的箱子式界面。
 *
 * <p>缩放链路完全照抄 GuiMaidMain（v77 修好的那套）：
 * {@code setWorldAndResolution} 记原始宽高 → {@code initGui} 算固定 uiScale →
 * {@code drawScreen} 用 GL 矩阵缩放并把 scaled 鼠标坐标换成逻辑坐标 →
 * {@code mouse*} 直接透传（输入管线给的已经是逻辑坐标，不能再除一次）。
 * 新界面沿用同一套写法，避免重演「点击坐标双重换算」。
 */
@SideOnly(Side.CLIENT)
public class GuiMaidStorage extends GuiContainer {

    private float uiScale = 1.0F;
    private int baseW = -1;
    private int baseH = -1;

    public GuiMaidStorage(ContainerMaidStorage container) {
        super(container);
        this.xSize = 176;
        this.ySize = 114 + container.rows() * 18;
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
        this.uiScale = Math.min(1.0F,
                Math.min((physW - 8.0F) / this.xSize, (physH - 8.0F) / this.ySize));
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

    /** mouse* 直接透传：输入管线给的已是逻辑坐标，不能再除 uiScale。 */
    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws java.io.IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        super.mouseReleased(mouseX, mouseY, state);
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int button, long timeSinceLastClick) {
        super.mouseClickMove(mouseX, mouseY, button, timeSinceLastClick);
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int mouseX, int mouseY) {
        drawDefaultBackground();
        // 本工程没有上游那张箱子底图，用原版箱子同色底板 + 逐格凹槽图元，
        // 视觉与女仆主界面的槽位完全同源，不会出现「贴了一排灰补丁」的观感。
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
        this.fontRenderer.drawString(
                I18n.format("container.touhou_little_maid.storage"), 8, 6, 0x404040);
        this.fontRenderer.drawString(
                I18n.format("container.inventory"), 8, this.ySize - 96 + 2, 0x404040);
    }
}
