package com.github.tartaricacid.touhoulittlemaid.block;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.NonNullList;
import net.minecraftforge.common.util.Constants;

/** 野餐篮物品与野餐垫中心 TE 共用的 9 格食物 NBT 读写（只写非空格）。 */
public final class PicnicMatNbt {

    public static final String TAG_SIZE = "Size";
    public static final String TAG_ITEMS = "Items";

    private PicnicMatNbt() {
    }

    public static NonNullList<ItemStack> createStacks() {
        return NonNullList.withSize(9, ItemStack.EMPTY);
    }

    public static NBTTagList writeList(NonNullList<ItemStack> stacks) {
        NBTTagList list = new NBTTagList();
        for (int i = 0; i < stacks.size(); i++) {
            ItemStack stack = stacks.get(i);
            if (stack.isEmpty()) continue;
            NBTTagCompound tag = new NBTTagCompound();
            tag.setByte("Slot", (byte) i);
            stack.writeToNBT(tag);
            list.appendTag(tag);
        }
        return list;
    }

    public static NonNullList<ItemStack> readList(NBTTagCompound compound) {
        NonNullList<ItemStack> stacks = createStacks();
        if (compound == null || !compound.hasKey(TAG_ITEMS, Constants.NBT.TAG_LIST)) {
            return stacks;
        }
        NBTTagList list = compound.getTagList(TAG_ITEMS, Constants.NBT.TAG_COMPOUND);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound tag = list.getCompoundTagAt(i);
            int slot = tag.getByte("Slot") & 255;
            if (slot < stacks.size()) {
                stacks.set(slot, new ItemStack(tag));
            }
        }
        return stacks;
    }
}
