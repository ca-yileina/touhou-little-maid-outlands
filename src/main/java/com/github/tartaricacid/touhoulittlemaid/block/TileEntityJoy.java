package com.github.tartaricacid.touhoulittlemaid.block;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntitySit;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.List;
import java.util.UUID;

/**
 * <b>娱乐方块的方块实体</b>——对齐 26.1 {@code blockentity/BlockEntityJoy}。
 *
 * <p>它只存一件事：当前坐垫实体的 UUID。方块本身不记录「谁坐着」，
 * 因为乘客可能是玩家也可能是女仆，而且坐垫随时会因空置被销毁。
 *
 * <p>为什么要存 UUID 而不是直接持有实体引用：实体在区块卸载后会变成新实例，
 * 持有引用会导致「重进世界后这个方块永远认为有人坐着」。UUID 可以在需要时
 * 用 {@link #findSit(World)} 重新查出来。
 */
public class TileEntityJoy extends TileEntity {

    private static final String TAG_SIT = "SitId";

    /** 当前坐垫实体 UUID；没有则为 {@code null}。 */
    private UUID sitId;

    public UUID getSitId() {
        return this.sitId;
    }

    public void setSitId(UUID id) {
        this.sitId = id;
        this.markDirty();
    }

    public void clearSit() {
        this.sitId = null;
        this.markDirty();
    }

    /**
     * 找出仍然存活的坐垫实体。
     *
     * <p>用 {@code getEntitiesWithinAABB} 而不是 {@code getEntityByID}：1.12.2 只能按
     * 数字 ID 查，而 UUID 是稳定的；坐垫就在方块正上方，2 格范围内扫一遍足够。
     */
    public EntitySit findSit(World world) {
        if (this.sitId == null) {
            return null;
        }
        AxisAlignedBB box = new AxisAlignedBB(this.pos).grow(2.0D);
        List<Entity> found = world.getEntitiesWithinAABB(EntitySit.class, box);
        for (Entity entity : found) {
            if (!entity.isDead && this.sitId.equals(entity.getUniqueID())) {
                return (EntitySit) entity;
            }
        }
        return null;
    }

    /** 方块是否正被占用（有活着的坐垫）。 */
    public boolean isOccupied(World world) {
        return this.findSit(world) != null;
    }

    /**
     * build211：找出「坐在这个方块上的女仆」，棋盘对局用。
     *
     * <p>坐垫实体本身只是座位，真正的乘客挂在它的 passenger 列表里；还要核
     * {@code getAssociatedPos()} 是<b>这个</b>方块，否则相邻棋盘的坐垫会被误判。
     */
    public EntityMaid boardMaid(World world) {
        EntitySit sit = findSit(world);
        if (sit == null || !this.pos.equals(sit.getAssociatedPos()) || sit.getPassengers().isEmpty()) {
            return null;
        }
        Entity rider = sit.getPassengers().get(0);
        return rider instanceof EntityMaid && rider.isEntityAlive() ? (EntityMaid) rider : null;
    }

    @Override
    public void readFromNBT(NBTTagCompound compound) {
        super.readFromNBT(compound);
        // build211：缺 tag 时必须<显式>清空。只写「有就覆盖」会让 shareTag 重用同一个
        // 实例（客户端收包时）残留上一局的坐垫 UUID，表现为「放了新坐垫却坐不下去」。
        this.sitId = compound.hasUniqueId(TAG_SIT) ? compound.getUniqueId(TAG_SIT) : null;
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound compound) {
        super.writeToNBT(compound);
        if (this.sitId != null) {
            compound.setUniqueId(TAG_SIT, this.sitId);
        }
        return compound;
    }

    /**
     * r37：Outlands Forge 的 {@code RenderGlobal} 对 TESR 按本方法的盒做视锥剔除，
     * 且该构建里 {@code isGlobalRenderer} 没有任何调用方（反编译字节码确认）。
     * 床模型跨两格、书架/电脑/键盘高 2~3 格，默认 1×1×1 盒会在稍远/斜视角把
     * 整个网格剔掉 —— 即用户反馈的「靠远了消失，靠近又正常」。
     * 这里给出覆盖全部 joy/床网格的盒（±2.5 格 + 顶到 4 格）。
     */
    @Override
    public AxisAlignedBB getRenderBoundingBox() {
        return new AxisAlignedBB(
                this.pos.getX() - 2.5D, this.pos.getY() - 0.5D, this.pos.getZ() - 2.5D,
                this.pos.getX() + 3.5D, this.pos.getY() + 4.0D, this.pos.getZ() + 3.5D);
    }

    /** 上游 JoyRenderer {@code shouldRenderOffScreen()=true} 的 1.12.2 等价：放宽距离剔除。 */
    @Override
    public double getMaxRenderDistanceSquared() {
        return 128.0D * 128.0D;
    }

    /** 供 {@code createNewTileEntity} 复用。 */
    public static TileEntityJoy create(BlockPos pos) {
        TileEntityJoy joy = new TileEntityJoy();
        joy.setPos(pos);
        return joy;
    }
}
