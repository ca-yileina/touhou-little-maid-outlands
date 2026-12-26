package com.github.tartaricacid.touhoulittlemaid.network;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.command.CommandMaidAttack;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.playbook.AttackGroupsCodec;
import com.github.tartaricacid.touhoulittlemaid.playbook.MonsterType26;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * <b>r45：C→S 攻击目标配置</b>（图形界面用；命令 {@code /tlm attack} 走的是同一张表）。
 *
 * <p>与 {@link MaidWorkRangePacket} 同一套三点服务端校验（已驯服 / 主人 / 8 格内），
 * 另加两条：实体 id 必须真实存在于 {@code EntityList}（客户端说了不算），
 * 条目数不超过 {@link AttackGroupsCodec#MAX_ENTRIES}（防止伪造数据包塞进上万条，
 * 拖慢每次索敌的查表）。校验不过一律静默丢弃——配置页下一 tick 会用服务端
 * 同步回来的真值刷新，不需要回错误包。
 */
public final class MaidAttackConfigPacket implements IMessage {

    public static final byte SET = 0;
    public static final byte REMOVE = 1;
    public static final byte CLEAR_ALL = 2;

    private int entityId;
    private byte op;
    private String targetId;
    private int typeOrdinal;

    /** FML 反射需要的无参构造。 */
    public MaidAttackConfigPacket() { this(-1, CLEAR_ALL, "", null); }

    public MaidAttackConfigPacket(int entityId, byte op, String targetId, MonsterType26 type) {
        this.entityId = entityId;
        this.op = op;
        this.targetId = targetId == null ? "" : targetId;
        this.typeOrdinal = type == null ? 0 : type.ordinal();
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        entityId = buf.readInt();
        op = buf.readByte();
        targetId = ByteBufUtils.readUTF8String(buf);
        typeOrdinal = buf.readInt();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(entityId);
        buf.writeByte(op);
        ByteBufUtils.writeUTF8String(buf, targetId);
        buf.writeInt(typeOrdinal);
    }

    public int entityId() { return entityId; }
    public byte op() { return op; }
    public String targetId() { return targetId; }

    public static final class Handler implements IMessageHandler<MaidAttackConfigPacket, IMessage> {
        @Override
        public IMessage onMessage(MaidAttackConfigPacket message, MessageContext ctx) {
            EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> apply(player, message));
            return null;
        }

        static void apply(EntityPlayerMP player, MaidAttackConfigPacket message) {
            Entity entity = player.getServerWorld().getEntityByID(message.entityId);
            if (!(entity instanceof EntityMaid maid)) return;
            if (!maid.isTamed() || !maid.isOwner(player)) return;
            if (maid.getDistanceSq(player) > 64.0D) return;

            switch (message.op) {
                case SET -> {
                    String id = CommandMaidAttack.resolveEntityId(message.targetId);
                    if (id == null) return;
                    boolean exists = maid.attackGroups().containsKey(id);
                    if (!exists && maid.attackGroups().size() >= AttackGroupsCodec.MAX_ENTRIES) return;
                    MonsterType26[] types = MonsterType26.values();
                    if (message.typeOrdinal < 0 || message.typeOrdinal >= types.length) return;
                    maid.setAttackType(id, types[message.typeOrdinal]);
                    TouhouLittleMaid.LOGGER.debug(
                            "[TLM/attack-cfg] 玩家 {} 把女仆 #{} 的 {} 设为 {}",
                            player.getName(), message.entityId, id, types[message.typeOrdinal]);
                }
                case REMOVE -> {
                    String id = CommandMaidAttack.resolveEntityId(message.targetId);
                    if (id != null) maid.setAttackType(id, null);
                }
                case CLEAR_ALL -> {
                    for (String id : maid.attackGroups().keySet()) maid.setAttackType(id, null);
                }
                default -> { }
            }
        }
    }
}
