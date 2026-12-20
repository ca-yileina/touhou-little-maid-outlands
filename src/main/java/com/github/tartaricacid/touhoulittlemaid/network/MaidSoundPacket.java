package com.github.tartaricacid.touhoulittlemaid.network;

import com.github.tartaricacid.touhoulittlemaid.client.MaidSoundPlayer;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import io.netty.buffer.ByteBuf;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * <b>女仆语音播放包（S→C）</b> —— 对齐 26.1
 * {@code network/message/PlayMaidSoundPackage(Identifier soundEvent, String id, int entityId)}。
 *
 * <p>上游为什么不用原版 {@code playSound}：服务端广播的是「注册表里的 SoundEvent」，
 * 而女仆听到哪句话取决于<b>客户端</b>当前选的语音包，服务端根本不知道 ogg 路径。
 * 所以只能把「事件键 + 语音包 id + 实体 id」发下去，让客户端自己解析。
 * 1.12.2 没有这个机制，必须自己写包。
 *
 * <p>只发给 16 格内的玩家（与上游 {@code sendToNearby(..., 16)} 一致）。
 */
public final class MaidSoundPacket implements IMessage {

    private int entityId;
    private String key;

    /** FML 反射需要的无参构造。 */
    public MaidSoundPacket() { this(-1, ""); }

    public MaidSoundPacket(int entityId, String key) {
        this.entityId = entityId;
        this.key = key == null ? "" : key;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        entityId = buf.readInt();
        key = ByteBufUtils.readUTF8String(buf);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(entityId);
        ByteBufUtils.writeUTF8String(buf, key);
    }

    public int entityId() { return entityId; }
    public String key() { return key; }

    public static final class Handler implements IMessageHandler<MaidSoundPacket, IMessage> {
        @Override
        public IMessage onMessage(MaidSoundPacket message, MessageContext ctx) {
            Minecraft.getMinecraft().addScheduledTask(() -> handleClient(message));
            return null;
        }

        @SideOnly(Side.CLIENT)
        private static void handleClient(MaidSoundPacket message) {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.world == null) {
                return;
            }
            Entity entity = mc.world.getEntityByID(message.entityId());
            if (!(entity instanceof EntityMaid)) {
                return;
            }
            MaidSoundPlayer.play((EntityMaid) entity, message.key());
        }
    }
}
