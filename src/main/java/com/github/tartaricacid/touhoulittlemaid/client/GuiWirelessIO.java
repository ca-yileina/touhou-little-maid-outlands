package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiSprite;
import com.github.tartaricacid.touhoulittlemaid.inventory.ContainerWirelessIO;
import com.github.tartaricacid.touhoulittlemaid.network.ClientWirelessIOState;
import com.github.tartaricacid.touhoulittlemaid.network.MaidSkinNetwork;
import com.github.tartaricacid.touhoulittlemaid.network.WirelessIOFilterSlotPackage;
import com.github.tartaricacid.touhoulittlemaid.network.WirelessIOGuiPackage;
import com.github.tartaricacid.touhoulittlemaid.playbook.WirelessIOFilterPolicy;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.io.IOException;

/** 无线 IO（隙间）物流配置界面：9 格过滤幽灵槽 + 方向 / 黑白名单 / 槽位设置。 */
@SideOnly(Side.CLIENT)
public final class GuiWirelessIO extends GuiContainer {

    private static final int FILTER_X = 62;
    private static final int FILTER_Y = 18;
    private static final int CELL = 18;
    private static final int GRID = CELL * 3;

    private final ContainerWirelessIO container;
    private ClientWirelessIOState.Snapshot state;
    private GuiButton ioButton;
    private GuiButton filterButton;

    public GuiWirelessIO(ContainerWirelessIO container) {
        super(container);
        this.container = container;
        this.xSize = 176;
        this.ySize = 166;
    }

    @Override
    public void initGui() {
        super.initGui();
        loadState();
        this.buttonList.clear();
        ioButton = new GuiButton(0, this.guiLeft + 8, this.guiTop + 18, 50, 20, "");
        filterButton = new GuiButton(1, this.guiLeft + 118, this.guiTop + 18, 50, 20, "");
        GuiButton configButton = new GuiButton(2, this.guiLeft + 118, this.guiTop + 42, 50, 20,
                I18n.format("gui.touhou_little_maid.wireless_io.short.config_slot"));
        this.buttonList.add(ioButton);
        this.buttonList.add(filterButton);
        this.buttonList.add(configButton);
        updateButtonLabels();
    }

    private void loadState() {
        this.state = ClientWirelessIOState.get(this.mc.player.getUniqueID());
        if (this.state == null) {
            this.state = ClientWirelessIOState.fromHeld(this.mc.player.getHeldItemMainhand());
        }
    }

    /** 由 S→C 全量状态包触发；只刷新显示，不重建整个界面。 */
    public void refreshState() {
        loadState();
        updateButtonLabels();
    }

    private void updateButtonLabels() {
        if (this.state == null) return;
        if (ioButton != null) {
            ioButton.displayString = I18n.format(this.state.maidToChest
                    ? "gui.touhou_little_maid.wireless_io.short.maid_to_chest"
                    : "gui.touhou_little_maid.wireless_io.short.chest_to_maid");
        }
        if (filterButton != null) {
            filterButton.displayString = I18n.format(this.state.blacklist
                    ? "gui.touhou_little_maid.wireless_io.short.blacklist"
                    : "gui.touhou_little_maid.wireless_io.short.whitelist");
        }
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (this.state == null) return;
        if (button.id == 0) {
            MaidSkinNetwork.CHANNEL.sendToServer(
                    new WirelessIOGuiPackage(!this.state.maidToChest, this.state.blacklist));
        } else if (button.id == 1) {
            MaidSkinNetwork.CHANNEL.sendToServer(
                    new WirelessIOGuiPackage(this.state.maidToChest, !this.state.blacklist));
        } else if (button.id == 2) {
            this.mc.displayGuiScreen(new GuiWirelessIOSlotConfig(this, this.state.slotDisabled));
        }
    }

    private int filterIndexAt(int mouseX, int mouseY) {
        int relX = mouseX - this.guiLeft - FILTER_X;
        int relY = mouseY - this.guiTop - FILTER_Y;
        if (relX < 0 || relY < 0 || relX >= GRID || relY >= GRID) return -1;
        return (relY / CELL) * 3 + (relX / CELL);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        int index = filterIndexAt(mouseX, mouseY);
        if (index >= 0 && index < WirelessIOFilterPolicy.FILTER_SLOTS) {
            ItemStack send = ItemStack.EMPTY;
            if (mouseButton == 0 && this.mc.player != null
                    && !this.mc.player.inventory.getItemStack().isEmpty()) {
                send = this.mc.player.inventory.getItemStack().copy();
                send.setCount(1);
            }
            MaidSkinNetwork.CHANNEL.sendToServer(new WirelessIOFilterSlotPackage(index, send));
            return;
        }
        super.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int mouseX, int mouseY) {
        drawRect(this.guiLeft, this.guiTop, this.guiLeft + this.xSize, this.guiTop + this.ySize, 0xFFC6C6C6);
        drawRect(this.guiLeft + 2, this.guiTop + 2, this.guiLeft + this.xSize - 2, this.guiTop + this.ySize - 2, 0xFF8B8B8B);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        for (Slot slot : this.inventorySlots.inventorySlots) {
            GuiSprite.blit(GuiSprite.MAID_GUI_SLOT,
                    this.guiLeft + slot.xPos - 1, this.guiTop + slot.yPos - 1, 0, 0, 18, 18);
        }
        for (int i = 0; i < WirelessIOFilterPolicy.FILTER_SLOTS; i++) {
            int x = this.guiLeft + FILTER_X + (i % 3) * CELL;
            int y = this.guiTop + FILTER_Y + (i / 3) * CELL;
            GuiSprite.blit(GuiSprite.MAID_GUI_SLOT, x - 1, y - 1, 0, 0, 18, 18);
        }
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        this.fontRenderer.drawString(
                I18n.format("container.touhou_little_maid.wireless_io"), 8, 6, 0x404040);
        this.fontRenderer.drawString(
                I18n.format("container.inventory"), 8, this.ySize - 96 + 2, 0x404040);
        if (this.state == null) return;
        for (int i = 0; i < WirelessIOFilterPolicy.FILTER_SLOTS; i++) {
            ItemStack s = this.state.filters[i];
            if (s == null || s.isEmpty()) continue;
            int x = FILTER_X + (i % 3) * CELL;
            int y = FILTER_Y + (i / 3) * CELL;
            this.itemRender.renderItemAndEffectIntoGUI(s, x, y);
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        super.drawScreen(mouseX, mouseY, partialTicks);
        int index = filterIndexAt(mouseX, mouseY);
        if (index >= 0 && this.state != null && index < this.state.filters.length) {
            ItemStack s = this.state.filters[index];
            if (s != null && !s.isEmpty()) this.renderToolTip(s, mouseX, mouseY);
        }
    }
}
