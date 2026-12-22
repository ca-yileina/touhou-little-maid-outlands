package com.github.tartaricacid.touhoulittlemaid.block;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.NonNullList;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;

/**
 * <b>家具储物方块实体</b> —— 对齐 26.1 的
 * {@code ItemPicnicBasket}（野餐篮，手持右键开 {@code PicnicBasketContainer}）与
 * {@code BlockSnackCabinet}（零食柜，存储物品供女仆取食）。
 *
 * <p>1.12.2 没有 DataComponent 的 {@code ItemContainerContents}，因此把「容器」
 * 落在方块实体上：三个家具共用一个 TileEntity 类，容量由方块实例决定
 * （野餐篮 / 手办 9 格、零食柜 27 格），随存档持久化，破坏时全部掉落。
 *
 * <p><b>状态</b>：EQUIVALENT —— 存储/持久化/掉落语义对齐；DEGRADED 的是
 * 「手持物品即容器」与「女仆自动取食」这两条上游玩法，未在本轮移植。
 *
 * @upstream 26.1 blockentity/BlockEntitySnackCabinet + inventory/container/other/PicnicBasketContainer
 * @parity EQUIVALENT —— 容器改由 TileEntity 承载，容量与持久化语义一致
 */
public class TileEntityMaidStorage extends TileEntity implements IInventory {

    private static final String TAG_SIZE = "Size";
    private static final String TAG_ITEMS = "Items";
    private static final String TAG_ONLY_FOOD = "OnlyFood";

    private NonNullList<ItemStack> stacks = NonNullList.withSize(9, ItemStack.EMPTY);

    /** build174：野餐篮 / 零食柜只收食物；手办是通用兼容储物。 */
    private boolean acceptsOnlyFood;

    public TileEntityMaidStorage() { }

    public TileEntityMaidStorage(int size) {
        this(size, false);
    }

    public TileEntityMaidStorage(int size, boolean onlyFood) {
        this.stacks = NonNullList.withSize(Math.max(1, size), ItemStack.EMPTY);
        this.acceptsOnlyFood = onlyFood;
    }

    public int capacity() { return this.stacks.size(); }

    public boolean acceptsOnlyFood() { return this.acceptsOnlyFood; }

    @Override
    public int getSizeInventory() { return this.stacks.size(); }

    @Override
    public boolean isEmpty() {
        for (ItemStack s : this.stacks) if (!s.isEmpty()) return false;
        return true;
    }

    @Override
    public ItemStack getStackInSlot(int index) {
        return index >= 0 && index < this.stacks.size() ? this.stacks.get(index) : ItemStack.EMPTY;
    }

    @Override
    public ItemStack decrStackSize(int index, int count) {
        ItemStack stack = this.getStackInSlot(index);
        if (stack.isEmpty()) return ItemStack.EMPTY;
        ItemStack split = stack.splitStack(count);
        if (stack.isEmpty()) this.stacks.set(index, ItemStack.EMPTY);
        this.markDirty();
        return split;
    }

    @Override
    public ItemStack removeStackFromSlot(int index) {
        // build174：与 decrStackSize / setInventorySlotContents 保持一致的边界防护。
        // 旧版 getStackInSlot 越界返回 EMPTY，紧接的 stacks.set(index,...) 却无检查，
        // 外部 IInventory 访问传入越界槽位时抛 IndexOutOfBoundsException。
        if (index < 0 || index >= this.stacks.size()) return ItemStack.EMPTY;
        ItemStack stack = this.getStackInSlot(index);
        this.stacks.set(index, ItemStack.EMPTY);
        this.markDirty();
        return stack;
    }

    @Override
    public void setInventorySlotContents(int index, ItemStack stack) {
        if (index < 0 || index >= this.stacks.size()) return;
        this.stacks.set(index, stack == null ? ItemStack.EMPTY : stack);
        this.markDirty();
    }

    @Override
    public int getInventoryStackLimit() { return 64; }

    @Override
    public void markDirty() {
        super.markDirty();
        if (this.world != null && !this.world.isRemote) {
            this.world.notifyBlockUpdate(this.pos, this.world.getBlockState(this.pos),
                    this.world.getBlockState(this.pos), 3);
        }
    }

    @Override
    public boolean isUsableByPlayer(EntityPlayer player) {
        return this.world != null
                && this.world.getTileEntity(this.pos) == this
                && player.getDistanceSq(this.pos.getX() + 0.5D, this.pos.getY() + 0.5D,
                        this.pos.getZ() + 0.5D) <= 64.0D;
    }

    @Override
    public void openInventory(EntityPlayer player) { }

    @Override
    public void closeInventory(EntityPlayer player) { }

    @Override
    public boolean isItemValidForSlot(int index, ItemStack stack) {
        // build174：野餐篮只收食物，对齐 26.1 PicnicBasketItemHandler.isValid
        // （上游用 DataComponents.FOOD 判定；1.12.2 无该组件，用 ItemFood 等价）。
        // 手办 / 零食柜（acceptsOnlyFood=false）保持通用储物，兼容旧存档。
        // 注意：只拦"新放入"，不扫已有非法物品 —— 旧存档里存在的非食物不会被凭空清除。
        if (stack.isEmpty()) return true;
        return !this.acceptsOnlyFood || stack.getItem() instanceof net.minecraft.item.ItemFood;
    }

    @Override
    public int getField(int id) { return 0; }

    @Override
    public void setField(int id, int value) { }

    @Override
    public int getFieldCount() { return 0; }

    @Override
    public void clear() {
        for (int i = 0; i < this.stacks.size(); i++) this.stacks.set(i, ItemStack.EMPTY);
        this.markDirty();
    }

    @Override
    public String getName() { return "container.touhou_little_maid.storage"; }

    @Override
    public boolean hasCustomName() { return false; }

    @Override
    public ITextComponent getDisplayName() {
        return new TextComponentTranslation(this.getName());
    }

    // ------------------------------------------------------------------
    // NBT：容量也要存，否则读档后 27 格零食柜会被 9 格数组截断
    // ------------------------------------------------------------------

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound compound) {
        super.writeToNBT(compound);
        compound.setInteger(TAG_SIZE, this.stacks.size());
        compound.setBoolean(TAG_ONLY_FOOD, this.acceptsOnlyFood);
        NBTTagList list = new NBTTagList();
        for (int i = 0; i < this.stacks.size(); i++) {
            ItemStack stack = this.stacks.get(i);
            if (stack.isEmpty()) continue;
            NBTTagCompound tag = new NBTTagCompound();
            tag.setByte("Slot", (byte) i);
            stack.writeToNBT(tag);
            list.appendTag(tag);
        }
        compound.setTag(TAG_ITEMS, list);
        return compound;
    }

    @Override
    public void readFromNBT(NBTTagCompound compound) {
        super.readFromNBT(compound);
        int size = compound.hasKey(TAG_SIZE) ? compound.getInteger(TAG_SIZE) : 9;
        this.stacks = NonNullList.withSize(Math.max(1, Math.min(54, size)), ItemStack.EMPTY);
        // 旧存档无该键 → 默认 false（通用储物），避免误伤既有手办/野餐篮内容。
        this.acceptsOnlyFood = compound.hasKey(TAG_ONLY_FOOD)
                && compound.getBoolean(TAG_ONLY_FOOD);
        NBTTagList list = compound.getTagList(TAG_ITEMS,
                net.minecraftforge.common.util.Constants.NBT.TAG_COMPOUND);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound tag = list.getCompoundTagAt(i);
            int slot = tag.getByte("Slot") & 255;
            if (slot < this.stacks.size()) this.stacks.set(slot, new ItemStack(tag));
        }
    }

    /**
     * r37：野餐垫网格横向铺到 ±2.8 格、零食柜高 2 格，Outlands Forge 的
     * {@code RenderGlobal} 按 {@code getRenderBoundingBox()} 做视锥剔除且没有
     * {@code isGlobalRenderer} 调用方 —— 默认 1×1×1 盒会让远视角整块消失
     * （即用户反馈的「靠远了消失，靠近又正常」）。
     */
    @Override
    public net.minecraft.util.math.AxisAlignedBB getRenderBoundingBox() {
        return new net.minecraft.util.math.AxisAlignedBB(
                this.pos.getX() - 3.5D, this.pos.getY() - 0.5D, this.pos.getZ() - 3.5D,
                this.pos.getX() + 4.5D, this.pos.getY() + 3.0D, this.pos.getZ() + 4.5D);
    }

    /** 对齐上游家具 {@code shouldRenderOffScreen}：放宽距离剔除到 128 格。 */
    @Override
    public double getMaxRenderDistanceSquared() {
        return 128.0D * 128.0D;
    }
}
