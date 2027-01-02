package com.github.tartaricacid.touhoulittlemaid.network;

import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;

/**
 * <b>换肤网络通道</b> —— 对齐 26.1 {@code MaidModelPackage} 的
 * 「客户端 GUI → 服务端 setModelId」链路。
 *
 * <p>上游用 {@code CustomPacketPayload + StreamCodec + ClientPacketDistributor}；
 * 1.12.2 用 {@link SimpleNetworkWrapper} + {@code IMessage}。
 * 值得注意的是：服务端 {@code setModelId} 之后，1.12.2 的
 * {@code EntityDataManager} 会<b>自动</b>把 {@code MODEL_ID} 同步给所有客户端，
 * 因此不需要上游那种额外的回包 —— 这是 1.12.2 契约更简单的地方。
 */
public final class MaidSkinNetwork {

    public static final SimpleNetworkWrapper CHANNEL =
            NetworkRegistry.INSTANCE.newSimpleChannel("tlm_skin");

    private MaidSkinNetwork() {}

    public static void init() {
        // C→S：点击模型即时换肤（对齐 26.1 MaidModelPackage）
        CHANNEL.registerMessage(MaidSkinPacket.Handler.class, MaidSkinPacket.class, 0, Side.SERVER);
        // C→S：关闭换肤/下载页请求回主 GUI（对齐 26.1 OpenMaidGuiPackage）
        CHANNEL.registerMessage(
                MaidGuiRequestPacket.Handler.class, MaidGuiRequestPacket.class, 1, Side.SERVER);
        // S→C：旧版授权客户端打开纯 Screen 栈；v29 主界面改走服务端 openGui，此包仅作兼容保留
        CHANNEL.registerMessage(
                MaidGuiOpenPacket.Handler.class, MaidGuiOpenPacket.class, 2, Side.CLIENT);
        // C→S：主界面任务列表点选任务（对齐 26.1 MaidTaskPackage）
        CHANNEL.registerMessage(
                MaidTaskPacket.Handler.class, MaidTaskPacket.class, 3, Side.SERVER);
        // C→S：家/拾取/骑乘三开关 + 日程（对齐 26.1 MaidConfigPackage）
        CHANNEL.registerMessage(
                MaidConfigPacket.Handler.class, MaidConfigPacket.class, 4, Side.SERVER);
        // C→S：打开女仆背包（走 openGui + Container；v29 起主界面也是容器屏）
        CHANNEL.registerMessage(
                MaidOpenBackpackPacket.Handler.class, MaidOpenBackpackPacket.class, 5, Side.SERVER);
        // S→C：女仆语音（对齐 26.1 PlayMaidSoundPackage，只发给附近玩家）
        CHANNEL.registerMessage(
                MaidSoundPacket.Handler.class, MaidSoundPacket.class, 6, Side.CLIENT);
        // v32 C→S：任务配置页改工作半径
        CHANNEL.registerMessage(
                MaidWorkRangePacket.Handler.class, MaidWorkRangePacket.class, 7, Side.SERVER);
        // v32 C→S：语音包页应用语音包（对齐 26.1 SetMaidSoundIdPackage）
        CHANNEL.registerMessage(
                MaidSoundPackPacket.Handler.class, MaidSoundPackPacket.class, 8, Side.SERVER);
        // v32 C→S：女仆配置页子配置（对齐 26.1 MaidSubConfigPackage）
        CHANNEL.registerMessage(
                MaidSubConfigPacket.Handler.class, MaidSubConfigPacket.class, 9, Side.SERVER);
        // v79 C→S：主界面点「饰品箱」按钮进入饰品栏（对齐 26.1 OpenMaidGuiPackage + TabIndex.BAUBLE）
        CHANNEL.registerMessage(
                MaidBaubleOpenPacket.Handler.class, MaidBaubleOpenPacket.class, 10, Side.SERVER);
        // build212 C→S：选择已放置坐垫的款式，服务端复核实体与建造权限。
        CHANNEL.registerMessage(ChairModelPacket.Handler.class, ChairModelPacket.class, 11, Side.SERVER);
        // r45 C→S：任务页的攻击目标配置（对齐 26.1 SetAttackListPackage）
        CHANNEL.registerMessage(
                MaidAttackConfigPacket.Handler.class, MaidAttackConfigPacket.class, 12, Side.SERVER);
        // r59 S→C：三槽岗位点同步（主界面打开/刷新时推送）
        CHANNEL.registerMessage(
                SchedulePosSyncPacket.Handler.class, SchedulePosSyncPacket.class, 13, Side.CLIENT);
        // r59 S→C：红/白狐卷轴跨维度合并列表 → 客户端打开 FoxScroll GUI
        CHANNEL.registerMessage(
                FoxScrollPackage.Handler.class, FoxScrollPackage.class, 14, Side.CLIENT);
        // r59 C→S：卷轴 GUI 点击「追踪」写回 TrackInfo
        CHANNEL.registerMessage(
                SetScrollPackage.Handler.class, SetScrollPackage.class, 15, Side.SERVER);
        // r60 C→S：无线 IO 方向 / 黑白名单切换
        CHANNEL.registerMessage(
                WirelessIOGuiPackage.Handler.class, WirelessIOGuiPackage.class, 16, Side.SERVER);
        // r60 C→S：无线 IO 过滤幽灵槽设置 / 清空
        CHANNEL.registerMessage(
                WirelessIOFilterSlotPackage.Handler.class, WirelessIOFilterSlotPackage.class, 17, Side.SERVER);
        // r60 C→S：无线 IO 36 槽女仆背包禁用表
        CHANNEL.registerMessage(
                WirelessIOSlotConfigPackage.Handler.class, WirelessIOSlotConfigPackage.class, 18, Side.SERVER);
        // r60 S→C：无线 IO 全量状态回显
        CHANNEL.registerMessage(
                WirelessIOSyncPacket.Handler.class, WirelessIOSyncPacket.class, 19, Side.CLIENT);
    }

    /** 发给实体周围 {@code range} 格内的所有玩家（对齐上游 {@code sendToNearby}). */
    public static void sendToNearby(
            net.minecraftforge.fml.common.network.simpleimpl.IMessage message,
            net.minecraft.entity.Entity entity, double range) {
        CHANNEL.sendToAllAround(message, new NetworkRegistry.TargetPoint(
                entity.dimension, entity.posX, entity.posY, entity.posZ, range));
    }
}
