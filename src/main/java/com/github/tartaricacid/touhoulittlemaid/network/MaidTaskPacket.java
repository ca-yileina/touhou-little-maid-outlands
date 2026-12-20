package com.github.tartaricacid.touhoulittlemaid.network;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidTaskIds;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * <b>任务切换包</b> —— 对齐 26.1
 * {@code network/message/MaidTaskPackage(int id, Identifier taskUid)}。
 *
 * <p>上游 {@code handle()} 只做两件事：{@code isOwnedBy(sender)} 判定 +
 * {@code maid.setTask(TaskManager.getTask(uid))}。1.12.2 侧等价重写，并额外做
 * 三点收紧（都是 1.12.2 契约决定的，不是玩法改动）：
 * <ol>
 *   <li>校验 {@code taskUid} 必须是 {@link MaidTaskIds#BY_ID} 里注册过的 id。
 *       上游 {@code TaskManager.getTask} 对未知 id 返回 {@code null} 会让
 *       {@code setTask} 抛 NPE；这里直接丢弃，客户端无法伪造任意字符串。</li>
 *   <li>校验主人 + 存活 + 8 格距离，与 {@code processInteract} 打开界面的
 *       条件保持一致，防止客户端凭 entityId 远程改别人的女仆。</li>
 *   <li>切任务前把 {@code WORKING} 置 false：26.1 的 {@code setTask} 会重建
 *       Brain 并让行为重新仲裁；1.12.2 没有 Brain 重建，用「停一下再启动」
 *       表达同样的语义，避免旧任务的动作状态串到新任务上。</li>
 * </ol>
 */
public final class MaidTaskPacket implements IMessage {

    private int entityId;
    private String taskId;

    /** FML 反射需要的无参构造。 */
    public MaidTaskPacket() { this(-1, ""); }

    public MaidTaskPacket(int entityId, String taskId) {
        this.entityId = entityId;
        this.taskId = taskId == null ? "" : taskId;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        entityId = buf.readInt();
        taskId = ByteBufUtils.readUTF8String(buf);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(entityId);
        ByteBufUtils.writeUTF8String(buf, taskId);
    }

    public int entityId() { return entityId; }

    public String taskId() { return taskId; }

    public static final class Handler implements IMessageHandler<MaidTaskPacket, IMessage> {
        @Override
        public IMessage onMessage(MaidTaskPacket message, MessageContext ctx) {
            EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> apply(player, message));
            return null;
        }

        private static void apply(EntityPlayerMP player, MaidTaskPacket message) {
            // build221：判据与 EntityMaid.getTaskId/setTaskId 统一——内置蓝本 OR
            // 已注册执行器（含 addon）。此前只看 BY_ID，门禁 F7 背书的 register()
            // 扩展点注册的自定义任务在这里就被拦掉。
            if (!EntityMaid.validTaskId(message.taskId)) {
                TouhouLittleMaid.LOGGER.warn(
                        "[TLM/task] 拒绝未注册的任务 id: {}（玩家 {}）",
                        message.taskId, player.getName());
                return;
            }
            Entity entity = player.getServerWorld().getEntityByID(message.entityId);
            if (!(entity instanceof EntityMaid maid)) return;
            if (!maid.isTamed() || !maid.isOwner(player)) return;
            if (maid.getDistanceSq(player) > 64.0D) return;

            // 清理（旧目标/旧路径/蓄力/working）已下沉到 setTaskId 本身，
            // 覆盖 NBT/网络包/命令全部入口；此处不再重复调用。
            maid.setTaskId(message.taskId);
            MaidAchievements.trigger(player, MaidAchievements.SWITCH_TASK);
            TouhouLittleMaid.LOGGER.info(
                    "[TLM/task] 玩家 {} 把女仆 #{} 的任务设为 {}",
                    player.getName(), message.entityId, message.taskId);
        }
    }
}
