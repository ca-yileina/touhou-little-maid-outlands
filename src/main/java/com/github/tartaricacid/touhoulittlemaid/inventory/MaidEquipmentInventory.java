package com.github.tartaricacid.touhoulittlemaid.inventory;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.NonNullList;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;

/**
 * <b>女仆装备栏</b> —— 4 格护甲 + 主手 + 副手，共 6 格。
 *
 * <p>26.1 用两个 {@code ResourceHandler} 能力分区（{@code HAND_ITEM} /
 * {@code ARMOR_ITEM}），由 {@code MaidMainContainer#addMaidHandInv}
 * 与 {@code #addMaidArmorInv} 各加一批槽。1.12.2 的能力系统对实体支持不完整，
 * 这里用一个平坦的 {@link IInventory} 表达同样的六个位置。
 *
 * <p><b>索引顺序是刻意选的</b>：0..3 依次是头 / 胸 / 腿 / 脚，4 / 5 是主手 / 副手，
 * 对应上游 {@code MaidMainContainer} 的槽位表顺序。
 *
 * <p><b>不要用 {@link EntityEquipmentSlot#getIndex()} 做映射</b>——它返回的是
 * 「同 Type 内的序号」，不是全局槽位号。1.12.2 的枚举构造参数是
 * {@code (Type, index, slotIndex, name)}，{@code getIndex()} 取第 2 个：
 * <pre>
 *   MAINHAND.index=0  OFFHAND.index=1
 *   FEET.index=0      LEGS.index=1     CHEST.index=2    HEAD.index=3
 * </pre>
 * 也就是说 {@code FEET} 与 {@code MAINHAND} 的 index 都是 0，直接拿它当下标会把
 * 头盔读成靴子、把副手读成脚。类注释早期版本写过「正好等于 getIndex()」，
 * <b>那是错的</b>；这里保留 {@link #indexOf(EntityEquipmentSlot)} 的显式 switch
 * 就是为了让映射只在一处、且可以逐项核对。
 *
 * <p><b>为什么不直接放进 {@link MaidInventory}</b>：背包格数会随背包等级
 * 在 6 / 12 / 24 之间变化，而装备栏恒为 6 格。两者混在一个数组里，
 * 缩容时「哪几格是装备、哪几格是背包」要额外算偏移，换包逻辑一旦改错
 * 就会把玩家的剑当背包物品掉出去。分开两个对象后，换包只动背包，
 * 装备栏不参与 resize，边界天然清晰。
 */
public class MaidEquipmentInventory implements IInventory {

    /** NBT 键，与 {@link MaidInventory#NBT_KEY} 平级。 */
    public static final String NBT_KEY = "MaidEquipment";

    public static final int SLOT_HEAD = 0;
    public static final int SLOT_CHEST = 1;
    public static final int SLOT_LEGS = 2;
    public static final int SLOT_FEET = 3;
    public static final int SLOT_MAINHAND = 4;
    public static final int SLOT_OFFHAND = 5;
    public static final int SIZE = 6;

    private final NonNullList<ItemStack> stacks = NonNullList.withSize(SIZE, ItemStack.EMPTY);
    private Runnable listener = () -> { };
    private final EntityLivingBase owner;

    public MaidEquipmentInventory(EntityLivingBase owner) {
        this.owner = owner;
    }

    /** {@link EntityEquipmentSlot} → 本地索引。MAINHAND/OFFHAND 各自固定。 */
    public static int indexOf(EntityEquipmentSlot slot) {
        switch (slot) {
            case HEAD: return SLOT_HEAD;
            case CHEST: return SLOT_CHEST;
            case LEGS: return SLOT_LEGS;
            case FEET: return SLOT_FEET;
            case MAINHAND: return SLOT_MAINHAND;
            case OFFHAND: return SLOT_OFFHAND;
            default: return -1;
        }
    }

    /** 索引 → 槽位类型；主手/副手返回 {@code null}（没有护甲类型限制）。 */
    public static EntityEquipmentSlot armorSlotFor(int index) {
        switch (index) {
            case SLOT_HEAD: return EntityEquipmentSlot.HEAD;
            case SLOT_CHEST: return EntityEquipmentSlot.CHEST;
            case SLOT_LEGS: return EntityEquipmentSlot.LEGS;
            case SLOT_FEET: return EntityEquipmentSlot.FEET;
            default: return null;
        }
    }

    public void setListener(Runnable listener) {
        this.listener = listener == null ? () -> { } : listener;
    }

    @Override
    public int getSizeInventory() { return SIZE; }

    @Override
    public boolean isEmpty() {
        for (ItemStack stack : this.stacks) {
            if (!stack.isEmpty()) return false;
        }
        return true;
    }

    @Override
    public ItemStack getStackInSlot(int index) {
        return index >= 0 && index < SIZE ? this.stacks.get(index) : ItemStack.EMPTY;
    }

    @Override
    public ItemStack decrStackSize(int index, int count) {
        ItemStack stack = getStackInSlot(index);
        if (stack.isEmpty()) return ItemStack.EMPTY;
        ItemStack split = stack.splitStack(count);
        if (stack.isEmpty()) this.stacks.set(index, ItemStack.EMPTY);
        this.markDirty();
        return split;
    }

    @Override
    public ItemStack removeStackFromSlot(int index) {
        ItemStack stack = getStackInSlot(index);
        this.stacks.set(index, ItemStack.EMPTY);
        this.markDirty();
        return stack;
    }

    @Override
    public void setInventorySlotContents(int index, ItemStack stack) {
        if (index < 0 || index >= SIZE) return;
        this.stacks.set(index, stack == null ? ItemStack.EMPTY : stack);
        this.markDirty();
        fireEquipmentAchievements();
    }

    /** 装备类成就：任意盔甲（对齐上游 any_equipment）。
     *  上游的 all_netherite_equipment 依赖 1.16+ 的下界合金，1.12.2 无此材质，
     *  该成就保留 JSON 但不埋点（版本差异，不伪造达成路径）。 */
    private void fireEquipmentAchievements() {
        if (!(this.owner instanceof com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid maid)) return;
        if (maid.world == null || maid.world.isRemote) return;
        boolean anyArmor = false;
        for (int i = 0; i < 4; i++) {
            ItemStack s = this.stacks.get(i);
            if (!s.isEmpty() && s.getItem() instanceof ItemArmor) {
                anyArmor = true;
                break;
            }
        }
        if (anyArmor) {
            com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.triggerForOwner(
                    maid, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.ANY_EQUIPMENT);
        }
    }

    /** 护甲槽各限 1 件；主手 / 副手按物品自身的堆叠上限。 */
    @Override
    public int getInventoryStackLimit() { return 64; }

    @Override
    public void markDirty() { this.listener.run(); }

    @Override
    public boolean isUsableByPlayer(EntityPlayer player) { return true; }

    @Override
    public void openInventory(EntityPlayer player) { }

    @Override
    public void closeInventory(EntityPlayer player) { }

    @Override
    public boolean isItemValidForSlot(int index, ItemStack stack) {
        if (index < 0 || index >= SIZE || !MaidInventory.canStore(stack)) return false;
        EntityEquipmentSlot armor = armorSlotFor(index);
        if (armor == null) return true;
        if (stack.isEmpty()) return true;
        // backport.5 对齐上游：用 Forge 的 isValidArmor（支持第三方护甲实现），
        // 而不是只认 vanilla ItemArmor#armorType —— 后者会拒绝合法的模组护甲。
        return stack.getItem().isValidArmor(stack, armor, owner);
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
    public String getName() { return "container.touhou_little_maid.maid_equipment"; }

    @Override
    public boolean hasCustomName() { return false; }

    @Override
    public ITextComponent getDisplayName() {
        // 不在服务端碰 I18n（net.minecraft.client.* 会 NoClassDefFoundError）
        return new TextComponentTranslation(this.getName());
    }

    /**
     * 把装备栏里所有非空物品掉出去（女仆死亡时调用）。
     *
     * <p>1.12.2 的 {@code EntityLivingBase#dropEquipment} 只处理它自己的
     * equipment 数组，管不到这份独立存储；不手动掉落，玩家死了女仆
     * 身上的钻石剑会直接蒸发。
     */
    public void dropAll() {
        if (this.owner == null) return;
        for (int i = 0; i < SIZE; i++) {
            ItemStack stack = this.stacks.get(i);
            if (stack.isEmpty()) continue;
            this.owner.entityDropItem(stack.copy(), 0.0F);
            this.stacks.set(i, ItemStack.EMPTY);
        }
        this.markDirty();
    }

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
