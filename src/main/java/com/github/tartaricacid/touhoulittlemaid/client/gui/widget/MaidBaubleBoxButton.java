package com.github.tartaricacid.touhoulittlemaid.client.gui.widget;

import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiSprite;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.List;

/**
 * <b>饰品箱按钮</b> —— 对齐 26.1 {@code client/gui/widget/button/BaubleButton}。
 *
 * <p>上游用 {@code textures/gui/bauble_button.png} 的 (0,0)-(54,63) 作关闭态、
 * (0,63)-(54,126) 作打开态，尺寸固定 54×63，位置 {@code (leftPos + 85, topPos + 97)}。
 * 图标是一只红木箱子（打开态是掀盖的箱子），正好压在主界面「装备区下方、
 * 背包格左侧」那块空白上 —— 这就是用户说的「饰品箱子」。
 *
 * <p>1.12.2 的 {@link GuiButton} 只接受 20 高的标准按钮，这里重写
 * {@link #drawButton} 与命中判定，保留原版按钮的 hover / 禁用语义。
 *
 * @upstream 26.1 client/gui/widget/button/BaubleButton
 * @parity EQUIVALENT —— 贴图区域与 54×63 尺寸一致
 */
@SideOnly(Side.CLIENT)
public class MaidBaubleBoxButton extends GuiButton {

    /** 上游按钮尺寸：54×63（未装 Curios 时的分支）。 */
    public static final int W = 54;
    public static final int H = 63;

    private final boolean open;

    public MaidBaubleBoxButton(int id, int x, int y, boolean open) {
        super(id, x, y, W, H, "");
        this.open = open;
    }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
        if (!this.visible) return;
        this.hovered = mouseX >= this.x && mouseY >= this.y
                && mouseX < this.x + this.width && mouseY < this.y + this.height;
        int v = this.open ? H : 0;
        if (!this.enabled) {
            // 上游 disabled 分支是 vOffset + yDiff*2 = 再往下一格（第三态，未使用）
            v = this.open ? H : 0;
        }
        GuiSprite.blit(GuiSprite.BAUBLE_BUTTON, this.x, this.y, 0, v, W, H);
        if (this.hovered) {
            this.drawCenteredString(mc.fontRenderer, "", 0, 0, 0xFFFFFF);
        }
    }

    /** 悬停提示：上游 {@code bauble_button.open.desc / close.desc}。 */
    public List<String> tooltip() {
        return List.of(I18n.format(this.open
                ? "gui.touhou_little_maid.bauble_button.close.desc"
                : "gui.touhou_little_maid.bauble_button.open.desc"));
    }
}
