package com.github.tartaricacid.touhoulittlemaid.network;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

import java.util.ArrayList;
import java.util.List;

/** S→C 红/白狐卷轴查询结果（按维度分组的合并去重列表）。 */
public final class FoxScrollPackage implements IMessage {

    public static final class Entry {
        public final int dim;
        public final int x;
        public final int y;
        public final int z;
        public final String name;
        public final long timestamp;

        public Entry(int dim, int x, int y, int z, String name, long timestamp) {
            this.dim = dim;
            this.x = x;
            this.y = y;
            this.z = z;
            this.name = name == null ? "" : (name.length() > 64 ? name.substring(0, 64) : name);
            this.timestamp = timestamp;
        }
    }

    private boolean tombstone;
    private final List<Entry> entries = new ArrayList<>();

    public FoxScrollPackage() {
    }

    public FoxScrollPackage(boolean tombstone, List<Entry> list) {
        this.tombstone = tombstone;
        if (list != null) {
            int n = Math.min(500, list.size());
            for (int i = 0; i < n; i++) this.entries.add(list.get(i));
        }
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        tombstone = buf.readBoolean();
        int n = Math.min(500, Math.max(0, buf.readInt()));
        entries.clear();
        for (int i = 0; i < n; i++) {
            int dim = buf.readInt();
            int x = buf.readInt();
            int y = buf.readInt();
            int z = buf.readInt();
            String name = ByteBufUtils.readUTF8String(buf);
            long time = buf.readLong();
            entries.add(new Entry(dim, x, y, z, name, time));
        }
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeBoolean(tombstone);
        int n = Math.min(500, entries.size());
        buf.writeInt(n);
        for (int i = 0; i < n; i++) {
            Entry e = entries.get(i);
            buf.writeInt(e.dim);
            buf.writeInt(e.x);
            buf.writeInt(e.y);
            buf.writeInt(e.z);
            ByteBufUtils.writeUTF8String(buf, e.name);
            buf.writeLong(e.timestamp);
        }
    }

    public boolean isTombstone() { return tombstone; }
    public List<Entry> getEntries() { return entries; }

    public static final class Handler implements IMessageHandler<FoxScrollPackage, IMessage> {
        @Override
        public IMessage onMessage(FoxScrollPackage message, MessageContext ctx) {
            List<Entry> copy = new ArrayList<>(message.entries);
            boolean tomb = message.tombstone;
            TouhouLittleMaid.PROXY.onOpenFoxScroll(tomb, copy);
            return null;
        }
    }
}
