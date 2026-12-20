package com.github.tartaricacid.touhoulittlemaid.network;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * <b>C→S：女仆子配置（全量覆盖）</b>（v32 新增）—— 对齐 26.1
 * {@code MaidSubConfigPackage(int id, ConfigData data)}。
 *
 * <p>上游 {@code MaidConfigContainerGui} 每次点开关都把整个 {@code ConfigData}
 * 发上来。本工程只落地 1.12.2 侧<b>确实能生效</b>的三项：
 * {@link MaidConfigData26#soundFreq()}（环境音频率）、
 * {@link MaidConfigData26#pickType()}（拾取过滤）、
 * {@link MaidConfigData26#openDoor()}（寻路开门）。
 * 上游另外五项（显示背包 / 背部物品 / 聊天气泡 / 开栅栏门 / 主动爬梯）
 * 依赖 1.12.2 未移植的渲染图层与 AI，本工程<b>不提供假开关</b>，界面里
 * 会明确标灰说明，而不是点了没反应。
 *
 * <p>与 {@link MaidConfigPacket} 一样用「全量覆盖」而非增量切换，
 * 避免丢包后两端状态锁死。所有值在 {@link MaidConfigData26} 里统一 clamp。
 */
public final class MaidSubConfigPacket implements IMessage {

    private int entityId;
    private int soundFreq;
    private int pickType;
    private boolean openDoor;
    /** -1 表示旧版 13 字节包；此时保留女仆当前的显示/移动开关。 */
    private int flags = -1;

    public MaidSubConfigPacket() {
        this(-1, MaidConfigData26.DEFAULT_SOUND_FREQ,
                MaidConfigData26.PickType.ALL.ordinal(), false);
    }

    public MaidSubConfigPacket(int entityId, MaidConfigData26 data) {
        this(entityId, data.soundFreq(), data.pickType().ordinal(), data.openDoor());
        flags = data.flags();
    }

    private MaidSubConfigPacket(int entityId, int soundFreq, int pickType, boolean openDoor) {
        this.entityId = entityId;
        this.soundFreq = soundFreq;
        this.pickType = pickType;
        this.openDoor = openDoor;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        entityId = buf.readInt();
        soundFreq = buf.readInt();
        pickType = buf.readInt();
        openDoor = buf.readBoolean();
        flags = buf.isReadable() ? buf.readUnsignedByte() : -1;
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(entityId);
        buf.writeInt(soundFreq);
        buf.writeInt(pickType);
        buf.writeBoolean(openDoor);
        if (flags >= 0) buf.writeByte(flags);
    }

    public int entityId() { return entityId; }

    /** 直接产出已 clamp 的配置快照，Handler 不重复校验值域。 */
    public MaidConfigData26 config() {
        return MaidConfigData26.of(soundFreq, pickType, openDoor)
                .withFlags(flags < 0 ? MaidConfigData26.DEFAULT_FLAGS : flags);
    }

    public static final class Handler implements IMessageHandler<MaidSubConfigPacket, IMessage> {
        @Override
        public IMessage onMessage(MaidSubConfigPacket message, MessageContext ctx) {
            EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> apply(player, message));
            return null;
        }

        private static void apply(EntityPlayerMP player, MaidSubConfigPacket message) {
            Entity entity = player.getServerWorld().getEntityByID(message.entityId);
            if (!(entity instanceof EntityMaid maid)) return;
            if (!maid.isTamed() || !maid.isOwner(player)) return;
            if (maid.getDistanceSq(player) > 64.0D) return;

            MaidConfigData26 data = message.config();
            if (message.flags < 0) data = data.withFlags(maid.getConfigData().flags());
            maid.applyConfig(data);
            TouhouLittleMaid.LOGGER.debug(
                    "[TLM/config] 玩家 {} 把女仆 #{} 子配置设为 {}",
                    player.getName(), message.entityId, data.oneLine());
        }
    }
}
