package com.github.tartaricacid.touhoulittlemaid.network;

import com.github.tartaricacid.touhoulittlemaid.item.ItemWirelessIO;
import com.github.tartaricacid.touhoulittlemaid.playbook.WirelessIOFilterPolicy;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/** C→S 设置 / 清空无线 IO 的某个过滤幽灵槽（count 被服务端截为 1）。 */
public final class WirelessIOFilterSlotPackage implements IMessage {

    private int index;
    private ItemStack stack = ItemStack.EMPTY;

    public WirelessIOFilterSlotPackage() {
    }

    public WirelessIOFilterSlotPackage(int index, ItemStack stack) {
        this.index = index;
        this.stack = stack == null ? ItemStack.EMPTY : stack;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        index = buf.readInt();
        ItemStack s = ByteBufUtils.readItemStack(buf);
        stack = s == null ? ItemStack.EMPTY : s;
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(index);
        ByteBufUtils.writeItemStack(buf, stack);
    }

    public static final class Handler implements IMessageHandler<WirelessIOFilterSlotPackage, IMessage> {
        @Override
        public IMessage onMessage(WirelessIOFilterSlotPackage msg, MessageContext ctx) {
            EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> {
                ItemStack held = player.getHeldItemMainhand();
                if (!(held.getItem() instanceof ItemWirelessIO)) return;
                if (msg.index < 0 || msg.index >= WirelessIOFilterPolicy.FILTER_SLOTS) return;
                ItemWirelessIO.setFilter(held, msg.index, msg.stack);
                ItemWirelessIO.setFilterConfigured(held, true);
                WirelessIOSyncPacket.send(player, held);
            });
            return null;
        }
    }
}
