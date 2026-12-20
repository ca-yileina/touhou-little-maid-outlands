package com.github.tartaricacid.touhoulittlemaid.block;

import com.github.tartaricacid.touhoulittlemaid.api.game.chess.Position;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumHand;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

public final class BlockWChess extends BlockBoardSurface {
    public BlockWChess() { super(Kind.WCHESS); }

    @Override public TileEntity createNewTileEntity(World world, int meta) {
        return meta >= 0 && meta < 4 ? new TileEntityWChess() : null;
    }

    @Override
    protected boolean useBoard(World world, BlockPos center, IBlockState state, EntityPlayer player,
                               EnumHand hand, double boardX, double boardZ) {
        if (!player.getHeldItem(hand).isEmpty()) return false;
        TileEntityWChess board = (TileEntityWChess) world.getTileEntity(center);
        if (board == null) return false;
        Vec3d click = new Vec3d(boardX - 0.5D, 0, boardZ - 0.5D)
            .rotateYaw((float) Math.toRadians(state.getValue(FACING).getHorizontalAngle()));
        EntityMaid maid = board.boardMaid(world);
        if (maid != null && !canPlayWith(maid, player)) {
            player.sendStatusMessage(new TextComponentTranslation("message.touhou_little_maid.gomoku.not_owner"), true);
            return true;
        }
        // Both pale panels besides the playing field restart the game.
        if (Math.abs(click.z) < 0.25D && Math.abs(click.x) > 1.125D && Math.abs(click.x) < 1.375D) {
            board.resetGame();
            world.playSound(null, center, SoundEvents.BLOCK_WOOD_PLACE, SoundCategory.BLOCKS, 1, 1);
            return true;
        }
        if (maid == null) {
            player.sendStatusMessage(new TextComponentTranslation("message.touhou_little_maid.gomoku.no_maid"), true);
            return true;
        }
        int file = (int) Math.floor((click.x + 1) * 4);
        int rank = (int) Math.floor((click.z + 1) * 4);
        if (file < 0 || file > 7 || rank < 0 || rank > 7) return false;
        int square = Position.COORD_XY(Position.FILE_LEFT + file, Position.RANK_TOP + rank);
        return board.clickSquare(square, maid, player.getUniqueID());
    }
}
