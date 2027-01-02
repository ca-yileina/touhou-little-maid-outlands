package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.network.ClientSchedulePosCache;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;

/** 三槽岗位查看页（纯客户端 Screen）。 */
public final class GuiCheckSchedulePos extends GuiScreen {

    private final int maidEntityId;
    private final java.util.UUID maidUuid;

    public GuiCheckSchedulePos(int maidEntityId, java.util.UUID maidUuid) {
        this.maidEntityId = maidEntityId;
        this.maidUuid = maidUuid;
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        int cx = this.width / 2;
        int cy = this.height / 2;
        this.buttonList.add(new GuiButton(1, cx - 100, cy + 62, 200, 20,
                I18n.format("gui.touhou_little_maid.return")));
    }

    @Override
    public void actionPerformed(GuiButton button) {
        if (button.id == 1) this.mc.displayGuiScreen(null);
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == 1) this.mc.displayGuiScreen(null);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        int cx = this.width / 2;
        int cy = this.height / 2;
        drawCenteredString(this.fontRenderer, I18n.format("gui.touhou_little_maid.schedule_pos.title"),
                cx, cy - 95, 0xFFAA00);
        drawRect(cx - 165, cy - 78, cx + 165, cy + 50, 0xC0202830);
        drawRect(cx - 165, cy - 78, cx + 165, cy - 76, 0xFFAA00);

        ClientSchedulePosCache.Snapshot snap = ClientSchedulePosCache.get(this.maidUuid);
        int y = cy - 68;
        int line = this.fontRenderer.FONT_HEIGHT + 4;
        if (snap == null) {
            drawCenteredString(this.fontRenderer, I18n.format("gui.touhou_little_maid.schedule_pos.loading"),
                    cx, y, 0xAAAAAA);
        } else {
            String status = snap.configured
                    ? I18n.format("gui.touhou_little_maid.schedule_pos.configured", snap.dimension)
                    : I18n.format("gui.touhou_little_maid.schedule_pos.unconfigured");
            drawCenteredString(this.fontRenderer, status, cx, y, snap.configured ? 0x55FF55 : 0xAAAAAA);
            y += line + 4;
            drawSlotRow(y, I18n.format("message.touhou_little_maid.kappa_compass.slot.work"),
                    snap.work, snap.workRadius, 0xFF5555);
            y += line + 8;
            drawSlotRow(y, I18n.format("message.touhou_little_maid.kappa_compass.slot.idle"),
                    snap.idle, snap.idleRadius, 0x55FF55);
            y += line + 8;
            drawSlotRow(y, I18n.format("message.touhou_little_maid.kappa_compass.slot.rest"),
                    snap.rest, snap.restRadius, 0x55AAFF);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private void drawSlotRow(int y, String label, int[] pos, int radius, int color) {
        int cx = this.width / 2;
        String coord = pos == null ? "--, --, --" : pos[0] + ", " + pos[1] + ", " + pos[2];
        drawString(this.fontRenderer, label + ":  (" + coord + ")   r=" + radius, cx - 140, y, color);
    }
}
