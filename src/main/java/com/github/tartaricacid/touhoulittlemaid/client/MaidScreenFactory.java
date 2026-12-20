package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiSession;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiTab;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidScreenSpec;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidUiBackend;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackCatalog;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;

import java.util.EnumMap;
import java.util.Map;

/**
 * <b>女仆 GUI 屏幕工厂 / 后端切换点</b>。
 *
 * <p>26.1 用 {@code ScreenUtil.setScreen} 在纯客户端 Screen 之间切换；
 * 1.12.2 等价物是 {@code Minecraft.displayGuiScreen}。本类把「状态层」与
 * 「渲染技术」彻底分开：{@link MaidGuiSession#spec()} 产出
 * {@link MaidScreenSpec}，任何 {@link MaidUiBackend} 只要注册一个
 * {@link ScreenAdapter} 消费 spec 即可替换整套 UI，状态机一行不用改。
 *
 * <p>默认后端 {@link MaidUiBackend#VANILLA_SCREEN} 已落地（零前置、可 headless 自测）。
 * {@link MaidUiBackend#MODULAR_UI} 与 {@link MaidUiBackend#MCEF} 是用户点名评估的
 * 两个现代方案：适配器未注册前一律回落原生实现，避免为了换 UI 而引入
 * MixinBooter / CEF 原生库这类硬前置、把项目变成无法验证的状态。
 */
public final class MaidScreenFactory {

    /** 渲染后端适配器：输入会话状态，输出一个 MC Screen。 */
    @FunctionalInterface
    public interface ScreenAdapter {
        GuiScreen create(MaidGuiSession session);
    }

    private static final Map<MaidUiBackend, ScreenAdapter> ADAPTERS =
            new EnumMap<>(MaidUiBackend.class);

    /** 可用 {@code -Dtlm.ui.backend=MODULAR_UI / MCEF} 切换；适配器未注册时自动回落原生实现。 */
    private static MaidUiBackend backend =
            MaidUiBackend.byId(System.getProperty("tlm.ui.backend"));
    private static MaidGuiSession session;
    /** 「回主界面」的 C→S 往返还没结束（服务端 openGui 回包未到）。 */
    private static boolean awaitingMain;
    /** 往返窗口内玩家点了的页签，等主容器就绪后再切，避免被回包覆盖。 */
    private static int deferredTab = -1;

    private MaidScreenFactory() {}

    public static MaidUiBackend backend() { return backend; }

    public static void setBackend(MaidUiBackend value) {
        backend = value == null ? MaidUiBackend.defaultBackend() : value;
    }

    /** 供 ModularUI / MCEF 适配器在客户端初始化时注册。 */
    public static void registerAdapter(MaidUiBackend value, ScreenAdapter adapter) {
        if (value != null && adapter != null) ADAPTERS.put(value, adapter);
    }

    public static MaidGuiSession session() { return session; }

    /**
     * 为一次「打开主界面」新建会话。主界面是容器屏，由服务端
     * {@code openGui} 触发，客户端只负责构造 Screen —— 所以这里不调
     * {@code displayGuiScreen}，避免与服务端的容器打开时机打架。
     */
    public static MaidGuiSession newSession(int maidId) {
        session = new MaidGuiSession(maidId, catalog(), registry());
        return session;
    }

    /** {@code IGuiHandler} 的客户端分支：拿到服务端同步下来的容器，构造主界面。 */
    public static GuiScreen createMainScreen(int maidId,
                                             com.github.tartaricacid.touhoulittlemaid.inventory.ContainerMaidBackpack container) {
        awaitingMain = false;
        MaidGuiSession s = newSession(maidId);
        if (deferredTab >= 0) {
            int target = deferredTab;
            deferredTab = -1;
            // 必须在 displayGuiScreen(GuiMaidMain) 之后再切，否则主容器回包会盖掉子页
            Minecraft.getMinecraft().addScheduledTask(() -> showTab(target));
        }
        return new GuiMaidMain(s, container);
    }

    /** 右键女仆 / S→C 授权：新建一个会话并打开主 GUI（仅用于纯 Screen 后端）。 */
    public static MaidGuiSession openMain(int maidId) {
        session = new MaidGuiSession(maidId, catalog(), registry());
        awaitingMain = false;
        deferredTab = -1;
        show();
        return session;
    }

    /** GUI 内切页签，复用同一会话（不重置分页/搜索/选中态）。 */
    public static void showTab(int tab) {
        if (session == null) return;
        int target = MaidGuiTab.sanitize(tab);
        // 「回主界面」是 C→S 往返：服务端 openGui 的回包会在客户端
        // displayGuiScreen(GuiMaidMain)。若玩家在这个几十毫秒的窗口里立刻点了
        // 另一个页签，直接切屏会被回包覆盖，实机表现为「点了没反应」。
        // 这里先把目标暂存等主容器就绪，保证快速连点也不丢。
        if (awaitingMain) {
            deferredTab = target;
            return;
        }
        session.openTab(target);
        show();
    }

    /**
     * 关闭换肤/下载页 → 回主 GUI。
     *
     * <p>主界面是<b>容器屏</b>，客户端无法凭空构造（槽位数据要服务端同步），
     * 所以这里发 C→S 请求，由服务端走 {@code openGui} 重新打开主界面 ——
     * 与 26.1 {@code OpenMaidGuiPackage} 的往返语义一致。
     */
    public static void backToMain() {
        if (session == null) return;
        session.backToMain();
        awaitingMain = true;
        requestMainGui(session.maidId());
    }

    /** 下载完成 / 状态变化后按同一会话重绘当前页。 */
    public static void refresh() {
        if (session != null) show();
    }

    /**
     * ESC / 关闭：完全退出 Screen 栈。
     *
     * <p>必须走 {@code player.closeScreen()} 而不是裸 {@code displayGuiScreen(null)}：
     * 前者会按容器真实 windowId 发 {@code CPacketCloseWindow} 并把
     * {@code openContainer} 还原成玩家背包容器。纯 Screen 的 ESC 被
     * {@code GuiMaidBase.keyTyped} 截获、不会走 {@code GuiScreen.keyTyped} 的
     * 关闭逻辑，若这里只关屏，服务端容器会一直挂着 —— 回到世界后点背包、
     * 破坏方块全都会被当成容器点击，正是实机反馈的「之后破坏方块也有问题」。
     */
    public static void exit() {
        session = null;
        awaitingMain = false;
        deferredTab = -1;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player != null) {
            mc.player.closeScreen();
        } else {
            mc.displayGuiScreen(null);
        }
    }

    /**
     * 从容器屏切到纯 Screen 时，先把容器按正确 windowId 关掉。
     * 只动容器状态、不动 currentScreen（否则一次 actionPerformed 里两次
     * displayGuiScreen 会把界面切换搞乱）。回主界面时服务端会重新 openGui。
     */
    private static void detachContainer() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null || !(mc.currentScreen instanceof net.minecraft.client.gui.inventory.GuiContainer)) {
            return;
        }
        net.minecraft.inventory.Container open = mc.player.openContainer;
        if (open == null || open == mc.player.inventoryContainer) return;
        mc.player.connection.sendPacket(
                new net.minecraft.network.play.client.CPacketCloseWindow(open.windowId));
        mc.player.openContainer = mc.player.inventoryContainer;
    }

    private static void show() {
        if (session == null) return;
        ScreenAdapter adapter = ADAPTERS.get(backend);
        GuiScreen screen = adapter != null
                ? adapter.create(session)
                : vanillaScreen(session.tab());
        if (screen == null) {
            // 主界面只能由服务端 openGui 打开（容器数据必须走服务端）
            requestMainGui(session.maidId());
            return;
        }
        detachContainer();
        Minecraft.getMinecraft().displayGuiScreen(screen);
    }

    /** C→S：请服务端用 openGui 重新打开主界面（主界面是容器屏）。 */
    private static void requestMainGui(int maidId) {
        if (maidId < 0) return;
        com.github.tartaricacid.touhoulittlemaid.network.MaidSkinNetwork.CHANNEL.sendToServer(
                new com.github.tartaricacid.touhoulittlemaid.network.MaidGuiRequestPacket(maidId));
    }

    private static GuiScreen vanillaScreen(int tab) {
        return switch (tab) {
            case MaidGuiTab.SKIN -> new GuiMaidSkin(session);
            case MaidGuiTab.DOWNLOAD -> new GuiMaidDownload(session);
            // v32：三个原本「点了只弹提示」的页签改为真实界面
            case MaidGuiTab.TASK_CONFIG -> new GuiMaidTaskConfig(session);
            case MaidGuiTab.MAID_CONFIG -> new GuiMaidConfig(session);
            case MaidGuiTab.SOUND_PACK -> new GuiMaidSoundPack(session);
            // 主界面是容器屏：返回 null 让 show() 改走服务端 openGui
            default -> null;
        };
    }

    private static SkinPackCatalog catalog() {
        return TouhouLittleMaid.SKINS == null ? null : TouhouLittleMaid.SKINS.catalog();
    }

    private static SkinPackRegistry registry() {
        return TouhouLittleMaid.SKINS == null ? null : TouhouLittleMaid.SKINS.registry();
    }

    public static String oneLine() {
        return "后端=" + backend.name() + " | 已注册适配器=" + ADAPTERS.keySet()
                + " | 会话=" + (session == null ? "无" : session.oneLine());
    }
}
