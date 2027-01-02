package com.github.tartaricacid.touhoulittlemaid.network;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.SchedulePosState;
import io.netty.buffer.ByteBuf;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

import java.util.UUID;

/** S→C 同步指定女仆的三槽岗位配置（无 UI 依赖，服务端也可安全加载）。 */
public final class SchedulePosSyncPacket implements IMessage {

    private UUID maidUuid;
    private boolean configured;
    private int dimension;
    private int[] work;
    private int[] idle;
    private int[] rest;
    private int workRadius;
    private int idleRadius;
    private int restRadius;

    public SchedulePosSyncPacket() {
    }

    public SchedulePosSyncPacket(EntityMaid maid) {
        this.maidUuid = maid.getUniqueID();
        SchedulePosState sp = maid.getSchedulePos();
        this.configured = sp.isConfigured();
        this.dimension = sp.dimension;
        this.work = vec(sp.workPos);
        this.idle = vec(sp.idlePos);
        this.rest = vec(sp.sleepPos);
        this.workRadius = sp.workRadius;
        this.idleRadius = sp.idleRadius;
        this.restRadius = sp.restRadius;
    }

    private static int[] vec(BlockPos p) {
        return p == null ? null : new int[]{p.getX(), p.getY(), p.getZ()};
    }

    private static void writeVec(ByteBuf buf, int[] v) {
        buf.writeBoolean(v != null);
        if (v != null) {
            buf.writeInt(v[0]);
            buf.writeInt(v[1]);
            buf.writeInt(v[2]);
        }
    }

    private static int[] readVec(ByteBuf buf) {
        if (!buf.readBoolean()) return null;
        return new int[]{buf.readInt(), buf.readInt(), buf.readInt()};
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        maidUuid = new UUID(buf.readLong(), buf.readLong());
        configured = buf.readBoolean();
        dimension = buf.readInt();
        work = readVec(buf);
        idle = readVec(buf);
        rest = readVec(buf);
        workRadius = buf.readInt();
        idleRadius = buf.readInt();
        restRadius = buf.readInt();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        UUID id = maidUuid == null ? new UUID(0L, 0L) : maidUuid;
        buf.writeLong(id.getMostSignificantBits());
        buf.writeLong(id.getLeastSignificantBits());
        buf.writeBoolean(configured);
        buf.writeInt(dimension);
        writeVec(buf, work);
        writeVec(buf, idle);
        writeVec(buf, rest);
        buf.writeInt(workRadius);
        buf.writeInt(idleRadius);
        buf.writeInt(restRadius);
    }

    public static final class Handler implements IMessageHandler<SchedulePosSyncPacket, IMessage> {
        @Override
        public IMessage onMessage(SchedulePosSyncPacket msg, MessageContext ctx) {
            ClientSchedulePosCache.put(new ClientSchedulePosCache.Snapshot(
                    msg.maidUuid, msg.configured, msg.dimension,
                    msg.work, msg.idle, msg.rest,
                    msg.workRadius, msg.idleRadius, msg.restRadius));
            return null;
        }
    }
}
