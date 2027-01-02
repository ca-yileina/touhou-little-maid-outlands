package com.github.tartaricacid.touhoulittlemaid.entity;

import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.network.datasync.DataSerializers;
import net.minecraft.network.datasync.EntityDataManager;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EnumHand;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;
import net.minecraftforge.common.util.Constants;

import java.util.UUID;

/**
 * <b>女仆墓碑</b> —— 对齐 26.1 {@code entity/item/EntityTombstone}。
 *
 * <p>已驯服女仆死亡时在死亡位置生成。墓碑保存女仆死亡瞬间的物品（背包 / 装备 /
 * 饰品 / 背包本身 / 胶片，最多 256 组）与女仆显示名；不可推动、不可破坏、
 * 不受重力与闪电影响。只有主人本人（或手持 {@code owner_conversion_tool} 的
 * 管理员）才能右键取回：
 * <ul>
 *   <li>非潜行时先预检玩家背包能否装下全部物品，装不下则给出两条提示并拒绝；</li>
 *   <li>潜行右键跳过预检强制取出（装不下的掉在脚下）；</li>
 *   <li>非主人右键提示「不是你的」并显示 owner_conversion_tool 的名称。</li>
 * </ul>
 *
 * <p>1.12.2 与上游的差异：上游用 {@code ItemStacksResourceHandler(256)} 与
 * {@code ValueInput/Output}；这里用等价的 {@code ItemStack[256]} + 标准 NBT。
 */
public class EntityTombstone extends Entity {

    public static final int MAX_SLOTS = 256;

    private static final DataParameter<String> OWNER =
            EntityDataManager.createKey(EntityTombstone.class, DataSerializers.STRING);
    private static final DataParameter<ITextComponent> MAID_NAME =
            EntityDataManager.createKey(EntityTombstone.class, DataSerializers.TEXT_COMPONENT);

    private static final String OWNER_ID_TAG = "OwnerId";
    private static final String TOMBSTONE_ITEMS_TAG = "TombstoneItems";
    private static final String MAID_NAME_TAG = "MaidName";

    private final ItemStack[] items = new ItemStack[MAX_SLOTS];
    private UUID ownerId;

    public EntityTombstone(World worldIn) {
        super(worldIn);
        // 上游 sized(0.8, 1.2)
        this.setSize(0.8F, 1.2F);
        this.preventEntitySpawning = true;
    }

    public EntityTombstone(World worldIn, UUID ownerId, double x, double y, double z) {
        this(worldIn);
        this.ownerId = ownerId == null ? new UUID(0L, 0L) : ownerId;
        this.dataManager.set(OWNER, this.ownerId.toString());
        this.setPosition(x, y, z);
    }

    @Override
    protected void entityInit() {
        this.dataManager.register(OWNER, "");
        this.dataManager.register(MAID_NAME, new TextComponentString(""));
    }

    // ------------------------------------------------------------------
    // 所有者 / 女仆名
    // ------------------------------------------------------------------

    public UUID getOwnerId() {
        if (this.ownerId != null) {
            return this.ownerId;
        }
        String raw = this.dataManager.get(OWNER);
        if (raw == null || raw.isEmpty()) {
            return new UUID(0L, 0L);
        }
        try {
            this.ownerId = UUID.fromString(raw);
            return this.ownerId;
        } catch (IllegalArgumentException e) {
            return new UUID(0L, 0L);
        }
    }

    public ITextComponent getMaidName() {
        ITextComponent name = this.dataManager.get(MAID_NAME);
        return name == null ? new TextComponentString("") : name;
    }

    public void setMaidName(ITextComponent name) {
        if (name != null) {
            this.dataManager.set(MAID_NAME, name);
        }
    }

    /** 从世界移除时同步维护跨维墓碑档案：区块卸载写入、销毁/取空移除。 */
    @Override
    public void onRemovedFromWorld() {
        if (!this.world.isRemote) {
            com.github.tartaricacid.touhoulittlemaid.world.MaidWorldData data =
                    com.github.tartaricacid.touhoulittlemaid.world.MaidWorldData.get(
                            this.world.getMinecraftServer());
            UUID owner = getOwnerId();
            if (data != null && owner != null) {
                if (this.isDead) {
                    data.removeTomb(owner, this.getUniqueID());
                } else {
                    net.minecraft.util.math.BlockPos p = this.getPosition();
                    data.putTomb(owner, new com.github.tartaricacid.touhoulittlemaid.world.MaidWorldData.Record(
                            this.getUniqueID(), this.dimension, p.getX(), p.getY(), p.getZ(),
                            this.getMaidName().getUnformattedText(), System.currentTimeMillis()));
                }
            }
        }
        super.onRemovedFromWorld();
    }

    // ------------------------------------------------------------------
    // 物品存储（对应上游 ItemStacksResourceHandler(256)）
    // ------------------------------------------------------------------

    /** 放入一组物品；优先合并到同类未满的槽，其次占用空槽。返回是否完全放下。 */
    public boolean insertItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return true;
        }
        ItemStack remainder = stack.copy();
        int limit = Math.min(remainder.getMaxStackSize(), 64);
        // 先合并
        for (int i = 0; i < MAX_SLOTS && !remainder.isEmpty(); i++) {
            ItemStack cur = this.items[i];
            if (cur == null || cur.isEmpty()) {
                continue;
            }
            if (ItemStack.areItemsEqual(cur, remainder) && ItemStack.areItemStackTagsEqual(cur, remainder)) {
                int room = Math.min(limit, cur.getMaxStackSize()) - cur.getCount();
                if (room > 0) {
                    int move = Math.min(room, remainder.getCount());
                    cur.grow(move);
                    remainder.shrink(move);
                }
            }
        }
        // 再找空槽
        for (int i = 0; i < MAX_SLOTS && !remainder.isEmpty(); i++) {
            ItemStack cur = this.items[i];
            if (cur == null || cur.isEmpty()) {
                int move = Math.min(limit, remainder.getCount());
                ItemStack put = remainder.copy();
                put.setCount(move);
                this.items[i] = put;
                remainder.shrink(move);
            }
        }
        return remainder.isEmpty();
    }

    /** 导出全部物品（拷贝）。 */
    public java.util.List<ItemStack> getItems() {
        java.util.List<ItemStack> out = new java.util.ArrayList<>();
        for (ItemStack stack : this.items) {
            if (stack != null && !stack.isEmpty()) {
                out.add(stack.copy());
            }
        }
        return out;
    }

    public int getItemCount() {
        int n = 0;
        for (ItemStack stack : this.items) {
            if (stack != null && !stack.isEmpty()) {
                n += stack.getCount();
            }
        }
        return n;
    }

    // ------------------------------------------------------------------
    // 交互
    // ------------------------------------------------------------------

    @Override
    public boolean processInitialInteract(EntityPlayer player, EnumHand hand) {
        ItemStack itemInHand = player.getHeldItem(hand);
        // 只能主手触发（对齐上游 hand != MAIN_HAND 直接 PASS）
        if (hand != EnumHand.MAIN_HAND) {
            return super.processInitialInteract(player, hand);
        }
        UUID owner = this.getOwnerId();
        boolean isOwner = owner != null && owner.equals(player.getUniqueID());
        boolean hasConversionTool = !itemInHand.isEmpty()
                && itemInHand.getItem() == MaidItems.OWNER_CONVERSION_TOOL;
        if (isOwner || hasConversionTool) {
            java.util.List<ItemStack> stacks = this.getItems();
            // 第一步：预检查全部物品能否放入玩家背包（潜行强制取出跳过）
            if (!player.isSneaking()) {
                if (!canFitAll(player, stacks)) {
                    if (!this.world.isRemote) {
                        player.sendMessage(new TextComponentTranslation(
                                "message.touhou_little_maid.tombstone.player_inventory_full.1"));
                        player.sendMessage(new TextComponentTranslation(
                                "message.touhou_little_maid.tombstone.player_inventory_full.2"));
                    }
                    return true;
                }
            }
            if (!this.world.isRemote) {
                // 第二步：实际取出
                for (int i = 0; i < MAX_SLOTS; i++) {
                    ItemStack stack = this.items[i];
                    if (stack == null || stack.isEmpty()) {
                        continue;
                    }
                    this.items[i] = ItemStack.EMPTY;
                    if (!player.inventory.addItemStackToInventory(stack)) {
                        EntityItem drop = new EntityItem(this.world, this.posX, this.posY + 0.5D,
                                this.posZ, stack);
                        drop.setDefaultPickupDelay();
                        this.world.spawnEntity(drop);
                    }
                }
                this.world.playSound(null, this.posX, this.posY, this.posZ,
                        SoundEvents.ENTITY_ITEM_PICKUP, SoundCategory.PLAYERS, 0.6F, 1.0F);
                this.setDead();
            }
            return true;
        }
        // 非主人：提示不是你的 + 转换工具名称
        if (!this.world.isRemote) {
            player.sendMessage(new TextComponentTranslation(
                    "message.touhou_little_maid.tombstone.not_yours.1"));
            TextComponentTranslation line2 = new TextComponentTranslation(
                    "message.touhou_little_maid.tombstone.not_yours.2");
            line2.appendSibling(new ItemStack(MaidItems.OWNER_CONVERSION_TOOL).getTextComponent());
            player.sendMessage(line2);
        }
        return true;
    }

    /**
     * 预检：模拟把所有 stack 放入玩家背包（主背包 + 护甲槽），判断是否都装得下。
     * 与 {@code InventoryPlayer.addItemStackToInventory} 的合并顺序保持一致的保守估算。
     */
    private static boolean canFitAll(EntityPlayer player, java.util.List<ItemStack> stacks) {
        // 拷贝玩家主背包当前占用，模拟合并与空格
        int n = player.inventory.mainInventory.size();
        ItemStack[] sim = new ItemStack[n];
        for (int i = 0; i < n; i++) {
            sim[i] = player.inventory.mainInventory.get(i).copy();
        }
        int emptySlots = 0;
        for (ItemStack s : sim) {
            if (s == null || s.isEmpty()) {
                emptySlots++;
            }
        }
        for (ItemStack stack : stacks) {
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            ItemStack rem = stack.copy();
            int limit = Math.min(rem.getMaxStackSize(), 64);
            for (int i = 0; i < n && !rem.isEmpty(); i++) {
                ItemStack cur = sim[i];
                if (cur == null || cur.isEmpty()) continue;
                if (ItemStack.areItemsEqual(cur, rem) && ItemStack.areItemStackTagsEqual(cur, rem)) {
                    int room = Math.min(limit, cur.getMaxStackSize()) - cur.getCount();
                    if (room > 0) {
                        int move = Math.min(room, rem.getCount());
                        cur.grow(move);
                        rem.shrink(move);
                    }
                }
            }
            while (!rem.isEmpty() && emptySlots > 0) {
                int move = Math.min(limit, rem.getCount());
                for (int i = 0; i < n; i++) {
                    if (sim[i] == null || sim[i].isEmpty()) {
                        ItemStack put = rem.copy();
                        put.setCount(move);
                        sim[i] = put;
                        rem.shrink(move);
                        emptySlots--;
                        break;
                    }
                }
            }
            if (!rem.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------
    // 实体行为：不动、不坏、不推
    // ------------------------------------------------------------------

    @Override
    public void onUpdate() {
        super.onUpdate();
        if (!this.world.isRemote && this.posY < -64.0D) {
            // 上游 checkBelowWorld()
            this.setDead();
        }
    }

    @Override
    public void move(net.minecraft.entity.MoverType type, double x, double y, double z) {
        // 墓碑固定不动
    }

    @Override
    public void addVelocity(double x, double y, double z) {
        // 不被爆炸/实体推动
    }

    @Override
    public void applyEntityCollision(Entity entityIn) {
        // 不推挤其他实体
    }

    @Override
    public boolean canBePushed() {
        return false;
    }

    @Override
    public boolean canBeCollidedWith() {
        return !this.isDead;
    }

    @Override
    public boolean canBeAttackedWithItem() {
        return false;
    }

    @Override
    public boolean hitByEntity(Entity entityIn) {
        return true;
    }

    @Override
    public boolean attackEntityFrom(DamageSource source, float amount) {
        return false;
    }

    @Override
    public void onStruckByLightning(net.minecraft.entity.effect.EntityLightningBolt lightningBolt) {
        // 墓碑免疫闪电
    }

    @Override
    public boolean handleWaterMovement() {
        return false;
    }

    @Override
    public boolean isPushedByWater() {
        return false;
    }

    @Override
    public boolean isEntityInvulnerable(DamageSource source) {
        return true;
    }

    // ------------------------------------------------------------------
    // NBT
    // ------------------------------------------------------------------

    @Override
    protected void writeEntityToNBT(NBTTagCompound compound) {
        UUID owner = this.getOwnerId();
        compound.setString(OWNER_ID_TAG, owner == null ? new UUID(0L, 0L).toString() : owner.toString());
        NBTTagList list = new NBTTagList();
        for (int i = 0; i < MAX_SLOTS; i++) {
            ItemStack stack = this.items[i];
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            NBTTagCompound tag = new NBTTagCompound();
            tag.setByte("Slot", (byte) (i & 0x7F));
            tag.setInteger("SlotIndex", i);
            stack.writeToNBT(tag);
            list.appendTag(tag);
        }
        compound.setTag(TOMBSTONE_ITEMS_TAG, list);
        compound.setString(MAID_NAME_TAG,
                ITextComponent.Serializer.componentToJson(this.getMaidName()));
    }

    @Override
    protected void readEntityFromNBT(NBTTagCompound compound) {
        if (compound.hasKey(OWNER_ID_TAG, Constants.NBT.TAG_STRING)) {
            try {
                this.ownerId = UUID.fromString(compound.getString(OWNER_ID_TAG));
            } catch (IllegalArgumentException e) {
                this.ownerId = new UUID(0L, 0L);
            }
            this.dataManager.set(OWNER, this.ownerId.toString());
        }
        java.util.Arrays.fill(this.items, ItemStack.EMPTY);
        NBTTagList list = compound.getTagList(TOMBSTONE_ITEMS_TAG, Constants.NBT.TAG_COMPOUND);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound tag = list.getCompoundTagAt(i);
            int slot = tag.hasKey("SlotIndex") ? tag.getInteger("SlotIndex") & 0xFF
                    : tag.getByte("Slot") & 0xFF;
            if (slot >= 0 && slot < MAX_SLOTS) {
                this.items[slot] = new ItemStack(tag);
            }
        }
        if (compound.hasKey(MAID_NAME_TAG, Constants.NBT.TAG_STRING)) {
            try {
                ITextComponent name = ITextComponent.Serializer.jsonToComponent(
                        compound.getString(MAID_NAME_TAG));
                if (name != null) {
                    this.dataManager.set(MAID_NAME, name);
                }
            } catch (RuntimeException ignored) {
                // 损坏的名字标签不影响物品取回
            }
        }
    }

    @Override
    public AxisAlignedBB getRenderBoundingBox() {
        return super.getRenderBoundingBox().grow(0.5D);
    }
}
