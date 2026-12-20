package com.github.tartaricacid.touhoulittlemaid.inventory;

import com.github.tartaricacid.touhoulittlemaid.block.TileEntityMaidStorage;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

/**
 * <b>家具储物容器</b> —— 对齐 26.1 {@code PicnicBasketContainer} /
 * {@code SnackCabinetContainer} 的槽位布局（原版箱子式 9 列）。
 *
 * <p>三个家具共用这个类，行数由 TileEntity 容量决定（9 格 1 行 / 27 格 3 行），
 * 玩家 36 格照原版 {@code ContainerChest} 的偏移公式排布。
 *
 * @upstream 26.1 inventory/container/other/PicnicBasketContainer
 * @parity EQUIVALENT —— 槽位映射语义一致
 */
public class ContainerMaidStorage extends Container {

    private final TileEntityMaidStorage storage;
    private final int storageSlots;

    public ContainerMaidStorage(InventoryPlayer playerInventory, TileEntityMaidStorage storage) {
        this.storage = storage;
        this.storageSlots = storage.getSizeInventory();
        int rows = Math.max(1, this.storageSlots / 9);

        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < 9; col++) {
                int index = col + row * 9;
                if (index >= this.storageSlots) break;
                this.addSlotToContainer(new Slot(storage, index, 8 + col * 18, 18 + row * 18));
            }
        }

        // 原版 ContainerChest 的玩家背包偏移：i = (rows - 4) * 18
        int offset = (rows - 4) * 18;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlotToContainer(new Slot(playerInventory,
                        col + row * 9 + 9, 8 + col * 18, 103 + row * 18 + offset));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlotToContainer(new Slot(playerInventory,
                    col, 8 + col * 18, 161 + offset));
        }
    }

    public int storageSlots() { return this.storageSlots; }

    public int rows() { return Math.max(1, this.storageSlots / 9); }

    @Override
    public boolean canInteractWith(EntityPlayer player) {
        return this.storage.isUsableByPlayer(player);
    }

    @Override
    public ItemStack transferStackInSlot(EntityPlayer player, int index) {
        ItemStack result = ItemStack.EMPTY;
        Slot slot = this.inventorySlots.get(index);
        if (slot == null || !slot.getHasStack()) return result;

        ItemStack stack = slot.getStack();
        result = stack.copy();
        if (index < this.storageSlots) {
            if (!this.mergeItemStack(stack, this.storageSlots, this.inventorySlots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (!this.mergeItemStack(stack, 0, this.storageSlots, false)) {
            return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) slot.putStack(ItemStack.EMPTY);
        else slot.onSlotChanged();
        return result;
    }
}
