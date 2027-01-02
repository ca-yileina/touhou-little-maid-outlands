package com.github.tartaricacid.touhoulittlemaid.gui;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.WorldServer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * <b>服务端打开女仆界面的唯一入口</b>。
 *
 * <p><b>为什么不能直接 {@code player.openGui}（v79 实机崩溃的根因）</b>：
 * 1.12.2 的 {@code openGui} 会紧接着下发 {@code SPacketWindowItems}，
 * 客户端收到后走 {@code Container#setAll} —— 它按<b>服务端</b>的槽数去索引
 * <b>客户端</b>的 {@code openContainer}。
 *
 * <p>而客户端的容器是在 {@link MaidGuiHandler#getClientGuiElement} 里用
 * {@code world.getEntityByID(x)} 现取的。如果这个女仆<b>刚 spawn、还没同步到
 * 客户端</b>，取不到实体就只能返回 {@code null}；此时 Forge 仍会把
 * {@code player.openContainer}（那时还是 46 槽的 {@code ContainerPlayer}）
 * 的 windowId 改成首屏窗口号，于是下一包 48 槽的 windowItems 直接
 * {@code IndexOutOfBoundsException: Index 46 out of bounds for length 46}
 * —— 客户端整局崩掉。
 *
 * <p>所以开界面前必须先确认「这个客户端的实体追踪表里有这只女仆」。
 * 1.12.2 的等价判断是 {@code EntityTracker#getTrackingPlayers}。
 * 真人在世界里点女仆时永远成立；只有「刚 spawn 立刻开界面」的自动化场景
 * 才需要等一两 tick。
 *
 * @parity 1.12.2 特有 —— 上游用 MenuProvider + 服务端直接创建容器，不存在这段时序
 */
public final class MaidGuiOpener {

    private static final Logger LOG = LogManager.getLogger("TLM-gui");

    private MaidGuiOpener() {}

    /**
     * 客户端是否已经知道这个实体（即实体追踪表里有这名玩家）。
     *
     * <p>{@code getTrackingPlayers} 只存在于 {@link WorldServer}，所以这里做类型判断；
     * 客户端世界一律返回 {@code false}（客户端本来就不该调用本方法）。
     */
    public static boolean clientKnows(EntityPlayerMP player, Entity entity) {
        if (player == null || entity == null || entity.world == null) return false;
        if (!(entity.world instanceof WorldServer ws)) return false;
        for (EntityPlayer p : ws.getEntityTracker().getTrackingPlayers(entity)) {
            if (p == player) return true;
        }
        return false;
    }

    /**
     * 校验通过后打开界面。
     *
     * @return true 表示已发起 openGui；false 表示这只女仆还没同步到该客户端，
     *         本次<b>刻意不发</b>（宁可玩家多点一次，也不能让客户端崩）
     */
    public static boolean open(EntityPlayerMP player, int guiId, EntityMaid maid) {
        if (player == null || maid == null || maid.isDead) return false;
        if (!clientKnows(player, maid)) {
            LOG.warn("跳过 openGui({})：女仆 {} 尚未同步到玩家 {}",
                    guiId, maid.getEntityId(), player.getName());
            return false;
        }
        // y 通道传「本容器的女仆侧规模」（v92 槽数兜底）：
        // OpenGuiHandler.process 会把 (x,y,z) 原样转给客户端 getClientGuiElement，
        // 客户端据此建容器，槽数就不再依赖 dataManager 的到达时序。
        // - 背包类：y = 背包格数（对齐本地数组）
        // - 饰品栏：y = 好感度解锁行数 2/4/6（两侧容器用同一确定值建槽，防越界/物品消失）
        // - 其他  ：y = 0
        int capacity;
        if (guiId == MaidGuiHandler.GUI_MAID_MAIN
                || guiId == MaidGuiHandler.GUI_MAID_BACKPACK) {
            capacity = EntityMaid.capacityFor(maid.getBackpackLevel());
        } else if (guiId == MaidGuiHandler.GUI_MAID_BAUBLE) {
            capacity = com.github.tartaricacid.touhoulittlemaid.inventory.ContainerMaidBauble
                    .rowsFor(maid.getFavorability());
        } else {
            capacity = 0;
        }
        player.openGui(TouhouLittleMaid.INSTANCE, guiId, player.world,
                maid.getEntityId(), capacity, 0);
        maid.syncSchedulePosTo(player);
        return true;
    }
}
