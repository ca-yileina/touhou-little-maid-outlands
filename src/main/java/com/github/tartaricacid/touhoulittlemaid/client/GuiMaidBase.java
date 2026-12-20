package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiSprite;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiSession;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiTab;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;

import java.io.IOException;

/**
 * <b>女仆 GUI 屏幕公共外壳</b> —— 只保留三个 Screen 真正共用的东西：
 * 按钮重建、搜索框输入、ESC 返回、文案翻译。
 *
 * <p>与 v15 的区别：不再画「统一的居中标题 + 底部大返回按钮」。
 * 26.1 的三个界面各有自己的背景贴图与关闭按钮（主界面 ESC、
 * 换肤页右上 21×17、下载页右上 20×20），统一外壳会把原版观感冲掉。
 */
public abstract class GuiMaidBase extends GuiScreen {

    /**
     * 所有纯 Screen 子页按这套<b>逻辑尺寸</b>排版（下载页最宽 420，主面板 256，
     * 换肤页向右探到中心 +196）。窗口放不下时整屏等比缩小，而不是把右半边裁掉。
     *
     * <p>实机反馈「有些 GUI 超过屏幕」的根因：1.12.2 的 {@code width/height}
     * 是<b>经过 guiScale 换算后的像素</b>，窗口偏小或 GUI 缩放开到 3 时可能只有
     * 340 左右，而下载页写死 420 宽、换肤页还有 {@code startX = width/2 + 50}
     * 这类右偏坐标 —— 于是原点算成负数、右侧面板直接出屏。
     */
    public static final int UI_W = 440;
    public static final int UI_H = 256;

    protected final MaidGuiSession session;
    protected GuiTextField searchField;
    /** 1 = 不缩放；小于 1 表示整屏等比缩小。 */
    protected float uiScale = 1.0F;

    /**
     * 未经适配的原始 scaled 宽高。{@link #initGui()} 会被反复调用（点任务按钮、
     * 切页刷新），若每次都用「上一次已经放大过的 this.width」当基准，uiScale
     * 会一路漂回 1.0、GUI 突然变大错位。这里固定真正的基准。
     */
    private int baseW = -1;
    private int baseH = -1;
    private boolean uiPrepared;

    protected GuiMaidBase(MaidGuiSession session) {
        this.session = session;
    }

    @Override
    public void setWorldAndResolution(net.minecraft.client.Minecraft mc, int w, int h) {
        this.baseW = w;
        this.baseH = h;
        this.uiPrepared = false;
        super.setWorldAndResolution(mc, w, h);
    }

    /**
     * 把「scaled 像素」换成「逻辑像素」并求 uiScale。
     *
     * <p><b>幂等</b>：子类需要在 {@link #initGui()} 之前先拿到最终逻辑宽高来算
     * 布局原点（否则 {@code (width-420)/2} 会是负数，面板被裁到屏幕外），
     * 因此可以先调一次本方法；父类 initGui 再调时不会重复放大。
     */
    protected final void prepareUi() {
        if (this.uiPrepared) return;
        this.uiPrepared = true;
        int physW = Math.max(1, this.baseW > 0 ? this.baseW : this.width);
        int physH = Math.max(1, this.baseH > 0 ? this.baseH : this.height);
        this.uiScale = Math.min(1.0F,
                Math.min((physW - 8.0F) / UI_W, (physH - 8.0F) / UI_H));
        this.uiScale = Math.max(0.35F, this.uiScale);
        this.width = Math.max(UI_W, Math.round(physW / this.uiScale));
        this.height = Math.max(UI_H, Math.round(physH / this.uiScale));
    }

    @Override
    public void initGui() {
        prepareUi();
        this.buttonList.clear();
        this.initSearchField();
        this.buildButtons();
    }

    /**
     * drawScreen 的鼠标坐标 → 逻辑坐标。
     *
     * <p><b>只用于 drawScreen</b>：{@code Minecraft.runTick} 用 ScaledResolution
     * 换算，给的是 scaled 坐标，需要除以 uiScale 才能对上 GL 缩放后的按钮。
     *
     * <p><b>切勿用于 mouseClicked / mouseReleased / mouseClickMove</b>：
     * {@code GuiScreen.handleMouseInput} 用的是
     * {@code Mouse.getEventX() * currentScreen.width / displayWidth}，
     * 而 {@code currentScreen.width} 已被 {@link #prepareUi()} 放大成
     * {@code scaledWidth / uiScale} —— 它算出来的<b>已经是逻辑坐标</b>。
     * 再除一次就是 v77 实机复现的恶性 bug：uiScale=1 时看不出来，
     * uiScale&lt;1 时点击整体偏移 1/uiScale 倍，按钮点不中、槽位命中全部下移。
     */
    protected final int uiX(int scaledX) { return Math.round(scaledX / this.uiScale); }
    /** drawScreen 的鼠标坐标 → 逻辑坐标，见 {@link #uiX(int)}。 */
    protected final int uiY(int scaledY) { return Math.round(scaledY / this.uiScale); }

    /** 子类按原项目坐标添加控件。 */
    protected abstract void buildButtons();

    /** 子类按需创建搜索框；默认没有。 */
    protected void initSearchField() { this.searchField = null; }

    /** 搜索框文本变化回调。 */
    protected void onSearchChanged(String text) {}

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
            this.drawContent(mx, my, partialTicks);
            // GuiScreen.drawScreen 会画按钮、并调用被我们置空的 drawBackground；
            // 传入逻辑坐标，按钮命中区与缩放后的绘制位置才能对齐。
            super.drawScreen(mx, my, partialTicks);
            if (this.searchField != null) {
                this.searchField.drawTextBox();
            }
            this.drawTooltips(mx, my);
            // 子页的「画在按钮之后」的附加内容（占位符、悬浮提示）必须在缩放
            // 矩阵之内绘制，否则坐标是逻辑值却按物理像素画，位置会整体偏掉。
            this.drawOverlay(mx, my, partialTicks);
        } finally {
            if (scaled) GlStateManager.popMatrix();
        }
    }

    /** 背景 + 预览 + 网格等自绘内容（在按钮之前）。 */
    protected void drawContent(int mouseX, int mouseY, float partialTicks) {}

    /**
     * 关掉 {@link GuiScreen#drawScreen} 自动追加的那层背景。
     *
     * <p>1.12.2 的 {@code drawScreen} 一定会调 {@code drawBackground(0)}，而
     * 26.1 的 {@code Screen.render} 不会自动加——各界面自己调 {@code renderBackground}。
     * 三个页面都已经在 {@code drawContent} 里自己画了一次遮罩，若再让父类画一次，
     * 换肤页与下载页就会比主界面多压一层黑，三页底色不一致。这里统一交给子类。
     */
    @Override
    public void drawBackground(int tint) {}

    /** 悬停提示（在按钮之后）。 */
    protected void drawTooltips(int mouseX, int mouseY) {}

    /**
     * 附加绘制钩子：在按钮与悬停提示之后、且<b>仍在缩放矩阵内</b>执行。
     * 参数是已经换算过的逻辑坐标。子类不要重写 {@link #drawScreen}，改用这里。
     */
    protected void drawOverlay(int mouseX, int mouseY, float partialTicks) {}

    /** 页签按钮 id（避开各子页自己的 0~100 号段）。 */
    public static final int TAB_BTN_MAIN = 1001;
    public static final int TAB_BTN_TASK = 1002;
    public static final int TAB_BTN_CONFIG = 1003;

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        // 页签在基类统一处理：任务设置页 / 女仆设置页顶部的那排图标
        // 之前在配置页是「只画了底槽、没有按钮」，玩家点不动、也看不出当前在哪一页。
        switch (button.id) {
            case TAB_BTN_MAIN -> MaidScreenFactory.backToMain();
            case TAB_BTN_TASK -> MaidScreenFactory.showTab(MaidGuiTab.TASK_CONFIG);
            case TAB_BTN_CONFIG -> MaidScreenFactory.showTab(MaidGuiTab.MAID_CONFIG);
            default -> this.onButton(button);
        }
    }

    /** 子类处理本页按钮。 */
    protected abstract void onButton(GuiButton button) throws IOException;

    /** 26.1 用 {@code Component.translatable}；1.12.2 等价物是 {@code I18n.format}。 */
    protected final String tr(String key, String fallback) {
        return I18n.hasKey(key) ? I18n.format(key) : fallback;
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == 1) {
            // 26.1：ESC 关闭当前 Screen；在皮肤/下载页等价于 OpenMaidGuiPackage 回主 GUI
            if (this.session.tab() == MaidGuiTab.MAIN) {
                MaidScreenFactory.exit();
            } else {
                MaidScreenFactory.backToMain();
            }
            return;
        }
        if (keyCode == 68) { // F9：切换贴图边界红框（排查错位用）
            GuiSprite.DEBUG_BOUNDS = !GuiSprite.DEBUG_BOUNDS;
            return;
        }
        if (this.searchField != null && this.searchField.isFocused()
                && this.searchField.textboxKeyTyped(typedChar, keyCode)) {
            this.onSearchChanged(this.searchField.getText());
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    /**
     * mouse* 系列<b>直接透传</b>坐标：输入管线给的已经是逻辑坐标（见
     * {@link #uiX(int)} 的说明），不能再除 uiScale。
     */
    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (this.searchField != null) {
            this.searchField.mouseClicked(mouseX, mouseY, mouseButton);
        }
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        super.mouseReleased(mouseX, mouseY, state);
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int clickedMouseButton, long timeSinceLastClick) {
        super.mouseClickMove(mouseX, mouseY, clickedMouseButton, timeSinceLastClick);
    }

    @Override
    public void updateScreen() {
        if (this.searchField != null) {
            this.searchField.updateCursorCounter();
        }
    }

    @Override
    public boolean doesGuiPauseGame() { return false; }
}
