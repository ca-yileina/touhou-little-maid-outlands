package com.github.tartaricacid.touhoulittlemaid.inventory;

import com.github.tartaricacid.touhoulittlemaid.item.bauble.BaubleManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.NonNullList;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;

/**
 * <b>女仆饰品栏</b> —— 对齐 26.1 {@code inventory/handler/BaubleItemHandler}
 * + {@code inventory/container/backpack/BaubleContainer}。
 *
 * <p>上游饰品栏是 5×6 = 30 格，按好感度等级解锁 10 / 20 / 30 格；
 * {@code isValid} 只接受 {@code BaubleManager.getBauble(stack) != null} 的物品。
 * 1.12.2 侧格数<b>与上游同为 {@value #SIZE} 格</b>（v79 从 6 格扩到 30 格，
 * 对齐 {@code BaubleContainer.addBackpackInv} 的 5 列 × 6 行）。
 * 好感度分级解锁由 {@link ContainerMaidBauble} 按等级只添加 2/4/6 行槽位实现，
 * 本 inventory 始终保留全部 {@value #SIZE} 格（含锁定行）以持久化物品，升级后自动可见；
 * <b>白名单完全一致</b>：非饰品放不进来，避免「背包里塞个护符就免疫」。
 *
 * <p><b>为什么单独一份 IInventory 而不复用 MaidInventory</b>：饰品要按「受击 / 死亡 /
 * 每 tick」三类事件被 {@link BaubleManager} 遍历，混进可变长背包会让事件分发和
 * 换包缩容互相干扰。独立数组 + 独立 NBT 键最不容易出错。
 *
 * <p><b>状态</b>：EQUIVALENT —— 格数、白名单、持久化、事件分发、好感度分级解锁均对齐。
 *
 * @upstream 26.1 inventory/handler/BaubleItemHandler
 * @parity EQUIVALENT —— 30 格（5×6）与上游一致，分级解锁在 Container 层实现
 */
public class MaidBaubleInventory implements IInventory {

    public static final String NBT_KEY = "MaidBaubles";

    /**
     * 饰品栏格数：5 列 × 6 行 = 30，与上游 {@code BaubleContainer} 的
     * {@code addSlot(..., 152 + 18 * x, 45 + 18 * y)} 完全同尺寸。
     *
     * <p>从 v78 的 6 格扩到 30 格是<b>向后兼容</b>的：NBT 以 {@code Slot} 索引
     * 存盘，旧存档的 0..5 号仍落在同一位置，多出来的 6..29 号读出来就是空。
     */
    public static final int SIZE = 30;

    private final NonNullList<ItemStack> stacks =
            NonNullList.withSize(SIZE, ItemStack.EMPTY);
    private Runnable listener = () -> { };

    public void setListener(Runnable listener) {
        this.listener = listener == null ? () -> { } : listener;
    }

    @Override
    public int getSizeInventory() { return SIZE; }

    @Override
    public boolean isEmpty() {
        for (ItemStack s : this.stacks) if (!s.isEmpty()) return false;
        return true;
    }

    @Override
    public ItemStack getStackInSlot(int index) {
        return index >= 0 && index < SIZE ? this.stacks.get(index) : ItemStack.EMPTY;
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
        ItemStack stack = this.getStackInSlot(index);
        this.stacks.set(index, ItemStack.EMPTY);
        this.markDirty();
        return stack;
    }

    @Override
    public void setInventorySlotContents(int index, ItemStack stack) {
        if (index < 0 || index >= SIZE) return;
        this.stacks.set(index, stack == null ? ItemStack.EMPTY : stack);
        this.markDirty();
    }

    /** 堆叠恒为 1：饰品不可堆叠，与上游 {@code stacksTo(1)} 一致。 */
    @Override
    public int getInventoryStackLimit() { return 1; }

    @Override
    public void markDirty() { this.listener.run(); }

    @Override
    public boolean isUsableByPlayer(EntityPlayer player) { return true; }

    @Override
    public void openInventory(EntityPlayer player) { }

    @Override
    public void closeInventory(EntityPlayer player) { }

    /**
     * 白名单：只有 {@link BaubleManager} 认可的物品能进饰品栏。
     * 对应上游 {@code BaubleItemHandler#isValid}。
     */
    @Override
    public boolean isItemValidForSlot(int index, ItemStack stack) {
        return BaubleManager.isBauble(stack);
    }

    @Override
    public int getField(int id) { return 0; }

    @Override
    public void setField(int id, int value) { }

    @Override
    public int getFieldCount() { return 0; }

    @Override
    public void clear() {
        for (int i = 0; i < SIZE; i++) this.stacks.set(i, ItemStack.EMPTY);
        this.markDirty();
    }

    @Override
    public String getName() { return "container.touhou_little_maid.maid_bauble"; }

    @Override
    public boolean hasCustomName() { return false; }

    @Override
    public ITextComponent getDisplayName() {
        // 服务端不能碰 I18n，交给客户端语言表解析
        return new TextComponentTranslation(this.getName());
    }

    // ------------------------------------------------------------------
    // 事件分发支持
    // ------------------------------------------------------------------

    /** 供 BaubleManager 逐格遍历；返回的 ItemStack 是原对象，扣耐久会直接生效。 */
    public NonNullList<ItemStack> stacks() { return this.stacks; }

    /**
     * 消耗 1 点耐久；耐久耗尽则清空该格。返回是否真的扣了。
     *
     * <p>这里<b>不</b>调 {@code ItemStack#damageItem(int, EntityLivingBase)}：
     * 1.12.2 的实现内部会解引用 {@code entityIn.getRNG()}，而我们想在
     * 「受击回调」里无实体依赖地结算；且上游 {@code hurtAndBreak} 的语义就是
     * 扣 1 点耐久 + 破损移除，手写等价、更不容易踩空指针。
     */
    public boolean damage(ItemStack stack) {
        if (!stack.isItemStackDamageable()) return false;
        stack.setItemDamage(stack.getItemDamage() + 1);
        if (stack.getItemDamage() >= stack.getMaxDamage()) {
            clearSlotOf(stack);
        }
        this.markDirty();
        return true;
    }

    private void clearSlotOf(ItemStack stack) {
        for (int i = 0; i < SIZE; i++) {
            if (this.stacks.get(i) == stack) {
                this.stacks.set(i, ItemStack.EMPTY);
                return;
            }
        }
    }

    /** 消耗 1 个不可损坏物品（不死图腾语义），返回 true 表示已消耗。 */
    public boolean shrinkOne(ItemStack stack) {
        stack.shrink(1);
        if (stack.isEmpty()) clearSlotOf(stack);
        this.markDirty();
        return true;
    }

    // ------------------------------------------------------------------
    // NBT
    // ------------------------------------------------------------------

    public NBTTagList writeToNBT() {
        NBTTagList list = new NBTTagList();
        for (int i = 0; i < SIZE; i++) {
            ItemStack stack = this.stacks.get(i);
            if (stack.isEmpty()) continue;
            NBTTagCompound tag = new NBTTagCompound();
            tag.setByte("Slot", (byte) i);
            stack.writeToNBT(tag);
            list.appendTag(tag);
        }
        return list;
    }

    public void readFromNBT(NBTTagList list) {
        for (int i = 0; i < SIZE; i++) this.stacks.set(i, ItemStack.EMPTY);
        if (list == null) return;
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound tag = list.getCompoundTagAt(i);
            int slot = tag.getByte("Slot") & 255;
            if (slot >= SIZE) continue;
            this.stacks.set(slot, new ItemStack(tag));
        }
    }
}
