package com.github.tartaricacid.touhoulittlemaid.network;

import com.github.tartaricacid.touhoulittlemaid.data.MaidPower;
import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * <b>P 点同步</b>（S→C）。服务端每次 {@link MaidPower#set} 之后推一次，
 * 客户端只缓存到一个静态字段，由 HUD 读取。
 *
 * <p>为什么不做 C→S：P 点完全由服务端裁决（拾取 P 点实体、祭坛扣除），
 * 客户端没有任何写入路径，双向同步只会多一个作弊面。
 */
public final class MaidPowerPacket implements IMessage {

    private float value;

    public MaidPowerPacket() {}

    public MaidPowerPacket(float value) {
        this.value = value;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.value = buf.readFloat();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeFloat(this.value);
    }

    public static final class Handler implements IMessageHandler<MaidPowerPacket, IMessage> {
        @Override
        public IMessage onMessage(MaidPowerPacket message, MessageContext ctx) {
            // 纯数值缓存，不碰任何世界状态，直接在网络线程写 volatile 字段是安全的
            MaidPower.clientValue = message.value;
            return null;
        }
    }
}
