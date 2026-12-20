package com.github.tartaricacid.touhoulittlemaid.block;

import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.world.World;

/**
 * <b>女仆信标</b> —— 对齐 26.1 {@code block/BlockMaidBeacon}。
 *
 * <p>上游这个方块是「女仆专用的信标」：两格高、发光、每 tick 给范围内
 * 自己的女仆回血并加抗性，范围随 P 点（祭坛点数）扩大。1.12.2 侧保留
 * 「发光 + 范围回血 + 抗性」这三件玩家能直接感知的事，
 * 见 {@link TileEntityMaidBeacon}；P 点开销这一层没有伪造，
 * 因为本地 P 点系统与上游的点数池语义还没对齐。
 */
public final class BlockMaidBeacon extends BlockTwoHigh {

    public BlockMaidBeacon() {
        super(Material.GLASS);
        this.setSoundType(net.minecraft.block.SoundType.GLASS);
        this.setHardness(1.5F);
        this.setResistance(3.0F);
        this.setLightLevel(0.9F);
    }

    @Override
    protected AxisAlignedBB shapeFor(IBlockState state) {
        return state.getValue(HALF) == Half.LOWER
                ? new AxisAlignedBB(0.125D, 0.0D, 0.125D, 0.875D, 1.0D, 0.875D)
                : new AxisAlignedBB(0.0D, 0.0D, 0.0D, 1.0D, 1.0D, 1.0D);
    }

    @Override
    public boolean hasTileEntity(IBlockState state) {
        return state.getValue(HALF) == Half.LOWER;
    }

    @Override
    public TileEntity createTileEntity(World world, IBlockState state) {
        return state.getValue(HALF) == Half.LOWER ? new TileEntityMaidBeacon() : null;
    }
}
