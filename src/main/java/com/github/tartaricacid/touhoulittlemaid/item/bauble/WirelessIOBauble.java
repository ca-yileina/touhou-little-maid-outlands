package com.github.tartaricacid.touhoulittlemaid.item.bauble;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.inventory.ContainerMaidBackpack;
import com.github.tartaricacid.touhoulittlemaid.inventory.ContainerMaidBauble;
import com.github.tartaricacid.touhoulittlemaid.inventory.MaidInventory;
import com.github.tartaricacid.touhoulittlemaid.item.ItemWirelessIO;
import com.github.tartaricacid.touhoulittlemaid.playbook.WirelessIOFilterPolicy;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;

/**
 * <b>无线 IO 自动搬运</b> —— 对齐 26.1 {@code item/bauble/WirelessIOBauble}。
 *
 * <p>上游每 100 tick 在「女仆背包 ↔ 绑定容器」之间按黑白名单 / 槽位配置搬运，
 * 且 GUI 打开时跳过以防刷物品。1.12.2 侧落地<b>真实搬运</b>这一段：装备在饰品栏
 * 的无线 IO 每 100 tick 把绑定箱子里的物品收进女仆背包（或反向），物品数量守恒。
 * 过滤器 GUI / 槽位禁用配置属于 DEGRADED，未移植。
 *
 * <p>方向由 {@link ItemWirelessIO#isMaidToChest} 决定；玩家潜行空手右键可切换。
 * 工作半径沿用女仆的 {@code getRestrictRadius()}（0 或负数表示不限，见
 * UPSTREAM-PARITY-MAP 陷阱 #9）。
 *
 * <p><b>v79 修的两处</b>：
 * <ol>
 *   <li>方向分支写反了 —— {@code isMaidToChest==true} 原本走「容器→女仆」，
 *       于是默认方向（容器→女仆）下什么都搬不动。见陷阱 #14。</li>
 *   <li>补上上游的 {@code maid.guiOpening} 守卫（{@link #isMaidGuiOpen}），
 *       避免服务端在玩家开着容器时偷改槽位、客户端容器快照不同步。</li>
 * </ol>
 *
 * @upstream 26.1 item/bauble/WirelessIOBauble
 * @parity DEGRADED —— 搬运真实生效，过滤器/槽位配置未移植
 */
public final class WirelessIOBauble extends AbstractBauble {

    private static final int DELAY = 100;

    @Override
    public void onTick(EntityMaid maid, ItemStack bauble) {
        if (maid.ticksExisted % DELAY != 0) return;
        if (maid.isDead || !maid.isTamed()) return;
        // 对齐上游 `maid.guiOpening` 守卫：有玩家正开着这只女仆的容器时跳过，
        // 否则服务端偷偷改了槽位、客户端容器还拿着旧快照，会出现幽灵物品。
        if (isMaidGuiOpen(maid)) return;

        BlockPos pos = ItemWirelessIO.getPos(bauble);
        if (pos == null) return;

        double radius = maid.getRestrictRadius();
        double cx = pos.getX() + 0.5D, cy = pos.getY() + 0.5D, cz = pos.getZ() + 0.5D;
        if (radius > 0 && maid.getDistanceSq(cx, cy, cz) > radius * radius) return;

        // 未加载的区块不强行加载，避免跨维度/远距离刷物品
        if (!maid.world.isBlockLoaded(pos)) return;
        TileEntity te = maid.world.getTileEntity(pos);
        if (!(te instanceof IInventory chest)) return;

        MaidInventory maidInv = maid.getMaidInventory();
        // 方向语义与上游逐字对齐：
        // isMaidToChest==true → 女仆背包 → 容器；false（默认）→ 容器 → 女仆背包。
        // v78 初版这两个分支写反了，导致默认方向下「箱子里的东西永远搬不进来」
        // （真机表现为 chestRemaining 一直等于初始数量），属于功能性缺陷。
        if (ItemWirelessIO.isMaidToChest(bauble)) {
            transfer(bauble, maidInv, chest);
        } else {
            transfer(bauble, chest, maidInv);
        }
    }

    /**
     * 是否有玩家正开着这只女仆的容器（背包 / 饰品栏）。
     * 1.12.2 没有上游的 {@code maid.guiOpening} 字段，用「谁的 openContainer 指向这只女仆」等价判定。
     */
    public static boolean isMaidGuiOpen(EntityMaid maid) {
        if (maid.world == null) return false;
        for (EntityPlayer player : maid.world.playerEntities) {
            Object c = player.openContainer;
            if (c instanceof ContainerMaidBackpack backpack && backpack.getMaid() == maid) return true;
            if (c instanceof ContainerMaidBauble bauble && bauble.getMaid() == maid) return true;
        }
        return false;
    }

    /**
     * 把 {@code from} 里的物品搬进 {@code to}。逐堆复制、先合并同类再填空槽，
     * 成功后按实际搬走的数量缩小源堆 —— 数量守恒，不会凭空复制或吞掉。
     */
    private static void transfer(ItemStack bauble, IInventory from, IInventory to) {
        boolean maidToChest = ItemWirelessIO.isMaidToChest(bauble);
        boolean[] slotConfig = ItemWirelessIO.getSlotConfig(bauble);
        for (int i = 0; i < from.getSizeInventory(); i++) {
            // 上游 maidToChest：女仆源槽位被禁用则跳过；chestToMaid 的禁用检查在 insert 里。
            if (maidToChest && WirelessIOFilterPolicy.isSlotDisabled(slotConfig, i)) continue;
            ItemStack source = from.getStackInSlot(i);
            if (source.isEmpty()) continue;
            if (!ItemWirelessIO.allowsMove(source, bauble)) continue;
            int before = source.getCount();
            int remaining = insert(to, source.copy(), maidToChest ? null : slotConfig);
            int moved = before - remaining;
            if (moved <= 0) continue;
            from.decrStackSize(i, moved);
            from.markDirty();
        }
    }

    /** 返回没装下的数量（0 = 全收）。与 MaidInventory#absorb 同策略。 */
    private static int insert(IInventory dest, ItemStack incoming, boolean[] maidSlotConfig) {
        int remaining = incoming.getCount();
        for (int i = 0; i < dest.getSizeInventory() && remaining > 0; i++) {
            if (WirelessIOFilterPolicy.isSlotDisabled(maidSlotConfig, i)) continue;
            ItemStack slot = dest.getStackInSlot(i);
            // 必须过 isItemValidForSlot：女仆背包用它拦潜影盒/相片/带女仆数据的石板，
            // 绕过就会把违禁品搬进去造成递归嵌套。与 MaidInventory.canStore 同源。
            if (!dest.isItemValidForSlot(i, incoming) || slot.isEmpty() || !slot.isItemEqual(incoming)
                    || !ItemStack.areItemStackTagsEqual(slot, incoming)) continue;
            int space = Math.min(dest.getInventoryStackLimit(), slot.getMaxStackSize()) - slot.getCount();
            if (space <= 0) continue;
            int move = Math.min(space, remaining);
            slot.grow(move);
            remaining -= move;
            dest.markDirty();
        }
        for (int i = 0; i < dest.getSizeInventory() && remaining > 0; i++) {
            if (WirelessIOFilterPolicy.isSlotDisabled(maidSlotConfig, i)) continue;
            if (!dest.isItemValidForSlot(i, incoming) || !dest.getStackInSlot(i).isEmpty()) continue;
            int limit = Math.min(dest.getInventoryStackLimit(), incoming.getMaxStackSize());
            int move = Math.min(limit, remaining);
            ItemStack copy = incoming.copy();
            copy.setCount(move);
            dest.setInventorySlotContents(i, copy);
            remaining -= move;
        }
        return remaining;
    }
}
