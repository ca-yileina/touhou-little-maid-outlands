package com.github.tartaricacid.touhoulittlemaid.block;

import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;

import javax.annotation.Nullable;

/**
 * <b>地灵龛（神龛）方块实体</b> —— 对齐 26.1 {@code BlockEntityShrine} +
 * {@code ShrineItemHandler}。
 *
 * <p>上游只用一个单格物品处理器，且 {@code isValid} 恒为
 * {@code resource.is(InitItems.FILM.get())} —— <b>神龛里只能放胶片</b>。
 * 1.12.2 没有 Neoforge 的 transfer handler，这里用单个 {@link ItemStack}
 * 加同样的白名单判定等价实现。
 *
 * <p>胶片必须随存档持久化，且方块被破坏时要掉出来（上游 {@code getDrops}
 * 会把 storageItem 追加进掉落表，本项目改在 {@code BlockMaidShrine#breakBlock}
 * 里直接 spawn，语义一致、更不容易漏）。
 */
public class TileEntityMaidShrine extends TileEntity {

    private static final String TAG_STORED = "StoredItem";

    private ItemStack stored = ItemStack.EMPTY;

    public boolean isEmpty() {
        return this.stored.isEmpty();
    }

    public ItemStack getStored() {
        return this.stored;
    }

    /** 上游 ShrineItemHandler.isValid：只接受 film，且容量为 1。 */
    public boolean canInsert(ItemStack stack) {
        return this.stored.isEmpty()
                && !stack.isEmpty()
                && stack.getItem() == MaidItems.FILM;
    }

    public void insertStorageItem(ItemStack stack) {
        if (stack.isEmpty()) return;
        this.stored = stack.copy();
        this.stored.setCount(1);
        this.markDirty();
        this.syncToClient();
    }

    public ItemStack extractStorageItem() {
        ItemStack out = this.stored;
        this.stored = ItemStack.EMPTY;
        this.markDirty();
        this.syncToClient();
        return out;
    }

    private void syncToClient() {
        if (this.world == null || this.world.isRemote) return;
        this.world.notifyBlockUpdate(this.pos,
                this.world.getBlockState(this.pos), this.world.getBlockState(this.pos), 3);
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound compound) {
        super.writeToNBT(compound);
        if (!this.stored.isEmpty()) {
            compound.setTag(TAG_STORED, this.stored.writeToNBT(new NBTTagCompound()));
        }
        return compound;
    }

    @Override
    public void readFromNBT(NBTTagCompound compound) {
        super.readFromNBT(compound);
        this.stored = compound.hasKey(TAG_STORED)
                ? new ItemStack(compound.getCompoundTag(TAG_STORED))
                : ItemStack.EMPTY;
    }

    /**
     * 供奉胶片悬在屋顶上方约 1.7 格，默认的 1×1×1 剔除盒会让它在俯视时
     * 消失。v95 把 TESR 从 {@code isGlobalRenderer(true)} 改回常规剔除后，
     * 必须在这里给出覆盖本体 + 胶片的真实剔除盒（对齐上游
     * {@code ShrineRenderer} 的可见范围）。
     */
    @Override
    public net.minecraft.util.math.AxisAlignedBB getRenderBoundingBox() {
        return new net.minecraft.util.math.AxisAlignedBB(
                this.pos.getX() - 0.5D, this.pos.getY(), this.pos.getZ() - 0.5D,
                this.pos.getX() + 1.5D, this.pos.getY() + 2.0D, this.pos.getZ() + 1.5D);
    }

    /** r37：默认 64 格距离剔除会让供奉胶片「靠远消失、靠近又出现」，放宽到 128 格。 */
    @Override
    public double getMaxRenderDistanceSquared() {
        return 128.0D * 128.0D;
    }

    @Override
    public NBTTagCompound getUpdateTag() {
        return this.writeToNBT(new NBTTagCompound());
    }

    @Nullable
    @Override
    public SPacketUpdateTileEntity getUpdatePacket() {
        // 第二个参数是「原版 TE 类型 ID」，不是序号：1=刷怪笼、2=命令方块、3=信标…
        // 客户端命中且类型相符时走 readFromNBT，都不命中才走 onDataPacket。
        // 自定义 TE 传 0。此前传 1 因为「本 TE 不是刷怪笼」侥幸落到 onDataPacket，
        // 行为正确但语义错误，容易让下一个抄这里的人以为 1 是「自定义」的代号。
        return new SPacketUpdateTileEntity(this.pos, 0, this.getUpdateTag());
    }

    @Override
    public void onDataPacket(NetworkManager net, SPacketUpdateTileEntity packet) {
        this.readFromNBT(packet.getNbtCompound());
    }
}
