package com.github.tartaricacid.touhoulittlemaid.block;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.world.World;

/**
 * <b>键盘</b>——对齐 26.1 {@code block/BlockKeyboard}。
 *
 * <p>上游尺寸 {@code Block.box(4, 0, 4, 12, 10, 12)}：8×10×8 像素的立式键盘。
 */
public class BlockKeyboard extends BlockJoy {

    private static final AxisAlignedBB SHAPE = new AxisAlignedBB(
            4 / 16.0D, 0.0D, 4 / 16.0D,
            12 / 16.0D, 10 / 16.0D, 12 / 16.0D);

    @Override
    protected double[] sitPosition() {
        return new double[]{0.5D, 0.625D, 0.5D};
    }

    @Override
    public String joyTypeName() {
        return "Keyboard";
    }

    @Override
    protected AxisAlignedBB shape() {
        return SHAPE;
    }

    @Override
    public TileEntity createNewTileEntity(World worldIn, int meta) {
        return new TileEntityJoy();
    }
}
