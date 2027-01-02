package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.FlatColorButton;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiSession;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidGlobalConfigSpec;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.util.text.TextFormatting;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * <b>全局配置界面</b>（build 148）—— 替换原来那个「点了只弹一句『尚未移植』」的按钮。
 *
 * <p>上游 26.1 用 Cloth Config / NeoForge {@code ConfigurationScreen}，1.12.2 没有对等框架，
 * 所以这里用原生 {@link net.minecraft.client.gui.GuiScreen} 按同样的信息结构重画：
 * 每行「中文名 · 当前值 · 控件」，悬浮显示 {@code .cfg} 里那条注释。
 *
 * <p><b>为什么有的行点不动</b>：7 项里有 6 项由服务端逻辑读取（换肤校验、魂符发放、
 * 祭坛 P 点掉落），客户端改自己那份 {@code .cfg} 对服务端无效。只做「看起来能点」的
 * 开关，等于把占位符换成假开关，比明说更糟。因此：
 * <ul>
 *   <li>单人游戏：集成服务端与客户端同 JVM，改完立即对服务端生效 → 可点；</li>
 *   <li>多人游戏：服务端项置灰，悬浮提示 {@code /tlm config set <key> <value>}；</li>
 *   <li>{@code AutoFetchInfo} 是纯客户端行为，任何情况下都可点。</li>
 * </ul>
 *
 * <p>所有项、默认值、范围、注释都来自 {@link MaidGlobalConfigSpec}，
 * 与 {@code TouhouLittleMaid} 的读取逻辑和 {@code /tlm config} 共用同一张表。
 */
public final class GuiGlobalConfig extends GuiMaidBase {

    private static final int PANEL_W = 330;
    private static final int PANEL_H = 210;
    private static final int ROW_H = 21;
    private static final int FIRST_ROW_Y = 30;
    /** 面板底部留给「多人只读提示 / 操作状态」的高度（backport.5 布局对齐）。 */
    private static final int FOOTER = 34;
    /** 面板顶部标题 + 分隔线高度。 */
    private static final int HEADER = 30;

    /** 行控件 id 段：布尔开关 / 减 / 加，各留 100 个号位（本表 7 项，够用且不撞车）。 */
    private static final int BTN_BOOL_BASE = 200;
    private static final int BTN_MINUS_BASE = 300;
    private static final int BTN_PLUS_BASE = 400;
    private static final int BTN_DONE = 900;

    private static final int COLOR_TEXT = 0xFFF3EFE0;
    private static final int COLOR_DIM = 0xFFB8B4A8;
    private static final int COLOR_OK = 0xFF7FE07F;
    private static final int COLOR_BAD = 0xFFE07F7F;
    private static final int COLOR_LINE = 0x30FFFFFF;

    private int left;
    private int top;
    /** 实际面板高度与行距：随窗口高度收缩，避免小窗口下顶/底越界（backport.5 修复）。 */
    private int panelHeight = PANEL_H;
    private int rowH = ROW_H;

    /** 最近一次操作的结果，画在底部 4 秒。 */
    private String status;
    private boolean statusOk = true;
    private long statusAt;

    public GuiGlobalConfig(MaidGuiSession session) {
        super(session);
    }

    @Override
    public void initGui() {
        // 先适配逻辑尺寸再算原点：与 GuiMaidDownload 同因（width/height 是缩放后像素）
        prepareUi();
        // backport.5：面板随窗口高度自适应。配置表 7 项一页放得下，不需要翻页，
        // 但小窗口（height 很小）时固定 PANEL_H 会让上下越界、按钮点不到。
        // 这里按可用高度收缩行距和面板高度，保证标题、所有行、底栏始终可见。
        int entries = MaidGlobalConfigSpec.ENTRIES.size();
        int available = this.height - 16;
        this.rowH = Math.max(12, Math.min(ROW_H, (available - HEADER - FOOTER) / Math.max(1, entries)));
        this.panelHeight = HEADER + entries * rowH + FOOTER;
        this.left = (this.width - PANEL_W) / 2;
        this.top = Math.max(0, (this.height - panelHeight) / 2);
        super.initGui();
    }

    @Override
    protected void buildButtons() {
        List<MaidGlobalConfigSpec.Entry> entries = MaidGlobalConfigSpec.ENTRIES;
        // r45/r61：配置项增至 17 条后，小窗口下行距会被压到 12px；按钮高度跟着行走，
        // 固定 18px 会让相邻两行的按钮重叠 6px、点到下面那行的开关。
        int buttonH = Math.max(10, Math.min(18, rowH - 1));
        for (int i = 0; i < entries.size(); i++) {
            MaidGlobalConfigSpec.Entry e = entries.get(i);
            int y = rowTop(i) + Math.max(0, (rowH - buttonH + 1) / 2);
            switch (e.kind()) {
                case BOOL -> {
                    FlatColorButton button = new FlatColorButton(BTN_BOOL_BASE + i,
                            left + 214, y, 104, buttonH, boolText(e));
                    button.enabled = editable(e);
                    buttonList.add(button);
                }
                case INT, FLOAT -> {
                    FlatColorButton minus = new FlatColorButton(BTN_MINUS_BASE + i,
                            left + 214, y, 18, buttonH, "-");
                    minus.enabled = editable(e);
                    FlatColorButton plus = new FlatColorButton(BTN_PLUS_BASE + i,
                            left + 300, y, 18, buttonH, "+");
                    plus.enabled = editable(e);
                    buttonList.add(minus);
                    buttonList.add(plus);
                }
                case STRING_LIST -> {
                    // 列表项没有「点一下改一个字」的合理交互：显示条数，改走命令。
                    // 不放按钮，避免出现一个点了没反应的控件。
                }
            }
        }
        buttonList.add(new FlatColorButton(BTN_DONE, left + (PANEL_W - 80) / 2,
                top + panelHeight - 24, 80, 18, "完成"));
    }

    @Override
    protected void onButton(GuiButton button) throws IOException {
        if (button.id == BTN_DONE) {
            MaidScreenFactory.backToMain();
            return;
        }
        int index = indexOf(button.id);
        if (index < 0) return;
        MaidGlobalConfigSpec.Entry e = MaidGlobalConfigSpec.ENTRIES.get(index);
        if (!editable(e)) return;

        if (button.id >= BTN_BOOL_BASE && button.id < BTN_BOOL_BASE + 100) {
            var current = TouhouLittleMaid.currentValue(e.key());
            boolean next = !"true".equals(current.value());
            apply(e, String.valueOf(next));
        } else if (button.id >= BTN_MINUS_BASE && button.id < BTN_MINUS_BASE + 100) {
            if (e.kind() == MaidGlobalConfigSpec.Kind.INT) bumpInt(e, -stepInt(e));
            else bump(e, -step(e));
        } else if (button.id >= BTN_PLUS_BASE && button.id < BTN_PLUS_BASE + 100) {
            if (e.kind() == MaidGlobalConfigSpec.Kind.INT) bumpInt(e, stepInt(e));
            else bump(e, step(e));
        }
    }

    private static int indexOf(int id) {
        if (id >= BTN_BOOL_BASE && id < BTN_BOOL_BASE + 100) return id - BTN_BOOL_BASE;
        if (id >= BTN_MINUS_BASE && id < BTN_MINUS_BASE + 100) return id - BTN_MINUS_BASE;
        if (id >= BTN_PLUS_BASE && id < BTN_PLUS_BASE + 100) return id - BTN_PLUS_BASE;
        return -1;
    }

    /**
     * 步进按量程分档，从表数据推导，不在 GUI 里硬编码键名（表是唯一事实源）：
     * <ul>
     *   <li>量程 {@code <= 1}（如掉 P 概率 0~1）→ 0.05，两三次点击到常用值；</li>
     *   <li>量程 {@code <= 10}（如每点生命折算 0~10）→ 0.1；</li>
     *   <li>量程 {@code > 10}（表情间隔 20~1200 / 符号权重 0~1000）→ 1.0。</li>
     * </ul>
     *
     * <p>build220：原实现只有两档，大量程浮点按 0.1 步进，从默认 200 调到 1200
     * 需约一万次点击，等同不可用。大佬版对这两项专设 1.0；这里改用量程分档达到
     * 同样效果，且不引入键名字面量、不动配置表（10 项契约不变）。
     */
    private static float step(MaidGlobalConfigSpec.Entry e) {
        float span = e.max() - e.min();
        if (span <= 1.0F) return 0.05F;
        if (span <= 10.0F) return 0.1F;
        return 1.0F;
    }

    private void bump(MaidGlobalConfigSpec.Entry e, float delta) {
        var current = TouhouLittleMaid.currentValue(e.key());
        float value;
        try {
            value = Float.parseFloat(current.value()) + delta;
        } catch (NumberFormatException ex) {
            return;
        }
        // 两位小数：0.05 步进在 float 里会漂成 0.30000001，显示与写回都难看
        value = Math.round(value * 100.0F) / 100.0F;
        apply(e, MaidGlobalConfigSpec.trimFloat(value));
    }

    /** 整数项按量程选步进，并把撞到边界的值落在合法端点。 */
    private static int stepInt(MaidGlobalConfigSpec.Entry e) {
        int span = e.maxInt() - e.minInt();
        if (span <= 64) return 1;
        if (span <= 1000) return 10;
        return 30;
    }

    private void bumpInt(MaidGlobalConfigSpec.Entry e, int delta) {
        int value;
        try {
            value = Integer.parseInt(TouhouLittleMaid.currentValue(e.key()).value());
        } catch (RuntimeException ex) {
            return;
        }
        value = Math.max(e.minInt(), Math.min(e.maxInt(), value + delta));
        apply(e, Integer.toString(value));
    }

    private void apply(MaidGlobalConfigSpec.Entry e, String raw) {
        MaidGlobalConfigSpec.Result result = TouhouLittleMaid.applyGlobalConfig(e.key(), raw);
        statusOk = result.ok();
        status = result.ok()
                ? e.label() + " 已改为 " + displayValue(e)
                : result.message();
        statusAt = System.currentTimeMillis();
        if (result.ok()) {
            // 按钮文字（开/关）要跟着变，重建是最省事且不会漏的做法
            this.initGui();
        }
    }

    /** 服务端项只在单人（集成服务端同 JVM）可改；客户端项任何时候可改。 */
    private boolean editable(MaidGlobalConfigSpec.Entry e) {
        if (e.clientSide()) return true;
        return this.mc != null && this.mc.isIntegratedServerRunning();
    }

    private String boolText(MaidGlobalConfigSpec.Entry e) {
        var current = TouhouLittleMaid.currentValue(e.key());
        return "true".equals(current.value()) ? "开" : "关";
    }

    private int rowTop(int index) {
        return top + FIRST_ROW_Y + index * rowH;
    }

    private String displayValue(MaidGlobalConfigSpec.Entry e) {
        var current = TouhouLittleMaid.currentValue(e.key());
        String raw = current.ok() ? current.value() : "?";
        return switch (e.kind()) {
            case BOOL -> "true".equals(raw) ? "开" : "关";
            case INT, FLOAT -> raw;
            case STRING_LIST -> raw.isEmpty() ? "（空）" : MaidGlobalConfigSpec.splitList(raw).size() + " 条";
        };
    }

    @Override
    protected void drawContent(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        Gui.drawRect(left, top, left + PANEL_W, top + panelHeight, 0xC0101010);
        Gui.drawRect(left, top, left + PANEL_W, top + 1, COLOR_TEXT);
        Gui.drawRect(left, top + panelHeight - 1, left + PANEL_W, top + panelHeight, COLOR_TEXT);
        Gui.drawRect(left, top, left + 1, top + panelHeight, COLOR_TEXT);
        Gui.drawRect(left + PANEL_W - 1, top, left + PANEL_W, top + panelHeight, COLOR_TEXT);

        drawCenteredString(this.fontRenderer, "全局配置", left + PANEL_W / 2, top + 10, COLOR_TEXT);
        drawCenteredString(this.fontRenderer,
                "config/touhou_little_maid.cfg", left + PANEL_W / 2, top + 20, COLOR_DIM);
        Gui.drawRect(left + 10, top + 28, left + PANEL_W - 10, top + 29, COLOR_LINE);

        List<MaidGlobalConfigSpec.Entry> entries = MaidGlobalConfigSpec.ENTRIES;
        for (int i = 0; i < entries.size(); i++) {
            MaidGlobalConfigSpec.Entry e = entries.get(i);
            int y = rowTop(i);
            if (i > 0) {
                Gui.drawRect(left + 10, y - 1, left + PANEL_W - 10, y, COLOR_LINE);
            }
            this.fontRenderer.drawString(e.label(), left + 12, y + 5, COLOR_TEXT);
            // 类别角标：skin/misc/power，对应 .cfg 里的分组，方便手改文件时定位
            this.fontRenderer.drawString(e.category(), left + 12 + this.fontRenderer.getStringWidth(e.label()) + 6,
                    y + 6, 0x80FFFFFF);
            switch (e.kind()) {
                case BOOL, INT, FLOAT -> {
                    // 按钮自己画文字（开/关、-/+），值文本画在按钮之间
                }
                case STRING_LIST -> this.fontRenderer.drawString(displayValue(e),
                        left + PANEL_W - 12 - this.fontRenderer.getStringWidth(displayValue(e)),
                        y + 5, COLOR_DIM);
            }
            if (e.kind() == MaidGlobalConfigSpec.Kind.FLOAT
                    || e.kind() == MaidGlobalConfigSpec.Kind.INT) {
                drawCenteredString(this.fontRenderer, displayValue(e), left + 266, y + 5, COLOR_TEXT);
            }
        }

        if (!editableAny()) {
            this.fontRenderer.drawString("多人游戏：服务端项只读，用 /tlm config set",
                    left + 12, top + panelHeight - 38, COLOR_DIM);
        }
        if (status != null && System.currentTimeMillis() - statusAt < 4000L) {
            String text = this.fontRenderer.trimStringToWidth(status, PANEL_W - 24);
            this.fontRenderer.drawString(text, left + 12, top + panelHeight - 38,
                    statusOk ? COLOR_OK : COLOR_BAD);
        }
    }

    /** 是否至少有一项能改（决定底部提示换不换）。 */
    private boolean editableAny() {
        for (MaidGlobalConfigSpec.Entry e : MaidGlobalConfigSpec.ENTRIES) {
            if (editable(e)) return true;
        }
        return false;
    }

    @Override
    protected void drawTooltips(int mouseX, int mouseY) {
        List<MaidGlobalConfigSpec.Entry> entries = MaidGlobalConfigSpec.ENTRIES;
        for (int i = 0; i < entries.size(); i++) {
            MaidGlobalConfigSpec.Entry e = entries.get(i);
            int y = rowTop(i);
            if (mouseY < y || mouseY >= y + rowH || mouseX < left + 8 || mouseX >= left + PANEL_W - 8) {
                continue;
            }
            List<String> lines = new ArrayList<>();
            lines.add(TextFormatting.WHITE + e.label()
                    + TextFormatting.GRAY + "  (" + e.category() + ")");
            lines.addAll(this.fontRenderer.listFormattedStringToWidth(e.comment(), 220));
            lines.add(TextFormatting.GRAY + "取值: " + e.rangeText());
            if (!editable(e)) {
                lines.add(TextFormatting.YELLOW + "服务端项：/tlm config set " + e.key() + " <value>");
            }
            this.drawHoveringText(lines, mouseX, mouseY);
            return;
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        // 与基类不同：本屏是从主界面「推进来」的，ESC 应当回主界面而不是退出整个 GUI。
        if (keyCode == 1) {
            MaidScreenFactory.backToMain();
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }
}
