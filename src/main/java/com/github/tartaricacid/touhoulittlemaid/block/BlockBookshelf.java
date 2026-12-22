package com.github.tartaricacid.touhoulittlemaid.block;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.world.World;

/**
 * <b>书架</b>——对齐 26.1 {@code block/BlockBookshelf}。
 *
 * <p>上游尺寸 {@code Block.box(1, 0, 1, 15, 5, 15)}：16×5×16 像素的矮书架。
 * 1.12.2 的 AABB 用 0~1 的比例，所以全部除以 16。
 */
public class BlockBookshelf extends BlockJoy {

    private static final AxisAlignedBB SHAPE = new AxisAlignedBB(
            1 / 16.0D, 0.0D, 1 / 16.0D,
            15 / 16.0D, 5 / 16.0D, 15 / 16.0D);

    @Override
    protected double[] sitPosition() {
        return new double[]{0.5D, 0.375D, 0.5D};
    }

    @Override
    public String joyTypeName() {
        return "BookShelf";
    }

    @Override
    protected int sitYawOffset() {
        return -90;
    }

    @Override
    protected AxisAlignedBB shape() {
        return SHAPE;
    }

    /**
     * 本体改由 {@code RenderJoyDecor} TESR 绘制上游 Bedrock 3D 模型
     * （对齐 26.1 JoyRenderer），方块模型层不再参与，避免旧占位模型叠在网格上。
     */
    @Override
    public net.minecraft.util.EnumBlockRenderType getRenderType(net.minecraft.block.state.IBlockState state) {
        return net.minecraft.util.EnumBlockRenderType.INVISIBLE;
    }

    @Override
    public TileEntity createNewTileEntity(World worldIn, int meta) {
        return new TileEntityJoy();
    }
}
