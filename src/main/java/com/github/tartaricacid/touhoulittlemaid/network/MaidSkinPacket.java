package com.github.tartaricacid.touhoulittlemaid.network;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * <b>换肤请求包</b> —— 逐字对齐 26.1
 * {@code network/message/MaidModelPackage(int id, Identifier modelId)} 的字段与校验。
 *
 * <p>上游 {@code handle()} 里做了三件事：{@code isOwnedBy(sender)}、
 * {@code MaidConfig.MAID_CHANGE_MODEL} 开关、{@code maid.setModelId(...)}。
 * 这里逐一等价重写，并额外用 {@code SkinPackManager.isValidModelId} 拒绝
 * 未注册的 {@code modelId}（防止客户端伪造任意字符串）。
 */
public final class MaidSkinPacket implements IMessage {

    private int entityId;
    private String modelId;

    /** FML 反射需要的无参构造。 */
    public MaidSkinPacket() { this(-1, ""); }

    public MaidSkinPacket(int entityId, String modelId) {
        this.entityId = entityId;
        this.modelId = modelId == null ? "" : modelId;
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

    public int entityId() { return entityId; }
    public String modelId() { return modelId; }

    /** 服务端处理：必须从 netty 线程调度回主线程再碰实体。 */
    public static final class Handler implements IMessageHandler<MaidSkinPacket, IMessage> {
        @Override
        public IMessage onMessage(MaidSkinPacket message, MessageContext ctx) {
            EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> apply(player, message));
            return null;
        }

        private static void apply(EntityPlayerMP player, MaidSkinPacket message) {
            if (!TouhouLittleMaid.ALLOW_MODEL_CHANGE) {
                tip(player, "§c服务器已禁用女仆换肤功能");
                return;
            }
            if (TouhouLittleMaid.SKINS != null
                    && !TouhouLittleMaid.SKINS.isValidModelId(message.modelId)) {
                // 旧皮肤修复：以前这里直接 return，GUI 上点击旧皮肤"什么都没发生"。
                // 现在给玩家明确反馈，避免误以为功能坏了。
                tip(player, "§c皮肤 ID 无效：§e" + message.modelId + " §c（可能是旧格式或未安装该皮肤包）");
                return;
            }
            Entity entity = player.getServerWorld().getEntityByID(message.entityId);
            if (!(entity instanceof EntityMaid maid) || !maid.isTamed() || !maid.isOwner(player)) {
                tip(player, "§c换肤失败：目标女仆不存在或不属于你");
                return;
            }
            // build197：与其余配置包（MaidTask/Config/WorkRange…）对齐，补 8 格距离校验。
            // 旧版只验 owner，玩家拿到 entityId 后可远程给几十格外的自家女仆换肤，
            // 绕过「必须在身边操作」的设计约束（换肤本应是对身边女仆的交互）。
            if (player.getDistanceSq(maid) > 64.0D) {
                tip(player, "§c换肤失败：女仆不在附近");
                return;
            }
            // 归一旧写法后再设置，保证写入 dataManager 的是规范 id。
            String normalized = com.github.tartaricacid.touhoulittlemaid.skin.LegacySkinId
                    .normalize(message.modelId);
            maid.setModelId(normalized != null ? normalized : message.modelId);
            MaidAchievements.trigger(player, MaidAchievements.CHANGE_MAID_MODEL);
            TouhouLittleMaid.LOGGER.info(
                    "[TLM/skin] 玩家 {} 把女仆 #{} 的皮肤设为 {}",
                    player.getName(), message.entityId, message.modelId);
        }

        private static void tip(EntityPlayerMP player, String text) {
            player.sendStatusMessage(
                    new net.minecraft.util.text.TextComponentString(text), true);
        }
    }
}
