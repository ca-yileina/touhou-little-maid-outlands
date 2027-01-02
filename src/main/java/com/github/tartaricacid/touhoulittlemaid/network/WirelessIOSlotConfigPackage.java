package com.github.tartaricacid.touhoulittlemaid.network;

import com.github.tartaricacid.touhoulittlemaid.item.ItemWirelessIO;
import com.github.tartaricacid.touhoulittlemaid.playbook.WirelessIOFilterPolicy;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/** C→S 保存无线 IO 的 36 槽女仆背包禁用表。 */
public final class WirelessIOSlotConfigPackage implements IMessage {

    private boolean[] disabled = new boolean[WirelessIOFilterPolicy.MAX_BACKPACK_SLOTS];

    public WirelessIOSlotConfigPackage() {
    }

    public WirelessIOSlotConfigPackage(boolean[] disabled) {
        this.disabled = WirelessIOFilterPolicy.padSlotConfig(disabled);
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        int n = Math.max(0, Math.min(WirelessIOFilterPolicy.MAX_BACKPACK_SLOTS, buf.readInt()));
        for (int i = 0; i < n; i++) disabled[i] = buf.readBoolean();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        boolean[] padded = WirelessIOFilterPolicy.padSlotConfig(disabled);
        buf.writeInt(padded.length);
        for (boolean b : padded) buf.writeBoolean(b);
    }

    public static final class Handler implements IMessageHandler<WirelessIOSlotConfigPackage, IMessage> {
        @Override
        public IMessage onMessage(WirelessIOSlotConfigPackage msg, MessageContext ctx) {
            EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> {
                ItemStack held = player.getHeldItemMainhand();
                if (!(held.getItem() instanceof ItemWirelessIO)) return;
                ItemWirelessIO.setSlotConfig(held, msg.disabled);
                WirelessIOSyncPacket.send(player, held);
            });
            return null;
        }
    }
}
