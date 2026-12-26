package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiSprite;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiSession;
import com.github.tartaricacid.touhoulittlemaid.network.MaidSkinNetwork;
import com.github.tartaricacid.touhoulittlemaid.network.MaidSubConfigPacket;
import com.github.tartaricacid.touhoulittlemaid.network.MaidWorkRangePacket;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26;
import com.github.tartaricacid.touhoulittlemaid.playbook.WorkRange26;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;

/**
 * <b>v32 三个配置页的公共外壳</b>：统一「主界面同款背景 + 页签条 + 返回按钮」，
 * 并提供读服务端实体数据、发 C→S 包、本地即时反馈的公共方法。
 *
 * <p>为什么把发包集中在这里：三个页面都是纯客户端 Screen，改不了服务端实体，
 * 必须走 {@link MaidSkinNetwork}。所有值都在服务端再校验一次（主人 / 距离 /
 * clamp），客户端只是先写一份给即时反馈 —— 与 {@code GuiMaidMain} 三开关的
 * 既有做法一致，丢包或伪造时以服务端为准。
 *
 * <p>背景用 26.1 {@code AbstractMaidContainerGui} 同款 {@code maid_gui_main.png}
 * 打底，再叠各自的功能贴图（{@code default_task_config / maid_gui_config /
 * maid_custom_sound}），保证从主界面切过来时底色连续，不会突然变成另一套 UI。
 */
public abstract class GuiMaidConfigBase extends GuiMaidBase {

    /** 26.1 容器尺寸：176×137 的功能贴图叠在 (left+80, top+28)。 */
    protected static final int PANEL_W = 176;
    protected static final int PANEL_H = 137;

    protected int left;
    protected int top;

    protected GuiMaidConfigBase(MaidGuiSession session) { super(session); }

    /**
     * 当前页对应哪个页签图标（{@code 107/132/157}）；{@code -1} 表示本页不显示页签。
     * 子类覆盖后自动获得「顶部三个可点页签 + 当前页高亮」。
     */
    protected int activeTabU() { return -1; }

    @Override
    public void initGui() {
        // 与 GuiMaidDownload 同理：先适配逻辑尺寸再算原点
        prepareUi();
        this.left = (this.width - 256) / 2;
        this.top = (this.height - 256) / 2;
        super.initGui();
        int active = activeTabU();
        if (active < 0) return;
        addTab(GuiMaidBase.TAB_BTN_MAIN, this.left + 94, 107, active);
        addTab(GuiMaidBase.TAB_BTN_TASK, this.left + 119, 132, active);
        addTab(GuiMaidBase.TAB_BTN_CONFIG, this.left + 144, 157, active);
    }

    private void addTab(int id, int x, int u, int active) {
        com.github.tartaricacid.touhoulittlemaid.client.gui.widget.MaidTabButton tab =
                new com.github.tartaricacid.touhoulittlemaid.client.gui.widget.MaidTabButton(
                        id, x, this.top + 5, u);
        // 与主界面一致：当前页画凹陷选中底
        tab.setSelected(u == active);
        // r45：这是建页签时的调试细节，每次开页 / 刷新列表都打一行 INFO 只会刷屏，降为 debug
        com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.LOGGER.debug(
                "[TLM/gui] page={} tab u={} x={} selected={} stack={}",
                getClass().getSimpleName(), u, x, tab.isSelected(), this.buttonList.size());
        this.buttonList.add(tab);
    }

    /** 从客户端世界按会话里的实体 id 找女仆；找不到返回 null（界面自动只读）。 */
    protected EntityMaid maid() {
        if (this.mc == null || this.mc.world == null || session.maidId() < 0) return null;
        Entity e = this.mc.world.getEntityByID(session.maidId());
        return e instanceof EntityMaid m ? m : null;
    }

    /** 页面标题（画在面板顶部居中）。 */
    protected abstract String title();

    /** 画主界面同款底图 + 页签条，子类再叠自己的内容。 */
    protected void drawBackdrop(net.minecraft.util.ResourceLocation panelTexture) {
        this.drawDefaultBackground();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GuiSprite.blit(GuiSprite.MAID_GUI_MAIN, left, top, 0, 0, 256, 256);
        // 只画实际存在的 3 个页签格（见 GuiMaidMain#drawBaseInfo 同款修正），
        // 避免尾部多余灰色空格。
        GuiSprite.blit(GuiSprite.MAID_GUI_SIDE, left + 94, top + 7, 107, 0, 75, 21);
        if (panelTexture != null) {
            GuiSprite.blit(panelTexture, left + 80, top + 28, 0, 0, PANEL_W, PANEL_H);
        }
        if (backdropDrawsTitle()) {
            String t = this.fontRenderer.trimStringToWidth(title(), PANEL_W - 12);
            // 居中在功能面板 (left+80 .. left+256)，并限制宽度，避免长标题溢出右缘
            this.drawCenteredString(this.fontRenderer, t,
                    left + 80 + PANEL_W / 2, top + 34, 0x333333);
        }
        // 26.1 这几个子页左上角同样有女仆立绘框；少了这一步，框就是纯黑的
        drawMaidPreview();
    }

    /**
     * 子页若需要自己铺不透明底板再画标题（配置页的功能贴图是一排横条，
     * 直接压标题会被横线穿透），覆盖此方法返回 {@code false}。
     */
    protected boolean backdropDrawsTitle() { return true; }

    /** 与主界面共用立绘尺寸，配置页采用固定视角。 */
    protected void drawMaidPreview() {
        EntityMaid m = maid();
        if (m != null) MaidPreview.inventory(m, left, top, uiScale, left + 74, top + 60);
    }

    /** 客户端即时反馈 + 发工作半径包。 */
    protected void pushRadius(int radius) {
        int value = WorkRange26.clamp(radius);
        EntityMaid maid = maid();
        if (maid != null) maid.setRestrictRadius(value);
        MaidSkinNetwork.CHANNEL.sendToServer(
                new MaidWorkRangePacket(session.maidId(), value));
    }

    /** 客户端即时反馈 + 发子配置包（全量覆盖）。 */
    protected void pushConfig(MaidConfigData26 data) {
        EntityMaid maid = maid();
        if (maid != null) maid.applyConfig(data);
        MaidSkinNetwork.CHANNEL.sendToServer(
                new MaidSubConfigPacket(session.maidId(), data));
    }

    /** 面板内画一行状态文字，返回下一行的 y。 */
    protected int drawRow(String label, String value, int x, int y, int color) {
        this.fontRenderer.drawString(label, x, y, color, false);
        return y + 12;
    }
}
