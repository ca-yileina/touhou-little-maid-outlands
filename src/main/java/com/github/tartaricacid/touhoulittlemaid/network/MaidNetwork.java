package com.github.tartaricacid.touhoulittlemaid.network;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;

/**
 * <b>祭坛 / P 点的网络通道</b>。
 *
 * <p>与换肤通道 {@link MaidSkinNetwork} 分开：换肤是「客户端 GUI → 服务端」，
 * 这里是「服务端 → 客户端」的单向下行，两条流的生命周期和调试开关都不一样，
 * 混在一个 {@code SimpleNetworkWrapper} 里只会让抓包更难读。
 */
public final class MaidNetwork {

    public static final SimpleNetworkWrapper CHANNEL =
            NetworkRegistry.INSTANCE.newSimpleChannel("tlm_altar");

    private MaidNetwork() {}

    public static void init() {
        // S→C：P 点数值（HUD 用）
        CHANNEL.registerMessage(MaidPowerPacket.Handler.class, MaidPowerPacket.class, 0, Side.CLIENT);
    }

    public static void sendTo(IMessage message, EntityPlayerMP player) {
        CHANNEL.sendTo(message, player);
    }
}
