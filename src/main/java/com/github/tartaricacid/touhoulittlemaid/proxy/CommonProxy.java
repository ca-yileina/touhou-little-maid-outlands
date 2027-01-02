package com.github.tartaricacid.touhoulittlemaid.proxy;

/**
 * <b>服务端 / 通用代理</b>。
 *
 * <p>1.12.2 没有高版本的 {@code DistExecutor} / {@code EnvType}，物理侧隔离
 * 靠 Forge 的 {@code @SidedProxy}：主类里声明本类型为字段，FML 在客户端
 * 注入 {@code ClientProxy}、在专用服务端注入本类。因此
 * <b>{@code net.minecraft.client.*} 的类只出现在 ClientProxy 及它引用的
 * 渲染类里，服务端永远不会加载它们</b> —— 这是 1.12.2 最容易踩的
 * {@code NoClassDefFoundError} 坑，headless server 冒烟会验证这一点。
 */
public class CommonProxy {

    /** 客户端侧会注册实体渲染器；服务端什么都不做。 */
    public void preInit() {}

    public void init() {}

    public String sideName() { return "dedicated-server / common"; }

    public String rendererDescription() { return "none (server side, no client classes loaded)"; }

    /**
     * 打开快捷换肤 GUI。客户端代理会覆盖此方法并实例化 {@code GuiSkinSelect}；
     * 服务端保持空实现，<b>保证服务端不会加载任何 {@code net.minecraft.client.*} 类</b>。
     */
    public void openSkinGui() {}

    /** 客户端打开坐垫款式选择；服务端保持空实现以隔离客户端类。 */
    public void openChairGui(com.github.tartaricacid.touhoulittlemaid.entity.EntityChair chair) {}

    /**
     * S→C「打开女仆主 GUI」。服务端为空实现（headless server 不会加载任何
     * 客户端类）；客户端由 {@code ClientProxy} 重写，调度回主线程后用
     * {@code Minecraft.displayGuiScreen} 打开纯 Screen 栈。
     *
     * <p>刻意<b>不</b>使用 {@code player.openGui / IGuiHandler / GuiContainer}：
     * 26.1 的换肤页与下载页本来就是纯客户端 Screen。
     */
    public void onOpenMaidGui(int entityId) {}

    /** r59：收到卷轴列表数据（服务端代理为空实现，客户端代理负责在主线程开 GUI）。 */
    public void onOpenFoxScroll(boolean tombstone,
                                java.util.List<com.github.tartaricacid.touhoulittlemaid.network.FoxScrollPackage.Entry> entries) {}

    /** r60：收到无线 IO 全量状态（服务端代理为空实现，客户端代理缓存并刷新界面）。 */
    public void onWirelessIOSync(java.util.UUID playerId,
                                 com.github.tartaricacid.touhoulittlemaid.network.ClientWirelessIOState.Snapshot snapshot) {}

    /** 客户端侧的皮肤系统摘要，服务端返回固定说明。 */
    public String skinSummary() { return "none (server side, no client GUI)"; }

    /**
     * 播放一只女仆的语音事件（{@code key} 取 {@code MaidSounds} 常量）。
     *
     * <p>为什么走代理而不是直接调客户端播放器：{@code EntityMaid} 在专用服务端也会加载，
     * 一旦它直接引用 {@code MaidSoundPlayer}（内部含 {@code net.minecraft.client.*}），
     * 服务端就会 {@code NoClassDefFoundError}。这里服务端保持空实现，
     * 客户端由 {@code ClientProxy} 重写。
     */
    public void playMaidSound(net.minecraft.entity.Entity maid, String key) {}
}
