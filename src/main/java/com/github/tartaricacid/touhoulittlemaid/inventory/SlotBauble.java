package com.github.tartaricacid.touhoulittlemaid.inventory;

import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

/**
 * <b>饰品专用槽</b> —— 对齐 26.1 {@code inventory/container/backpack/BaubleSlot}。
 *
 * <p>上游 {@code BaubleItemHandler#isValid} 只允许 BaubleManager 注册过的物品；
 * 这里在 Slot 层再挡一次，防止 Shift 点击 / 快速搬运绕过 inventory 的白名单。
 *
 * @upstream 26.1 inventory/container/backpack/BaubleSlot
 * @parity EQUIVALENT —— 白名单语义一致
 */
public final class SlotBauble extends Slot {

    private final MaidBaubleInventory baubles;

    public SlotBauble(MaidBaubleInventory inventory, int index, int xPosition, int yPosition) {
        super(inventory, index, xPosition, yPosition);
        this.baubles = inventory;
    }

    @Override
    public boolean isItemValid(ItemStack stack) {
        return this.baubles.isItemValidForSlot(this.getSlotIndex(), stack);
    }

    /** 饰品不可堆叠，槽里最多 1 个。 */
    @Override
    public int getSlotStackLimit() { return 1; }

    @Override
    public int getItemStackLimit(ItemStack stack) { return 1; }
}
