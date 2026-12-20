package com.github.tartaricacid.touhoulittlemaid.compat;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.TextComponentTranslation;

/**
 * 拔刀剑（SlashBlade）识别与鞘位置调整（build214）。
 *
 * <p>纯 RegistryName 判定，不 import 任何 SlashBlade 类，零硬依赖。
 * 鞘的 NBT 偏移由 {@link #adjustSheaths} 用木棍 + 潜行右键写入，供
 * SlashBladeModelRenderer 在渲染时读取。
 */
public final class SlashBladeCompat {
    private SlashBladeCompat() {}

    public static boolean isBlade(ItemStack stack) {
        if (stack.isEmpty()) return false;
        ResourceLocation id = stack.getItem().getRegistryName();
        return id != null && "flammpfeil.slashblade".equals(id.getNamespace())
                && id.getPath().startsWith("slashblade");
    }

    /** 潜行持木棍右键女仆时，调整其主/副手拔刀剑的鞘偏移 NBT。 */
    public static boolean adjustSheaths(EntityMaid maid, EntityPlayer owner, ItemStack stick) {
        if (stick.getItem() != Items.STICK || !owner.isSneaking()) return false;
        boolean main = adjust(maid.getHeldItemMainhand());
        boolean off = adjust(maid.getHeldItemOffhand());
        if (!main && !off) return false;
        stick.shrink(1);
        maid.getMaidEquipment().markDirty();
        owner.sendMessage(new TextComponentTranslation("message.touhou_little_maid.slashblade.position"));
        return true;
    }

    private static boolean adjust(ItemStack stack) {
        if (!isBlade(stack)) return false;
        NBTTagCompound tag = stack.getTagCompound();
        if (tag == null) {
            tag = new NBTTagCompound();
            stack.setTagCompound(tag);
        }
        tag.setFloat("adjustX", -1.5F);
        tag.setFloat("adjustY", -5.5F);
        tag.setFloat("adjustZ", 2.5F);
        return true;
    }
}
