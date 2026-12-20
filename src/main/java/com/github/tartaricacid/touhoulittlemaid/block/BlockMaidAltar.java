package com.github.tartaricacid.touhoulittlemaid.block;

import net.minecraft.block.Block;
import net.minecraft.block.ITileEntityProvider;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumBlockRenderType;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.List;

/**
 * <b>祭坛核心方块</b>。
 *
 * <p>这是一个<b>完全不可见、无碰撞、不可破坏</b>的载体方块，唯一作用是承载
 * {@link TileEntityMaidAltar}。它被放在结构中央上方的空气位置，玩家既看不到
 * 也碰不到，也就不会「不小心拆了祭坛的隐形部分」。
 *
 * <p>为什么不给 ItemBlock：祭坛只能由御币点击真实结构生成，
 * 上游也没有「祭坛方块物品」。给了物品形式反而会让人以为可以手摆出祭坛。
 */
public class BlockMaidAltar extends Block implements ITileEntityProvider {

    /** 空碰撞箱：玩家、生物、掉落物都能穿过。 */
    private static final AxisAlignedBB EMPTY_BOX = new AxisAlignedBB(0, 0, 0, 0, 0, 0);

    public BlockMaidAltar() {
        super(Material.WOOD);
        this.setHardness(-1.0F);           // 不可破坏（等同于基岩）
        this.setResistance(6000000.0F);    // 抗爆，防止苦力怕把祭坛的核心炸掉一半
        this.setLightOpacity(0);
        this.setTickRandomly(false);
        // 没有 ItemBlock，保持默认无创造模式物品标签，不传 null 给非空契约。
    }

    // ------------------------------------------------------------------
    // 渲染：完全不可见
    // ------------------------------------------------------------------

    @Override
    public EnumBlockRenderType getRenderType(IBlockState state) {
        return EnumBlockRenderType.INVISIBLE;
    }

    @Override
    public boolean isOpaqueCube(IBlockState state) {
        return false;
    }

    @Override
    public boolean isFullCube(IBlockState state) {
        return false;
    }

    @Override
    public boolean isPassable(IBlockAccess world, BlockPos pos) {
        return true;
    }

    @Override
    public boolean isNormalCube(IBlockState state, IBlockAccess world, BlockPos pos) {
        return false;
    }

    @Override
    public boolean canRenderInLayer(IBlockState state, BlockRenderLayer layer) {
        return false;
    }

    // ------------------------------------------------------------------
    // 碰撞 / 交互
    // ------------------------------------------------------------------

    @Override
    public AxisAlignedBB getBoundingBox(IBlockState state, IBlockAccess source, BlockPos pos) {
        return EMPTY_BOX;
    }

    @Nullable
    @Override
    public AxisAlignedBB getCollisionBoundingBox(IBlockState state, IBlockAccess world, BlockPos pos) {
        return NULL_AABB;
    }

    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state, EntityPlayer player,
                                    EnumHand hand, EnumFacing facing, float hitX, float hitY, float hitZ) {
        // 不可见方块理论上点不到；真点到了也什么都不做，避免误触发别的逻辑
        return true;
    }

    // ------------------------------------------------------------------
    // 掉落：什么都不掉
    // ------------------------------------------------------------------

    @Override
    public List<ItemStack> getDrops(IBlockAccess world, BlockPos pos, IBlockState state, int fortune) {
        return List.of();
    }

    @Override
    public ItemStack getPickBlock(IBlockState state, net.minecraft.util.math.RayTraceResult target,
                                  World world, BlockPos pos, EntityPlayer player) {
        // 没有 ItemBlock，默认实现会 new ItemStack(block) 拿到空气，这里直接给空栈
        return ItemStack.EMPTY;
    }

    // ------------------------------------------------------------------
    // TileEntity
    // ------------------------------------------------------------------

    @Override
    public boolean hasTileEntity(IBlockState state) {
        return true;
    }

    @Nullable
    @Override
    public TileEntity createNewTileEntity(World world, int meta) {
        return new TileEntityMaidAltar();
    }

    @Nullable
    @Override
    public TileEntity createTileEntity(World world, IBlockState state) {
        return new TileEntityMaidAltar();
    }
}
