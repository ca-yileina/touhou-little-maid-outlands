package com.github.tartaricacid.touhoulittlemaid.network;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * <b>C→S 请求回女仆主 GUI</b> —— 逐字对齐 26.1
 * {@code OpenMaidGuiPackage(int id)} 的语义。
 *
 * <p>上游 {@code MaidModelGui.onClickCloseButton} 与
 * {@code ModelDownloadGui.addBaseButtons} 关闭按钮都会发
 * {@code OpenMaidGuiPackage(this.maid.getId())}，服务端
 * {@code handle()} 里做 {@code isOwnedBy(sender)} 等校验后重新打开主容器。
 * 这里等价重写为：校验通过后回 {@link MaidGuiOpenPacket}，
 * 客户端 {@code displayGuiScreen} 显示主 GUI（<b>不</b>走 openGui）。
 *
 * <p>这是纯客户端 Screen 栈能安全工作的前提：服务端不信任客户端的
 * 「打开哪个界面」，只认实体 id 并重新校验归属与距离。
 */
public final class MaidGuiRequestPacket implements IMessage {

    private int entityId;

    public MaidGuiRequestPacket() { this(-1); }

    public MaidGuiRequestPacket(int entityId) { this.entityId = entityId; }

    @Override
    public void fromBytes(ByteBuf buf) { entityId = buf.readInt(); }

    @Override
    public void toBytes(ByteBuf buf) { buf.writeInt(entityId); }

    public int entityId() { return entityId; }

    public static final class Handler implements IMessageHandler<MaidGuiRequestPacket, IMessage> {
        @Override
        public IMessage onMessage(MaidGuiRequestPacket message, MessageContext ctx) {
            EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> apply(player, message));
            return null;
        }

        private static void apply(EntityPlayerMP player, MaidGuiRequestPacket message) {
            Entity entity = player.getServerWorld().getEntityByID(message.entityId());
            if (entity instanceof EntityMaid maid
                    && maid.isTamed()
                    && maid.isOwner(player)
                    && !maid.isDead
                    && maid.getDistanceSq(player) <= 64.0D) {
                // 主界面是容器屏：服务端直接 openGui，客户端 IGuiHandler 构造 GuiMaidMain。
                // 走 MaidGuiOpener 以避免「实体未同步 → 客户端容器为 ContainerPlayer → 崩溃」。
                com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiOpener.open(
                        player,
                        com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiHandler.GUI_MAID_MAIN,
                        maid);
            }
        }
    }
}
