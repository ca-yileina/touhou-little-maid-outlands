package com.github.tartaricacid.touhoulittlemaid.block;

import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.world.World;

/**
 * <b>稻草人</b> —— 对齐 26.1 {@code block/BlockScarecrow}。
 *
 * <p>上游：两格高的装饰方块，靠 {@code BlockEntityScarecrow} 里的一圈
 * 「怪物远离」逻辑让周边怪物不敢靠近。1.12.2 等价实现见
 * {@link TileEntityScarecrow#update()}：每 20 tick 把 8 格内的 {@code EntityMob}
 * 往外推一小步 —— 用原版实体的 {@code motionX/Y/Z}，不额外造 AI，
 * 也不会像「给个缓慢药水」那样连玩家一起影响。
 *
 * <p>用 {@code hasTileEntity(state) + createTileEntity} 而不是
 * {@code ITileEntityProvider}：后者无法按 half 区分，会在上下两半各建一份
 * TileEntity，一个稻草人跑两遍逻辑。
 */
public final class BlockScarecrow extends BlockTwoHigh {

    public BlockScarecrow() {
        super(Material.WOOD);
        this.setSoundType(net.minecraft.block.SoundType.WOOD);
        this.setHardness(1.2F);
        this.setResistance(2.0F);
    }

    @Override
    protected AxisAlignedBB shapeFor(IBlockState state) {
        // 对齐上游 VoxelShape：下半段是底座 + 稻草身体，上半段是头
        return state.getValue(HALF) == Half.LOWER
                ? new AxisAlignedBB(0.1875D, 0.0D, 0.1875D, 0.8125D, 1.0D, 0.8125D)
                : new AxisAlignedBB(0.25D, 0.0D, 0.25D, 0.75D, 0.875D, 0.75D);
    }

    @Override
    public boolean hasTileEntity(IBlockState state) {
        return state.getValue(HALF) == Half.LOWER;
    }

    @Override
    public TileEntity createTileEntity(World world, IBlockState state) {
        return state.getValue(HALF) == Half.LOWER ? new TileEntityScarecrow() : null;
    }
}
