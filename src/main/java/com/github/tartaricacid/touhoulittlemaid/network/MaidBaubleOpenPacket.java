package com.github.tartaricacid.touhoulittlemaid.network;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiHandler;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiOpener;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * <b>打开女仆饰品栏</b>（C→S）—— 对齐 26.1
 * {@code OpenMaidGuiPackage(int id, TabIndex.BAUBLE)}。
 *
 * <p>上游主界面点「饰品箱」按钮时发的就是这条往返：客户端<b>不</b>自己构造
 * 容器屏（槽位数据要服务端同步），只把实体 id 发上去，由服务端重新校验
 * 归属 / 存活 / 距离后 {@code openGui}。这样即使客户端伪造请求，也开不出
 * 别人的女仆、死掉的女仆或几十格开外的女仆。
 *
 * <p>与 {@link MaidOpenBackpackPacket} 的区别只在 {@code guiId}；没有把两者
 * 合成一个带 id 的包，是为了让「开哪个界面」在字节码层面就是两条独立链路，
 * 排查时一眼能看出是谁触发的。
 *
 * @upstream 26.1 network/message/OpenMaidGuiPackage（TabIndex.BAUBLE 分支）
 * @parity EQUIVALENT
 */
public final class MaidBaubleOpenPacket implements IMessage {

    private int entityId;

    public MaidBaubleOpenPacket() { this(-1); }

    public MaidBaubleOpenPacket(int entityId) {
        this.entityId = entityId;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.entityId = buf.readInt();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(this.entityId);
    }

    public static final class Handler implements IMessageHandler<MaidBaubleOpenPacket, IMessage> {
        @Override
        public IMessage onMessage(MaidBaubleOpenPacket message, MessageContext ctx) {
            EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> apply(player, message));
            return null;
        }

        private static void apply(EntityPlayerMP player, MaidBaubleOpenPacket message) {
            Entity entity = player.getServerWorld().getEntityByID(message.entityId);
            if (!(entity instanceof EntityMaid maid)) return;
            if (maid.isDead || !maid.isOwnedBy(player)) return;
            if (player.getDistanceSq(maid) > 64.0D) return;

            // 同 MaidOpenBackpackPacket：先确认实体已同步，再开容器
            MaidGuiOpener.open(player, MaidGuiHandler.GUI_MAID_BAUBLE, maid);
        }
    }
}
