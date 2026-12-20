package com.github.tartaricacid.touhoulittlemaid.gui;

/**
 * <b>女仆 GUI 渲染后端</b> —— 把「交互状态 / 布局规格」与「具体渲染技术」解耦。
 *
 * <p>26.1（2.0.0+mc26.1.2 官方 sources）里换肤页与下载页都是<b>纯客户端 Screen</b>，
 * 用 {@code ScreenUtil.setScreen} 切换，根本不走容器：
 * <ul>
 *   <li>{@code client/gui/entity/model/MaidModelGui extends AbstractModelGui extends Screen}</li>
 *   <li>{@code client/gui/entity/ModelDownloadGui extends Screen}</li>
 *   <li>{@code client/gui/widget/button/MaidDownloadButton → setScreen(new ModelDownloadGui(maid))}</li>
 *   <li>只有 {@code AbstractMaidContainerGui extends AbstractContainerScreen} 才是容器</li>
 * </ul>
 * 所以 1.12.2 侧<b>不使用</b> {@code player.openGui / IGuiHandler / GuiContainer}
 * 这套老容器契约，改为「服务端发包授权 → 客户端 displayGuiScreen」的 Screen 栈，
 * 语义与高版本 {@code setScreen} 一致。
 *
 * <p>本枚举把三种可选渲染技术显式建模：{@link #VANILLA_SCREEN} 为默认可用后端，
 * {@link #MODULAR_UI} 与 {@link #MCEF} 是用户点名要求评估的两个现代方案，
 * 作为<b>可替换后端预留</b>——只要实现消费 {@link MaidScreenSpec} 的适配器即可，
 * 状态层 {@link MaidGuiSession} 无需改动。这样既不引入硬前置阻塞主线，
 * 也保留了后续切换的完整接口。
 *
 * <p>本类<b>零 MC 依赖</b>，服务端与客户端共用，可在无显卡环境下自测。
 */
public enum MaidUiBackend {

    VANILLA_SCREEN(
            "1.12.2 原生 Screen 栈（默认）",
            false, false, true, true,
            "已验证：Java 25 / Cleanroom / headless server",
            "对齐 26.1 ScreenUtil.setScreen；displayGuiScreen 切页，零前置，不用 openGui"),

    MODULAR_UI(
            "CleanroomMC ModularUI 2.5.1",
            true, false, true, false,
            "待实测：官方 enableJava17RunTasks 仅覆盖 Java 17/21 + LWJGL3ify",
            "coremod + Mixin，需 MixinBooter 前置；面板/网格/平滑滚动/值同步，样板远少于手写 GuiScreen"),

    MCEF(
            "Minecraft Chromium Embedded Framework",
            true, true, false, false,
            "高风险：1.12.2 末次实质提交 2021，JCEF JNI / Java 25 未验证",
            "HTML/CSS/JS 观感最强；需整套 CEF 原生库 + GPU，客户端服务端均需安装，沙箱无法验证");

    private final String displayName;
    private final boolean needsExternalMod;
    private final boolean needsGpu;
    private final boolean supportsEntityPreview;
    private final boolean headlessTestable;
    private final String java25Status;
    private final String note;

    MaidUiBackend(String displayName, boolean needsExternalMod, boolean needsGpu,
                  boolean supportsEntityPreview, boolean headlessTestable,
                  String java25Status, String note) {
        this.displayName = displayName;
        this.needsExternalMod = needsExternalMod;
        this.needsGpu = needsGpu;
        this.supportsEntityPreview = supportsEntityPreview;
        this.headlessTestable = headlessTestable;
        this.java25Status = java25Status;
        this.note = note;
    }

    public String displayName() { return displayName; }

    /** 是否需要玩家额外安装前置 mod。 */
    public boolean needsExternalMod() { return needsExternalMod; }

    /** 是否强依赖 GPU / 原生图形栈（决定沙箱能否验证）。 */
    public boolean needsGpu() { return needsGpu; }

    /** 能否绘制 26.1 那种女仆 3D 模型预览。 */
    public boolean supportsEntityPreview() { return supportsEntityPreview; }

    /** 能否在无显卡的 headless 环境做自测。 */
    public boolean headlessTestable() { return headlessTestable; }

    public String java25Status() { return java25Status; }

    public String note() { return note; }

    /** 未知配置一律回落默认后端，避免非法值导致客户端起不来。 */
    public static MaidUiBackend byId(String id) {
        if (id != null) {
            for (MaidUiBackend b : values()) {
                if (b.name().equalsIgnoreCase(id.trim())) return b;
            }
        }
        return VANILLA_SCREEN;
    }

    public static MaidUiBackend defaultBackend() { return VANILLA_SCREEN; }

    public String oneLine() {
        return name() + " | 前置=" + needsExternalMod + " | GPU=" + needsGpu
                + " | headless=" + headlessTestable + " | " + java25Status;
    }
}
