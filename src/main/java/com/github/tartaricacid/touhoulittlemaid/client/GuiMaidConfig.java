package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.FlatColorButton;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiSession;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.resources.I18n;

import java.io.IOException;

/**
 * <b>女仆配置页（v32 新增）</b> —— 对齐 26.1 {@code MaidConfigContainerGui}。
 *
 * <p>本页放置 1.12.2 侧<b>确实能接到既有代码路径</b>的七项：
 * <table border="1">
 *   <tr><th>项</th><th>真实生效点</th></tr>
 *   <tr><td>声音频率</td><td>{@code EntityMaid.tickAmbientSound()} 的环境音间隔，0% 完全静音</td></tr>
 *   <tr><td>拾取类型</td><td>{@code MaidItemPickup} 的 全部/仅物品/仅经验 过滤（含经验球）</td></tr>
 *   <tr><td>开门</td><td>{@code PathNavigateGround#setEnterDoors}</td></tr>
 * </table>
 *
 * <p>背包、聊天气泡、栅栏门和主动爬梯已接入真实渲染/AI 路径。背部物品在当前
 * 装备栏中没有对应槽位，因此只保留兼容位，不提供假按钮。所有设置即时发送
 * {@code MaidSubConfigPacket}，旧版 13 字节包不会覆盖显示/移动开关。
 */
public final class GuiMaidConfig extends GuiMaidConfigBase {

    private static final int BTN_FREQ_DOWN = 10;
    private static final int BTN_FREQ_UP = 11;
    private static final int BTN_PICK = 12;
    private static final int BTN_DOOR = 13;
    private static final int BTN_BACK = 14;
    private static final int BTN_BACKPACK = 15;
    private static final int BTN_BUBBLE = 16;
    private static final int BTN_GATE = 17;
    private static final int BTN_CLIMB = 18;

    public GuiMaidConfig(MaidGuiSession session) { super(session); }

    @Override
    protected int activeTabU() { return 157; }

    @Override
    protected String title() { return I18n.format("gui.touhou_little_maid.button.maid_config"); }

    /** 功能贴图是一排横条，标题交给本页在铺好底板之后自己画。 */
    @Override
    protected boolean backdropDrawsTitle() { return false; }

    @Override
    protected void buildButtons() {
        int x = left + 88;
        int y = top + 56;
        this.buttonList.add(new FlatColorButton(BTN_FREQ_DOWN, x, y, 16, 12, "-"));
        this.buttonList.add(new FlatColorButton(BTN_FREQ_UP, x + 118, y, 16, 12, "+"));
        // build244：拾取类型补回大佬版的 previous——左端 24px 点上一项、其余点下一项。
        this.buttonList.add(new PickButton(BTN_PICK, x, y + 14, 134, 12, ""));
        this.buttonList.add(new FlatColorButton(BTN_DOOR, x, y + 28, 134, 12, ""));
        this.buttonList.add(new FlatColorButton(BTN_BACKPACK, x, y + 42, 134, 12, ""));
        this.buttonList.add(new FlatColorButton(BTN_BUBBLE, x, y + 56, 134, 12, ""));
        this.buttonList.add(new FlatColorButton(BTN_GATE, x, y + 70, 134, 12, ""));
        this.buttonList.add(new FlatColorButton(BTN_CLIMB, x, y + 84, 134, 12, ""));
        this.buttonList.add(new FlatColorButton(BTN_BACK, x, y + 98, 60, 12, "返回"));
        refreshButtonLabels();
    }

    private MaidConfigData26 current() {
        EntityMaid maid = maid();
        return maid == null ? MaidConfigData26.defaults() : maid.getConfigData();
    }

    /** 按钮文字反映服务端同步过来的真实值，避免显示与实际状态脱节。 */
    private void refreshButtonLabels() {
        MaidConfigData26 d = current();
        for (GuiButton b : this.buttonList) {
            switch (b.id) {
                case BTN_PICK -> b.displayString = "‹ 拾取类型: " + d.pickType().label() + " ›";
                case BTN_DOOR -> b.displayString = "开门: " + d.openDoorLabel();
                case BTN_BACKPACK -> b.displayString = "显示背包: " + onOff(d.enabled(MaidConfigData26.Flag.BACKPACK));
                case BTN_BUBBLE -> b.displayString = "聊天气泡: " + onOff(d.enabled(MaidConfigData26.Flag.CHAT_BUBBLE));
                case BTN_GATE -> b.displayString = "开栅栏门: " + onOff(d.enabled(MaidConfigData26.Flag.FENCE_GATE));
                case BTN_CLIMB -> b.displayString = "主动爬梯: " + onOff(d.enabled(MaidConfigData26.Flag.CLIMBING));
                default -> { }
            }
        }
    }

    private static String onOff(boolean value) { return value ? "开" : "关"; }

    @Override
    protected void onButton(GuiButton button) throws IOException {
        MaidConfigData26 d = current();
        switch (button.id) {
            case BTN_FREQ_DOWN -> pushConfig(d.cycleFreqDown());
            case BTN_FREQ_UP -> pushConfig(d.cycleFreqUp());
            case BTN_PICK -> {
                boolean decrease = button instanceof PickButton pick && pick.decrease;
                pushConfig(d.withPickType(decrease ? d.pickType().previous() : d.pickType().next()));
            }
            case BTN_DOOR -> pushConfig(d.withOpenDoor(!d.openDoor()));
            case BTN_BACKPACK -> pushConfig(d.withFlag(MaidConfigData26.Flag.BACKPACK, !d.enabled(MaidConfigData26.Flag.BACKPACK)));
            case BTN_BUBBLE -> pushConfig(d.withFlag(MaidConfigData26.Flag.CHAT_BUBBLE, !d.enabled(MaidConfigData26.Flag.CHAT_BUBBLE)));
            case BTN_GATE -> pushConfig(d.withFlag(MaidConfigData26.Flag.FENCE_GATE, !d.enabled(MaidConfigData26.Flag.FENCE_GATE)));
            case BTN_CLIMB -> pushConfig(d.withFlag(MaidConfigData26.Flag.CLIMBING, !d.enabled(MaidConfigData26.Flag.CLIMBING)));
            case BTN_BACK -> MaidScreenFactory.backToMain();
            default -> { }
        }
        refreshButtonLabels();
    }

    @Override
    protected void drawContent(int mouseX, int mouseY, float partialTicks) {
        this.drawBackdrop(null);
        // 不再叠 maid_gui_config.png：那张贴图是一排等距横条（表格底纹），
        // 1.12.2 的字体直接画上去会被横线穿透，看起来像「文字被划掉 /
        // 一堆半透明字互相叠着」。改为自己铺一块不透明奶油色底板，
        // 再把标题、标签、按钮、说明按 12px 行距排清楚。
        int px = left + 82;
        int py = top + 30;
        int pw = PANEL_W - 4;   // 172，落在 (left+80 .. left+256) 面板内
        int ph = 140;           // 本页有 7 项设置，较共享功能贴图向下扩展 7px
        // 外框 + 内底：观感沿用上游浅色面板，但文字不再被贴图横线干扰
        drawRect(px - 1, py - 1, px + pw + 1, py + ph + 1, 0xFF8A7A58);
        drawRect(px, py, px + pw, py + ph, 0xFFEFE6CC);

        MaidConfigData26 d = current();
        int x = left + 88;
        // 标题（底板之上自己画，居中且限宽）
        String t = this.fontRenderer.trimStringToWidth(title(), pw - 8);
        this.drawCenteredString(this.fontRenderer, t, left + 80 + PANEL_W / 2,
                top + 36, 0x2B2B2B);

        // 声音频率：标签左对齐、数值居中在 -/+ 之间，与按钮行错开
        int y = top + 48;
        this.fontRenderer.drawString("声音频率", x, y, 0x333333, false);
        this.drawCenteredString(this.fontRenderer, d.soundFreqLabel(),
                x + 67, y, d.soundFreq() == 0 ? 0xAA3333 : 0x1E5A1E);

        // 声音频率 0% 表示静音；背物显示位保留给未来槽位，不展示无效开关。
    }

    /**
     * 拾取类型按钮：对齐大佬版 Row 的左右分区交互——左端 24px 点上一项，
     * 其余点下一项。1.12.2 的 {@code actionPerformed} 不携带鼠标坐标，
     * 故在 {@code mousePressed} 里记录点击落在哪一侧，供 {@code onButton} 读取。
     */
    private final class PickButton extends FlatColorButton {
        boolean decrease;

        PickButton(int id, int x, int y, int w, int h, String text) {
            super(id, x, y, w, h, text);
        }

        @Override
        public boolean mousePressed(Minecraft mc, int mouseX, int mouseY) {
            this.decrease = mouseX >= this.x && mouseX < this.x + 24;
            return super.mousePressed(mc, mouseX, mouseY);
        }
    }
}
