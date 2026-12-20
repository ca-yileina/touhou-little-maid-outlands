package com.github.tartaricacid.touhoulittlemaid.network;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.sound.MaidSoundCatalog;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * <b>C→S：应用语音包</b>（v32 新增）—— 对齐 26.1
 * {@code SetMaidSoundIdPackage(int id, String soundId)}。
 *
 * <p>上游 {@code MaidSoundPackGui} 的「应用此声音包」按钮就是发这个包；
 * 之前本工程只能靠 {@code /tlm sound set}，界面点了只弹提示。
 *
 * <p>服务端额外收紧：只接受 {@link MaidSoundCatalog#isKnownPack(String)}
 * 的内置包。上游允许任意自定义包 id，但 1.12.2 的 {@code sounds.json} 是
 * 静态声明的，接受未知 id 只会让女仆彻底静音，还给了客户端往实体里塞
 * 任意字符串的机会。合法性 + 存在性两道校验后写 {@code SOUND_PACK_ID}，
 * 由 {@code EntityDataManager} 自动同步给客户端。
 */
public final class MaidSoundPackPacket implements IMessage {

    private int entityId;
    private String packId;

    public MaidSoundPackPacket() { this(-1, MaidSoundCatalog.DEFAULT_PACK); }

    public MaidSoundPackPacket(int entityId, String packId) {
        this.entityId = entityId;
        this.packId = packId == null ? MaidSoundCatalog.DEFAULT_PACK : packId;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        entityId = buf.readInt();
        packId = ByteBufUtils.readUTF8String(buf);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(entityId);
        ByteBufUtils.writeUTF8String(buf, packId);
    }

    public int entityId() { return entityId; }

    public String packId() { return packId; }

    public static final class Handler implements IMessageHandler<MaidSoundPackPacket, IMessage> {
        @Override
        public IMessage onMessage(MaidSoundPackPacket message, MessageContext ctx) {
            EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> apply(player, message));
            return null;
        }

        private static void apply(EntityPlayerMP player, MaidSoundPackPacket message) {
            if (!MaidSoundCatalog.isValidPackId(message.packId)
                    || !MaidSoundCatalog.isKnownPack(message.packId)) {
                TouhouLittleMaid.LOGGER.warn(
                        "[TLM/sound] 拒绝未知语音包 id: {}（玩家 {}）",
                        message.packId, player.getName());
                return;
            }
            Entity entity = player.getServerWorld().getEntityByID(message.entityId);
            if (!(entity instanceof EntityMaid maid)) return;
            if (!maid.isTamed() || !maid.isOwner(player)) return;
            if (maid.getDistanceSq(player) > 64.0D) return;

            maid.setSoundPackId(message.packId);
            TouhouLittleMaid.LOGGER.info(
                    "[TLM/sound] 玩家 {} 把女仆 #{} 的语音包设为 {}",
                    player.getName(), message.entityId, message.packId);
        }
    }
}
