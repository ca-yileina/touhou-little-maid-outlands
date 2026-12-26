package com.github.tartaricacid.touhoulittlemaid.gui;

/**
 * <b>女仆 GUI 页签 id</b> —— 对齐 26.1 {@code entity/passive/TabIndex}
 * 的容器页签，另补两个 26.1 里以「纯 Screen」形态存在的皮肤子页面。
 *
 * <p>26.1 的真实分工（已从 2.0.0+mc26.1.2 官方 sources 核对）：
 * <table border="1">
 *   <tr><th>26.1 页签</th><th>形态</th><th>本工程等价</th></tr>
 *   <tr><td>{@code TabIndex.MAIN=0} 主容器</td>
 *       <td>{@code ServerPlayer.openMenu(MenuProvider)} 打开 {@code AbstractMaidContainerGui}</td>
 *       <td>{@link #MAIN}：右键女仆 → 服务端校验 → S→C 打开 {@code GuiMaidMain}</td></tr>
 *   <tr><td>{@code TabIndex.TASK_CONFIG=1}</td><td>容器</td>
 *       <td>{@link #TASK_CONFIG}：{@code GuiMaidTaskConfig} 任务配置页（工作半径 / 攻击目标）</td></tr>
 *   <tr><td>{@code TabIndex.MAID_CONFIG=2}</td><td>容器</td>
 *       <td>{@link #MAID_CONFIG}：{@code GuiMaidConfig} 女仆配置页</td></tr>
 *   <tr><td>{@code client/gui/entity/model/MaidModelGui}</td>
 *       <td>{@code ScreenUtil.setScreen} 纯客户端 Screen</td>
 *       <td>{@link #SKIN}：{@code GuiMaidSkin} 换肤页</td></tr>
 *   <tr><td>{@code client/gui/entity/ModelDownloadGui}</td>
 *       <td>{@code ScreenUtil.setScreen} 纯客户端 Screen</td>
 *       <td>{@link #DOWNLOAD}：{@code GuiMaidDownload} 下载页</td></tr>
 * </table>
 *
 * <p>26.1 里这两个皮肤页面<b>不是</b>容器 tab，而是主 GUI 上的按钮切过去的
 * Screen；关闭时统一发 {@code OpenMaidGuiPackage(entityId)} 回主容器。
 * 本工程把这条「回主 GUI」链路等价重写为
 * {@code RequestMaidGuiPacket(C→S)} → 服务端 stillValid 校验 →
 * {@code OpenMaidGuiPacket(S→C)}，见 {@code network/} 包。
 *
 * <p>本类<b>零 MC 依赖</b>，服务端与客户端共用，可在无显卡环境下自测。
 */
public final class MaidGuiTab {

    /** 对齐 26.1 {@code TabIndex.MAIN}：右键女仆打开的女仆主界面。 */
    public static final int MAIN = 0;
    /** 对齐 26.1 {@code client/gui/entity/model/MaidModelGui} 换肤页。 */
    public static final int SKIN = 1;
    /** 对齐 26.1 {@code client/gui/entity/ModelDownloadGui} 皮肤包下载页。 */
    public static final int DOWNLOAD = 2;
    /** 对齐 26.1 {@code TabIndex.TASK_CONFIG}。 */
    public static final int TASK_CONFIG = 3;
    /** 对齐 26.1 {@code TabIndex.MAID_CONFIG}。 */
    public static final int MAID_CONFIG = 4;
    /** 对齐 26.1 {@code client/gui/sound/MaidSoundPackGui}：语音包选择（纯 Screen）。 */
    public static final int SOUND_PACK = 5;

    private static final String[] NAMES = {
            "主界面", "更换皮肤", "皮肤包下载", "任务设置", "女仆设置", "语音包"};

    private MaidGuiTab() {}

    public static int count() { return NAMES.length; }

    public static boolean isValid(int tab) { return tab >= 0 && tab < NAMES.length; }

    public static String name(int tab) {
        return isValid(tab) ? NAMES[tab] : "未知页签(" + tab + ")";
    }

    /** 非法 tabId 一律回落主界面，防止伪造包打开异常界面。 */
    public static int sanitize(int tab) { return isValid(tab) ? tab : MAIN; }
}
