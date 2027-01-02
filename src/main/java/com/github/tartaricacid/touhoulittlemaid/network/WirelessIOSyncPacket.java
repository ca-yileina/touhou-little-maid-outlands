package com.github.tartaricacid.touhoulittlemaid.network;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.item.ItemWirelessIO;
import com.github.tartaricacid.touhoulittlemaid.playbook.WirelessIOFilterPolicy;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

import java.util.UUID;

/** S→C 无线 IO 全量状态（模式 / 9 格过滤 / 36 槽禁用表）。 */
public final class WirelessIOSyncPacket implements IMessage {

    private UUID playerId;
    private boolean maidToChest;
    private boolean blacklist;
    private boolean filterConfigured;
    private ItemStack[] filters = new ItemStack[WirelessIOFilterPolicy.FILTER_SLOTS];
    private boolean[] slotDisabled = new boolean[WirelessIOFilterPolicy.MAX_BACKPACK_SLOTS];

    public WirelessIOSyncPacket() {
        for (int i = 0; i < filters.length; i++) filters[i] = ItemStack.EMPTY;
    }

    public WirelessIOSyncPacket(EntityPlayerMP player, ItemStack stack) {
        this();
        this.playerId = player.getUniqueID();
        this.maidToChest = ItemWirelessIO.isMaidToChest(stack);
        this.blacklist = ItemWirelessIO.isBlacklist(stack);
        this.filterConfigured = ItemWirelessIO.isFilterConfigured(stack);
        this.filters = ItemWirelessIO.getFilters(stack);
        this.slotDisabled = ItemWirelessIO.getSlotConfig(stack);
    }

    public static void send(EntityPlayerMP player, ItemStack stack) {
        if (player == null || stack == null) return;
        MaidSkinNetwork.CHANNEL.sendTo(new WirelessIOSyncPacket(player, stack), player);
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        playerId = new UUID(buf.readLong(), buf.readLong());
        maidToChest = buf.readBoolean();
        blacklist = buf.readBoolean();
        filterConfigured = buf.readBoolean();
        for (int i = 0; i < filters.length; i++) {
            ItemStack s = ByteBufUtils.readItemStack(buf);
            filters[i] = s == null ? ItemStack.EMPTY : s;
        }
        for (int i = 0; i < slotDisabled.length; i++) slotDisabled[i] = buf.readBoolean();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        UUID id = playerId == null ? new UUID(0L, 0L) : playerId;
        buf.writeLong(id.getMostSignificantBits());
        buf.writeLong(id.getLeastSignificantBits());
        buf.writeBoolean(maidToChest);
        buf.writeBoolean(blacklist);
        buf.writeBoolean(filterConfigured);
        for (ItemStack s : filters) ByteBufUtils.writeItemStack(buf, s == null ? ItemStack.EMPTY : s);
        for (boolean b : slotDisabled) buf.writeBoolean(b);
    }

    public static final class Handler implements IMessageHandler<WirelessIOSyncPacket, IMessage> {
        @Override
        public IMessage onMessage(WirelessIOSyncPacket msg, MessageContext ctx) {
            TouhouLittleMaid.PROXY.onWirelessIOSync(msg.playerId,
                    new ClientWirelessIOState.Snapshot(msg.maidToChest, msg.blacklist,
                            msg.filterConfigured, msg.filters, msg.slotDisabled));
            return null;
        }
    }
}
