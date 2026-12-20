package com.github.tartaricacid.touhoulittlemaid.client.gui.widget;

import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiSprite;
import com.github.tartaricacid.touhoulittlemaid.sound.MaidSoundCatalog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.renderer.GlStateManager;

import java.util.List;

/**
 * <b>声音包卡片</b> —— 逐像素对齐 26.1 {@code SoundPackButton}（230×43）。
 *
 * <p>上游卡片信息量很大：左侧 32×32 图标、包名、青色带下划线的版本号、
 * 黄色作者、绿色日期，右上角还有一个绿色对勾表示「这只女仆正在用」。
 * 旧实现只是一行居中的包名，信息全丢，也不像原项目 —— v90 按上游补回。
 *
 * <p>三种互斥状态：{@code selected}（当前点选，蓝底）、{@code inUse}
 * （与实体 {@code soundPackId} 相同，画绿勾）、hover（四边高亮描边）。
 */
public final class SoundPackCard extends GuiButton {

    /** 与上游 {@code SoundPackButton} 一致的卡片尺寸。 */
    public static final int CARD_W = 230;
    public static final int CARD_H = 43;

    private static final int COLOR_SELECTED = 0xFF1E90FF;
    private static final int COLOR_BASE = 0xFF3A3A3A;
    private static final int COLOR_BORDER = 0xFFF3EFE0;
    private static final int COLOR_NAME = 0xFFFFFFFF;
    private static final int COLOR_VERSION = 0xFF55FFFF;
    private static final int COLOR_AUTHOR = 0xFFFFAA00;
    private static final int COLOR_DATE = 0xFF55FF55;

    private final String packId;
    private boolean selected;
    private final boolean inUse;

    public SoundPackCard(int id, int x, int y, String packId, boolean selected, boolean inUse) {
        super(id, x, y, CARD_W, CARD_H, "");
        this.packId = packId;
        this.selected = selected;
        this.inUse = inUse;
    }

    public String packId() { return packId; }

    public void setSelected(boolean value) { this.selected = value; }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
        if (!this.visible) return;
        this.hovered = mouseX >= this.x && mouseY >= this.y
                && mouseX < this.x + this.width && mouseY < this.y + this.height;

        // 卡片底：选中蓝 / 常态深灰
        Gui.drawRect(this.x, this.y, this.x + this.width, this.y + this.height,
                this.selected ? COLOR_SELECTED : COLOR_BASE);
        if (this.hovered) {
            drawBorder(this.x, this.y, this.width, this.height, COLOR_BORDER);
        }

        drawIcon(mc);
        drawInUseCheck(mc);
        drawText(mc);
    }

    /** 32×32 图标：默认包用上游女仆头像，其余用图集里的蓝底音符。 */
    private void drawIcon(Minecraft mc) {
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        if (MaidSoundCatalog.DEFAULT_PACK.equals(packId)) {
            // 女仆头像是独立的 32×32 图集，直接整张画
            GuiSprite.blit(GuiSprite.MAID_SOUND_DEFAULT_ICON,
                    this.x + 4, this.y + 5, 0, 0, 32, 32, 32, 32);
        } else {
            // 蓝底音符在 256×256 图集的 (0,16)，尺寸 32×32
            GuiSprite.blit(GuiSprite.MAID_CUSTOM_SOUND,
                    this.x + 4, this.y + 5, 0, 16, 32, 32);
        }
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** 使用中对勾：26.1 图集 (32,0,16,16) 的绿色对勾，画在卡片右侧。 */
    private void drawInUseCheck(Minecraft mc) {
        if (!inUse) return;
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GuiSprite.blit(GuiSprite.MAID_CUSTOM_SOUND,
                this.x + this.width - 20, this.y + 13, 32, 0, 16, 16);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** 名称 / 版本 / 作者 / 日期四行，颜色与上游一致，全部按卡片宽限宽。 */
    private void drawText(Minecraft mc) {
        int tx = this.x + 42;
        int ty = this.y + 7;
        String name = mc.fontRenderer.trimStringToWidth(
                MaidSoundCatalog.packName(packId), this.width - 46);
        mc.fontRenderer.drawString(name, tx, ty, COLOR_NAME, false);

        String version = MaidSoundCatalog.packVersion(packId);
        if (!version.isEmpty()) {
            int vx = tx + mc.fontRenderer.getStringWidth(name) + 5;
            String v = "§nv" + version;
            mc.fontRenderer.drawString(
                    mc.fontRenderer.trimStringToWidth(v, this.x + this.width - 20 - vx),
                    vx, ty, COLOR_VERSION, false);
        }

        List<String> authors = List.of(MaidSoundCatalog.packAuthors(packId).split(","));
        String authorLine = "§e作者：" + String.join("、", authors).trim();
        mc.fontRenderer.drawString(
                mc.fontRenderer.trimStringToWidth(authorLine, this.width - 46),
                tx, ty + 10, COLOR_AUTHOR, false);

        String date = MaidSoundCatalog.packDate(packId);
        if (!date.isEmpty()) {
            String dateLine = "日期：" + date;
            mc.fontRenderer.drawString(
                    mc.fontRenderer.trimStringToWidth(dateLine, this.width - 46),
                    tx, ty + 20, COLOR_DATE, false);
        }
    }

    private static void drawBorder(int x, int y, int w, int h, int color) {
        Gui.drawRect(x, y, x + w, y + 1, color);
        Gui.drawRect(x, y + h - 1, x + w, y + h, color);
        Gui.drawRect(x, y, x + 1, y + h, color);
        Gui.drawRect(x + w - 1, y, x + w, y + h, color);
    }
}
