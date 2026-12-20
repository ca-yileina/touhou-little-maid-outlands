package com.github.tartaricacid.touhoulittlemaid.client.gui.widget;

import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiSprite;
import com.github.tartaricacid.touhoulittlemaid.client.gui.ItemIcons112;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * <b>任务列表行</b> —— 逐行对齐 26.1
 * {@code client/gui/widget/button/TaskButton}。
 *
 * <p>上游构造函数的关键参数（{@code AbstractMaidContainerGui#drawPerTaskButton}）：
 * <pre>
 *   new TaskButton(task, enable,
 *          leftPos - 89, topPos + 23 + 19 * count,   // 位置：列表左缘、每行 19px
 *          83, 19,                                   // 尺寸
 *          93, 28, 20,                               // 图集 u/v/悬停 v 偏移
 *          maid_gui_task.png, 256, 256)
 * </pre>
 *
 * <p>绘制顺序（与上游 {@code extractContents} 一致）：
 * <ol>
 *   <li>底图：{@code blit(x, y, 93, 28 + (hovered ? 20 : 0), 83, 19)}</li>
 *   <li>禁用时：{@code fill(0x80000000)} 压暗 + 右侧 {@code blit(x+72, y, 93, 68, 7, 19)} 锁形角标</li>
 *   <li>图标：物品渲染在 {@code (x+2, y+2)}</li>
 *   <li>文字：{@code (x+23, y+6)}，颜色 {@code 0xFF333333}，不做阴影</li>
 * </ol>
 *
 * <p>上游 {@code mouseClicked} 在 {@code !enable} 时直接 {@code return false}
 * （连点击音都不发），这里同样处理 —— 禁用行必须点不动。
 */
public class MaidTaskButton extends GuiButton {

    private final String taskUid;
    private final String label;
    private final ItemStack icon;
    private final List<String> tooltips;
    private final boolean taskEnabled;
    private final boolean current;

    public MaidTaskButton(int buttonId, int x, int y, String taskUid, String label,
                          boolean taskEnabled, boolean current, List<String> tooltips) {
        super(buttonId, x, y, 83, 19, label == null ? "" : label);
        this.taskUid = taskUid;
        this.label = label == null ? "" : label;
        this.icon = ItemIcons112.forTask(taskUid);
        this.tooltips = tooltips == null ? List.of() : List.copyOf(tooltips);
        this.taskEnabled = taskEnabled;
        this.current = current;
    }

    public String taskUid() { return taskUid; }

    public List<String> tooltips() { return tooltips; }

    public boolean isTaskEnabled() { return taskEnabled; }

    public boolean isCurrentTask() { return current; }

    @Override
    public boolean mousePressed(Minecraft mc, int mouseX, int mouseY) {
        if (!taskEnabled) return false;
        return super.mousePressed(mc, mouseX, mouseY);
    }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
        if (!this.visible) return;
        this.hovered = taskEnabled
                && mouseX >= this.x && mouseY >= this.y
                && mouseX < this.x + this.width && mouseY < this.y + this.height;

        int v = 28 + (this.hovered ? 20 : 0);
        GuiSprite.blit(GuiSprite.MAID_GUI_TASK, this.x, this.y, 93, v, this.width, this.height);

        // 当前任务：叠一层浅色高亮，让「现在在干什么」一眼可见。
        // 26.1 靠按钮的 active/disabled 区分，1.12.2 这里额外画一条左侧色条。
        if (this.current) {
            drawRect(this.x, this.y, this.x + 2, this.y + this.height, 0xFF3FBF5F);
        }

        if (!taskEnabled) {
            drawRect(this.x, this.y, this.x + this.width, this.y + this.height, 0x80000000);
            GuiSprite.blit(GuiSprite.MAID_GUI_TASK, this.x + 72, this.y, 93, 68, 7, 19);
        }

        RenderHelper.enableGUIStandardItemLighting();
        mc.getRenderItem().renderItemAndEffectIntoGUI(this.icon, this.x + 2, this.y + 2);
        RenderHelper.disableStandardItemLighting();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);

        String text = mc.fontRenderer.trimStringToWidth(this.label, 58);
        mc.fontRenderer.drawString(text, this.x + 23, this.y + 6, 0x333333, false);
    }

    /** 供自检/文档核对：这一行的可点击区域。 */
    public List<String> describe() {
        List<String> out = new ArrayList<>();
        out.add("task=" + taskUid + " at=(" + x + "," + y + ") size=" + width + "x" + height);
        out.add("icon=" + icon.getItem().getRegistryName() + " enabled=" + taskEnabled
                + " current=" + current);
        return out;
    }
}
