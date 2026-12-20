package com.github.tartaricacid.touhoulittlemaid.network;

import com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements;
import com.github.tartaricacid.touhoulittlemaid.entity.ChairVariant;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityChair;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.*;

public final class ChairModelPacket implements IMessage {
    private int entityId;
    private String modelId;

    public ChairModelPacket() {}

    public ChairModelPacket(EntityChair chair, ChairVariant model) {
        this.entityId = chair.getEntityId();
        this.modelId = model.id;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        entityId = buf.readInt();
        modelId = ByteBufUtils.readUTF8String(buf);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(entityId);
        ByteBufUtils.writeUTF8String(buf, modelId);
    }

    public static final class Handler implements IMessageHandler<ChairModelPacket, IMessage> {
        @Override
        public IMessage onMessage(ChairModelPacket message, MessageContext context) {
            EntityPlayerMP player = context.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> {
                Entity target = player.world.getEntityByID(message.entityId);
                if (!(target instanceof EntityChair)) return;
                EntityChair chair = (EntityChair) target;
                ChairVariant selected = ChairVariant.fromId(message.modelId);
                if (selected.id.equals(message.modelId) && chair.canCustomize(player)
                        && chair.getVariant() != selected) {
                    chair.setVariant(selected);
                    MaidAchievements.trigger(player, MaidAchievements.CHANGE_CHAIR_MODEL);
                }
            });
            return null;
        }
    }
}
