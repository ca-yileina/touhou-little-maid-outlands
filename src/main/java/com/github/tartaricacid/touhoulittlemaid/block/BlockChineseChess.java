package com.github.tartaricacid.touhoulittlemaid.block;

import com.github.tartaricacid.touhoulittlemaid.api.game.xqwlight.Position;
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

/** The hit positions are the intersections and reset boxes of the upstream 3x3 board. */
public final class BlockChineseChess extends BlockBoardSurface {
    public BlockChineseChess() { super(Kind.CCHESS); }

    @Override
    protected boolean useBoard(World world, BlockPos center, IBlockState state, EntityPlayer player,
                               EnumHand hand, double boardX, double boardZ) {
        if (hand != EnumHand.MAIN_HAND || !player.getHeldItem(hand).isEmpty()) return false;
        TileEntity tile = world.getTileEntity(center);
        if (!(tile instanceof TileEntityChineseChess)) return false;
        TileEntityChineseChess game = (TileEntityChineseChess) tile;
        Vec3d hit = new Vec3d(boardX - 0.5, 0, boardZ - 0.5).rotateYaw(
                (float) Math.toRadians(state.getValue(FACING).getHorizontalAngle()));
        EntityMaid maid = game.boardMaid(world);
        if (maid != null && !canPlayWith(maid, player)) {
            player.sendStatusMessage(new TextComponentTranslation("message.touhou_little_maid.gomoku.not_owner"), true);
            return true;
        }
        if (hit.x > 1.199 && hit.x < 1.431 && Math.abs(hit.z) > .464 && Math.abs(hit.z) < 1.061) {
            game.reset();
            return true;
        }
        if (maid == null) {
            player.sendStatusMessage(new TextComponentTranslation("message.touhou_little_maid.gomoku.no_maid"), true);
            return true;
        }
        double x = (hit.x + 1.365) / .304;
        double z = (hit.z + 1.370) / .304;
        int col = (int) Math.round(x), row = (int) Math.round(z);
        if (col >= 0 && col < 9 && row >= 0 && row < 10 && Math.abs(x - col) < .3 && Math.abs(z - row) < .3
                && game.clickSquare(player, maid, Position.COORD_XY(Position.FILE_LEFT + col, Position.RANK_TOP + row))) {
            world.playSound(null, center, SoundEvents.BLOCK_WOOD_BUTTON_CLICK_ON, SoundCategory.BLOCKS, .65F, 1.15F);
        }
        return true;
    }

    @Override
    public TileEntity createNewTileEntity(World world, int meta) {
        return meta < 4 ? new TileEntityChineseChess() : null;
    }
}
