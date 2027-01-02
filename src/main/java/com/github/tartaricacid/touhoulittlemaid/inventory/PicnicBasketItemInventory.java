package com.github.tartaricacid.touhoulittlemaid.inventory;

import com.github.tartaricacid.touhoulittlemaid.item.ItemPicnicBasket;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;
import net.minecraft.util.NonNullList;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;

/** 手持野餐篮的 9 格物品栏适配器：每次修改直接回写 ItemStack NBT。 */
public final class PicnicBasketItemInventory implements IInventory {

    private final EntityPlayer player;
    private final int slotIndex;
    private final NonNullList<ItemStack> stacks;

    public PicnicBasketItemInventory(EntityPlayer player, int slotIndex) {
        this.player = player;
        this.slotIndex = slotIndex;
        ItemStack basket = currentBasket();
        this.stacks = ItemPicnicBasket.getItems(basket);
    }

    private ItemStack currentBasket() {
        if (player == null || slotIndex < 0 || slotIndex >= player.inventory.getSizeInventory()) {
            return ItemStack.EMPTY;
        }
        return player.inventory.getStackInSlot(slotIndex);
    }

    public void syncBack() {
        ItemStack basket = currentBasket();
        if (basket.getItem() instanceof ItemPicnicBasket) {
            ItemPicnicBasket.setItems(basket, stacks);
            player.inventory.setInventorySlotContents(slotIndex, basket);
        }
    }

    @Override public int getSizeInventory() { return stacks.size(); }

    @Override public boolean isEmpty() {
        for (ItemStack s : stacks) if (!s.isEmpty()) return false;
        return true;
    }

    @Override public ItemStack getStackInSlot(int index) {
        return index >= 0 && index < stacks.size() ? stacks.get(index) : ItemStack.EMPTY;
    }

    @Override public ItemStack decrStackSize(int index, int count) {
        ItemStack out = getStackInSlot(index);
        if (out.isEmpty()) return ItemStack.EMPTY;
        ItemStack split = out.splitStack(count);
        if (out.isEmpty()) stacks.set(index, ItemStack.EMPTY);
        syncBack();
        return split;
    }

    @Override public ItemStack removeStackFromSlot(int index) {
        ItemStack out = getStackInSlot(index);
        stacks.set(index, ItemStack.EMPTY);
        syncBack();
        return out;
    }

    @Override public void setInventorySlotContents(int index, ItemStack stack) {
        if (index < 0 || index >= stacks.size()) return;
        if (stack != null && !stack.isEmpty() && !isItemValidForSlot(index, stack)) return;
        stacks.set(index, stack == null || stack.isEmpty() ? ItemStack.EMPTY : stack.copy());
        syncBack();
    }

    @Override public int getInventoryStackLimit() { return 64; }

    @Override public void markDirty() { syncBack(); }

    @Override public boolean isUsableByPlayer(EntityPlayer p) {
        ItemStack basket = currentBasket();
        return p != null && basket.getItem() instanceof ItemPicnicBasket
                && p.getDistanceSq(player.posX, player.posY, player.posZ) < 64.0D;
    }

    @Override public void openInventory(EntityPlayer player) { }
    @Override public void closeInventory(EntityPlayer player) { syncBack(); }

    @Override public boolean isItemValidForSlot(int index, ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() instanceof ItemFood;
    }

    @Override public int getField(int id) { return 0; }
    @Override public void setField(int id, int value) { }
    @Override public int getFieldCount() { return 0; }

    @Override public void clear() {
        for (int i = 0; i < stacks.size(); i++) stacks.set(i, ItemStack.EMPTY);
        syncBack();
    }

    @Override public String getName() { return "container.touhou_little_maid.picnic_mat"; }
    @Override public boolean hasCustomName() { return false; }
    @Override public ITextComponent getDisplayName() { return new TextComponentTranslation(getName()); }
}
