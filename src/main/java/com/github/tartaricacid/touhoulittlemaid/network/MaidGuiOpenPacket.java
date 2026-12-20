package com.github.tartaricacid.touhoulittlemaid.network;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * <b>S→C 打开女仆主 GUI</b> —— v29 之前「不用 openGui」的关键契约；
 * 现在主界面改由服务端 openGui 打开，此包保留给纯 Screen 后端/兼容路径。
 *
 * <p>26.1 里主 GUI 是 {@code ServerPlayer.openMenu(MenuProvider)} 打开的
 * {@code AbstractMaidContainerGui}（容器）。但 1.12.2 的
 * {@code player.openGui / IGuiHandler / GuiContainer} 是老容器契约，而且
 * 换肤页 / 下载页在 26.1 里本来就是<b>纯客户端 Screen</b>
 * （{@code ScreenUtil.setScreen}），根本不需要容器。
 *
 * <p>因此这里改为：服务端只做<b>主人 / 距离 / 存活校验</b>，通过后发本包，
 * 客户端 {@code displayGuiScreen} 打开主 GUI。整条链路不碰
 * {@code Container} / {@code IInventory} / {@code IGuiHandler}，
 * 语义与高版本 {@code setScreen} 对齐，且服务端无需加载任何客户端类。
 *
 * <p>校验与授权统一由 {@link MaidGuiRequestPacket.Handler} 和
 * {@code EntityMaid.processInteract} 完成，客户端无法凭空打开他人女仆的界面。
 */
public final class MaidGuiOpenPacket implements IMessage {

    private int entityId;

    /** FML 反射需要的无参构造。 */
    public MaidGuiOpenPacket() { this(-1); }

    public MaidGuiOpenPacket(int entityId) { this.entityId = entityId; }

    @Override
    public void fromBytes(ByteBuf buf) { entityId = buf.readInt(); }

    @Override
    public void toBytes(ByteBuf buf) { buf.writeInt(entityId); }

    public int entityId() { return entityId; }

    /**
     * 只经由 {@code @SidedProxy} 转交：服务端加载到的
     * {@code CommonProxy.onOpenMaidGui} 是空实现，永远看不到
     * {@code Minecraft / GuiScreen} 等客户端类。
     */
    public static final class Handler implements IMessageHandler<MaidGuiOpenPacket, IMessage> {
        @Override
        public IMessage onMessage(MaidGuiOpenPacket message, MessageContext ctx) {
            TouhouLittleMaid.PROXY.onOpenMaidGui(message.entityId());
            return null;
        }
    }
}
