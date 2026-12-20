package com.github.tartaricacid.touhoulittlemaid.block;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

/** 15×15 playable intersections and the two reset boxes on the original 26.1 board. */
public final class BlockGomoku extends BlockBoardSurface {
    private static final double SPACING = 0.1316;

    public BlockGomoku() { super(Kind.GOMOKU); }

    public static double stoneCoordinate(int index) { return -0.42 + index * SPACING; }

    private static int hit(double coordinate) {
        int n = (int) Math.round((coordinate - stoneCoordinate(0)) / SPACING);
        return n >= 0 && n < 15 && Math.abs(coordinate - stoneCoordinate(n)) < 0.035 ? n : -1;
    }

    private static boolean box(double x, double z, double x1, double z1, double x2, double z2) {
        return x >= x1 && z >= z1 && x <= x2 && z <= z2;
    }

    @Override
    protected boolean useBoard(World world, BlockPos center, IBlockState state, EntityPlayer player,
                               EnumHand hand, double x, double z) {
        TileEntityGomoku board = (TileEntityGomoku) world.getTileEntity(center);
        int column = hit(x), row = hit(z);
        if (player.isCreative() && player.getHeldItem(hand).getItem() == Items.STICK) {
            if (column >= 0 && row >= 0) board.setupStone(column, row);
            return true;
        }
        if (!player.getHeldItem(hand).isEmpty()) return false;
        boolean reset = state.getValue(FACING).getAxis() == EnumFacing.Axis.Z
                ? box(x,z,1.5625,-0.3125,1.875,0) || box(x,z,-0.875,1,-0.5625,1.3125)
                : box(x,z,-0.3125,-0.875,0,-0.5625) || box(x,z,1,1.5625,1.3125,1.875);
        EntityMaid maid = board.boardMaid(world);
        if (maid != null && !canPlayWith(maid, player)) {
            player.sendStatusMessage(new TextComponentTranslation("message.touhou_little_maid.gomoku.not_owner"), true);
            return true;
        }
        if (reset) {
            board.resetGame();
        } else if (maid == null) {
            player.sendStatusMessage(new TextComponentTranslation("message.touhou_little_maid.gomoku.no_maid"), true);
        } else if (column >= 0 && row >= 0) {
            board.play(player, maid, column, row);
        }
        return true;
    }

    @Override
    public TileEntity createNewTileEntity(World world, int meta) { return new TileEntityGomoku(); }
}
