package com.github.tartaricacid.touhoulittlemaid.inventory;

import com.github.tartaricacid.touhoulittlemaid.item.ItemPicnicBasket;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;

/**
 * 野餐篮 / 野餐垫 9 格食物容器（顶行 9 格，对齐上游 PicnicBasketContainer）。
 * 禁交互当前手持篮所在格，杜绝向自己装备栏里套容器刷物品。
 */
public class ContainerPicnicBasket extends Container {

    private static final int FOOD_SLOTS = 9;

    private final IInventory inventory;
    private final boolean heldBasket;
    private final int heldSlot;

    public ContainerPicnicBasket(InventoryPlayer playerInventory, IInventory inventory,
                                 boolean heldBasket, int heldSlot) {
        this.inventory = inventory;
        this.heldBasket = heldBasket;
        this.heldSlot = heldSlot;

        for (int i = 0; i < FOOD_SLOTS; i++) {
            this.addSlotToContainer(new Slot(inventory, i, 8 + i * 18, 18) {
                @Override
                public boolean isItemValid(ItemStack stack) {
                    return stack != null && stack.getItem() instanceof ItemFood;
                }
            });
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlotToContainer(new Slot(playerInventory,
                        col + row * 9 + 9, 8 + col * 18, 49 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlotToContainer(new Slot(playerInventory,
                    col, 8 + col * 18, 107));
        }
    }

    public int heldSlotIndex() { return this.heldSlot; }

    @Override
    public boolean canInteractWith(EntityPlayer player) {
        if (this.heldBasket) {
            ItemStack stack = player.inventory.getStackInSlot(this.heldSlot);
            return stack.getItem() instanceof ItemPicnicBasket && this.inventory.isUsableByPlayer(player);
        }
        return this.inventory.isUsableByPlayer(player);
    }

    private boolean isForbiddenSlot(int index) {
        if (!this.heldBasket || index < 0 || index >= this.inventorySlots.size()) return false;
        Slot slot = this.inventorySlots.get(index);
        return slot.inventory instanceof InventoryPlayer && slot.getSlotIndex() == this.heldSlot;
    }

    @Override
    public void onContainerClosed(EntityPlayer player) {
        super.onContainerClosed(player);
        this.inventory.closeInventory(player);
    }

    @Override
    public ItemStack slotClick(int slotId, int dragType, net.minecraft.inventory.ClickType clickTypeIn,
                               EntityPlayer player) {
        if (this.isForbiddenSlot(slotId)) return ItemStack.EMPTY;
        return super.slotClick(slotId, dragType, clickTypeIn, player);
    }

    @Override
    public ItemStack transferStackInSlot(EntityPlayer player, int index) {
        if (this.isForbiddenSlot(index)) return ItemStack.EMPTY;
        Slot slot = index >= 0 && index < this.inventorySlots.size() ? this.inventorySlots.get(index) : null;
        if (slot == null || !slot.getHasStack()) return ItemStack.EMPTY;
        ItemStack stack = slot.getStack();
        ItemStack result = stack.copy();
        if (index < FOOD_SLOTS) {
            if (!this.mergeItemStack(stack, FOOD_SLOTS, this.inventorySlots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (!(stack.getItem() instanceof ItemFood)
                    || !this.mergeItemStack(stack, 0, FOOD_SLOTS, false)) {
                return ItemStack.EMPTY;
            }
        }
        if (stack.isEmpty()) slot.putStack(ItemStack.EMPTY);
        else slot.onSlotChanged();
        return result;
    }
}
