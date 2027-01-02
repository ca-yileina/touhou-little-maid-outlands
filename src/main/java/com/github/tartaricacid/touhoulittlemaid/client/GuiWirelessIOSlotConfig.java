package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.network.MaidSkinNetwork;
import com.github.tartaricacid.touhoulittlemaid.network.WirelessIOSlotConfigPackage;
import com.github.tartaricacid.touhoulittlemaid.playbook.WirelessIOFilterPolicy;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.io.IOException;

/** 女仆背包 36 槽禁用设置页：× = 不参与搬运。确认才发包，取消保持原配置。 */
@SideOnly(Side.CLIENT)
public final class GuiWirelessIOSlotConfig extends GuiScreen {

    private static final int COLS = 6;
    private final GuiWirelessIO parent;
    private boolean[] data;
    private int left;
    private int top;

    public GuiWirelessIOSlotConfig(GuiWirelessIO parent, boolean[] initial) {
        this.parent = parent;
        this.data = WirelessIOFilterPolicy.padSlotConfig(initial);
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        this.left = (this.width - 155) / 2;
        this.top = (this.height - 160) / 2;
        for (int i = 0; i < WirelessIOFilterPolicy.MAX_BACKPACK_SLOTS; i++) {
            int col = i % COLS;
            int row = i / COLS;
            this.buttonList.add(new GuiButton(i, this.left + 8 + col * 18, this.top + 28 + row * 18,
                    16, 18, label(i)));
        }
        this.buttonList.add(new GuiButton(100, this.left, this.top + 140, 60, 20, I18n.format("gui.done")));
        this.buttonList.add(new GuiButton(101, this.left + 80, this.top + 140, 60, 20, I18n.format("gui.cancel")));
    }

    private String label(int index) {
        return I18n.format(this.data[index]
                ? "gui.touhou_little_maid.wireless_io.slot_config.disabled"
                : "gui.touhou_little_maid.wireless_io.slot_config.enabled");
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (button.id == 100) {
            MaidSkinNetwork.CHANNEL.sendToServer(new WirelessIOSlotConfigPackage(this.data));
            this.mc.displayGuiScreen(this.parent);
            return;
        }
        if (button.id == 101) {
            this.mc.displayGuiScreen(this.parent);
            return;
        }
        if (button.id >= 0 && button.id < WirelessIOFilterPolicy.MAX_BACKPACK_SLOTS) {
            this.data = WirelessIOFilterPolicy.toggleSlot(this.data, button.id);
            button.displayString = label(button.id);
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawRect(this.left - 2, this.top - 2, this.left + 157, this.top + 162, 0xD0202830);
        drawCenteredString(this.fontRenderer,
                I18n.format("gui.touhou_little_maid.wireless_io.slot_config.title"),
                this.width / 2, this.top + 10, 0xFFAA00);
        drawCenteredString(this.fontRenderer,
                I18n.format("gui.touhou_little_maid.wireless_io.slot_config.hint"),
                this.width / 2, this.top + 124, 0xAAAAAA);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
