package com.github.tartaricacid.touhoulittlemaid.block;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.world.World;

/**
 * <b>电脑</b>——对齐 26.1 {@code block/BlockComputer}。
 *
 * <p>上游 {@code VoxelShape} 由 4 个方块拼成（底座 / 立柱 / 屏幕 / 顶盖），最高 14 像素。
 * 1.12.2 的 {@code getBoundingBox} 只能返回<b>一个</b> AABB，所以这里取整体包围盒
 * 0~14 像素：碰撞略大于视觉，但不会出现「人卡进屏幕里」。
 */
public class BlockComputer extends BlockJoy {

    private static final AxisAlignedBB SHAPE = new AxisAlignedBB(
            0.0D, 0.0D, 0.0D,
            1.0D, 14 / 16.0D, 1.0D);

    @Override
    protected double[] sitPosition() {
        return new double[]{0.5D, 1.0D, 0.5D};
    }

    @Override
    public String joyTypeName() {
        return "Computer";
    }

    @Override
    protected int sitYawOffset() {
        return 180;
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
