package com.github.tartaricacid.touhoulittlemaid.inventory;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.NonNullList;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;

/**
 * <b>女仆背包</b> —— 1.12.2 {@link IInventory} 的最小实现。
 *
 * <p>26.1 用的是 {@code ItemStackHandler}（能力系统）+ {@code ResourceHandler}
 * 多分区（主手 / 副手 / 背包 / 饰品）。1.12.2 的能力系统对实体支持不完整，
 * 这里退回到 {@link IInventory}：一个平坦的格子数组，够拾取、够容器屏、
 * 够 NBT 存档。
 *
 * <p>容量<b>不固定</b>：基础 6 格对齐上游 {@code SmallBackpackContainer}
 * （{@code addBackpackInv} 里 {@code 6 + i}、{@code 143 + 18*i, 59}），
 * 中包 12 格、大包 24 格，由女仆身上的背包等级决定（{@link #resize(int)}）。
 * 上游靠不同 {@code ItemStackHandler} 实现换包，这里用一个可变长数组代替，
 * 好处是拾取/存档/容器三条路径共用同一份代码。
 */
public class MaidInventory implements IInventory {

    public static final String NBT_KEY = "MaidInventory";

    /** 基础容量（无背包 / 小背包）。 */
    public static final int SIZE = 6;

    private NonNullList<ItemStack> stacks;
    private Runnable listener = () -> { };

    public MaidInventory() {
        this(SIZE);
    }

    public MaidInventory(int size) {
        this.stacks = NonNullList.withSize(Math.max(1, size), ItemStack.EMPTY);
    }

    /**
     * 调整容量。扩容直接补空格；缩容时<b>超出部分必须掉落</b>，
     * 否则玩家换小背包会静默丢东西。
     *
     * @return 被挤出、需要调用方负责掉落的物品（可能为空列表）
     */
    public java.util.List<ItemStack> resize(int newSize) {
        int target = Math.max(1, newSize);
        if (target == this.stacks.size()) return java.util.List.of();

        var spilled = new java.util.ArrayList<ItemStack>();
        if (target < this.stacks.size()) {
            for (int i = target; i < this.stacks.size(); i++) {
                ItemStack stack = this.stacks.get(i);
                if (!stack.isEmpty()) spilled.add(stack);
            }
        }

        NonNullList<ItemStack> next = NonNullList.withSize(target, ItemStack.EMPTY);
        for (int i = 0; i < Math.min(target, this.stacks.size()); i++) {
            next.set(i, this.stacks.get(i));
        }
        this.stacks = next;
        this.markDirty();
        return spilled;
    }

    public int capacity() {
        return this.stacks.size();
    }

    /** 内容变化回调（实体用它标记 NBT 脏）。 */
    public void setListener(Runnable listener) {
        this.listener = listener == null ? () -> { } : listener;
    }

    @Override
    public int getSizeInventory() {
        return this.stacks.size();
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack stack : this.stacks) {
            if (!stack.isEmpty()) return false;
        }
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
        ItemStack stack = this.getStackInSlot(index);
        this.stacks.set(index, ItemStack.EMPTY);
        this.markDirty();
        return stack;
    }

    @Override
    public void setInventorySlotContents(int index, ItemStack stack) {
        if (index < 0 || index >= this.stacks.size()) return;
        // 质量门禁 P1（SpotBugs NP_NULL_ON_SOME_PATH）：先把 null 归一化到 EMPTY，
        // 后续统一用归一化后的 stack，否则传入 null 时第 2 行虽存了 EMPTY，
        // 这里的 stack.isEmpty() 仍会对原始 null 解引用而 NPE。
        ItemStack normalized = stack == null ? ItemStack.EMPTY : stack;
        this.stacks.set(index, normalized);
        if (!normalized.isEmpty() && normalized.getCount() > this.getInventoryStackLimit()) {
            normalized.setCount(this.getInventoryStackLimit());
        }
        this.markDirty();
    }

    @Override
    public int getInventoryStackLimit() {
        return 64;
    }

    @Override
    public void markDirty() {
        this.listener.run();
    }

    @Override
    public boolean isUsableByPlayer(EntityPlayer player) {
        return true;
    }

    @Override
    public void openInventory(EntityPlayer player) { }

    @Override
    public void closeInventory(EntityPlayer player) { }

    @Override
    public boolean isItemValidForSlot(int index, ItemStack stack) {
        return index >= 0 && index < stacks.size() && canStore(stack);
    }

    /**
     * 背包可收纳判定（backport.5 修复，对齐上游 canFitInsideContainerItems）：
     * 潜影盒、相片、装着女仆的智慧石板都不能塞进女仆背包——否则会出现
     * 「背包里套背包 / 女仆套女仆」的递归嵌套，读档和渲染都会出问题。
     * 这里用注册名/类型判断，零外部 Mod 依赖。
     */
    public static boolean canStore(ItemStack stack) {
        if (stack.isEmpty()) return false;
        net.minecraft.item.Item item = stack.getItem();
        if (net.minecraft.block.Block.getBlockFromItem(item) instanceof net.minecraft.block.BlockShulkerBox) return false;
        if (item instanceof com.github.tartaricacid.touhoulittlemaid.item.ItemPhoto) return false;
        return !(item instanceof com.github.tartaricacid.touhoulittlemaid.item.ItemSmartSlab slab
                && slab.type() == com.github.tartaricacid.touhoulittlemaid.item.ItemSmartSlab.Type.HAS_MAID);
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
    public String getName() {
        return "container.touhou_little_maid.maid_backpack";
    }

    @Override
    public boolean hasCustomName() { return false; }

    @Override
    public ITextComponent getDisplayName() {
        // 不能在这里调 I18n（net.minecraft.client.*，服务端会 NoClassDefFoundError），
        // 用 TextComponentTranslation 交给客户端语言表解析。
        return new TextComponentTranslation(this.getName());
    }

    // ------------------------------------------------------------------
    // 拾取：把掉落的物品塞进第一个能装下的格子
    // ------------------------------------------------------------------

    /**
     * 尝试吸收一整堆物品。返回<b>没装下</b>的剩余数量（0 表示全收）。
     * 先合并到同类已有堆，再找空格，顺序与 1.12.2 原版
     * {@code InventoryPlayer#addItemStackToInventory} 一致。
     */
    public int absorb(ItemStack incoming) {
        if (incoming.isEmpty()) return 0;
        // backport.5：不可收纳的物品（潜影盒/相片/装女仆的石板）整堆退回，
        // 让它们留在地上，而不是被吞进背包造成嵌套。
        if (!canStore(incoming)) return incoming.getCount();
        int remaining = incoming.getCount();

        // 1) 合并到同类未满堆
        for (int i = 0; i < this.stacks.size() && remaining > 0; i++) {
            ItemStack slot = this.stacks.get(i);
            if (slot.isEmpty() || !slot.isItemEqual(incoming) || !ItemStack.areItemStackTagsEqual(slot, incoming)) {
                continue;
            }
            int space = Math.min(this.getInventoryStackLimit(), slot.getMaxStackSize()) - slot.getCount();
            if (space <= 0) continue;
            int move = Math.min(space, remaining);
            slot.grow(move);
            remaining -= move;
        }

        // 2) 放进空格
        for (int i = 0; i < this.stacks.size() && remaining > 0; i++) {
            if (!this.stacks.get(i).isEmpty()) continue;
            int move = Math.min(incoming.getMaxStackSize(), remaining);
            ItemStack copy = incoming.copy();
            copy.setCount(move);
            this.stacks.set(i, copy);
            remaining -= move;
        }

        if (remaining != incoming.getCount()) this.markDirty();
        return remaining;
    }

    /**
     * 无副作用预检：整堆 incoming 能否被 {@link #absorb} 完全装下（返回 true 表示能）。
     *
     * <p>build218：采蜜等任务必须先确认「产出能全部入库」再清空蜂巢，否则已插入的
     * 物品会留在包内而源头未清，造成物品复制。旧代码误用 absorb() 做预检——它是真插入，
     * 装不下时部分已入包。本方法按与 absorb 相同的合并/空格顺序模拟，但不改 stacks、
     * 不 markDirty。
     */
    public boolean canFit(ItemStack incoming) {
        return incoming.isEmpty() || canFitCount(incoming, incoming.getCount());
    }

    /** 散落堆可部分拾取。预检一件即可，不复制物品，也不触发库存更新。 */
    public boolean canAcceptAny(ItemStack incoming) {
        return canFitCount(incoming, 1);
    }

    private boolean canFitCount(ItemStack incoming, int remaining) {
        if (!canStore(incoming)) return false;
        // 1) 合并到同类未满堆（只读）
        for (int i = 0; i < this.stacks.size() && remaining > 0; i++) {
            ItemStack slot = this.stacks.get(i);
            if (slot.isEmpty() || !slot.isItemEqual(incoming) || !ItemStack.areItemStackTagsEqual(slot, incoming)) {
                continue;
            }
            int space = Math.min(this.getInventoryStackLimit(), slot.getMaxStackSize()) - slot.getCount();
            if (space <= 0) continue;
            remaining -= Math.min(space, remaining);
        }
        // 2) 放进空格（只读）
        for (int i = 0; i < this.stacks.size() && remaining > 0; i++) {
            if (!this.stacks.get(i).isEmpty()) continue;
            remaining -= Math.min(incoming.getMaxStackSize(), remaining);
        }
        return remaining <= 0;
    }

    // ------------------------------------------------------------------
    // 物品取用：挤奶要空桶，喂动物要小麦，剪毛要剪刀
    // ------------------------------------------------------------------

    /** 找第一个装有该物品的格子，没有返回 -1。 */
    public int findSlot(net.minecraft.item.Item item) {
        for (int i = 0; i < this.stacks.size(); i++) {
            ItemStack stack = this.stacks.get(i);
            if (!stack.isEmpty() && stack.getItem() == item) return i;
        }
        return -1;
    }

    public boolean has(net.minecraft.item.Item item) {
        return this.findSlot(item) >= 0;
    }

    /** 消耗一个该物品；成功返回 true。 */
    public boolean consumeOne(net.minecraft.item.Item item) {
        int slot = this.findSlot(item);
        if (slot < 0) return false;
        ItemStack stack = this.stacks.get(slot);
        stack.shrink(1);
        if (stack.isEmpty()) this.stacks.set(slot, ItemStack.EMPTY);
        this.markDirty();
        return true;
    }

    /**
     * 消耗一个指定 metadata 的物品（如可可种子 = 棕色染料 DYE meta 3）；成功返回 true。
     * build219：可可用染料区分颜色，{@link #consumeOne(Item)} 会误消耗任意染料，
     * 因此补一个按 metadata 精确匹配的版本。
     */
    public boolean consumeOne(net.minecraft.item.Item item, int metadata) {
        for (int i = 0; i < this.stacks.size(); i++) {
            ItemStack stack = this.stacks.get(i);
            if (stack.isEmpty() || stack.getItem() != item || stack.getMetadata() != metadata) continue;
            stack.shrink(1);
            if (stack.isEmpty()) this.stacks.set(i, ItemStack.EMPTY);
            this.markDirty();
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------
    // NBT
    // ------------------------------------------------------------------

    public NBTTagList writeToNBT() {
        NBTTagList list = new NBTTagList();
        for (int i = 0; i < this.stacks.size(); i++) {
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
        for (int i = 0; i < this.stacks.size(); i++) this.stacks.set(i, ItemStack.EMPTY);
        if (list == null) return;
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound tag = list.getCompoundTagAt(i);
            int slot = tag.getByte("Slot") & 255;
            if (slot >= this.stacks.size()) continue;
            this.stacks.set(slot, new ItemStack(tag));
        }
    }
}
