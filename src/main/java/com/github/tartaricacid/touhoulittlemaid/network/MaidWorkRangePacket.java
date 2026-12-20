package com.github.tartaricacid.touhoulittlemaid.network;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.playbook.WorkRange26;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * <b>C→S：设置女仆工作半径</b>（v32 新增）。
 *
 * <p>26.1 的 {@code restrictRadius} 由 {@code TaskData} 的 Codec 持久化，
 * GUI 里改完直接改实体数据；1.12.2 侧 GUI 是纯客户端 Screen，改不了服务端
 * 实体，必须走一个包。这里对齐 {@link MaidTaskPacket} 的三点服务端校验
 * （主人 / 存活 / 8 格距离），并用 {@link WorkRange26#clamp(int)} 把值夹到
 * 合法区间，杜绝伪造超大半径导致每 tick 扫描上万方块。
 *
 * <p>收到包后 {@code setRestrictRadius} 写的是 {@code EntityDataManager}，
 * 1.12.2 会自动同步给所有客户端，因此 GUI 不需要额外回包。
 */
public final class MaidWorkRangePacket implements IMessage {

    private int entityId;
    private int radius;

    /** FML 反射需要的无参构造。 */
    public MaidWorkRangePacket() { this(-1, WorkRange26.DEFAULT); }

    public MaidWorkRangePacket(int entityId, int radius) {
        this.entityId = entityId;
        this.radius = WorkRange26.clamp(radius);
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        entityId = buf.readInt();
        radius = WorkRange26.clamp(buf.readInt());
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(entityId);
        buf.writeInt(radius);
    }

    public int entityId() { return entityId; }

    public int radius() { return radius; }

    public static final class Handler implements IMessageHandler<MaidWorkRangePacket, IMessage> {
        @Override
        public IMessage onMessage(MaidWorkRangePacket message, MessageContext ctx) {
            EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> apply(player, message));
            return null;
        }

        private static void apply(EntityPlayerMP player, MaidWorkRangePacket message) {
            Entity entity = player.getServerWorld().getEntityByID(message.entityId);
            if (!(entity instanceof EntityMaid maid)) return;
            if (!maid.isTamed() || !maid.isOwner(player)) return;
            if (maid.getDistanceSq(player) > 64.0D) return;

            int value = WorkRange26.clamp(message.radius);
            maid.setRestrictRadius(value);
            TouhouLittleMaid.LOGGER.debug(
                    "[TLM/range] 玩家 {} 把女仆 #{} 的工作半径设为 {}(实际 {})",
                    player.getName(), message.entityId, message.radius, maid.getRestrictRadius());
        }
    }
}
