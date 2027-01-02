package com.github.tartaricacid.touhoulittlemaid.network;

import com.github.tartaricacid.touhoulittlemaid.item.ItemFoxScroll;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/** C→S 卷轴列表「追踪」按钮：把选定维度和坐标写进手中卷轴的 TrackInfo。 */
public final class SetScrollPackage implements IMessage {

    private int dim;
    private int x;
    private int y;
    private int z;

    public SetScrollPackage() {
    }

    public SetScrollPackage(int dim, int x, int y, int z) {
        this.dim = dim;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        dim = buf.readInt();
        x = buf.readInt();
        y = buf.readInt();
        z = buf.readInt();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(dim);
        buf.writeInt(x);
        buf.writeInt(y);
        buf.writeInt(z);
    }

    public static final class Handler implements IMessageHandler<SetScrollPackage, IMessage> {
        @Override
        public IMessage onMessage(SetScrollPackage message, MessageContext ctx) {
            EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> {
                ItemStack held = player.getHeldItemMainhand();
                if (!(held.getItem() instanceof ItemFoxScroll)) return;
                if (Math.abs((long) message.x) > 30_000_000L
                        || Math.abs((long) message.z) > 30_000_000L) return;
                if (message.y < -64 || message.y > 320) return;
                ItemFoxScroll.setTrackDimension(held, message.dim, message.x, message.y, message.z);
                player.sendStatusMessage(new TextComponentTranslation(
                        "message.touhou_little_maid.fox_scroll.tracked_pos",
                        message.dim, message.x, message.y, message.z), true);
            });
            return null;
        }
    }
}
