package com.github.tartaricacid.touhoulittlemaid.client.gui.widget;

import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiSprite;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.resources.I18n;

import java.util.ArrayList;
import java.util.List;

/**
 * <b>日程按钮</b> —— 对齐 26.1 {@code client/gui/widget/button/ScheduleButton}。
 *
 * <p>上游参数：{@code pos(leftPos + 9, topPos + 187).size(61, 13)}；
 * 绘制 {@code blit(x, y, 82, 43 + 14 * mode.ordinal(), 61, 13)} —— 三种日程共用
 * 一列竖直图块，每档 14px 步进，所以 v 依次是 43 / 57 / 71。
 *
 * <p>点击语义：{@code ordinal + 1 取模}，即 DAY → NIGHT → ALL → DAY 循环，
 * 然后把新值随 {@code MaidConfigPackage} 一起发给服务端（全量覆盖）。
 * 工具提示里带上「游戏内时间」与「当前日程下正在做什么」，与上游一致。
 */
public class MaidScheduleButton extends GuiButton {

    private MaidSchedule26 mode;

    public MaidScheduleButton(int buttonId, int x, int y, MaidSchedule26 mode) {
        super(buttonId, x, y, 61, 13, "");
        this.mode = mode == null ? MaidSchedule26.ALL : mode;
    }

    public MaidSchedule26 mode() { return mode; }

    /** 循环到下一档，返回新值。 */
    public MaidSchedule26 cycle() {
        MaidSchedule26[] values = MaidSchedule26.values();
        this.mode = values[(mode.ordinal() + 1) % values.length];
        return this.mode;
    }

    public void setMode(MaidSchedule26 mode) {
        this.mode = mode == null ? MaidSchedule26.ALL : mode;
    }

    /**
     * 对齐 26.1 {@code ScheduleButton#getTooltips}：三档时段按<b>当前活动</b>高亮
     * （绿 §a = 现在处在这一档，灰 §8 = 其它档），让玩家一眼看到「现在该睡觉」。
     * 所有文案走 lang 键（{@code activity.rest} 中文=睡觉），不硬编码。
     *
     * @param dayTime     {@code world.getWorldTime() % 24000}
     * @param currentPhase 当前活动：WORK / IDLE / REST（含 RIDE_ 前缀也可）
     */
    public List<String> tooltips(int dayTime, String currentPhase) {
        int time = Math.floorMod(dayTime, 24000);
        int hour = (time / 1000 + 6) % 24;
        int ticksWithinHour = time - (time / 1000) * 1000;
        int minute = ticksWithinHour * 60 / 1000;
        String clock = String.format("%02d:%02d", hour, minute);

        String scheduleName = I18n.format("gui.touhou_little_maid.schedule." + mode.serializedName());
        List<String> out = new ArrayList<>();
        out.add(String.format("§n%s§7 %s", scheduleName, clock));

        switch (mode) {
            case ALL -> out.add(line("00:00-24:00", "WORK", currentPhase));
            case NIGHT -> {
                out.add(line("18:00-06:00", "WORK", currentPhase));
                out.add(line("06:00-14:00", "REST", currentPhase));
                out.add(line("14:00-18:00", "IDLE", currentPhase));
            }
            case DAY -> {
                out.add(line("06:00-18:00", "WORK", currentPhase));
                out.add(line("18:00-22:00", "IDLE", currentPhase));
                out.add(line("22:00-06:00", "REST", currentPhase));
            }
        }
        out.add(I18n.format("tooltips.touhou_little_maid.schedule.desc"));
        return out;
    }

    /** 一条时段行：当前档绿色高亮，其余灰色；活动名走 lang 键。 */
    private static String line(String span, String phase, String currentPhase) {
        String active = currentPhase == null ? "" : currentPhase.replace("RIDE_", "");
        String color = phase.equals(active) ? "§a" : "§8";
        String activity = I18n.format("gui.touhou_little_maid.activity." + phase.toLowerCase());
        return color + "█ " + span + " " + activity;
    }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
        if (!this.visible) return;
        this.hovered = mouseX >= this.x && mouseY >= this.y
                && mouseX < this.x + this.width && mouseY < this.y + this.height;
        GuiSprite.blit(GuiSprite.MAID_GUI_BUTTON, this.x, this.y, 82, 43 + 14 * mode.ordinal(),
                this.width, this.height);

        // 上游 maid_gui_button.png 的这一列自带印刷体 "WORK!" 英文字样。
        // 中文客户端里它就是一串突兀的英文（实机反馈的「文字错误」），
        // 盖掉左侧文字区再写本地化标签；右侧的太阳/月亮图标保持原样。
        drawRect(this.x, this.y, this.x + 30, this.y + this.height, 0xFF173453);
        String label = switch (mode) {
            case ALL -> "全天";
            case NIGHT -> "夜班";
            case DAY -> "白班";
        };
        mc.fontRenderer.drawString(label, this.x + 3, this.y + 3, 0xFFF5D76E);
    }
}
