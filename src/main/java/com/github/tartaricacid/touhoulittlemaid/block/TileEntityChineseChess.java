package com.github.tartaricacid.touhoulittlemaid.block;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements;
import com.github.tartaricacid.touhoulittlemaid.api.game.xqwlight.Position;
import com.github.tartaricacid.touhoulittlemaid.api.game.xqwlight.Search;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.util.ITickable;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.text.TextComponentTranslation;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;

/** Red plays by clicking the board, black uses the upstream XiangQi Wizard Light engine. */
public final class TileEntityChineseChess extends TileEntityJoy implements ITickable {
    private static final String INITIAL = "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w";
    private final Position board = new Position();
    private String historyBase = INITIAL;
    private final List<Integer> moves = new ArrayList<>();
    private int selected;
    private UUID playerId;
    private Future<Integer> search;
    private UUID thinkingMaid;
    private boolean ended;

    public TileEntityChineseChess() { board.fromFen(INITIAL); }

    public int pieceAt(int col, int row) {
        return board.squares[Position.COORD_XY(Position.FILE_LEFT + col, Position.RANK_TOP + row)];
    }

    public int selectedSquare() { return selected; }
    public boolean redToMove() { return board.sdPlayer == 0; }
    public boolean isGameOver() { return ended; }

    private void refresh() {
        markDirty();
        if (world != null) world.notifyBlockUpdate(pos, world.getBlockState(pos), world.getBlockState(pos), 3);
    }

    public void reset() {
        cancelSearch();
        historyBase = INITIAL;
        moves.clear();
        board.fromFen(INITIAL);
        selected = 0;
        playerId = null;
        ended = false;
        refresh();
    }

    boolean clickSquare(EntityPlayer player, EntityMaid maid, int square) {
        if (ended || board.sdPlayer != 0 || !Position.IN_BOARD(square)) return false;
        if ((board.squares[square] & 8) != 0) {
            selected = square;
            playerId = player.getUniqueID();
            refresh();
            return true;
        }
        if (selected == 0 || !player.getUniqueID().equals(playerId)) return false;
        int move = Position.MOVE(selected, square);
        if (!board.legalMove(move)) return false;
        if (!makeMove(move)) {
            player.sendStatusMessage(new TextComponentTranslation("message.touhou_little_maid.cchess.check"), true);
            return false;
        }
        finishTurn(maid);
        return true;
    }

    private boolean makeMove(int move) {
        if (!board.makeMove(move)) return false;
        if (board.captured()) {
            board.setIrrev();
            historyBase = board.toFen();
            moves.clear();
        } else moves.add(move);
        selected = Position.DST(move);
        return true;
    }

    private void finishTurn(EntityMaid maid) {
        String result = null;
        if (board.isMate()) {
            boolean playerWon = board.sdPlayer == 1;
            result = playerWon ? "win" : "lose";
            if (playerWon && playerId != null && playerId.equals(maid.getOwnerId())) {
                MaidAchievements.triggerForOwner(maid, MaidAchievements.WIN_CCHESS);
                maid.applyJoy("CChessWin");
            }
        } else if (board.repStatus(3) > 0) result = "repeat";
        else if (board.moveNum > 60) result = "move_limit";
        ended = result != null;
        EntityPlayer player = playerId == null ? null : world.getPlayerEntityByUUID(playerId);
        if (ended && player != null) player.sendMessage(new TextComponentTranslation("message.touhou_little_maid.cchess." + result));
        refresh();
    }

    @Override
    public void update() {
        if (world.isRemote || ended || board.sdPlayer != 1) return;
        EntityMaid maid = boardMaid(world);
        if (maid == null) { cancelSearch(); return; }
        if (search != null && !maid.getUniqueID().equals(thinkingMaid)) cancelSearch();
        if (search == null) {
            if ((world.getTotalWorldTime() + pos.toLong()) % 10 != 0) return;
            final String fen = board.toFen();
            thinkingMaid = maid.getUniqueID();
            search = BoardSearchQueue.submit(() -> {
                Position snapshot = new Position();
                snapshot.fromFen(fen);
                return new Search(snapshot, 12).searchMain(1000);
            });
            return;
        }
        if (!search.isDone()) return;
        try {
            int move = search.get();
            if (move > 0 && board.legalMove(move) && makeMove(move)) finishTurn(maid);
        } catch (ExecutionException failure) {
            TouhouLittleMaid.LOGGER.warn("Chinese chess reply failed at {}", pos, failure.getCause());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } finally {
            search = null;
            thinkingMaid = null;
        }
    }

    private void cancelSearch() {
        if (search != null) search.cancel(false);
        search = null;
        thinkingMaid = null;
    }

    @Override public void invalidate() { cancelSearch(); super.invalidate(); }
    @Override public void onChunkUnload() { cancelSearch(); super.onChunkUnload(); }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        tag.setString("ChessBase", historyBase);
        tag.setIntArray("ChessMoves", moves.stream().mapToInt(Integer::intValue).toArray());
        tag.setInteger("SelectChessPoint", selected);
        tag.setBoolean("ChessEnded", ended);
        if (playerId != null) tag.setUniqueId("ChessPlayer", playerId);
        return tag;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        cancelSearch();
        String base = tag.getString("ChessBase");
        historyBase = base.isEmpty() ? INITIAL : base;
        board.fromFen(historyBase);
        moves.clear();
        for (int move : tag.getIntArray("ChessMoves")) {
            if (moves.size() >= 60 || move < 0 || move > 65535 || !Position.IN_BOARD(Position.SRC(move))
                    || !Position.IN_BOARD(Position.DST(move)) || !board.legalMove(move) || !board.makeMove(move)) break;
            moves.add(move);
        }
        selected = tag.getInteger("SelectChessPoint");
        playerId = tag.hasUniqueId("ChessPlayer") ? tag.getUniqueId("ChessPlayer") : null;
        ended = tag.getBoolean("ChessEnded");
    }

    @Override public NBTTagCompound getUpdateTag() { return writeToNBT(new NBTTagCompound()); }
    @Override public SPacketUpdateTileEntity getUpdatePacket() { return new SPacketUpdateTileEntity(pos, 0, getUpdateTag()); }
    @Override public void onDataPacket(NetworkManager manager, SPacketUpdateTileEntity packet) { readFromNBT(packet.getNbtCompound()); }
    @Override public AxisAlignedBB getRenderBoundingBox() { return new AxisAlignedBB(pos).grow(1.1, 0.5, 1.1); }
}
