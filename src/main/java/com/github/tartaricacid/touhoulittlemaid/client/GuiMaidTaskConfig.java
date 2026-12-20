package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiSprite;
import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.FlatColorButton;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiSession;
import com.github.tartaricacid.touhoulittlemaid.playbook.WorkRange26;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;

import java.io.IOException;

/**
 * <b>任务配置页（v32 新增）</b> —— 对齐 26.1
 * {@code DefaultMaidTaskConfigGui / AttackTaskConfigGui}。
 *
 * <p>上游这两个页按任务类型给不同参数（攻击黑白名单、耕作范围等）。1.12.2
 * 侧本工程没有怪物类型表容器，所以这里落地<b>唯一一个真正驱动执行器的
 * 参数：工作半径</b>。26.1 的 {@code TaskData.restrictRadius} 在本工程里早已
 * 同步 + 持久化，但 v31 之前 8 个执行器全用硬编码半径，参数改了没用；
 * v32 起 {@code WorkRange26.effective} 把配置值真正接到每个执行器的扫描范围。
 *
 * <p>界面上明确写出「这个参数影响哪 8 个执行器」和当前任务名，避免做成
 * 一个看不出效果的空面板。减/加按钮即时发 {@code MaidWorkRangePacket}，
 * 服务端校验后以服务端为准同步回来。
 */
public final class GuiMaidTaskConfig extends GuiMaidConfigBase {

    private static final int BTN_MINUS_4 = 10;
    private static final int BTN_MINUS_1 = 11;
    private static final int BTN_PLUS_1 = 12;
    private static final int BTN_PLUS_4 = 13;
    private static final int BTN_RESET = 14;
    private static final int BTN_BACK = 15;

    public GuiMaidTaskConfig(MaidGuiSession session) { super(session); }

    @Override
    protected String title() { return I18n.format("gui.touhou_little_maid.button.task_config"); }

    @Override
    protected int activeTabU() { return 132; }

    @Override
    protected void buildButtons() {
        int y = top + 66;
        int[] ids = {BTN_MINUS_4, BTN_MINUS_1, BTN_PLUS_1, BTN_PLUS_4};
        String[] labels = {"-4", "-1", "+1", "+4"};
        for (int i = 0; i < ids.length; i++) {
            this.buttonList.add(new FlatColorButton(ids[i],
                    left + 88 + i * 22, y, 20, 14, labels[i]));
        }
        this.buttonList.add(new FlatColorButton(BTN_RESET,
                left + 88, y + 18, 44, 13, "重置"));
        this.buttonList.add(new FlatColorButton(BTN_BACK,
                left + 136, y + 18, 40, 13, "返回"));
    }

    @Override
    protected void onButton(GuiButton button) throws IOException {
        EntityMaid maid = maid();
        int current = maid == null ? WorkRange26.DEFAULT : maid.getRestrictRadius();
        switch (button.id) {
            case BTN_MINUS_4 -> pushRadius(current - 4);
            case BTN_MINUS_1 -> pushRadius(current - 1);
            case BTN_PLUS_1 -> pushRadius(current + 1);
            case BTN_PLUS_4 -> pushRadius(current + 4);
            case BTN_RESET -> pushRadius(WorkRange26.DEFAULT);
            case BTN_BACK -> MaidScreenFactory.backToMain();
            default -> { }
        }
    }

    @Override
    protected void drawContent(int mouseX, int mouseY, float partialTicks) {
        this.drawBackdrop(GuiSprite.tex("default_task_config"));
        EntityMaid maid = maid();
        int x = left + 88;
        int y = top + 50;

        String task = maid == null ? "-" : taskName(maid.getTaskId());
        // 面板 y=50 这一行右侧到 left+193 才进入樱花树冠，可用 ~100px
        this.fontRenderer.drawString("当前任务: " + this.fontRenderer.trimStringToWidth(task, 92),
                x, y, 0x333333, false);

        int radius = WorkRange26.clamp(maid == null ? WorkRange26.DEFAULT : maid.getRestrictRadius());

        // ---- 工作半径 ----
        // 【v36 修正】上一版把说明整块做了 0.75 缩放，MC 的位图字体没有 0.75 字形，
        // 每个字都会丢一整列像素 —— 实机截图里「范」「剪」「默」都是残缺的，
        // 而且 0.75 后的行宽仍然压到插画上被树挡住半行。这里改成：
        //   1) 全部用 1x 原字，不做任何非整数缩放；
        //   2) 竖排四行，最长一行 38px，稳落在 left+88..left+150 这条空白带里；
        //   3) 数值放大到 2x —— 整数倍缩放不糊，用来把「当前值」做成视觉焦点。
        this.fontRenderer.drawString("工作半径", x, top + 102, 0x555555, false);

        GlStateManager.pushMatrix();
        GlStateManager.translate(x, top + 110, 0);
        GlStateManager.scale(2.0F, 2.0F, 1.0F);
        this.fontRenderer.drawString(radius + " 格", 0, 0, 0x1E5A1E, false);
        GlStateManager.popMatrix();

        this.fontRenderer.drawString("默认 " + WorkRange26.DEFAULT, x, top + 131, 0x666666, false);
        this.fontRenderer.drawString("上限 " + WorkRange26.MAX, x, top + 142, 0x666666, false);
    }

    /**
     * 悬停说明：把原来那句被压扁的「生效范围 / 攻击 剪毛 耕作」搬进 tooltip。
     *
     * <p>面板里塞不下的解释，放在鼠标悬停时给 —— 这是 1.12.2 唯一不会破坏版式的
     * 表达方式，也避免再为了「塞字」去缩放字体。
     */
    @Override
    protected void drawTooltips(int mouseX, int mouseY) {
        boolean overValue = mouseX >= left + 88 && mouseX < left + 150
                && mouseY >= top + 100 && mouseY < top + 152;
        if (!overValue) return;
        this.drawHoveringText(java.util.List.of(
                tr("gui.touhou_little_maid.task_config.radius.tip",
                        "工作半径：剪毛、耕作、钓鱼等任务的扫描范围；远程攻击默认按武器射程（弓 48 / 弩与弹幕 64 / 三叉戟 48 格），改动此处后统一按该值"),
                tr("gui.touhou_little_maid.task_config.radius.tip2",
                        "默认 8 格，上限 " + WorkRange26.MAX + " 格")), mouseX, mouseY);
    }

    private String taskName(String id) {
        if (id == null || id.isBlank()) return tr("task.touhou_little_maid.idle", "待机");
        return tr("task.touhou_little_maid." + id, id);
    }
}
