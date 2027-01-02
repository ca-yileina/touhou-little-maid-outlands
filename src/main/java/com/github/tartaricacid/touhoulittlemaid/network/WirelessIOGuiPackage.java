package com.github.tartaricacid.touhoulittlemaid.network;

import com.github.tartaricacid.touhoulittlemaid.item.ItemWirelessIO;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/** C→S 无线 IO 方向 / 黑白名单切换。 */
public final class WirelessIOGuiPackage implements IMessage {

    private boolean maidToChest;
    private boolean blacklist;

    public WirelessIOGuiPackage() {
    }

    public WirelessIOGuiPackage(boolean maidToChest, boolean blacklist) {
        this.maidToChest = maidToChest;
        this.blacklist = blacklist;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        maidToChest = buf.readBoolean();
        blacklist = buf.readBoolean();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeBoolean(maidToChest);
        buf.writeBoolean(blacklist);
    }

    public static final class Handler implements IMessageHandler<WirelessIOGuiPackage, IMessage> {
        @Override
        public IMessage onMessage(WirelessIOGuiPackage msg, MessageContext ctx) {
            EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> {
                ItemStack held = player.getHeldItemMainhand();
                if (!(held.getItem() instanceof ItemWirelessIO)) return;
                ItemWirelessIO.setMaidToChest(held, msg.maidToChest);
                ItemWirelessIO.setBlacklist(held, msg.blacklist);
                ItemWirelessIO.setFilterConfigured(held, true);
                WirelessIOSyncPacket.send(player, held);
            });
            return null;
        }
    }
}
