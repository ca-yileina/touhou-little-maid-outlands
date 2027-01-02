package com.github.tartaricacid.touhoulittlemaid.inventory;

import com.github.tartaricacid.touhoulittlemaid.item.ItemWirelessIO;
import com.github.tartaricacid.touhoulittlemaid.network.WirelessIOSyncPacket;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.ClickType;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

/**
 * <b>无线 IO 配置容器</b> —— 只承载玩家 36 格背包槽（过滤 9 格由 {@code GuiWirelessIO}
 * 以幽灵槽形式绘制和点击），避免把过滤标记当成真实物品复制或吞掉。
 */
public class ContainerWirelessIO extends Container {

    private final EntityPlayer player;

    public ContainerWirelessIO(EntityPlayer player) {
        this.player = player;
        InventoryPlayer inv = player.inventory;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlotToContainer(new Slot(inv, col + row * 9 + 9, 8 + col * 18, 84 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlotToContainer(new Slot(inv, col, 8 + col * 18, 142));
        }
    }

    @Override
    public boolean canInteractWith(EntityPlayer playerIn) {
        return playerIn != null && this.player != null
                && playerIn.getUniqueID().equals(this.player.getUniqueID())
                && playerIn.getHeldItemMainhand().getItem() instanceof ItemWirelessIO;
    }

    @Override
    public ItemStack slotClick(int slotId, int dragType, ClickType clickTypeIn, EntityPlayer player) {
        if (clickTypeIn == ClickType.SWAP) return ItemStack.EMPTY;
        // 禁止把正在配置的无线 IO 本身从主手槽挪走
        if (slotId == 27 + player.inventory.currentItem && clickTypeIn != ClickType.QUICK_MOVE) {
            return ItemStack.EMPTY;
        }
        return super.slotClick(slotId, dragType, clickTypeIn, player);
    }

    @Override
    public ItemStack transferStackInSlot(EntityPlayer playerIn, int index) {
        Slot slot = index >= 0 && index < this.inventorySlots.size() ? this.inventorySlots.get(index) : null;
        if (slot == null || !slot.getHasStack()) return ItemStack.EMPTY;
        if (index == 27 + playerIn.inventory.currentItem) return ItemStack.EMPTY;
        ItemStack held = playerIn.getHeldItemMainhand();
        if (!(held.getItem() instanceof ItemWirelessIO)) return ItemStack.EMPTY;
        if (ItemWirelessIO.addFilterSlot(held, slot.getStack())
                && playerIn instanceof EntityPlayerMP mp) {
            WirelessIOSyncPacket.send(mp, held);
        }
        return ItemStack.EMPTY;
    }
}
