package com.github.tartaricacid.touhoulittlemaid.block;

import com.github.tartaricacid.touhoulittlemaid.playbook.PicnicSeatPolicy;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.NonNullList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;

import java.util.UUID;

/**
 * 5×5 野餐垫的方块实体。25 格共享同一 {@code centerPos}，物品栏与 4 个座位
 * UUID 只读写中心格 TE；侧格持有一份空物品列表以便安全容错，不参与渲染与交互。
 */
public class TileEntityPicnicMat extends TileEntity implements IInventory {

    private static final String TAG_CENTER = "CenterPos";
    private static final String TAG_SEATS = "SeatUUIDs";

    private NonNullList<ItemStack> stacks = PicnicMatNbt.createStacks();
    private BlockPos centerPos = BlockPos.ORIGIN;
    private final UUID[] seatIds = new UUID[PicnicSeatPolicy.SEAT_COUNT];
    private int acceptedSlotMask = 511;

    public TileEntityPicnicMat() {
    }

    public BlockPos getCenterPos() {
        return centerPos == null ? this.pos : centerPos;
    }

    public void setCenterPos(BlockPos centerPos) {
        this.centerPos = centerPos;
        this.markDirty();
    }

    public UUID[] getSeatIds() {
        return seatIds;
    }

    public void setSeatId(int index, UUID uuid) {
        if (index >= 0 && index < seatIds.length) {
            seatIds[index] = uuid;
            markDirtyAndSync();
        }
    }

    public void clearDeadSeats() {
        if (world == null || world.isRemote) return;
        boolean changed = false;
        for (int i = 0; i < seatIds.length; i++) {
            UUID uuid = seatIds[i];
            if (uuid == null) continue;
            Entity entity = findEntity(uuid);
            if (entity == null || entity.isDead) {
                seatIds[i] = null;
                changed = true;
            }
        }
        if (changed) markDirtyAndSync();
    }

    private Entity findEntity(UUID uuid) {
        for (Entity entity : world.loadedEntityList) {
            if (uuid.equals(entity.getUniqueID())) return entity;
        }
        return null;
    }

    /** 找一个当前未被占用的座位索引并直接写入玩家可见的座位标记。 */
    public int claimSeat(int preferred) {
        clearDeadSeats();
        if (preferred >= 0 && preferred < seatIds.length && seatIds[preferred] == null) {
            return preferred;
        }
        for (int i = 0; i < seatIds.length; i++) {
            if (seatIds[i] == null) return i;
        }
        return -1;
    }

    public void releaseSeatByEntity(UUID entityUuid) {
        if (entityUuid == null) return;
        boolean changed = false;
        for (int i = 0; i < seatIds.length; i++) {
            if (entityUuid.equals(seatIds[i])) {
                seatIds[i] = null;
                changed = true;
            }
        }
        if (changed) markDirtyAndSync();
    }

    public NonNullList<ItemStack> getStacks() {
        return stacks;
    }

    public void setStacks(NonNullList<ItemStack> newStacks) {
        this.stacks = PicnicMatNbt.createStacks();
        for (int i = 0; i < Math.min(9, newStacks.size()); i++) {
            this.stacks.set(i, newStacks.get(i).isEmpty() ? ItemStack.EMPTY : newStacks.get(i).copy());
        }
        markDirtyAndSync();
    }

    public boolean hasFood() {
        for (ItemStack s : stacks) {
            if (!s.isEmpty() && isItemValidForSlot(0, s)) return true;
        }
        return false;
    }

    public void markDirtyAndSync() {
        markDirty();
        if (world != null && !world.isRemote) {
            world.notifyBlockUpdate(pos, world.getBlockState(pos), world.getBlockState(pos), 3);
        }
    }

    @Override public int getSizeInventory() { return stacks.size(); }

    @Override
    public boolean isEmpty() {
        for (ItemStack s : stacks) if (!s.isEmpty()) return false;
        return true;
    }

    @Override public ItemStack getStackInSlot(int index) {
        return index >= 0 && index < stacks.size() ? stacks.get(index) : ItemStack.EMPTY;
    }

    @Override public ItemStack decrStackSize(int index, int count) {
        if (index < 0 || index >= stacks.size()) return ItemStack.EMPTY;
        ItemStack s = stacks.get(index);
        if (s.isEmpty()) return ItemStack.EMPTY;
        ItemStack split = s.splitStack(count);
        if (s.isEmpty()) stacks.set(index, ItemStack.EMPTY);
        markDirtyAndSync();
        return split;
    }

    @Override public ItemStack removeStackFromSlot(int index) {
        if (index < 0 || index >= stacks.size()) return ItemStack.EMPTY;
        ItemStack s = stacks.get(index);
        stacks.set(index, ItemStack.EMPTY);
        markDirtyAndSync();
        return s;
    }

    @Override public void setInventorySlotContents(int index, ItemStack stack) {
        if (index < 0 || index >= stacks.size()) return;
        ItemStack clean = stack == null ? ItemStack.EMPTY : stack.copy();
        if (!clean.isEmpty() && clean.getCount() > getInventoryStackLimit()) {
            clean.setCount(getInventoryStackLimit());
        }
        if (!clean.isEmpty() && !isItemValidForSlot(index, clean)) return;
        stacks.set(index, clean);
        markDirtyAndSync();
    }

    @Override public int getInventoryStackLimit() { return 64; }

    @Override public void markDirty() { super.markDirty(); }

    @Override public boolean isUsableByPlayer(EntityPlayer player) {
        BlockPos center = getCenterPos();
        return world != null && center != null
                && world.getTileEntity(center) instanceof TileEntityPicnicMat
                && player.getDistanceSq(center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5) <= 64.0D;
    }

    @Override public void openInventory(EntityPlayer player) { }
    @Override public void closeInventory(EntityPlayer player) { }

    @Override public boolean isItemValidForSlot(int index, ItemStack stack) {
        return stack == null || stack.isEmpty() || stack.getItem() instanceof net.minecraft.item.ItemFood;
    }

    @Override public int getField(int id) { return 0; }
    @Override public void setField(int id, int value) { }
    @Override public int getFieldCount() { return 0; }

    @Override public void clear() {
        for (int i = 0; i < stacks.size(); i++) stacks.set(i, ItemStack.EMPTY);
        markDirtyAndSync();
    }

    @Override public String getName() { return "container.touhou_little_maid.picnic_mat"; }
    @Override public boolean hasCustomName() { return false; }
    @Override public ITextComponent getDisplayName() { return new TextComponentTranslation(getName()); }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound compound) {
        super.writeToNBT(compound);
        compound.setTag(PicnicMatNbt.TAG_ITEMS, PicnicMatNbt.writeList(stacks));
        BlockPos cp = getCenterPos();
        compound.setIntArray(TAG_CENTER, new int[]{cp.getX(), cp.getY(), cp.getZ()});
        NBTTagCompound seats = new NBTTagCompound();
        for (int i = 0; i < seatIds.length; i++) {
            if (seatIds[i] != null) seats.setString("S" + i, seatIds[i].toString());
        }
        compound.setTag(TAG_SEATS, seats);
        return compound;
    }

    @Override
    public void readFromNBT(NBTTagCompound compound) {
        super.readFromNBT(compound);
        stacks = PicnicMatNbt.readList(compound);
        if (compound.hasKey(TAG_CENTER, net.minecraftforge.common.util.Constants.NBT.TAG_INT_ARRAY)) {
            int[] arr = compound.getIntArray(TAG_CENTER);
            if (arr.length == 3) centerPos = new BlockPos(arr[0], arr[1], arr[2]);
        } else if (centerPos == null) {
            centerPos = pos;
        }
        NBTTagCompound seats = compound.getCompoundTag(TAG_SEATS);
        for (int i = 0; i < seatIds.length; i++) {
            String raw = seats.getString("S" + i);
            try {
                seatIds[i] = raw == null || raw.isEmpty() ? null : UUID.fromString(raw);
            } catch (IllegalArgumentException e) {
                seatIds[i] = null;
            }
        }
    }

    @Override public NBTTagCompound getUpdateTag() { return writeToNBT(new NBTTagCompound()); }
    @Override public SPacketUpdateTileEntity getUpdatePacket() {
        return new SPacketUpdateTileEntity(pos, 1, getUpdateTag());
    }
    @Override public void onDataPacket(NetworkManager net, SPacketUpdateTileEntity pkt) {
        readFromNBT(pkt.getNbtCompound());
    }

    @Override
    public net.minecraft.util.math.AxisAlignedBB getRenderBoundingBox() {
        BlockPos cp = getCenterPos();
        return new net.minecraft.util.math.AxisAlignedBB(
                cp.getX() - 3.0D, cp.getY() - 0.5D, cp.getZ() - 3.0D,
                cp.getX() + 4.0D, cp.getY() + 2.0D, cp.getZ() + 4.0D);
    }

    @Override public double getMaxRenderDistanceSquared() { return 128.0D * 128.0D; }
}
