package com.github.tartaricacid.touhoulittlemaid.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockHorizontal;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.properties.PropertyDirection;
import net.minecraft.block.properties.PropertyEnum;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumBlockRenderType;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.IStringSerializable;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

/**
 * <b>两格高方块基类</b> —— 稻草人与女仆信标共用。
 *
 * <p>上游这两个方块在 26.1 里是「单个 BlockEntity + BlockEntityRenderer 画两格模型」，
 * 1.12.2 的 {@code BakedModel} 没法跨格渲染，标准做法是像门/床那样拆成
 * {@code half=lower/upper} 两个 blockstate，两半各自挂自己的模型。
 *
 * <p>这里只抽「放置/破坏/朝向/碰撞箱」四件事，玩法逻辑留给子类：
 * 子类仍然只在 <b>lower</b> 半边挂 TileEntity。
 */
public abstract class BlockTwoHigh extends Block {

    public static final PropertyDirection FACING = BlockHorizontal.FACING;
    public static final PropertyEnum<Half> HALF = PropertyEnum.create("half", Half.class);

    public enum Half implements IStringSerializable {
        LOWER("lower"), UPPER("upper");

        private final String name;

        Half(String name) { this.name = name; }

        @Override
        public String getName() { return name; }

        @Override
        public String toString() { return name; }
    }

    protected BlockTwoHigh(Material material) {
        super(material);
        this.setDefaultState(this.blockState.getBaseState()
                .withProperty(FACING, EnumFacing.NORTH)
                .withProperty(HALF, Half.LOWER));
    }

    /** 单格碰撞箱（子类按上游 VoxelShape 收窄）。 */
    protected abstract AxisAlignedBB shapeFor(IBlockState state);

    @Override
    public AxisAlignedBB getBoundingBox(IBlockState state, IBlockAccess source, BlockPos pos) {
        return shapeFor(state);
    }

    @Override
    public AxisAlignedBB getCollisionBoundingBox(IBlockState state, IBlockAccess world, BlockPos pos) {
        return shapeFor(state);
    }

    @Override
    public boolean isFullCube(IBlockState state) { return false; }

    @Override
    public boolean isOpaqueCube(IBlockState state) { return false; }

    @Override
    public EnumBlockRenderType getRenderType(IBlockState state) { return EnumBlockRenderType.MODEL; }

    /**
     * 女仆信标 / 稻草人的贴图是带大量透明像素的 RGBA 图集（信标约 81%、稻草人
     * 约 70~80% 透明）。1.12.2 默认把方块放在 SOLID 层，不做 alpha test，透明
     * 像素会被画成纯黑块 —— 与神龛 v90 的空心黑块是同一个根因。这里统一改走
     * CUTOUT 层，让透明像素像上游 entityCutout 一样被真正镂空。
     */
    @Override
    public boolean canRenderInLayer(IBlockState state,
                                    net.minecraft.util.BlockRenderLayer layer) {
        return layer == net.minecraft.util.BlockRenderLayer.CUTOUT;
    }

    // ------------------------------------------------------------------
    // 放置：同时立起上半格
    // ------------------------------------------------------------------

    @Override
    public IBlockState getStateForPlacement(World world, BlockPos pos, EnumFacing facing,
                                            float hitX, float hitY, float hitZ, int meta,
                                            EntityLivingBase placer) {
        return this.getDefaultState()
                .withProperty(FACING, placer.getHorizontalFacing())
                .withProperty(HALF, Half.LOWER);
    }

    @Override
    public void onBlockPlacedBy(World world, BlockPos pos, IBlockState state,
                                EntityLivingBase placer, ItemStack stack) {
        EnumFacing facing = placer.getHorizontalFacing();
        world.setBlockState(pos, state.withProperty(FACING, facing).withProperty(HALF, Half.LOWER), 2);
        BlockPos above = pos.up();
        if (world.getBlockState(above).getMaterial().isReplaceable()) {
            world.setBlockState(above, this.getDefaultState()
                    .withProperty(FACING, facing)
                    .withProperty(HALF, Half.UPPER), 2);
        }
    }

    /** 破坏任意一半就整柱拆掉，避免留下悬空的上半格或幽灵 TileEntity。 */
    @Override
    public void breakBlock(World world, BlockPos pos, IBlockState state) {
        super.breakBlock(world, pos, state);
        if (state.getValue(HALF) == Half.LOWER) {
            BlockPos above = pos.up();
            if (world.getBlockState(above).getBlock() == this) {
                world.setBlockToAir(above);
            }
        } else {
            BlockPos below = pos.down();
            if (world.getBlockState(below).getBlock() == this) {
                world.setBlockToAir(below);
            }
        }
    }

    // ------------------------------------------------------------------
    // 玩家能不能把方块放上去：上半格的碰撞箱要按整柱算
    // ------------------------------------------------------------------

    @Override
    public boolean canPlaceBlockAt(World world, BlockPos pos) {
        if (pos.getY() >= world.getHeight() - 1) {
            return false;
        }
        IBlockState below = world.getBlockState(pos.down());
        return (below.getBlock() != this)
                && world.getBlockState(pos.up()).getMaterial().isReplaceable()
                && super.canPlaceBlockAt(world, pos);
    }

    /** 准星指向方块时取下半格，避免上下两半各自出现在创造栏/掉落物里。 */
    @Override
    public ItemStack getPickBlock(IBlockState state, RayTraceResult target,
                                  World world, BlockPos pos, EntityPlayer player) {
        BlockPos lower = state.getValue(HALF) == Half.LOWER ? pos : pos.down();
        return super.getPickBlock(world.getBlockState(lower), target, world, lower, player);
    }

    // ------------------------------------------------------------------
    // 状态
    // ------------------------------------------------------------------

    @Override
    public IBlockState getStateFromMeta(int meta) {
        return this.getDefaultState()
                .withProperty(FACING, EnumFacing.byHorizontalIndex(meta & 3))
                .withProperty(HALF, (meta & 4) == 0 ? Half.LOWER : Half.UPPER);
    }

    @Override
    public int getMetaFromState(IBlockState state) {
        int meta = state.getValue(FACING).getHorizontalIndex();
        if (state.getValue(HALF) == Half.UPPER) meta |= 4;
        return meta;
    }

    @Override
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, new IProperty[]{FACING, HALF});
    }
}
