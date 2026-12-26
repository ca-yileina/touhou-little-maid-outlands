package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiSprite;
import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.FlatColorButton;
import com.github.tartaricacid.touhoulittlemaid.command.CommandMaidAttack;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiSession;
import com.github.tartaricacid.touhoulittlemaid.network.MaidAttackConfigPacket;
import com.github.tartaricacid.touhoulittlemaid.network.MaidSkinNetwork;
import com.github.tartaricacid.touhoulittlemaid.playbook.AttackGroupsCodec;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidTaskIds;
import com.github.tartaricacid.touhoulittlemaid.playbook.MonsterType26;
import com.github.tartaricacid.touhoulittlemaid.playbook.WorkRange26;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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
 *
 * <p><b>r45：攻击类任务切到攻击目标面板</b>（对齐 26.1 {@code AttackTaskConfigGui}）。
 * 当前任务属于 ATTACK / RANGED 组时，页面换成「实体 id 输入 + 类型列表」：
 * 每行一个实体，右侧按钮在 友好 / 中立 / 敌对 间循环，左侧 × 移除；
 * 工作半径压到第二行。此前这张表只能用 {@code /tlm attack} 命令改。
 * 改动发 {@link MaidAttackConfigPacket}，服务端校验后经同步槽回到页面。
 */
public final class GuiMaidTaskConfig extends GuiMaidConfigBase {

    private static final int BTN_MINUS_4 = 10;
    private static final int BTN_MINUS_1 = 11;
    private static final int BTN_PLUS_1 = 12;
    private static final int BTN_PLUS_4 = 13;
    private static final int BTN_RESET = 14;
    private static final int BTN_BACK = 15;

    /** r45 攻击面板专用按钮号（避开上面的 10~15 与页签的 1001~1003）。 */
    private static final int BTN_ADD = 20;
    private static final int BTN_PAGE_PREV = 21;
    private static final int BTN_PAGE_NEXT = 22;
    private static final int BTN_ROW_TYPE_BASE = 40;
    private static final int BTN_ROW_REMOVE_BASE = 60;
    private static final int ROWS_PER_PAGE = 6;
    /** 功能贴图叠在 (left+80, top+28)；下面所有面板内坐标都以它为原点。 */
    private static final int PX = 80;
    private static final int PY = 28;
    private static final String INPUT_PLACEHOLDER = "输入实体 id，如 zombie";
    private static final String TYPE_LANG_PREFIX = "gui.touhou_little_maid.monster_type.";

    private boolean attackMode;
    private int page;
    private String inputText = "";
    /** 上次据此建行按钮的配置表编码；服务端同步回来的表变了就重建。 */
    private String builtFrom = "";
    private String status = "";
    private long statusUntil;

    public GuiMaidTaskConfig(MaidGuiSession session) { super(session); }

    @Override
    protected String title() { return I18n.format("gui.touhou_little_maid.button.task_config"); }

    @Override
    protected int activeTabU() { return 132; }

    /** 攻击 / 远程类任务才给攻击目标面板（对齐上游 AttackTaskConfigGui 的挂载条件）。 */
    private static boolean isAttackTask(EntityMaid maid) {
        if (maid == null) return false;
        MaidTaskIds.Spec spec = MaidTaskIds.BY_ID.get(maid.getTaskId());
        return spec != null && (spec.group() == MaidTaskIds.Group.ATTACK
                || spec.group() == MaidTaskIds.Group.RANGED);
    }

    @Override
    public void initGui() {
        // 必须先定面板类型：父类 initGui 会依次调 initSearchField / buildButtons
        this.attackMode = isAttackTask(maid());
        super.initGui();
        if (attackMode) {
            page = Math.min(page, maxPage());
            builtFrom = syncCode(maid());
        }
    }

    /** r45：只有攻击面板有输入框（实体 id）；文本保留在 inputText 里，重建时不丢。 */
    @Override
    protected void initSearchField() {
        this.searchField = null;
        if (!attackMode) return;
        this.searchField = new GuiTextField(0, this.fontRenderer, left + PX + 7, top + PY + 8, 81, 14);
        this.searchField.setMaxStringLength(64);
        this.searchField.setText(inputText);
    }

    @Override
    protected void onSearchChanged(String text) { this.inputText = text; }

    /** 攻击面板不画居中标题：面板顶行是输入框与添加按钮，标题会压在输入框上。 */
    @Override
    protected boolean backdropDrawsTitle() { return !attackMode; }

    @Override
    protected void buildButtons() {
        if (attackMode) {
            buildAttackButtons();
            return;
        }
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

    /**
     * 攻击面板的版式跟着上游 {@code attack_task_config.png} 的画面走：
     * 顶行灰底放输入框 + 添加；第二行放工作半径与翻页箭头；下面 7 条土黄横条，
     * 前 6 条是列表（名称 / × / 类型），最后一条放任务名与返回。
     */
    private void buildAttackButtons() {
        int bx = left + PX;
        int by = top + PY;
        this.buttonList.add(new FlatColorButton(BTN_ADD, bx + 90, by + 7, 34, 16,
                tr(TYPE_LANG_PREFIX + "add", "添加")));
        // FlatColorButton 会把文字裁到「按钮宽 − 4」：14 宽只放得下一个字符，
        // 真机上「-4」被裁成「-」。17 宽才放得下两个字符。
        this.buttonList.add(new FlatColorButton(BTN_MINUS_4, bx + 28, by + 25, 17, 13, "-4"));
        this.buttonList.add(new FlatColorButton(BTN_MINUS_1, bx + 47, by + 25, 17, 13, "-1"));
        this.buttonList.add(new FlatColorButton(BTN_PLUS_1, bx + 66, by + 25, 17, 13, "+1"));
        this.buttonList.add(new FlatColorButton(BTN_PLUS_4, bx + 85, by + 25, 17, 13, "+4"));
        this.buttonList.add(new FlatColorButton(BTN_PAGE_PREV, bx + 126, by + 25, 14, 13, "<"));
        this.buttonList.add(new FlatColorButton(BTN_PAGE_NEXT, bx + 161, by + 25, 14, 13, ">"));
        this.buttonList.add(new FlatColorButton(BTN_BACK, bx + 126, by + 117, 44, 13, "返回"));

        List<Map.Entry<String, MonsterType26>> rows = rows();
        int from = page * ROWS_PER_PAGE;
        for (int i = 0; i < ROWS_PER_PAGE && from + i < rows.size(); i++) {
            Map.Entry<String, MonsterType26> row = rows.get(from + i);
            int y = by + 39 + 13 * i;
            this.buttonList.add(new FlatColorButton(BTN_ROW_REMOVE_BASE + i, bx + 112, y, 12, 13, "×"));
            this.buttonList.add(new FlatColorButton(BTN_ROW_TYPE_BASE + i, bx + 126, y, 44, 13,
                    typeLabel(row.getValue())));
        }
    }

    /** 当前列表：敌对在前、中立、友好在后（对齐上游 sortKey），同档按 id 升序。 */
    private List<Map.Entry<String, MonsterType26>> rows() {
        EntityMaid maid = maid();
        Map<String, MonsterType26> groups = maid == null ? Map.of() : maid.syncedAttackGroups();
        List<Map.Entry<String, MonsterType26>> out = new ArrayList<>(groups.entrySet());
        out.sort(Comparator.comparingInt((Map.Entry<String, MonsterType26> e) -> typeRank(e.getValue()))
                .thenComparing(Map.Entry::getKey));
        return out;
    }

    /** 三档的排序与循环顺序：敌对 → 中立 → 友好 → 敌对。 */
    private static int typeRank(MonsterType26 type) {
        return switch (type) {
            case HOSTILE -> 0;
            case NEUTRAL -> 1;
            case FRIENDLY -> 2;
        };
    }

    private static MonsterType26 next(MonsterType26 type) {
        return switch (type) {
            case HOSTILE -> MonsterType26.NEUTRAL;
            case NEUTRAL -> MonsterType26.FRIENDLY;
            case FRIENDLY -> MonsterType26.HOSTILE;
        };
    }

    private static String typeLabel(MonsterType26 type) {
        return I18n.format(TYPE_LANG_PREFIX + type.name().toLowerCase(Locale.ROOT));
    }

    private static String entityName(String id) {
        String key = "entity." + id + ".name";
        return I18n.hasKey(key) ? I18n.format(key) : id;
    }

    private static String syncCode(EntityMaid maid) {
        return AttackGroupsCodec.encode(maid == null ? Map.of() : maid.syncedAttackGroups());
    }

    private int maxPage() {
        return Math.max(0, (rows().size() - 1) / ROWS_PER_PAGE);
    }

    private void send(byte op, String entityId, MonsterType26 type) {
        MaidSkinNetwork.CHANNEL.sendToServer(
                new MaidAttackConfigPacket(session.maidId(), op, entityId, type));
    }

    private void setStatus(String text) {
        this.status = text;
        this.statusUntil = System.currentTimeMillis() + 4000L;
    }

    /** 回车或「添加」：解析实体 id，成功则以「中立」档加入（玩家再按需切换）。 */
    private void addFromField() {
        String raw = searchField == null ? inputText : searchField.getText();
        String id = CommandMaidAttack.resolveEntityId(raw);
        if (id == null) {
            setStatus("无法识别的实体 id（对着实体输入 /tlm attack entity 可查询）");
            return;
        }
        send(MaidAttackConfigPacket.SET, id, MonsterType26.NEUTRAL);
        inputText = "";
        if (searchField != null) searchField.setText("");
        setStatus("已添加 " + entityName(id) + "：默认中立，点右侧按钮切换档位");
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        // 回车 = 添加；ESC 等仍交给基类（回主界面 / 退出）
        if (attackMode && keyCode == 28 && this.searchField != null && this.searchField.isFocused()) {
            addFromField();
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    /** 服务端同步回来的表变了（添加 / 切档 / 移除 / 命令改动）就重建行按钮。 */
    @Override
    public void updateScreen() {
        super.updateScreen();
        if (attackMode && !syncCode(maid()).equals(builtFrom)) {
            initGui();
        }
    }

    @Override
    protected void onButton(GuiButton button) throws IOException {
        if (attackMode) {
            onAttackButton(button);
            return;
        }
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

    private void onAttackButton(GuiButton button) {
        EntityMaid maid = maid();
        int current = maid == null ? WorkRange26.DEFAULT : maid.getRestrictRadius();
        List<Map.Entry<String, MonsterType26>> rows = rows();
        int row = page * ROWS_PER_PAGE;
        switch (button.id) {
            case BTN_ADD -> addFromField();
            case BTN_MINUS_4 -> pushRadius(current - 4);
            case BTN_MINUS_1 -> pushRadius(current - 1);
            case BTN_PLUS_1 -> pushRadius(current + 1);
            case BTN_PLUS_4 -> pushRadius(current + 4);
            case BTN_PAGE_PREV -> { page = Math.max(0, page - 1); initGui(); }
            case BTN_PAGE_NEXT -> { page = Math.min(maxPage(), page + 1); initGui(); }
            case BTN_BACK -> MaidScreenFactory.backToMain();
            default -> {
                int typeIndex = button.id - BTN_ROW_TYPE_BASE;
                int removeIndex = button.id - BTN_ROW_REMOVE_BASE;
                if (typeIndex >= 0 && typeIndex < ROWS_PER_PAGE && row + typeIndex < rows.size()) {
                    Map.Entry<String, MonsterType26> e = rows.get(row + typeIndex);
                    send(MaidAttackConfigPacket.SET, e.getKey(), next(e.getValue()));
                } else if (removeIndex >= 0 && removeIndex < ROWS_PER_PAGE
                        && row + removeIndex < rows.size()) {
                    String id = rows.get(row + removeIndex).getKey();
                    send(MaidAttackConfigPacket.REMOVE, id, null);
                    setStatus("已移除 " + entityName(id) + " 的配置");
                }
            }
        }
    }

    @Override
    protected void drawContent(int mouseX, int mouseY, float partialTicks) {
        if (attackMode) {
            drawAttackContent();
            return;
        }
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

    private void drawAttackContent() {
        this.drawBackdrop(GuiSprite.tex("attack_task_config"));
        EntityMaid maid = maid();
        int bx = left + PX;
        int by = top + PY;
        int x = bx + 8;

        // 顶行右侧：页码
        String pageText = (page + 1) + "/" + (maxPage() + 1);
        this.drawString(this.fontRenderer, pageText,
                bx + 170 - this.fontRenderer.getStringWidth(pageText), by + 12, 0x333333);

        // 第二行：工作半径（按钮之间是四个 ± 按钮，数值靠右对齐到翻页箭头前）
        this.fontRenderer.drawString("半径", x, by + 28, 0x555555, false);
        int radius = WorkRange26.clamp(maid == null ? WorkRange26.DEFAULT : maid.getRestrictRadius());
        String value = radius + " 格";
        this.drawString(this.fontRenderer, value,
                bx + 123 - this.fontRenderer.getStringWidth(value), by + 28, 0x1E5A1E);

        // 列表
        List<Map.Entry<String, MonsterType26>> rows = rows();
        if (rows.isEmpty()) {
            int y = by + 42;
            for (String line : this.fontRenderer.listFormattedStringToWidth(
                    "还没有配置。未配置的实体走默认规则：敌对生物主动攻击，中立生物被惹了才反击。", 150)) {
                this.fontRenderer.drawString(line, x, y, 0x555555, false);
                y += 11;
            }
        } else {
            int from = page * ROWS_PER_PAGE;
            for (int i = 0; i < ROWS_PER_PAGE && from + i < rows.size(); i++) {
                this.fontRenderer.drawString(fitName(entityName(rows.get(from + i).getKey())),
                        x, by + 42 + 13 * i, 0x333333, false);
            }
        }

        // 末行：任务名；刚做过改动时短暂换成结果提示
        boolean showingStatus = System.currentTimeMillis() < statusUntil && !status.isEmpty();
        String line = showingStatus ? status
                : "当前任务: " + this.fontRenderer.trimStringToWidth(taskName(maid == null ? "" : maid.getTaskId()), 92);
        this.fontRenderer.drawString(this.fontRenderer.trimStringToWidth(line, 112), x, by + 120,
                showingStatus ? 0xA03030 : 0x333333, false);
    }

    /**
     * 列表里的实体显示名：名称条宽 100px，放不下就裁到 82px 再补「...」——
     * 直接按 100 裁会停在半个单词上（真机上「minecraft:zombie_pigman」显示成「…zombie_pi」）。
     */
    private String fitName(String name) {
        String kept = this.fontRenderer.trimStringToWidth(name, 82);
        return kept.length() < name.length() ? kept + "..." : kept;
    }

    /** 输入框为空且未聚焦时画占位符（必须画在输入框之后，见 {@code GuiMaidDownload} 同款）。 */
    @Override
    protected void drawOverlay(int mouseX, int mouseY, float partialTicks) {
        if (!attackMode || this.searchField == null) return;
        if (!this.searchField.getText().isEmpty() || this.searchField.isFocused()) return;
        // 占位符要按输入框宽度裁剪：不裁的话整句溢出输入框，压在「添加」按钮上
        this.fontRenderer.drawString(this.fontRenderer.trimStringToWidth(INPUT_PLACEHOLDER, 73),
                left + PX + 11, top + PY + 12, 0x999999, false);
    }

    /**
     * 悬停说明：把原来那句被压扁的「生效范围 / 攻击 剪毛 耕作」搬进 tooltip。
     *
     * <p>面板里塞不下的解释，放在鼠标悬停时给 —— 这是 1.12.2 唯一不会破坏版式的
     * 表达方式，也避免再为了「塞字」去缩放字体。
     */
    @Override
    protected void drawTooltips(int mouseX, int mouseY) {
        if (attackMode) {
            drawAttackTooltips(mouseX, mouseY);
            return;
        }
        boolean overValue = mouseX >= left + 88 && mouseX < left + 150
                && mouseY >= top + 100 && mouseY < top + 152;
        if (!overValue) return;
        this.drawHoveringText(java.util.List.of(
                tr("gui.touhou_little_maid.task_config.radius.tip",
                        "工作半径：剪毛、耕作、钓鱼等任务的扫描范围；远程攻击默认按武器射程（弓 48 / 弩与弹幕 64 / 三叉戟 48 格），改动此处后统一按该值"),
                tr("gui.touhou_little_maid.task_config.radius.tip2",
                        "默认 8 格，上限 " + WorkRange26.MAX + " 格")), mouseX, mouseY);
    }

    private void drawAttackTooltips(int mouseX, int mouseY) {
        int bx = left + PX;
        int by = top + PY;
        List<String> tip = null;
        if (mouseX >= bx + 7 && mouseX < bx + 88 && mouseY >= by + 8 && mouseY < by + 22) {
            tip = List.of("输入实体 id 后回车或点「添加」；",
                    "对着实体输入 /tlm attack entity 可以查出它的 id");
        } else if (mouseX >= bx + 28 && mouseX < bx + 90 && mouseY >= by + 25 && mouseY < by + 38) {
            tip = List.of("工作半径：远程攻击的射程上限（弓 / 弩 / 弹幕 / 三叉戟都按它）",
                    "默认 " + WorkRange26.DEFAULT + " 格，上限 " + WorkRange26.MAX + " 格");
        } else if (mouseX >= bx + 126 && mouseY < by + 38 && mouseX < bx + 140 && mouseY >= by + 25) {
            tip = List.of("上一页");
        } else if (mouseX >= bx + 161 && mouseX < bx + 175 && mouseY >= by + 25 && mouseY < by + 38) {
            tip = List.of("下一页");
        } else {
            int row = (mouseY - (by + 39)) / 13;
            if (row >= 0 && row < ROWS_PER_PAGE) {
                List<Map.Entry<String, MonsterType26>> rows = rows();
                int index = page * ROWS_PER_PAGE + row;
                if (index < rows.size()) {
                    if (mouseX >= bx + 112 && mouseX < bx + 124) {
                        tip = List.of("移除这条配置（回到默认判定）");
                    } else if (mouseX >= bx + 126 && mouseX < bx + 170) {
                        tip = typeTooltip(rows.get(index).getValue());
                    }
                }
            }
        }
        if (tip != null) this.drawHoveringText(tip, mouseX, mouseY);
    }

    private static List<String> typeTooltip(MonsterType26 type) {
        String detail = switch (type) {
            case FRIENDLY -> "无论什么情况都不攻击它，即使是敌对生物";
            case NEUTRAL -> "它先动手、或主人先动手时才反击";
            case HOSTILE -> "主动攻击，即使它本来不是敌对生物";
        };
        return List.of(typeLabel(type), detail, "点击切换到下一档");
    }

    private String taskName(String id) {
        if (id == null || id.isBlank()) return tr("task.touhou_little_maid.idle", "待机");
        return tr("task.touhou_little_maid." + id, id);
    }
}
