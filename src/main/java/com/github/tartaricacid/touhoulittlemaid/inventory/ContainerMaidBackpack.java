package com.github.tartaricacid.touhoulittlemaid.inventory;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

/**
 * <b>女仆背包容器</b> —— 4 格护甲 + 主手 + 副手 + 女仆背包 + 玩家 36 格。
 *
 * <p>槽位坐标全部照 26.1 的 256×256 面板，逐项对齐
 * {@code MaidMainContainer}（{@code inventory/container/MaidMainContainer.java}）：
 * <table border="1">
 *   <tr><th>区域</th><th>坐标</th><th>来源</th></tr>
 *   <tr><td>护甲 头 / 胸</td><td>(94, 37) / (114, 37)</td>
 *       <td>{@code addMaidArmorInv}，{@code 94 + 20*j, 37 + 20*i}</td></tr>
 *   <tr><td>护甲 腿 / 脚</td><td>(94, 57) / (114, 57)</td><td>同上</td></tr>
 *   <tr><td>主手 / 副手</td><td>(87, 77) / (121, 77)</td>
 *       <td>{@code addMaidHandInv}</td></tr>
 *   <tr><td>背包第 1 行</td><td>(143 + 18*i, 37)</td>
 *       <td>{@code addMainDefaultInv}，6 格</td></tr>
 *   <tr><td>背包第 2 行起</td><td>(143 + 18*(i%6), 59 + 18*(i/6))</td>
 *       <td>{@code addBackpackInv}，小包 6 格</td></tr>
 *   <tr><td>玩家主背包</td><td>(88 + 18*col, 174 + 18*row)</td>
 *       <td>{@code addPlayerInv}</td></tr>
 *   <tr><td>快捷栏</td><td>(88 + 18*col, 232)</td><td>同上</td></tr>
 * </table>
 *
 * <p><b>v29 补齐的关键缺口</b>：v28 之前这里只有 6 格背包，没有主手 / 副手 /
 * 护甲。后者是「女仆根本不会用工具」的根因之一 —— 玩家无处放剑，
 * 任务执行器也拿不到武器。现在四个护甲槽 + 两个手持槽直接指向
 * {@link MaidEquipmentInventory}，而 {@code EntityMaid#getItemStackFromSlot}
 * 又把它接进渲染层，所以槽里放什么，手上就画什么。
 */
public class ContainerMaidBackpack extends Container {

    /** 女仆装备槽数量：4 护甲 + 主手 + 副手。 */
    public static final int EQUIPMENT_SLOTS = MaidEquipmentInventory.SIZE;
    private static final int COLUMNS = 6;

    /**
     * 背包每行的 y 原点，照抄上游四档容器的槽位表：
     * {@code EmptyBackpackContainer}(6) / {@code SmallBackpackContainer}(+6 @ y=59) /
     * {@code MiddleBackpackContainer}(+6 @ 82、+6 @ 100) /
     * {@code BigBackpackContainer}(+6 @ 123、+6 @ 141)。
     *
     * <p>六行不是等距的：59/82/100 之间留了 23px、18px 的间隔，为的是让
     * 「未解锁」的整条暗带 + 锁图标能压在对应行上而不切到相邻行。
     * 之前用 {@code 37 + 18*(i/6)} 等距排布，第二行只到 55，与上游的 59 差 4px，
     * 叠加背包贴图的凹槽时就对不齐了。
     */
    private static final int[] ROW_Y = {37, 59, 82, 100, 123, 141};

    private final IInventory maidInventory;
    private final MaidEquipmentInventory maidEquipment;
    private final EntityMaid maid;
    /** 女仆背包实际格数：6 / 12 / 24，跟随身上背包等级变化。 */
    private final int maidSlots;

    public ContainerMaidBackpack(InventoryPlayer playerInventory, EntityMaid maid) {
        this.maid = maid;
        this.maidInventory = maid.getMaidInventory();
        this.maidEquipment = maid.getMaidEquipment();
        this.maidSlots = this.maidInventory.getSizeInventory();

        addEquipmentSlots();
        addBackpackSlots();
        addPlayerSlots(playerInventory);
    }

    /** 4 格护甲 + 主手 + 副手，坐标照 26.1 的 addMaidArmorInv / addMaidHandInv。 */
    private void addEquipmentSlots() {
        // 顺序与 26.1 的 SLOT_IDS = {HEAD, CHEST, LEGS, FEET} 一致：
        // i=0 是上半排（头/胸），i=1 是下半排（腿/脚）
        this.addSlotToContainer(new Slot(this.maidEquipment,
                MaidEquipmentInventory.SLOT_HEAD, 94, 37));
        this.addSlotToContainer(new Slot(this.maidEquipment,
                MaidEquipmentInventory.SLOT_CHEST, 114, 37));
        this.addSlotToContainer(new Slot(this.maidEquipment,
                MaidEquipmentInventory.SLOT_LEGS, 94, 57));
        this.addSlotToContainer(new Slot(this.maidEquipment,
                MaidEquipmentInventory.SLOT_FEET, 114, 57));
        this.addSlotToContainer(new Slot(this.maidEquipment,
                MaidEquipmentInventory.SLOT_MAINHAND, 87, 77));
        this.addSlotToContainer(new Slot(this.maidEquipment,
                MaidEquipmentInventory.SLOT_OFFHAND, 121, 77));
    }

    /**
     * 女仆背包：第 1 行固定 6 格在 y=37（与上游默认背包同位置），
     * 之后每 6 格换一行、每行下移 18px。12 格时正好是上游「默认 6 + 小包 6」。
     */
    private void addBackpackSlots() {
        for (int i = 0; i < this.maidSlots; i++) {
            int row = i / COLUMNS;
            this.addSlotToContainer(new Slot(this.maidInventory, i,
                    143 + 18 * (i % COLUMNS),
                    ROW_Y[Math.min(row, ROW_Y.length - 1)]));
        }
    }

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

    public EntityMaid getMaid() {
        return this.maid;
    }

    /** 女仆侧槽位总数（装备 + 背包），也是玩家槽位的起始 index。 */
    private int maidSideSize() {
        return EQUIPMENT_SLOTS + this.maidSlots;
    }

    @Override
    public boolean canInteractWith(EntityPlayer player) {
        // 与 26.1 的 4 格判定一致：走远或换人就不能再操作
        return !this.maid.isDead
                && this.maid.isOwnedBy(player)
                && player.getDistanceSq(this.maid) <= 64.0D;
    }

    /**
     * Shift 点击搬运。
     *
     * <p>1.12.2 的 {@code Container#transferStackInSlot} 默认实现会把整摞复制到
     * 光标上，必须自己写。三段逻辑：
     * <ol>
     *   <li>从玩家背包 Shift 点物品 → 优先塞进女仆背包；背包满再尝试装备槽
     *       （{@code mergeItemStack} 会调 {@code Slot#isItemValid}，
     *       所以头盔不会跑到主手去）；</li>
     *   <li>从女仆侧（装备或背包）Shift 点 → 全部还给玩家；</li>
     *   <li>玩家背包内部互相搬运（原版行为）。</li>
     * </ol>
     */
    @Override
    public ItemStack transferStackInSlot(EntityPlayer player, int index) {
        ItemStack result = ItemStack.EMPTY;
        Slot slot = this.inventorySlots.get(index);
        if (slot == null || !slot.getHasStack()) return result;

        ItemStack stack = slot.getStack();
        result = stack.copy();
        int maidSide = maidSideSize();

        if (index < maidSide) {
            // 女仆侧 → 玩家背包
            if (!this.mergeItemStack(stack, maidSide, this.inventorySlots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (index < this.inventorySlots.size()) {
            // 玩家背包 → 女仆侧：先背包槽，再装备槽（装备槽自带类型判定）。
            // 饰品不在这里处理 —— 它有独立的 ContainerMaidBauble（v79）。
            boolean moved = this.mergeItemStack(stack, EQUIPMENT_SLOTS, maidSide, false)
                    || this.mergeItemStack(stack, 0, EQUIPMENT_SLOTS, false);
            if (!moved) {
                return ItemStack.EMPTY;
            }
        } else {
            return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) {
            slot.putStack(ItemStack.EMPTY);
        } else {
            slot.onSlotChanged();
        }
        return result;
    }
}
