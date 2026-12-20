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
 * <b>女仆状态包</b> —— 对齐 26.1
 * {@code network/message/MaidConfigPackage(int id, boolean home, boolean pickup,
 * boolean rideable, MaidSchedule schedule)}。
 *
 * <p>26.1 主界面的三个开关按钮（家 / 拾取 / 骑乘）和日程按钮共用这一个包：
 * 每次点击都把<b>当前四个值整体</b>发上去，服务端直接覆盖写。这里保持同样的
 * 「全量覆盖」语义 —— 而不是「切换某个开关」的增量语义 —— 因为增量语义在丢包或
 * 双端状态不一致时会把值锁死在错误的一侧，上游正是用全量覆盖回避了这点。
 *
 * <p>日程字符串用 {@code setScheduleSerialized} 收敛：未知值回落 {@code ALL}，
 * 不抛异常也不写脏数据。
 */
public final class MaidConfigPacket implements IMessage {

    private int entityId;
    private boolean homeMode;
    private boolean pickup;
    private boolean rideable;
    private String schedule;

    /** FML 反射需要的无参构造。 */
    public MaidConfigPacket() { this(-1, false, false, false, "all"); }

    public MaidConfigPacket(int entityId, boolean homeMode, boolean pickup,
                            boolean rideable, String schedule) {
        this.entityId = entityId;
        this.homeMode = homeMode;
        this.pickup = pickup;
        this.rideable = rideable;
        this.schedule = schedule == null ? "all" : schedule;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        entityId = buf.readInt();
        homeMode = buf.readBoolean();
        pickup = buf.readBoolean();
        rideable = buf.readBoolean();
        schedule = ByteBufUtils.readUTF8String(buf);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(entityId);
        buf.writeBoolean(homeMode);
        buf.writeBoolean(pickup);
        buf.writeBoolean(rideable);
        ByteBufUtils.writeUTF8String(buf, schedule);
    }

    public int entityId() { return entityId; }

    public boolean homeMode() { return homeMode; }

    public boolean pickup() { return pickup; }

    public boolean rideable() { return rideable; }

    public String schedule() { return schedule; }

    public static final class Handler implements IMessageHandler<MaidConfigPacket, IMessage> {
        @Override
        public IMessage onMessage(MaidConfigPacket message, MessageContext ctx) {
            EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> apply(player, message));
            return null;
        }

        private static void apply(EntityPlayerMP player, MaidConfigPacket message) {
            Entity entity = player.getServerWorld().getEntityByID(message.entityId);
            if (!(entity instanceof EntityMaid maid)) return;
            if (!maid.isTamed() || !maid.isOwner(player)) return;
            if (maid.getDistanceSq(player) > 64.0D) return;

            maid.setHomeModeEnable(message.homeMode);
            maid.setPickup(message.pickup);
            if (maid.isRideable() != message.rideable) {
                maid.setRideable(message.rideable);
                // 对齐上游 MaidConfigPackage：关闭「可骑乘」时让女仆从普通载具上下来；
                // 娱乐坐垫(EntitySit)与飞行中的扫帚不强制脱离。
                if (!message.rideable && maid.isRiding()) {
                    net.minecraft.entity.Entity vehicle = maid.getRidingEntity();
                    boolean isSit = vehicle instanceof com.github.tartaricacid.touhoulittlemaid.entity.EntitySit;
                    boolean flyingBroom = vehicle instanceof com.github.tartaricacid.touhoulittlemaid.entity.EntityBroom
                            && !vehicle.onGround;
                    if (vehicle != null && !isSit && !flyingBroom) {
                        maid.dismountRidingEntity();
                    }
                }
            }
            maid.setScheduleSerialized(message.schedule);
            MaidAchievements.trigger(player, MaidAchievements.SWITCH_SCHEDULE);
            TouhouLittleMaid.LOGGER.debug(
                    "[TLM/config] 女仆 #{} → home={} pickup={} ride={} schedule={}",
                    message.entityId, message.homeMode, message.pickup,
                    message.rideable, message.schedule);
        }
    }
}
