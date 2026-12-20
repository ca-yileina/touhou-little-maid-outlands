package com.github.tartaricacid.touhoulittlemaid.network;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiHandler;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * <b>打开女仆背包</b>（C→S）—— 对齐 26.1 主界面点击背包时的
 * {@code ServerboundOpenBackpackPacket}。
 *
 * <p>服务端收到后做三重校验（主人 / 存活 / 8 格），再调
 * {@code player.openGui}。校验不通过就静默丢弃，不做回包 ——
 * 上游也是如此，客户端拿不到背包内容的原因只能是「没资格」。
 */
public final class MaidOpenBackpackPacket implements IMessage {

    private int entityId;

    public MaidOpenBackpackPacket() { this(-1); }

    public MaidOpenBackpackPacket(int entityId) {
        this.entityId = entityId;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.entityId = buf.readInt();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(this.entityId);
    }

    public static final class Handler implements IMessageHandler<MaidOpenBackpackPacket, IMessage> {
        @Override
        public IMessage onMessage(MaidOpenBackpackPacket message, MessageContext ctx) {
            EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> apply(player, message));
            return null;
        }

        private static void apply(EntityPlayerMP player, MaidOpenBackpackPacket message) {
            Entity entity = player.getServerWorld().getEntityByID(message.entityId);
            if (!(entity instanceof EntityMaid maid)) return;
            if (maid.isDead || !maid.isOwnedBy(player)) return;
            if (player.getDistanceSq(maid) > 64.0D) return;

            // 必须走 MaidGuiOpener：客户端还没同步到这只女仆时开容器，
            // 会让下一包 windowItems 按 48 槽索引 46 槽的 ContainerPlayer 而崩服。
            com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiOpener.open(
                    player, MaidGuiHandler.GUI_MAID_BACKPACK, maid);
        }
    }
}
