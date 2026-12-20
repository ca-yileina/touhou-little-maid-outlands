package com.github.tartaricacid.touhoulittlemaid.client.gui.widget;

import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiSprite;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackInfo;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackStatus;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.renderer.GlStateManager;

import java.util.function.IntSupplier;

/**
 * <b>下载列表项</b> —— 逐段对齐 26.1
 * {@code client/gui/widget/button/PackInfoButton}（268×46）。
 *
 * <p>复刻的视觉语义：
 * <ul>
 *   <li>选中 → 蓝色底；未下载 → 深灰底；已下载 → 无底色 + 半透明黑遮罩</li>
 *   <li>下载中且百分比 ≥ 0 → 从左向右填充橙色进度条（{@code 0xFFFF5733}）</li>
 *   <li>类型图标取 {@code download_background.png} 的三组 UV：
 *       单类型 (0/32/64, 32)、双类型 (0/32/64, 64)、三类型 (0, 96)</li>
 *   <li>NEED_UPDATE → 右上角 (48, 16, 16, 16) 的更新角标</li>
 *   <li>文字四行：名称+版本、大小、作者、上传时间</li>
 *   <li>悬停提示：描述（灰）+ 协议（深紫斜体），与上游 tooltip 一致</li>
 * </ul>
 */
public class PackInfoButton extends GuiButton {

    private static final int WIDTH = 268;
    private static final int HEIGHT = 46;

    private final SkinPackInfo info;
    private final SkinPackStatus status;
    private final String displayName;
    private final String displayDesc;
    private final IntSupplier progress;
    private boolean selected;

    public PackInfoButton(int id, int x, int y, SkinPackInfo info, SkinPackStatus status,
                          String displayName, String displayDesc, IntSupplier progress) {
        super(id, x, y, WIDTH, HEIGHT, "");
        this.info = info;
        this.status = status;
        this.displayName = displayName == null ? info.name() : displayName;
        this.displayDesc = displayDesc == null ? "" : displayDesc;
        this.progress = progress;
    }

    public SkinPackInfo info() { return info; }

    public void setSelected(boolean value) { this.selected = value; }

    public boolean isHovered() { return this.hovered; }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
        if (!this.visible) return;
        this.hovered = mouseX >= this.x && mouseY >= this.y
                && mouseX < this.x + this.width && mouseY < this.y + this.height;

        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);

        if (this.selected) {
            Gui.drawRect(this.x, this.y, this.x + this.width, this.y + this.height, 0xFF1E90FF);
        } else if (this.status != SkinPackStatus.DOWNLOADED) {
            Gui.drawRect(this.x, this.y, this.x + this.width, this.y + this.height, 0xFF434242);
        }

        // 下载进度条：上游是整行高度、从左往右填橙色，不是细条
        int pct = this.progress == null ? -1 : this.progress.getAsInt();
        if (this.status == SkinPackStatus.DOWNLOADING && pct >= 0) {
            int w = this.width * pct / 100;
            Gui.drawRect(this.x, this.y, this.x + w, this.y + this.height, 0xFFFF5733);
        }

        if (this.hovered) {
            Gui.drawRect(this.x, this.y + 1, this.x + 1, this.y + this.height - 1, 0xFFF3EFE0);
            Gui.drawRect(this.x, this.y, this.x + this.width, this.y + 1, 0xFFF3EFE0);
            Gui.drawRect(this.x + this.width - 1, this.y + 1,
                    this.x + this.width, this.y + this.height - 1, 0xFFF3EFE0);
            Gui.drawRect(this.x, this.y + this.height - 1,
                    this.x + this.width, this.y + this.height, 0xFFF3EFE0);
        }

        drawTypeIcon();
        if (this.status == SkinPackStatus.NEED_UPDATE) {
            GuiSprite.blit(GuiSprite.DOWNLOAD_BACKGROUND, this.x + 240, this.y + 15, 48, 16, 16, 16);
        }
        drawText(mc);

        if (this.status == SkinPackStatus.DOWNLOADED) {
            Gui.drawRect(this.x, this.y, this.x + this.width, this.y + this.height, 0x7F232222);
        }

        GlStateManager.disableBlend();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** 与上游 {@code PackInfoButton.extractContents} 的 count/type 分支逐条对应。 */
    private void drawTypeIcon() {
        int u;
        int v;
        int count = this.info.typeCount();
        if (count == 3) {
            u = 0;
            v = 96;
        } else if (count == 2) {
            if (!this.info.hasType(SkinPackType.MAID)) {
                u = 64;
                v = 64;
            } else if (!this.info.hasType(SkinPackType.CHAIR)) {
                u = 32;
                v = 64;
            } else {
                u = 0;
                v = 64;
            }
        } else {
            if (this.info.hasType(SkinPackType.MAID)) {
                u = 0;
                v = 32;
            } else if (this.info.hasType(SkinPackType.CHAIR)) {
                u = 32;
                v = 32;
            } else {
                u = 64;
                v = 32;
            }
        }
        GuiSprite.blit(GuiSprite.DOWNLOAD_BACKGROUND, this.x + 7, this.y + 7, u, v, 32, 32);
    }

    /**
     * 四行文字。<b>全部按按钮右缘截断</b>。
     *
     * <p>上游 26.1 的 {@code renderString} 是直接 {@code graphics.text(...)}，没有做宽度约束；
     * 包名或作者一长，版本号会被顶到 268px 之外。这里补一层截断，属于「不越界」的
     * 最低防护，不改变字号、行距、颜色和任何坐标。
     */
    private void drawText(Minecraft mc) {
        int tx = this.x + 50;
        int maxW = this.width - 50 - 4;
        String version = "\u00a7nv" + this.info.version();
        int versionW = mc.fontRenderer.getStringWidth(version);
        int nameMax = Math.max(24, maxW - 5 - versionW);
        String name = mc.fontRenderer.trimStringToWidth(this.displayName, nameMax);
        mc.fontRenderer.drawString(name, tx, this.y + 4, 0xFFFFFF);
        mc.fontRenderer.drawString(mc.fontRenderer.trimStringToWidth(version, maxW),
                tx + 5 + mc.fontRenderer.getStringWidth(name), this.y + 4, 0x55FF55);
        String authors = String.join(
                tr("gui.touhou_little_maid.resources_download.author.delimiter", "，"),
                this.info.author());
        mc.fontRenderer.drawString(mc.fontRenderer.trimStringToWidth(
                        fmt("gui.touhou_little_maid.resources_download.file_size", "大小：%s",
                                this.info.formattedSize()), maxW),
                tx, this.y + 14, 0xFFAA00);
        mc.fontRenderer.drawString(mc.fontRenderer.trimStringToWidth(
                        fmt("gui.touhou_little_maid.resources_download.author", "作者：%s", authors),
                        maxW),
                tx, this.y + 24, 0x55FFFF);
        mc.fontRenderer.drawString(mc.fontRenderer.trimStringToWidth(
                        fmt("gui.touhou_little_maid.resources_download.upload_time", "上传时间：%s",
                                this.info.formattedDate()), maxW),
                tx, this.y + 34, 0xAAAAAA);
    }

    private static String tr(String key, String fallback) {
        return fmt(key, fallback);
    }

    /**
     * 带参数的翻译。1.12.2 的 {@code I18n.format(key)} 在语言串含 {@code %s}
     * 时会抛 {@code IllegalFormatException} 并把 "Format error:" 画到屏幕上，
     * 所以必须把参数一起传进去，而不是先取串再 {@code replace}。
     */
    private static String fmt(String key, String fallback, Object... args) {
        try {
            if (net.minecraft.client.resources.I18n.hasKey(key)) {
                return net.minecraft.client.resources.I18n.format(key, args);
            }
        } catch (Exception ignored) {
            // 翻译串占位符与实参不匹配时退回内置文案
        }
        return args.length == 0 ? fallback : String.format(fallback, args);
    }
}
