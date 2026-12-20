package com.github.tartaricacid.touhoulittlemaid.block;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements;
import com.github.tartaricacid.touhoulittlemaid.api.game.chess.Position;
import com.github.tartaricacid.touhoulittlemaid.api.game.chess.Search;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import javax.annotation.Nullable;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.SoundEvents;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ITickable;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.AxisAlignedBB;

/** The server owns all moves. Only a FEN snapshot leaves the world thread for the search. */
public final class TileEntityWChess extends TileEntityJoy implements ITickable {
    private static final String INITIAL = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq -";
    private static final int WHITE_TOOK_MATE = 1, BLACK_TOOK_MATE = 2, REPETITION = 3, FIFTY_MOVES = 4, STALEMATE = 5;
    private final Position pieces = new Position();
    private String historyStart = INITIAL;
    private final List<Integer> history = new ArrayList<>();
    private int selected, rounds, result;
    private UUID opponent, challenger;
    private Future<Integer> pending;
    private int revision, searchRevision;

    public TileEntityWChess() { pieces.fromFen(INITIAL); }

    public Position getChessData() { return pieces; }
    public int getSelectChessPoint() { return selected; }
    public int getChessCounter() { return rounds; }
    public boolean isCheckmate() { return result == WHITE_TOOK_MATE || result == BLACK_TOOK_MATE; }
    public boolean isRepeat() { return result == REPETITION; }
    public boolean isMoveNumberLimit() { return result == FIFTY_MOVES; }
    public boolean isStalemate() { return result == STALEMATE; }
    public boolean isPlayerTurn() { return pieces.sdPlayer == 0; }

    public void resetGame() {
        cancelSearch();
        pieces.fromFen(INITIAL);
        historyStart = INITIAL;
        history.clear();
        selected = rounds = result = 0;
        opponent = challenger = null;
        refresh();
    }

    /** Returns false when the click attempted an illegal move. */
    public boolean clickSquare(int square, EntityMaid maid, UUID playerId) {
        if (!validSquare(square) || !isPlayerTurn() || result != 0) return false;
        if ((pieces.squares[square] & 8) != 0) {
            selected = square;
            refresh();
            return true;
        }
        if (!validSquare(selected) || (pieces.squares[selected] & 8) == 0) return false;
        if (!play(Position.MOVE(selected, square))) return false;
        opponent = maid.getUniqueID();
        challenger = playerId;
        rounds++;
        settle(maid);
        return true;
    }

    @Override
    public void update() {
        if (world == null || world.isRemote || isPlayerTurn() || result != 0 || isInvalid()) return;
        EntityMaid maid = boardMaid(world);
        if (maid == null || opponent != null && !maid.getUniqueID().equals(opponent)) {
            cancelSearch();
            return;
        }
        if (opponent == null) opponent = maid.getUniqueID();
        if (pending == null) {
            if (world.getTotalWorldTime() % 10 != 0) return;
            final String snapshot = pieces.toFen();
            searchRevision = revision;
            pending = BoardSearchQueue.submit(() -> {
                Position copy = new Position();
                copy.fromFen(snapshot);
                return new Search(copy, 12).searchMain(1000);
            });
            return;
        }
        if (!pending.isDone()) return;
        try {
            int move = pending.get();
            if (searchRevision == revision && play(move)) {
                maid.swingArm(EnumHand.MAIN_HAND);
                settle(maid);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException e) {
            TouhouLittleMaid.LOGGER.warn("Western chess search failed for board at " + pos, e.getCause());
        } catch (java.util.concurrent.CancellationException ignored) {
            // A canceled search never changes the position.
        } finally {
            pending = null;
        }
    }

    private boolean play(int move) {
        int from = Position.SRC(move), to = Position.DST(move);
        if (!validSquare(from) || !validSquare(to) || !pieces.legalMove(move)) return false;
        boolean pawn = Position.PIECE_TYPE(pieces.squares[from]) == Position.PIECE_PAWN;
        if (!pieces.makeMove(move)) return false;
        if (pawn || pieces.captured()) {
            pieces.setIrrev();
            historyStart = pieces.toFen();
            history.clear();
        } else {
            history.add(move);
        }
        revision++;
        selected = to;
        return true;
    }

    private void settle(EntityMaid maid) {
        if (pieces.isMate()) {
            result = !pieces.inCheck() ? STALEMATE : isPlayerTurn() ? WHITE_TOOK_MATE : BLACK_TOOK_MATE;
        } else if (pieces.moveNum > 100) {
            result = FIFTY_MOVES;
        } else if (pieces.isRep(2)) {
            result = REPETITION;
        }
        if (result == BLACK_TOOK_MATE && challenger != null && challenger.equals(maid.getOwnerId())) {
            maid.applyJoy("CChessWin");
            MaidAchievements.triggerForOwner(maid, MaidAchievements.WIN_WCHESS);
        }
        world.playSound(null, pos, SoundEvents.BLOCK_WOOD_HIT, SoundCategory.BLOCKS, 0.8F, 1.15F);
        refresh();
    }

    private void refresh() {
        markDirty();
        if (world == null || world.isRemote) return;
        IBlockState state = world.getBlockState(pos);
        world.notifyBlockUpdate(pos, state, state, 3);
    }

    private void cancelSearch() {
        if (pending != null) pending.cancel(true);
        pending = null;
        revision++;
    }

    @Override public void invalidate() { cancelSearch(); super.invalidate(); }
    @Override public void onChunkUnload() { cancelSearch(); super.onChunkUnload(); }
    @Override public AxisAlignedBB getRenderBoundingBox() { return new AxisAlignedBB(pos).grow(2); }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound nbt) {
        super.writeToNBT(nbt);
        nbt.setString("ChessData", pieces.toFen());
        nbt.setString("WChessHistoryStart", historyStart);
        int[] moves = new int[history.size()];
        for (int i = 0; i < moves.length; i++) moves[i] = history.get(i);
        nbt.setIntArray("WChessHistory", moves);
        nbt.setInteger("ChessCounter", rounds);
        nbt.setInteger("SelectChessPoint", selected);
        nbt.setInteger("WChessResult", result);
        if (opponent != null) nbt.setUniqueId("WChessOpponent", opponent);
        if (challenger != null) nbt.setUniqueId("WChessChallenger", challenger);
        return nbt;
    }

    @Override
    public void readFromNBT(NBTTagCompound nbt) {
        super.readFromNBT(nbt);
        cancelSearch();
        String saved = nbt.getString("ChessData");
        if (!validFen(saved)) saved = INITIAL;
        String anchor = nbt.getString("WChessHistoryStart");
        historyStart = validFen(anchor) ? anchor : saved;
        pieces.fromFen(historyStart);
        history.clear();
        int[] moves = nbt.getIntArray("WChessHistory");
        boolean matches = moves.length <= 100;
        if (matches) for (int move : moves) {
            if (!play(move)) { matches = false; break; }
        }
        if (!matches || !pieces.toFen().equals(saved)) {
            pieces.fromFen(saved);
            historyStart = pieces.toFen();
            history.clear();
        }
        selected = nbt.getInteger("SelectChessPoint");
        if (!validSquare(selected)) selected = 0;
        rounds = Math.max(0, nbt.getInteger("ChessCounter"));
        result = nbt.getInteger("WChessResult");
        if (result < 0 || result > STALEMATE) result = 0;
        challenger = nbt.hasUniqueId("WChessChallenger") ? nbt.getUniqueId("WChessChallenger") : null;
        opponent = nbt.hasUniqueId("WChessOpponent") ? nbt.getUniqueId("WChessOpponent") : null;
    }

    private static boolean validSquare(int square) {
        return square >= 0 && square < 128 && Position.IN_BOARD(square);
    }

    private static boolean validFen(String fen) {
        if (fen.length() > 120) return false;
        String[] fields = fen.split(" ");
        if (fields.length < 4 || !("w".equals(fields[1]) || "b".equals(fields[1]))
                || !fields[2].matches("-|K?Q?k?q?") || !fields[3].matches("-|[a-h][36]")) return false;
        String[] rows = fields[0].split("/");
        if (rows.length != 8 || fields[0].chars().filter(c -> c == 'k').count() != 1
                || fields[0].chars().filter(c -> c == 'K').count() != 1) return false;
        for (String row : rows) {
            int count = 0;
            for (char cell : row.toCharArray()) {
                if (cell >= '1' && cell <= '8') count += cell - '0';
                else if ("prnbqkPRNBQK".indexOf(cell) >= 0) count++;
                else return false;
            }
            if (count != 8) return false;
        }
        return true;
    }

    @Override public NBTTagCompound getUpdateTag() { return writeToNBT(new NBTTagCompound()); }
    @Override @Nullable public SPacketUpdateTileEntity getUpdatePacket() { return new SPacketUpdateTileEntity(pos, 0, getUpdateTag()); }
    @Override public void onDataPacket(NetworkManager manager, SPacketUpdateTileEntity packet) { readFromNBT(packet.getNbtCompound()); }
}
