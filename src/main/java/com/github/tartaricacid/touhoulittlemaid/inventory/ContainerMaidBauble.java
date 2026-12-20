package com.github.tartaricacid.touhoulittlemaid.inventory;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.item.bauble.BaubleManager;
import com.github.tartaricacid.touhoulittlemaid.playbook.FavorabilityTiers26;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

/**
 * <b>女仆饰品栏容器</b> —— 对齐 26.1 {@code inventory/container/backpack/BaubleContainer}。
 *
 * <p>上游主界面和饰品栏是<b>两个独立容器</b>：主界面只放 4 格护甲 + 主副手 +
 * 背包，饰品栏由面板上的「箱子」按钮切换过去，切换时走一次
 * {@code OpenMaidGuiPackage(id, TabIndex.MAIN/BAUBLE)} 的服务端往返。
 * v78 为了省一次往返把 6 格饰品硬塞进主容器，结果是主界面那块本该放
 * 「箱子按钮」的位置被一排额外槽位占掉，正是用户说的
 * 「饰品箱子没有贴图、UI 和上游不一样」。
 *
 * <p>v79 把饰品恢复成独立容器，槽位表逐项照抄上游：
 * <table border="1">
 *   <tr><th>区域</th><th>坐标</th><th>来源</th></tr>
 *   <tr><td>饰品 5×6</td><td>(152 + 18*col, 45 + 18*row)</td>
 *       <td>{@code BaubleContainer#addBackpackInv}</td></tr>
 *   <tr><td>玩家主背包</td><td>(88 + 18*col, 174 + 18*row)</td>
 *       <td>{@code AbstractMaidContainer#addPlayerInv}</td></tr>
 *   <tr><td>快捷栏</td><td>(88 + 18*col, 232)</td><td>同上</td></tr>
 * </table>
 *
 * <p>按好感度等级只开前 2 / 4 / 6 行（对齐上游 {@code BaubleContainer#addBackpackInv}）：
 * 等级 0/1 开 10 格、等级 2 开 20 格、等级 3 全开 30 格。等级取自
 * {@link FavorabilityTiers26#tierFor(int)}，与上游 {@code getFavorabilityManager().getLevel()}
 * 的四级曲线一一对应。未解锁行的物品仍留在 {@link MaidBaubleInventory} 里（按 NBT 存盘），
 * 升级后自动可见，不丢数据。
 *
 * @upstream 26.1 inventory/container/backpack/BaubleContainer
 * @parity EQUIVALENT —— 槽位表与好感度分级解锁均对齐
 */
public class ContainerMaidBauble extends Container {

    /** 饰品格数（5×6）。 */
    public static final int BAUBLE_SLOTS = MaidBaubleInventory.SIZE;
    private static final int COLUMNS = 5;

    private final EntityMaid maid;
    private final MaidBaubleInventory baubles;
    /** 当前好感度等级实际开放的饰品槽数（2/4/6 行 × 5 列）。 */
    private int unlockedBaubleSlots;

    /**
     * 好感度 → 解锁行数（2/4/6）的纯函数。MaidGuiOpener 用它把行数编码进 openGui
     * 的 y 通道，服务端与客户端容器据此用<b>同一个确定值</b>建槽。
     */
    public static int rowsFor(int favorability) {
        int level = FavorabilityTiers26.tierFor(favorability).level();
        if (level <= 1) return 2;
        if (level == 2) return 4;
        return 6;
    }

    /** 兼容直接 new 的路径（如自检）：按女仆当前好感度推算行数。 */
    public ContainerMaidBauble(InventoryPlayer playerInventory, EntityMaid maid) {
        this(playerInventory, maid, rowsFor(maid.getFavorability()));
    }

    /**
     * 服务端 / 客户端容器共用：行数由 openGui 的 y 通道显式传入，不再依赖
     * dataManager 的到达时序（对齐背包 v92 槽数兜底，防 SPacketWindowItems 越界）。
     * y 非法（<=0）时回退到按当前女仆好感度推算。
     */
    public ContainerMaidBauble(InventoryPlayer playerInventory, EntityMaid maid, int unlockedRows) {
        this.maid = maid;
        this.baubles = maid.getMaidBauble();
        int rows = (unlockedRows == 2 || unlockedRows == 4 || unlockedRows == 6)
                ? unlockedRows : rowsFor(maid.getFavorability());
        addBaubleSlots(rows);
        addPlayerSlots(playerInventory);
    }

    private void addBaubleSlots(int maxRows) {
        this.unlockedBaubleSlots = maxRows * COLUMNS;
        for (int y = 0; y < maxRows; y++) {
            for (int x = 0; x < COLUMNS; x++) {
                int index = x + y * COLUMNS;
                if (index >= BAUBLE_SLOTS) return;
                this.addSlotToContainer(new SlotBauble(this.baubles, index,
                        152 + 18 * x, 45 + 18 * y));
            }
        }
    }

    /** 当前解锁的饰品槽数，供 GUI 画遮罩与快速搬运划分区间。 */
    public int getUnlockedBaubleSlots() { return this.unlockedBaubleSlots; }

    /** 当前解锁的行数（0 起算，2/4/6）。 */
    public int getUnlockedRows() { return this.unlockedBaubleSlots / COLUMNS; }

    private void addPlayerSlots(InventoryPlayer playerInventory) {
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlotToContainer(new Slot(playerInventory,
                        col + row * 9 + 9, 88 + col * 18, 174 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlotToContainer(new Slot(playerInventory, col, 88 + col * 18, 232));
        }
    }

    public EntityMaid getMaid() { return this.maid; }

    @Override
    public boolean canInteractWith(EntityPlayer player) {
        return !this.maid.isDead
                && this.maid.isOwnedBy(player)
                && player.getDistanceSq(this.maid) <= 64.0D;
    }

    /**
     * Shift 搬运：饰品必须优先进饰品栏（第 0..29 槽），玩家背包内部按原版规则。
     *
     * <p>顺序与上游 {@code BaubleContainer#quickMoveStack} 一致 —— 先试饰品栏，
     * 失败再回落给玩家背包；反过来会让「Shift 点护符」时它跑到快捷栏而不是栏里。
     */
    @Override
    public ItemStack transferStackInSlot(EntityPlayer player, int index) {
        // 非法 index 直接 get 会越界崩溃（协议/模组交互可能传入），先挡住。
        if (index < 0 || index >= this.inventorySlots.size()) return ItemStack.EMPTY;
        Slot slot = this.inventorySlots.get(index);
        if (slot == null || !slot.getHasStack()) return ItemStack.EMPTY;

        ItemStack stack = slot.getStack();
        ItemStack result = stack.copy();

        // 只按「实际解锁的槽」划分区间：锁定行没有 Slot，写死 BAUBLE_SLOTS 会把
        // 玩家背包前几格误判成饰品栏，Shift 搬运时护符会飞进玩家背包。
        int baubleEnd = this.unlockedBaubleSlots;
        if (index < baubleEnd) {
            // 饰品栏 → 玩家背包
            if (!this.mergeItemStack(stack, baubleEnd, this.inventorySlots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            // 玩家背包 → 只接受饰品的饰品栏
            boolean moved = BaubleManager.isBauble(stack)
                    && this.mergeItemStack(stack, 0, baubleEnd, false);
            if (!moved) {
                // 背包内搬运按原版分区：主背包只并入快捷栏、快捷栏只并入主背包，
                // 且排除源槽所在区间 —— 否则整叠会与自身合并，数量错算。
                int hotbar = baubleEnd + 27;
                moved = index < hotbar
                        ? this.mergeItemStack(stack, hotbar, this.inventorySlots.size(), false)
                        : this.mergeItemStack(stack, baubleEnd, hotbar, false);
            }
            if (!moved) return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) {
            slot.putStack(ItemStack.EMPTY);
        } else {
            slot.onSlotChanged();
        }
        return result;
    }
}
