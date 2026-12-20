package com.github.tartaricacid.touhoulittlemaid.client.gui;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;

/**
 * <b>缺少 Patchouli 时的提示页</b> —— 对齐 26.1
 * {@code client/gui/mod/PatchouliWarningScreen}。
 *
 * <p>女仆主界面点「任务手册」但没装 Patchouli 时打开：说明需要安装
 * Patchouli、提供下载按钮与返回按钮，不再静默无反应。
 */
public final class PatchouliWarningScreen extends GuiScreen {

    public static final String PATCHOULI_URL =
            "https://www.curseforge.com/minecraft/mc-mods/patchouli";

    private static final int BTN_DOWNLOAD = 0;
    private static final int BTN_BACK = 1;

    private final GuiScreen parent;

    public PatchouliWarningScreen(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        int x = (this.width - 200) / 2;
        int y = this.height / 2;
        this.buttonList.add(new GuiButton(BTN_DOWNLOAD, x, y,
                200, 20, I18n.format("gui.touhou_little_maid.patchouli_warning.download")));
        this.buttonList.add(new GuiButton(BTN_BACK, x, y + 28,
                200, 20, I18n.format("gui.touhou_little_maid.patchouli_warning.back")));
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (button.id == BTN_DOWNLOAD) {
            openUrl(PATCHOULI_URL);
        } else if (button.id == BTN_BACK) {
            this.mc.displayGuiScreen(this.parent);
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        this.drawCenteredString(this.fontRenderer, "Patchouli",
                this.width / 2, this.height / 2 - 56, 0xFFFFFF);
        String tips = I18n.format("gui.touhou_little_maid.patchouli_warning.tips");
        int y = this.height / 2 - 34;
        for (String line : this.fontRenderer.listFormattedStringToWidth(tips, 260)) {
            this.drawCenteredString(this.fontRenderer, line, this.width / 2, y, 0xE0E0E0);
            y += 10;
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private static void openUrl(String url) {
        try {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().browse(URI.create(url));
            }
        } catch (Throwable t) {
            TouhouLittleMaid.LOGGER.warn("[TLM/patchouli] 无法打开下载链接 {}: {}", url, t.toString());
        }
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
