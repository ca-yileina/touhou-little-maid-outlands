package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiSprite;
import com.github.tartaricacid.touhoulittlemaid.client.gui.ItemIcons112;
import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.MaidScheduleButton;
import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.MaidSideTabButton;
import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.MaidTabButton;
import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.MaidTaskButton;
import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.TouhouImageButton;
import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.TouhouStateSwitchButton;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.task.MaidTaskExecutors;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiSession;
import com.github.tartaricacid.touhoulittlemaid.inventory.ContainerMaidBackpack;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiTab;
import com.github.tartaricacid.touhoulittlemaid.network.MaidConfigPacket;
import com.github.tartaricacid.touhoulittlemaid.network.MaidSkinNetwork;
import com.github.tartaricacid.touhoulittlemaid.network.MaidTaskPacket;
import com.github.tartaricacid.touhoulittlemaid.playbook.FavorabilityTiers26;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidTaskIds;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.inventory.Slot;
import com.github.tartaricacid.touhoulittlemaid.inventory.MaidEquipmentInventory;
import com.github.tartaricacid.touhoulittlemaid.inventory.MaidInventory;
import net.minecraft.util.math.MathHelper;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;

/**
 * <b>女仆主 GUI</b> —— 按 26.1 {@code AbstractMaidContainerGui} 的坐标与控件逐项复刻。
 *
 * <p>全部常量取自 {@code touhoulittlemaid-2.0.0-neoforge+mc26.1.2-sources}：
 * <pre>
 * 背景      (leftPos, topPos) 256×256           maid_gui_main.png
 * 女仆预览   x 6..73, y 12..124, scale 40        26.1 drawMaidCharacter
 * 血/甲/经/好 (53,113/124/135/146) 图标 9×9      轨道 (5,*) 47×9  填充 (7,*) 43×5
 * 页签条    (94, 7) 149×21                       maid_gui_side u=107
 * 底部装饰  (6, 178) 67×25
 * 侧边栏    (251, 37) 两个 26×24 按钮，间距 25    底部装饰 (256, 37) 21×50
 * 任务列表  (leftPos-93, topPos+5) 92×251        每页 12 行，行 (leftPos-89, topPos+23+19i) 83×19
 * 翻页      (-72,9) (-89,9) 16×13；关闭 (-19,9) 13×13
 * 换肤/信息/语音 (62/8/52, 14) 9×9
 * 家/拾取/骑乘   (9/30/51, 206) 20×20        u=0/42/84
 * 任务切换  (4, 159) 71×21                  日程 (9, 187) 61×13
 * 下载      (20, 230) 41×20
 * </pre>
 *
 * <p><b>三处「不是照抄」的显式说明</b>：
 * <ol>
 *   <li>26.1 主界面是 {@code AbstractContainerScreen}，右下角是可拖拽玩家背包。
 *       v29 起本屏也已是 {@code GuiContainer}（由服务端 {@code openGui} 打开，
 *       槽位数据必须服务端同步），右下角是真实玩家背包槽。
 *       26.1 由 {@code AbstractContainerScreen} 动态绘制的槽位凹槽，在
 *       1.12.2 由 {@code drawEmptySlotHints()} 用 v30 裁出的
 *       {@code maid_gui_slot.png} 逐格补齐。</li>
 *   <li>任务行的<b>可点/禁用</b>判定 v34 起改用 {@link MaidTaskExecutors#has(String)}：
 *       有真实执行器的就能切换并每 tick 作业，真正没有执行器的才标灰
 *       （目前只有依赖 FFD 模组内容的 {@code honey}，FFD 缺席时才标灰）。
 *       此前按规划期分类误禁了三个已可运行的攻击任务。</li>
 *   <li>任务切换会真正落到 {@code EntityMaid.setTaskId}，进而同时改变
 *       {@code MaidBrainEngine} 注入的行为池（{@code BrainTaskInjection26}）
 *       <b>和</b> {@code MaidBrainAi.runTask()} 每 tick 驱动的作业执行器
 *       （耕作/剪毛/攻击/钓鱼…共 19 项）。悬浮提示对每条如实说明。</li>
 * </ol>
 */
public final class GuiMaidMain extends net.minecraft.client.gui.inventory.GuiContainer {

    private final MaidGuiSession session;
    /** build200 诊断日志只打一次，避免每帧刷屏。 */
    private boolean drawMaidNullWarned;

    /**
     * 取证专用：AutoShot 在客户端本地 spawn 的展台女仆，其实体 ID 在客户端世界里
     * 可能失效（正常游戏里女仆是服务端实体，ID 一定有效）。此引用仅由取证脚本
     * 显式设置，正常游戏恒为 null，对正式逻辑零影响。
     */
    private static EntityMaid autoshotMaidRef = null;

    public static void setAutoshotMaidRef(EntityMaid maid) {
        autoshotMaidRef = maid;
    }

    // ---- 控件 id ----
    private static final int BTN_SKIN = 10;
    private static final int BTN_INFO = 11;
    private static final int BTN_SOUND = 12;
    private static final int BTN_HOME = 13;
    private static final int BTN_PICK = 14;
    private static final int BTN_RIDE = 15;
    private static final int BTN_DOWNLOAD = 16;
    private static final int BTN_TASK_SWITCH = 17;
    private static final int BTN_TAB_MAIN = 20;
    private static final int BTN_TAB_TASK = 21;
    private static final int BTN_TAB_CONFIG = 22;
    private static final int BTN_PAGE_UP = 23;
    private static final int BTN_PAGE_DOWN = 24;
    private static final int BTN_PAGE_CLOSE = 25;
    private static final int BTN_SCHEDULE = 26;
    private static final int BTN_SIDE_TASK_BOOK = 27;
    private static final int BTN_SIDE_CONFIG = 28;
    private static final int BTN_SCHEDULE_POS = 30;
    /** v79 饰品箱按钮（对齐 26.1 BaubleButton，位置 (85,97) 尺寸 54×63）。 */
    private static final int BTN_BAUBLE = 29;
    /** 任务行 id 基址：BASE + 行号。 */
    private static final int BTN_TASK_ROW = 100;

    /** 26.1 {@code TASK_COUNT_PER_PAGE}。 */
    private static final int TASK_PER_PAGE = 12;

    // 质量门禁 P1：DecimalFormat 非线程安全；虽当前只在 GUI 单线程渲染路径调用，
    // 仍用 ThreadLocal 加固，防止未来异步化后出现格式化错乱。
    private static final ThreadLocal<DecimalFormat> TWO_DIGITS =
            ThreadLocal.withInitial(() -> new DecimalFormat("00"));

    private int leftPos;
    private int topPos;
    /** 窗口放不下整套 256 面板 + 左侧任务列表 + 右侧页签时的整体缩放。 */
    private float uiScale = 1.0F;
    /** 原始 scaled 宽高：任务切换等路径会反复调 initGui()，基准必须固定。 */
    private int baseW = -1;
    private int baseH = -1;

    /**
     * 任务列表是否展开（26.1 是 static 字段；这里放实例上，避免跨女仆串状态）。
     *
     * <p>任务列表面板默认<b>收起</b>，与 26.1 一致：上游主界面只在点击「空闲/当前任务」
     * 按钮时把列表弹出来（{@code MaidTaskListButton} → {@code init()}），
     * 常驻展开会把左侧半个屏幕占满、把主面板挤到右边，观感与上游明显不同。
     * （v34 曾因「工作模式不显示」的实机反馈默认展开过，后来为对齐上游改回收起。）
     */
    private boolean taskListOpen = false;
    private int taskPage;

    private MaidScheduleButton scheduleButton;

    /**
     * 空槽幽灵图标的索引（{@code maid_slot_icons.png} 的列号）。
     *
     * <p>0..5 依次是头盔 / 胸甲 / 护腿 / 靴子 / 剑 / 盾，与
     * {@code MaidEquipmentInventory.SLOT_HEAD..SLOT_OFFHAND} 同序；
     * 6 是背包第 6 格的 {@code back_show}（上游 {@code EMPTY_BACK_SHOW_SLOT}）。
     */
    private static final int ICON_BACK_SHOW = 6;
    private static final int SLOT_ICON_COUNT = 7;
    /** 背包里挂 back_show 图标的那一格（0 起算第 6 格，与上游 {@code i == 5} 一致）。 */
    private static final int BACKPACK_SHOW_SLOT = 5;

    public GuiMaidMain(MaidGuiSession session, ContainerMaidBackpack container) {
        super(container);
        this.session = session;
        this.xSize = 256;
        this.ySize = 256;
    }

    @Override
    public void setWorldAndResolution(net.minecraft.client.Minecraft mc, int w, int h) {
        this.baseW = w;
        this.baseH = h;
        super.setWorldAndResolution(mc, w, h);
    }

    @Override
    public void initGui() {
        // 与 GuiMaidBase 同一套适配：主界面除了 256×256 底板，左侧任务列表要探到
        // guiLeft-89、右侧页签到 guiLeft+251，实际需要约 360 逻辑宽。窗口偏小时
        // 若不缩放，任务列表会被裁在屏幕左边、右侧页签被裁在右边。
        // 基准用 baseW/baseH：BTN_TASK_SWITCH / 翻页会重新 initGui()，
        // 若拿「上次已放大的 this.width」当基准，uiScale 会漂回 1.0、界面突然变大。
        int physW = Math.max(1, this.baseW > 0 ? this.baseW : this.width);
        int physH = Math.max(1, this.baseH > 0 ? this.baseH : this.height);
        this.uiScale = Math.min(1.0F,
                Math.min((physW - 8.0F) / GuiMaidBase.UI_W, (physH - 8.0F) / GuiMaidBase.UI_H));
        this.uiScale = Math.max(0.35F, this.uiScale);
        this.width = Math.max(GuiMaidBase.UI_W, Math.round(physW / this.uiScale));
        this.height = Math.max(GuiMaidBase.UI_H, Math.round(physH / this.uiScale));

        // GuiContainer#initGui 会按 (width - xSize)/2 算出 guiLeft/guiTop
        super.initGui();
        this.leftPos = this.guiLeft;
        this.topPos = this.guiTop;
        this.buttonList.clear();
        this.buildButtons();
    }

    /** 诊断用：让探针走真实点击链路（onButton → 发包），不绕过任何逻辑。 */
    public void debugClick(net.minecraft.client.gui.GuiButton button) {
        this.onButton(button);
    }

    /** 诊断用：把按钮清单交给探针，定位「空按钮 / 重叠按钮」。 */
    public java.util.List<net.minecraft.client.gui.GuiButton> debugButtons() {
        return this.buttonList;
    }

    /** 仅 drawScreen 用：把 scaled 鼠标坐标换成逻辑坐标，见 GuiMaidBase#uiX 说明。 */
    private int uiX(int scaledX) { return Math.round(scaledX / this.uiScale); }
    private int uiY(int scaledY) { return Math.round(scaledY / this.uiScale); }

    // ==================================================================
    // 控件装配 —— 顺序与 26.1 initBaseWidgets() 一致
    // ==================================================================

    protected void buildButtons() {
        addHomeButton();
        addPickButton();
        addRideButton();
        addDownloadButton();
        addStateButton();
        addTaskSwitchButton();
        addTaskControlButton();
        addTaskListButton();
        addScheduleButton();
        addTabsButton();
        addSideTabsButton();
        addBaubleBoxButton();
    }

    /**
     * v79 饰品箱按钮：位置/尺寸/贴图完全照 26.1 {@code BaubleButton}
     * —— {@code (leftPos + 85, topPos + 97)} 54×63，{@code bauble_button.png} 的 (0,0) 块。
     *
     * <p>这块位置原来被 v78 硬塞进主容器的 6 格饰品槽占着，所以玩家既看不到箱子、
     * 也感觉不到「饰品」是个独立系统。现在饰品回到独立容器，这里恢复成箱子按钮。
     */
    private void addBaubleBoxButton() {
        this.buttonList.add(new com.github.tartaricacid.touhoulittlemaid.client.gui.widget
                .MaidBaubleBoxButton(BTN_BAUBLE, leftPos + 85, topPos + 97, false));
    }

    private void addStateButton() {
        this.buttonList.add(new TouhouImageButton(BTN_SKIN, leftPos + 62, topPos + 14,
                9, 9, 72, 43, 10, GuiSprite.MAID_GUI_BUTTON));
        this.buttonList.add(new TouhouImageButton(BTN_INFO, leftPos + 8, topPos + 14,
                9, 9, 72, 65, 10, GuiSprite.MAID_GUI_BUTTON));
        this.buttonList.add(new TouhouImageButton(BTN_SOUND, leftPos + 52, topPos + 14,
                9, 9, 144, 43, 10, GuiSprite.MAID_GUI_BUTTON));
    }

    private void addHomeButton() {
        EntityMaid maid = maid();
        this.buttonList.add(new TouhouStateSwitchButton(BTN_HOME, leftPos + 9, topPos + 206,
                20, 20, maid != null && maid.isHomeModeEnable(),
                0, 0, 21, 21, GuiSprite.MAID_GUI_BUTTON));
    }

    private void addPickButton() {
        EntityMaid maid = maid();
        this.buttonList.add(new TouhouStateSwitchButton(BTN_PICK, leftPos + 30, topPos + 206,
                20, 20, maid != null && maid.isPickup(),
                42, 0, 21, 21, GuiSprite.MAID_GUI_BUTTON));
    }

    private void addRideButton() {
        EntityMaid maid = maid();
        this.buttonList.add(new TouhouStateSwitchButton(BTN_RIDE, leftPos + 51, topPos + 206,
                20, 20, maid != null && maid.isRideable(),
                84, 0, 21, 21, GuiSprite.MAID_GUI_BUTTON));
    }

    private void addDownloadButton() {
        // 26.1 MaidDownloadButton：41×20, u=0, v=86, yDiff=20
        this.buttonList.add(new TouhouImageButton(BTN_DOWNLOAD, leftPos + 20, topPos + 230,
                41, 20, 0, 86, 20, GuiSprite.MAID_GUI_BUTTON));
    }

    private void addTaskSwitchButton() {
        this.buttonList.add(new TouhouImageButton(BTN_TASK_SWITCH, leftPos + 4, topPos + 159,
                71, 21, 0, 42, 22, GuiSprite.MAID_GUI_BUTTON));
    }

    private void addTaskControlButton() {
        TouhouImageButton pageDown = new TouhouImageButton(BTN_PAGE_DOWN, leftPos - 72, topPos + 9,
                16, 13, 93, 0, 14, GuiSprite.MAID_GUI_TASK);
        TouhouImageButton pageUp = new TouhouImageButton(BTN_PAGE_UP, leftPos - 89, topPos + 9,
                16, 13, 110, 0, 14, GuiSprite.MAID_GUI_TASK);
        TouhouImageButton pageClose = new TouhouImageButton(BTN_PAGE_CLOSE, leftPos - 19, topPos + 9,
                13, 13, 127, 0, 14, GuiSprite.MAID_GUI_TASK);
        pageUp.enabled = taskPage > 0;
        pageDown.enabled = taskPage * TASK_PER_PAGE + TASK_PER_PAGE < taskOrder().size();
        pageUp.visible = taskListOpen;
        pageDown.visible = taskListOpen;
        pageClose.visible = taskListOpen;
        this.buttonList.add(pageUp);
        this.buttonList.add(pageDown);
        this.buttonList.add(pageClose);
    }

    private void addTaskListButton() {
        List<String> tasks = taskOrder();
        if (taskPage * TASK_PER_PAGE >= tasks.size()) this.taskPage = 0;
        // 没选过任务（空 / 未知 id）时 getTaskId() 已回落 idle，
        // 列表里也必须高亮这一项，否则玩家看不到「当前是空闲」（26.1 行为）。
        String current = maid() == null ? MaidTaskIds.DEFAULT_TASK_ID : maid().getTaskId();
        for (int count = 0; count < TASK_PER_PAGE; count++) {
            int index = taskPage * TASK_PER_PAGE + count;
            if (index >= tasks.size()) break;
            String uid = tasks.get(index);
            MaidTaskIds.Spec spec = MaidTaskIds.BY_ID.get(uid);
            boolean enabled = spec != null && isTaskUsable(spec);
            MaidTaskButton button = new MaidTaskButton(BTN_TASK_ROW + count,
                    leftPos - 89, topPos + 23 + 19 * count,
                    uid, taskName(uid), enabled, uid.equals(current), taskTooltip(uid, spec));
            button.visible = taskListOpen;
            this.buttonList.add(button);
        }
    }

    private void addScheduleButton() {
        EntityMaid maid = maid();
        MaidSchedule26 mode = maid == null ? MaidSchedule26.ALL : maid.getScheduleMode();
        this.scheduleButton = new MaidScheduleButton(BTN_SCHEDULE,
                leftPos + 9, topPos + 187, mode);
        this.buttonList.add(this.scheduleButton);
    }

    private void addTabsButton() {
        MaidTabButton main = new MaidTabButton(BTN_TAB_MAIN, leftPos + 94, topPos + 5, 107);
        // 26.1：当前页画凹陷选中底图（v42 起用显式 selected，不再借 enabled）
        main.setSelected(true);
        main.enabled = false;
        this.buttonList.add(main);
        this.buttonList.add(new MaidTabButton(BTN_TAB_TASK, leftPos + 119, topPos + 5, 132));
        this.buttonList.add(new MaidTabButton(BTN_TAB_CONFIG, leftPos + 144, topPos + 5, 157));
    }

    /** 请服务端 openGui 打开独立饰品栏（对齐 26.1 OpenMaidGuiPackage + TabIndex.BAUBLE）。 */
    private void openBauble() {
        if (session.maidId() < 0) return;
        MaidSkinNetwork.CHANNEL.sendToServer(
                new com.github.tartaricacid.touhoulittlemaid.network.MaidBaubleOpenPacket(session.maidId()));
    }

    /** 打开《记忆中的幻想乡》手册；未安装 Patchouli 时显示下载提示页。 */
    private void openTaskBook() {
        EntityMaid maid = maid();
        String taskId = maid == null ? MaidTaskIds.DEFAULT_TASK_ID : maid.getTaskId();
        if (!com.github.tartaricacid.touhoulittlemaid.compat.patchouli.PatchouliCompat.isLoaded()) {
            this.mc.displayGuiScreen(new com.github.tartaricacid.touhoulittlemaid.client.gui
                    .PatchouliWarningScreen(this));
            return;
        }
        com.github.tartaricacid.touhoulittlemaid.compat.patchouli.PatchouliCompat
                .openTaskBook(maid, taskId);
    }

    private void addSideTabsButton() {
        // 26.1：rightPos = leftPos + 251, topPos + 28 + 9, 间距 25
        // 第 0 位是 Patchouli「任务手册」入口，第 1 位是全局配置，与上游 MaidSideTabs 一致。
        // 女仆背包槽已内嵌在当前主界面（ContainerMaidBackpack），不再占用侧边按钮位。
        this.buttonList.add(new MaidSideTabButton(BTN_SIDE_TASK_BOOK,
                leftPos + 251, topPos + 37, 0, false,
                List.of(tr("gui.touhou_little_maid.button.task_book", "任务手册"),
                        tr("gui.touhou_little_maid.button.task_book.desc",
                                "打开手册对应章节"))));
        this.buttonList.add(new MaidSideTabButton(BTN_SIDE_CONFIG,
                leftPos + 251, topPos + 62, 1, false,
                List.of(tr("gui.touhou_little_maid.button.global_config", "全局配置"),
                        tr("gui.touhou_little_maid.button.global_config.desc", "打开模组配置"))));
        this.buttonList.add(new MaidSideTabButton(BTN_SCHEDULE_POS,
                leftPos + 251, topPos + 87, 2, false,
                List.of(tr("gui.touhou_little_maid.button.schedule_pos", "岗位点"),
                        tr("gui.touhou_little_maid.button.schedule_pos.desc",
                                "查看 WORK/IDLE/REST 三槽岗位坐标与半径"))));
    }

    // ==================================================================
    // 交互
    // ==================================================================

    @Override
    protected void actionPerformed(GuiButton button) throws java.io.IOException {
        this.onButton(button);
    }

    protected void onButton(GuiButton button) {
        EntityMaid maid = maid();
        switch (button.id) {
            case BTN_SKIN -> MaidScreenFactory.showTab(MaidGuiTab.SKIN);
            case BTN_DOWNLOAD -> MaidScreenFactory.showTab(MaidGuiTab.DOWNLOAD);
            // v32：三个页签改为真实界面（纯 Screen，服务端参数走 C→S 包）
            case BTN_TAB_TASK -> MaidScreenFactory.showTab(MaidGuiTab.TASK_CONFIG);
            case BTN_TAB_CONFIG, BTN_INFO -> MaidScreenFactory.showTab(MaidGuiTab.MAID_CONFIG);
            case BTN_SOUND -> MaidScreenFactory.showTab(MaidGuiTab.SOUND_PACK);
            case BTN_SIDE_TASK_BOOK -> this.openTaskBook();
            case BTN_BAUBLE -> this.openBauble();
            // 全局配置：1.12.2 没有 Cloth Config，改用原生 Screen 复刻同样的信息结构。
            // 服务端项只在单人可改，多人置灰并指向 /tlm config set（见 GuiGlobalConfig 类注释）。
            case BTN_SIDE_CONFIG -> this.mc.displayGuiScreen(new GuiGlobalConfig(this.session));
            case BTN_SCHEDULE_POS -> {
                if (maid != null) {
                    this.mc.displayGuiScreen(new GuiCheckSchedulePos(maid.getEntityId(), maid.getUniqueID()));
                }
            }
            case BTN_TASK_SWITCH -> {
                this.taskListOpen = !this.taskListOpen;
                // 26.1 的做法就是重新 init()，让列表按钮按新状态重建
                this.initGui();
            }
            case BTN_PAGE_UP -> {
                if (taskPage > 0) { taskPage--; this.initGui(); }
            }
            case BTN_PAGE_DOWN -> {
                if (taskPage * TASK_PER_PAGE + TASK_PER_PAGE < taskOrder().size()) {
                    taskPage++; this.initGui();
                }
            }
            case BTN_PAGE_CLOSE -> {
                this.taskListOpen = false;
                this.initGui();
            }
            case BTN_SCHEDULE -> {
                if (this.scheduleButton != null && maid != null) {
                    MaidSchedule26 next = this.scheduleButton.cycle();
                    maid.setSchedule(next);
                    sendConfig(maid);
                }
            }
            case BTN_HOME, BTN_PICK, BTN_RIDE -> {
                if (button instanceof TouhouStateSwitchButton sw) {
                    sw.setTriggered(!sw.isTriggered());
                    if (maid != null) {
                        // 客户端先写一份给即时反馈；服务端收到包后会以服务端为准同步回来
                        switch (button.id) {
                            case BTN_HOME -> maid.setHomeModeEnable(sw.isTriggered());
                            case BTN_PICK -> maid.setPickup(sw.isTriggered());
                            default -> maid.setRideable(sw.isTriggered());
                        }
                        sendConfig(maid);
                    }
                }
            }
            default -> {
                if (button.id >= BTN_TASK_ROW && button.id < BTN_TASK_ROW + TASK_PER_PAGE
                        && button instanceof MaidTaskButton tb) {
                    applyTask(tb);
                }
            }
        }
    }

    /** 点任务行：本地立即生效 + 发 {@link MaidTaskPacket}，与 26.1 {@code taskButtonPressed} 一致。 */
    private void applyTask(MaidTaskButton button) {
        EntityMaid maid = maid();
        if (maid == null || !button.isTaskEnabled()) return;
        if (button.taskUid().equals(maid.getTaskId())) {
            this.taskListOpen = false;
            this.initGui();
            return;
        }
        maid.setWorking(false);
        maid.setTaskId(button.taskUid());
        MaidSkinNetwork.CHANNEL.sendToServer(
                new MaidTaskPacket(session.maidId(), button.taskUid()));
        this.taskListOpen = false;
        this.initGui();
    }

    private void sendConfig(EntityMaid maid) {
        MaidSkinNetwork.CHANNEL.sendToServer(new MaidConfigPacket(
                session.maidId(), maid.isHomeModeEnable(), maid.isPickup(),
                maid.isRideable(), maid.getSchedule()));
    }

    // ==================================================================
    // 绘制
    // ==================================================================

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int mouseX, int mouseY) {
        // 半透明遮罩：GuiContainer 不会自动画，仍由本屏自己压一层
        drawDefaultBackground();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GuiSprite.blit(GuiSprite.MAID_GUI_MAIN, leftPos, topPos, 0, 0, 256, 256);
        drawMaidCharacter(mouseX, mouseY);
        drawBaseInfo();
        drawTaskListBg();
        drawSideTabGui();
        drawModInfo();
        // drawCurrentTaskText 不能在这里画：GuiContainer 会在背景层之后绘制
        // buttonList，任务切换按钮的 71×21 底图（maid_gui_side 的 0,42 那块，
        // 上面印着 "WORK"）会把图标和任务名整块盖住 —— 这正是玩家看到
        // 「任务区什么都没有」的原因。改为在 drawScreen 的 super 之后画。
        // 底图没有槽位边框/空槽图标，这里补上：装备槽幽灵图标 + 背包格子
        drawEmptySlotHints();
        // 未解锁的背包行：暗格 + 锁，和上游 Empty/Small/MiddleBackpackContainerScreen 一致
        drawLockedBackpackRows();
    }

    /** 各档背包的总格数：无 / 小 / 中 / 大（与 {@code EntityMaid#capacityFor} 同源）。 */
    private static final int[] TIER_CAPACITY = {6, 12, 24, 36};
    /** 四档容器里「本档新增的行」，行号对应 {@code ContainerMaidBackpack.ROW_Y}。 */
    private static final int[][] TIER_ROWS = {{}, {1}, {2, 3}, {4, 5}};
    /** 未解锁暗带（相对 topPos 的上下沿），照抄 26.1 三个 BackpackContainerScreen 的 fill 参数。 */
    private static final int[][] LOCK_BANDS = {{58, 76}, {81, 117}, {122, 158}};
    /**
     * 锁图标的 Y 坐标——上游 Empty/Small/MiddleBackpackContainerScreen 用的是固定值
     * 62/92/133，不是 bandTop+4。bandTop+4 会得到 62/85/126，第②③个锁图标比上游
     * 高 7px、压在暗带上沿而非居中。build217 按上游固定值修正。
     */
    private static final int[] LOCK_ICON_Y = {62, 92, 133};

    /**
     * <b>未解锁的背包格子（v36）</b> —— 用户指出的「女仆背包下面完全没有任何格子」。
     *
     * <p>上游 26.1 的做法是：背包底图上先铺满整块 6×6 的槽位，再把<b>当前背包等级
     * 用不到的行</b>整条压成 {@code 0xaa222222} 的暗带，并在带上画一把 11×11 的锁
     * （{@code maid_gui_backpack.png} 的 u=165 处）。四档对应的暗带是：
     * <pre>
     * 无包   6 格 → 锁 小包行(58..76) / 中包两行(81..117) / 大包两行(122..158)
     * 小包  12 格 → 锁 中包两行 / 大包两行
     * 中包  24 格 → 锁 大包两行
     * 大包  36 格 → 全部解锁，不画
     * </pre>
     *
     * <p>本工程没有把整张背包底图铺上来（会和逐槽 18×18 凹槽重复描边、错 1~2px），
     * 而是用同一枚 {@code maid_gui_slot} 图元逐格画凹槽，再压暗 —— 观感同样读作
     * 「这里有一排格子，但锁着」，且与已解锁的槽位边框完全同源。
     */
    private void drawLockedBackpackRows() {
        EntityMaid maid = maid();
        if (maid == null) return;
        int slots = Math.max(6, maid.getMaidInventory().getSizeInventory());

        for (int tier = 1; tier <= 3; tier++) {
            if (slots >= TIER_CAPACITY[tier]) continue;
            int[] band = LOCK_BANDS[tier - 1];

            // 1) 整条暗带：上游是极深的一层，用来把「不可用」和「空槽」区分开
            drawRect(leftPos + 142, topPos + band[0], leftPos + 250, topPos + band[1], 0x55202830);

            // 2) 逐格凹槽 + 压暗，让锁着的地方仍然读得出「格子」
            for (int row : TIER_ROWS[tier]) {
                int y = topPos + ROW_Y[row];
                for (int col = 0; col < 6; col++) {
                    int x = leftPos + 143 + 18 * col;
                    GuiSprite.blit(GuiSprite.MAID_GUI_SLOT, x - 1, y - 1, 0, 0, 18, 18);
                    drawRect(x - 1, y - 1, x + 17, y + 17, 0x8C1A2028);
                }
            }

            // 3) 锁：u=165, v=0, 11×11。Y 用上游固定值 62/92/133（见 LOCK_ICON_Y），
            //    不是 bandTop+4——后者会让第②③条暗带的锁图标上移 7px。
            GuiSprite.blit(GuiSprite.MAID_GUI_BACKPACK,
                    leftPos + 190, topPos + LOCK_ICON_Y[tier - 1], 165, 0, 11, 11);
        }
    }

    /** 与 {@code ContainerMaidBackpack.ROW_Y} 保持一致的行原点。 */
    private static final int[] ROW_Y = {37, 59, 82, 100, 123, 141};

    /**
     * <b>女仆侧槽位底图（v30 重写）</b>。
     *
     * <p>26.1 的 {@code maid_gui_main.png} 右上是一块纯灰面板，护甲 / 主手 / 副手 /
     * 背包的凹槽全部由 {@code AbstractContainerScreen} 的 slot sprite 动态绘制；
     * 1.12.2 的 {@code GuiContainer} 只负责画物品，不画槽框。v29 用
     * {@code drawRect} 硬画了两层实心灰方块，结果看起来像「贴了一排灰色补丁」，
     * 与上游那套带暗边 / 亮边高光的凹槽明显不同 —— 这正是用户指出的
     * 「UI 还是和上游不太一样」。
     *
     * <p>v30 改为：从 {@code maid_gui_main.png} 玩家背包区域逐像素裁出一个
     * 18×18 凹槽图元（{@code maid_gui_slot.png}），铺到<b>每一个</b>女仆侧槽位
     * （非空槽也要，否则放了物品之后槽框会消失）。边框、高光、内部灰度与
     * 纹理自带的玩家背包格完全同源，因此整块面板的观感与上游一致。
     *
     * <p>空槽的装备提示仍保留，但压暗层从 {@code 0xA0} 降到 {@code 0x70}，
     * 让幽灵图标读起来是「淡淡的轮廓」而不是一块脏灰。
     */
    private void drawEmptySlotHints() {
        for (Slot slot : this.inventorySlots.inventorySlots) {
            boolean equipment = slot.inventory instanceof MaidEquipmentInventory;
            boolean backpack = slot.inventory instanceof MaidInventory;
            if (!equipment && !backpack) continue;

            int x = this.guiLeft + slot.xPos;
            int y = this.guiTop + slot.yPos;
            // 18×18 凹槽：外框左上角 (x-1, y-1)，与 1.12.2 槽位渲染约定一致
            GuiSprite.blit(GuiSprite.MAID_GUI_SLOT, x - 1, y - 1, 0, 0, 18, 18);

            // 空槽幽灵图标：装备 6 格用 0..5，背包第 6 格用 6（back_show）。
            // 位置和语义逐项对齐 26.1 的 getNoItemIcon()。
            int icon = equipment ? slot.getSlotIndex()
                    : (slot.getSlotIndex() == BACKPACK_SHOW_SLOT ? ICON_BACK_SHOW : -1);
            if (icon < 0 || icon >= SLOT_ICON_COUNT) continue;
            if (!slot.getStack().isEmpty()) continue;
            GuiSprite.blit(GuiSprite.MAID_SLOT_ICONS, x, y, icon * 16, 0, 16, 16,
                    GuiSprite.SLOT_ICONS_W, GuiSprite.SLOT_ICONS_H);
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        int mx = uiX(mouseX);
        int my = uiY(mouseY);
        boolean scaled = this.uiScale < 0.999F;
        if (scaled) {
            GlStateManager.pushMatrix();
            GlStateManager.scale(this.uiScale, this.uiScale, 1.0F);
        }
        try {
            // GuiContainer 负责：背景层 → 槽位物品 → 前景层 → 按钮 → 悬停提示
            super.drawScreen(mx, my, partialTicks);
            // 26.1 的 drawCurrentTaskText 在 widget 之后执行（Renderable 顺序），
            // 因此任务图标 / 名称压在任务按钮底图之上。1.12.2 必须显式补这一步。
            drawCurrentTaskText();
            this.drawTooltips(mx, my);
        } finally {
            if (scaled) GlStateManager.popMatrix();
        }
    }

    /**
     * mouse* 直接透传：handleMouseInput 用被放大的 currentScreen.width 换算，
     * 传进来的已经是逻辑坐标，再除 uiScale 会让 uiScale&lt;1 时点击整体偏移。
     */
    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws java.io.IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        super.mouseReleased(mouseX, mouseY, state);
    }

    /**
     * 任务列表滚轮翻页 —— 对齐上游 {@code AbstractMaidContainerGui.mouseScrolled}。
     *
     * <p>21 个工作模式分两页，旧版只有 16×13 的箭头按钮，玩家很容易以为列表
     * 只有第一页。列表展开且鼠标落在左侧列表区域内时，滚轮直接翻页。
     */
    @Override
    public void handleMouseInput() throws java.io.IOException {
        int dwheel = org.lwjgl.input.Mouse.getEventDWheel();
        if (dwheel != 0 && taskListOpen) {
            // 与 GuiScreen.handleMouseInput 相同的换算：width 已被 prepareUi 放大，
            // 这里算出来已经是逻辑坐标，不能再除 uiScale。
            int mouseX = org.lwjgl.input.Mouse.getEventX() * this.width / this.mc.displayWidth;
            int mouseY = this.height
                    - org.lwjgl.input.Mouse.getEventY() * this.height / this.mc.displayHeight - 1;
            if (mouseX >= leftPos - 93 && mouseX < leftPos + 1
                    && mouseY >= topPos + 5 && mouseY < topPos + 256) {
                if (dwheel < 0
                        && taskPage * TASK_PER_PAGE + TASK_PER_PAGE < taskOrder().size()) {
                    taskPage++;
                    this.initGui();
                } else if (dwheel > 0 && taskPage > 0) {
                    taskPage--;
                    this.initGui();
                }
                return;
            }
        }
        super.handleMouseInput();
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int clickedMouseButton, long timeSinceLastClick) {
        super.mouseClickMove(mouseX, mouseY, clickedMouseButton, timeSinceLastClick);
    }

    /** 26.1 {@code drawMaidCharacter}：把实体画进 (6,12)-(73,124) 这个框里。 */
    private void drawMaidCharacter(int mouseX, int mouseY) {
        EntityMaid maid = maid();
        if (maid == null) {
            // build200 诊断：立绘黑框时区分「实体找不到」与「渲染被裁剪」。
            if (!drawMaidNullWarned) {
                drawMaidNullWarned = true;
                TouhouLittleMaid.LOGGER.warn("[TLM/gui] 立绘黑框: session maidId={} 客户端世界找不到女仆实体",
                        session.maidId());
            }
            return;
        }
        MaidPreview.inventory(maid, leftPos, topPos, uiScale, mouseX, mouseY);
    }

    /** 26.1 {@code drawBaseInfoGui}：血 / 护甲 / 经验 / 好感度 四条，含 0.5 缩放数字。 */
    private void drawBaseInfo() {
        EntityMaid maid = maid();
        if (maid == null) return;

        double hp = maid.getHealth() / Math.max(1.0F, maid.getMaxHealth());
        drawBar(113, 0, 0, 18, hp);
        drawNumber(maid.getHealth(), 63, 114);

        double armor = Math.min(maid.getTotalArmorValue() / 20.0, 1.0);
        drawBar(124, 9, 0, 23, armor);
        drawNumber(maid.getTotalArmorValue(), 63, 125);

        // 26.1：经验按每 120 点一级折算成进度条 + 等级数字
        int exp = Math.max(0, maid.getMaidExperience());
        drawBar(135, 18, 0, 28, (exp % 120) / 120.0);
        drawNumber(exp / 120, 63, 136);

        // 好感度按 26.1 的四级曲线折算（FavorabilityTiers26：0/64/192/384）
        drawBar(146, 27, 0, 33, favorabilityPercent(maid.getFavorability()));
        drawNumber(FavorabilityTiers26.tierFor(maid.getFavorability()).level(), 63, 147);

        // 页签底条：上游 26.1 的 MaidTabs 有 6 格，整条底图宽 149；
        // 1.12.2 侧只实现了「主界面/任务配置/女仆配置」3 个页签，
        // 若照搬 149 宽，右侧 3 格就会露出「纯灰色空白方块」（用户截图里
        // 主界面顶部那一排空灰块）。这里按实际按钮数收窄到 3×25=75。
        GuiSprite.blit(GuiSprite.MAID_GUI_SIDE, leftPos + 94, topPos + 7, 107, 0, 75, 21);
        GuiSprite.blit(GuiSprite.MAID_GUI_SIDE, leftPos + 6, topPos + 178, 0, 47, 67, 25);

        // 上游 maid_gui_side.png 在 (0,50) 附近印着橙色 "WORK" 字样
        // （26.1 由 MaidTaskListButton 的文字层盖住）。1.12.2 没有那一层，
        // 于是实机里日程按钮上方常年挂着突兀的英文 —— 用同色浅灰盖掉这 7 行。
        // 日程模式本身由下方的按钮图标 + 中文标签表达，不需要这串英文。
        drawRect(leftPos + 6, topPos + 180, leftPos + 73, topPos + 187, 0xFFC6C6C6);
    }

    private void drawBar(int y, int iconU, int iconV, int fillV, double ratio) {
        GuiSprite.blit(GuiSprite.MAID_GUI_SIDE, leftPos + 53, topPos + y, iconU, iconV, 9, 9);
        GuiSprite.blit(GuiSprite.MAID_GUI_SIDE, leftPos + 5, topPos + y, 0, 9, 47, 9);
        int filled = (int) (43 * MathHelper.clamp(ratio, 0.0, 1.0));
        if (filled > 0) {
            GuiSprite.blit(GuiSprite.MAID_GUI_SIDE, leftPos + 7, topPos + y + 2, 2, fillV, filled, 5);
        }
    }

    /** 0.5 缩放的小号数字，与 26.1 {@code drawNumberScale} 同位置同字号。 */
    private void drawNumber(double value, int posX, int posY) {
        String text = formatScale((long) value);
        GlStateManager.pushMatrix();
        GlStateManager.scale(0.5F, 0.5F, 0.5F);
        this.fontRenderer.drawString(text, (leftPos + posX) * 2,
                (topPos + posY) * 2 + this.fontRenderer.FONT_HEIGHT / 2, 0x555555, false);
        GlStateManager.popMatrix();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /**
     * 26.1 {@code formatScale}：整数截断而不是四舍五入，避免 9999 显示成 10.0K。
     * 最长 4 字符，保证不会画出 47px 的条外。
     */
    private static String formatScale(long v) {
        if (v >= 1_000_000_000L) {
            long unit = v / 1_000_000_000L;
            return unit < 10 ? unit + "." + (v % 1_000_000_000L / 100_000_000L) + "G" : unit + "G";
        } else if (v >= 1_000_000L) {
            long unit = v / 1_000_000L;
            return unit < 10 ? unit + "." + (v % 1_000_000L / 100_000L) + "M" : unit + "M";
        } else if (v >= 1000L) {
            long unit = v / 1000L;
            return unit < 10 ? unit + "." + (v % 1000L / 100L) + "K" : unit + "K";
        }
        return TWO_DIGITS.get().format(v);
    }

    private void drawTaskListBg() {
        if (!taskListOpen) return;
        GuiSprite.blit(GuiSprite.MAID_GUI_TASK, leftPos - 93, topPos + 5, 0, 0, 92, 251);
        // 26.1 {@code drawTaskPageCount} 用的是绝对坐标 {@code (-48, 12)}，
        // 落在屏幕左上角之外，实际永远看不见。上一版我把它「修」成 leftPos-48
        // 反而凭空多出一串页码，与上游观感不符，这里按原样不画。
    }

    /** 26.1 {@code drawCurrentTaskText}：任务图标 + 名称，名称最宽 42px 截断。 */
    private void drawCurrentTaskText() {
        EntityMaid maid = maid();
        if (maid == null) return;
        String uid = maid.getTaskId();
        ItemStack icon = ItemIcons112.forTask(uid);
        RenderHelper.enableGUIStandardItemLighting();
        this.mc.getRenderItem().renderItemAndEffectIntoGUI(icon, leftPos + 6, topPos + 161);
        RenderHelper.disableStandardItemLighting();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        String name = this.fontRenderer.trimStringToWidth(taskName(uid), 40);
        // 贴图 0,42 那块自带橙色的 "WORK" 字样，文字必须是不透明的深色才盖得住；
        // 加 1px 阴影让 1.12.2 的细体字在浅色底上同样清晰（26.1 用 shadow=false）。
        this.fontRenderer.drawString(name, leftPos + 28, topPos + 165, 0x1A1A1A, false);
    }

    private void drawSideTabGui() {
        // 26.1：leftPos + 251 + 5, topPos + 28 + 9, u=235, v=107, 21×50
        GuiSprite.blit(GuiSprite.MAID_GUI_SIDE, leftPos + 256, topPos + 37, 235, 107, 21, 50);
    }

    /** 26.1 {@code drawModInfo}：面板正上方居中显示 {@code <mcVersion>-<modVersion>}（y = topPos-4）。 */
    private void drawModInfo() {
        String text = "1.12.2-" + TouhouLittleMaid.VERSION;
        int w = this.fontRenderer.getStringWidth(text);
        // 上游用 centeredText 以 leftPos + 80/2 为中心；26.1 的 "1.20.1-2.0.0" 恰好收在面板内。
        // 本工程版本号带 -outlands 后缀（21 字符 ≈126px），沿用该锚点会探出面板左缘 23px，
        // 因此超宽时改成以整块面板居中。锚点与上游一致，只在会越界时才让位。
        int centerX = w > 80 ? leftPos + 128 : leftPos + 40;
        this.fontRenderer.drawString(text, centerX - w / 2, topPos - 4, 0xFFAAAAAA, false);
    }

    protected void drawTooltips(int mouseX, int mouseY) {
        // backport.5 修复：主面板四条状态（生命/护甲/经验/好感度）鼠标悬停显示名称与数值。
        // 坐标与 drawBaseInfo 的 113/124/135/146 一致，每条高 11、前 9px 可命中。
        EntityMaid hoverMaid = maid();
        int statY = mouseY - topPos - 113;
        if (hoverMaid != null && mouseX >= leftPos + 5 && mouseX < leftPos + 77
                && statY >= 0 && statY < 42 && statY % 11 < 9) {
            final int perLevel = 120;
            String key = "gui.touhou_little_maid.stat.";
            String value = switch (statY / 11) {
                case 0 -> I18n.format(key + "health",
                        MathHelper.ceil(hoverMaid.getHealth()), MathHelper.ceil(hoverMaid.getMaxHealth()));
                case 1 -> I18n.format(key + "armor", hoverMaid.getTotalArmorValue());
                case 2 -> {
                    int xp = Math.max(0, hoverMaid.getMaidExperience());
                    yield I18n.format(key + "experience", xp / perLevel, xp % perLevel, perLevel);
                }
                default -> {
                    int favor = hoverMaid.getFavorability();
                    yield I18n.format(key + "favorability",
                            FavorabilityTiers26.tierFor(favor).level(), favor);
                }
            };
            this.drawHoveringText(value, mouseX, mouseY);
            return;
        }
        for (GuiButton button : this.buttonList) {
            if (!button.visible) continue;
            if (button instanceof MaidTaskButton tb) {
                if (tb.isMouseOver()) this.drawHoveringText(tb.tooltips(), mouseX, mouseY);
            } else if (button instanceof MaidSideTabButton sb) {
                if (sb.isMouseOver()) this.drawHoveringText(sb.tooltips(), mouseX, mouseY);
            } else if (button instanceof MaidScheduleButton scb) {
                if (scb.isMouseOver() && maid() != null) {
                    int dayTime = (int) (this.mc.world == null ? 0
                            : this.mc.world.getWorldTime() % 24000L);
                    // 传当前活动名（WORK/REST/IDLE，含 RIDE_ 前缀），日程按钮据此高亮
                    // 当前时段——玩家能一眼看到「22:00-06:00 睡觉」现在是亮着的。
                    this.drawHoveringText(
                            scb.tooltips(dayTime, maid().getActivityName()), mouseX, mouseY);
                }
            } else if (button.id == BTN_TASK_SWITCH && button.isMouseOver()) {
                this.drawHoveringText(List.of(
                        tr("gui.touhou_little_maid.task.switch", "切换任务")), mouseX, mouseY);
            } else if ((button.id == BTN_HOME || button.id == BTN_PICK || button.id == BTN_RIDE)
                    && button.isMouseOver()) {
                this.drawHoveringText(homePickRideTip(button.id), mouseX, mouseY);
            } else if (button.id == BTN_DOWNLOAD && button.isMouseOver()) {
                this.drawHoveringText(List.of(
                        tr("gui.touhou_little_maid.button.model_download", "模型下载")), mouseX, mouseY);
            } else if (button.id == BTN_SKIN && button.isMouseOver()) {
                this.drawHoveringText(List.of(
                        tr("gui.touhou_little_maid.button.skin", "更换皮肤")), mouseX, mouseY);
            }
        }
        // 锁着的背包行：鼠标移上去说明「差哪一档、能多几格」
        String locked = lockedBackpackTip(mouseX, mouseY);
        if (locked != null) {
            this.drawHoveringText(List.of(locked), mouseX, mouseY);
        }
    }

    /** 命中的未解锁档位文案；没命中返回 null。 */
    private String lockedBackpackTip(int mouseX, int mouseY) {
        EntityMaid maid = maid();
        if (maid == null) return null;
        int slots = Math.max(6, maid.getMaidInventory().getSizeInventory());
        for (int tier = 1; tier <= 3; tier++) {
            if (slots >= TIER_CAPACITY[tier]) continue;
            int[] band = LOCK_BANDS[tier - 1];
            if (mouseX < leftPos + 142 || mouseX >= leftPos + 250) continue;
            if (mouseY < topPos + band[0] || mouseY >= topPos + band[1]) continue;
            return switch (tier) {
                case 1 -> tr("gui.touhou_little_maid.backpack.locked.small",
                        "未解锁：装备「小背包」后开放 6 格（共 12 格）");
                case 2 -> tr("gui.touhou_little_maid.backpack.locked.middle",
                        "未解锁：装备「中背包」后开放 12 格（共 24 格）");
                default -> tr("gui.touhou_little_maid.backpack.locked.big",
                        "未解锁：装备「大背包」后开放 12 格（共 36 格）");
            };
        }
        return null;
    }

    /**
     * 26.1 {@code renderTransTooltip(TouhouStateSwitchButton…)} 的实现：
     * tooltip 两行 —— {@code <key>.<true|false>} 状态文案 + {@code <key>.desc} 说明。
     * 官方 lang 里这三个按钮<b>没有</b>裸 key，只有 .true/.false/.desc，必须照此拼。
     */
    private List<String> homePickRideTip(int id) {
        String base = switch (id) {
            case BTN_HOME -> "gui.touhou_little_maid.button.home";
            case BTN_PICK -> "gui.touhou_little_maid.button.pickup";
            default -> "gui.touhou_little_maid.button.maid_riding_set";
        };
        boolean on = switch (id) {
            case BTN_HOME -> maid() != null && maid().isHomeModeEnable();
            case BTN_PICK -> maid() != null && maid().isPickup();
            default -> maid() != null && maid().isRideable();
        };
        return List.of(
                tr(base + "." + on, on ? "已开启" : "已关闭"),
                tr(base + ".desc", ""));
    }

    // ==================================================================
    // 任务数据 / 文案
    // ==================================================================

    /**
     * 严格按 26.1 {@code entity/task/TaskManager#init()} 的注册顺序展示。
     *
     * <p>{@link MaidTaskIds#ALL} 是按 api 接口族分组 + 组内字母序生成的
     * （attack 打头、idle 夹在中间），只适合做规格索引，不是玩家在列表里
     * 看到的顺序。上游是 idle 打头、攻击类其次、农活、喂养、杂项、游戏收尾。
     * v34 起这里显式列出该顺序，未注册的 uid 会被跳过，保证与上游一致。
     */
    private static final List<String> UPSTREAM_TASK_ORDER = List.of(
            "idle", "attack", "ranged_attack", "crossbow_attack", "danmaku_attack", "trident_attack",
            "farm", "sugar_cane", "melon", "cocoa", "honey", "grass", "snow",
            "feed", "shears", "milk", "torch", "feed_animal", "fishing", "extinguishing",
            "board_games");

    private List<String> taskOrder() {
        List<String> ids = new ArrayList<>(MaidTaskIds.size());
        for (String uid : UPSTREAM_TASK_ORDER) {
            if (MaidTaskIds.BY_ID.containsKey(uid)) ids.add(uid);
        }
        // 兜底：把上游有、本表漏列的 uid 按原序补上，防止列表缺项
        for (MaidTaskIds.Spec spec : MaidTaskIds.ALL) {
            if (!ids.contains(spec.uid())) ids.add(spec.uid());
        }
        return ids;
    }

    /**
     * 该任务在 1.12.2 是否点得动 —— <b>以真实执行器为准</b>。
     *
     * <p>v33 之前这里按 {@link MaidTaskIds.PortStatus} 分类判定，把
     * {@code NEEDS_MC_ITEM / MOD_CONTENT} 的 5 个任务一律标灰。但那是
     * 「规划期的可行性分类」，与实际代码早已脱节：{@code crossbow_attack /
     * danmaku_attack / trident_attack} 三个任务在 {@link MaidTaskExecutors}
     * 里都有降级到近战的可运行执行器，却因为分类被误禁用；反过来
     * {@code extinguishing} 标着 REWRITE 却早有灭火执行器。
     *
     * <p>现在直接问 {@code MaidTaskExecutors.has(uid)}：有执行器的就能切、
     * 就能真的干活；真正没有执行器的才标灰（目前只有依赖 FFD 的 {@code honey}，
     * 且仅在 FFD 缺席时）。
     */
    private static boolean isTaskUsable(MaidTaskIds.Spec spec) {
        return spec != null && MaidTaskExecutors.has(spec.uid());
    }

    private String taskName(String uid) {
        if (uid == null || uid.isBlank()) return tr("task.touhou_little_maid.idle", "待机");
        return tr("task.touhou_little_maid." + uid, uid);
    }

    /**
     * 任务悬浮提示（r45 改为玩家向）：名称、一句话说明、需要准备什么、ID。
     *
     * <p>此前可用分支还打印「行为池：N 条」「作业执行器已接入，每 tick 驱动」两条
     * 开发备注，以及生成表里的落地说明——其中棋类任务仍写着「对局 AI 未移植」，
     * 而代码早已接通。这些是开发期事实，留在 {@link MaidTaskIds.Spec#note()} 与
     * CHANGELOG 里，不再出现在玩家的悬浮提示里；玩家需要知道的「要准备什么」
     * 改由 {@code task.<uid>.need} 语言键给出，只给逐条核实过的任务写。
     */
    private List<String> taskTooltip(String uid, MaidTaskIds.Spec spec) {
        List<String> lines = new ArrayList<>(4);
        lines.add("§e" + taskName(uid));
        String desc = "task.touhou_little_maid." + uid + ".desc";
        if (I18n.hasKey(desc)) {
            lines.add("§7" + I18n.format(desc));
        }
        String need = "task.touhou_little_maid." + uid + ".need";
        if (spec != null && !isTaskUsable(spec)) {
            // 如实说明为什么点不了（「未移植 / 不可切换」两词由门禁钉住）：
            // 有专门的原因键就点名缺什么，没有再退回通用说法
            String why = I18n.hasKey(need)
                    ? "缺少所需的模组内容（" + I18n.format(need) + "）" : "缺少所需的模组内容";
            lines.add("§c" + tr("gui.touhou_little_maid.task_tooltip.unavailable_prefix",
                    "未移植，不可切换：") + why);
            lines.add("§8切到其它工作模式即可正常作业");
        } else if (I18n.hasKey(need)) {
            lines.add("§7" + tr("gui.touhou_little_maid.task_tooltip.need_prefix", "需要：")
                    + I18n.format(need));
        }
        lines.add("§8ID: " + uid);
        if (spec == null) {
            lines.add("§c未在 26.1 的任务表里找到该 id");
        }
        return lines;
    }

    /**
     * 26.1 {@code FavorabilityManager.getLevelPercent()} 的 1.12.2 等价：
     * 用真实分级阈值 0 / 64 / 192 / 384 计算「本级内进度」，满级恒为 100%。
     */
    private static double favorabilityPercent(int value) {
        int points = Math.max(0, value);
        var tiers = FavorabilityTiers26.TIERS;
        for (int i = 0; i < tiers.size(); i++) {
            var tier = tiers.get(i);
            int nextStart = i + 1 < tiers.size() ? tiers.get(i + 1).points() : tier.points();
            if (points < nextStart || i == tiers.size() - 1) {
                if (i == tiers.size() - 1) return 1.0;
                int span = Math.max(1, nextStart - tier.points());
                return MathHelper.clamp((points - tier.points()) / (double) span, 0.0, 1.0);
            }
        }
        return 0.0;
    }

    /** 26.1 用 {@code Component.translatable}；1.12.2 等价物是 {@code I18n.format}。 */
    private String tr(String key, String fallback) {
        return I18n.hasKey(key) ? I18n.format(key) : fallback;
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws java.io.IOException {
        if (keyCode == 68) { // F9：切换贴图边界红框（排查错位用）
            GuiSprite.DEBUG_BOUNDS = !GuiSprite.DEBUG_BOUNDS;
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    public boolean doesGuiPauseGame() { return false; }

    private EntityMaid maid() {
        // 取证专用引用优先（正常游戏恒为 null）
        if (autoshotMaidRef != null && !autoshotMaidRef.isDead) return autoshotMaidRef;
        if (this.mc.world == null || session.maidId() < 0) return null;
        Entity entity = this.mc.world.getEntityByID(session.maidId());
        return entity instanceof EntityMaid m ? m : null;
    }
}
