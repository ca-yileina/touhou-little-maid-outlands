package com.github.tartaricacid.touhoulittlemaid.client.gui.widget;

import com.github.tartaricacid.touhoulittlemaid.sound.MaidSoundCatalog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;

/**
 * <b>声音预览事件行</b> —— 对齐 26.1 {@code SoundElementButton}（152×12）。
 *
 * <p>上游每行三段：左侧「▷」播放符、事件中文名、右侧「N♫」（该事件在这个
 * 包里挂了多少段 ogg）。奇数行叠一层浅灰以分隔，hover 时四边高亮。
 * 试听由 {@code GuiMaidSoundPack} 在点击回调里驱动，本类只负责呈现与命中。
 */
public final class SoundEventRow extends GuiButton {

    public static final int ROW_W = 152;
    public static final int ROW_H = 12;

    private static final int COLOR_EVEN = 0xFF434242;
    private static final int COLOR_ODD = 0x5F9E9E9E;
    private static final int COLOR_BORDER = 0xFFF3EFE0;
    private static final int COLOR_PLAY = 0xFFE0E0E0;
    private static final int COLOR_NAME = 0xFFFAFAFA;
    private static final int COLOR_COUNT = 0xFFCCCCCC;

    private final String baseKey;
    private final boolean odd;

    public SoundEventRow(int id, int x, int y, String baseKey, String label,
                         int sampleCount, boolean odd) {
        super(id, x, y, ROW_W, ROW_H, label);
        this.baseKey = baseKey;
        this.odd = odd;
        this.sampleCount = sampleCount;
    }

    private final int sampleCount;

    public String baseKey() { return baseKey; }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
        if (!this.visible) return;
        this.hovered = mouseX >= this.x && mouseY >= this.y
                && mouseX < this.x + this.width && mouseY < this.y + this.height;

        Gui.drawRect(this.x, this.y, this.x + this.width, this.y + this.height,
                this.odd ? COLOR_ODD : COLOR_EVEN);
        if (this.hovered) {
            Gui.drawRect(this.x, this.y + 1, this.x + 1, this.y + this.height - 1, COLOR_BORDER);
            Gui.drawRect(this.x, this.y, this.x + this.width, this.y + 1, COLOR_BORDER);
            Gui.drawRect(this.x + this.width - 1, this.y + 1,
                    this.x + this.width, this.y + this.height - 1, COLOR_BORDER);
            Gui.drawRect(this.x, this.y + this.height - 1,
                    this.x + this.width, this.y + this.height, COLOR_BORDER);
        }

        int textY = this.y + (this.height - 8) / 2;
        mc.fontRenderer.drawString("▷", this.x + 5, textY, COLOR_PLAY, false);
        String label = mc.fontRenderer.trimStringToWidth(
                this.displayString, this.width - 40);
        mc.fontRenderer.drawString(label, this.x + 15, textY, COLOR_NAME, false);

        String count = sampleCount + "♫";
        mc.fontRenderer.drawString(count,
                this.x + this.width - mc.fontRenderer.getStringWidth(count) - 5,
                textY, COLOR_COUNT, false);
    }

    /** 供 tooltip 使用：这一行能否真的播放（有 ogg 才画提示）。 */
    public boolean hasSamples() {
        return sampleCount > 0;
    }

    /**
     * 供 Screen 读取 hover 状态。{@code GuiButton.hovered} 是 {@code protected}，
     * 只有 {@code GuiButton} 子类能直接访问，而 GUI 屏幕是 {@code GuiScreen}
     * 子类，因此这里显式开一个 public getter，避免跨类访问 protected 字段。
     */
    public boolean isHovered() {
        return this.hovered;
    }

    /** 事件中文名的单一来源在 {@link MaidSoundCatalog#eventLabel(String)}。 */
    public static String labelOf(String baseKey) {
        return MaidSoundCatalog.eventLabel(baseKey);
    }
}
