package com.github.tartaricacid.touhoulittlemaid.block;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements;
import com.github.tartaricacid.touhoulittlemaid.api.game.gomoku.MaidGomokuAI;
import com.github.tartaricacid.touhoulittlemaid.api.game.gomoku.Point;
import com.github.tartaricacid.touhoulittlemaid.api.game.gomoku.Statue;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ITickable;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.text.TextComponentTranslation;

import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;

public final class TileEntityGomoku extends TileEntityJoy implements ITickable {
    private static final String WIN_COUNT = "TLMGomokuWinCount";
    private static final int SIZE = 15;
    private byte[][] grid = new byte[SIZE][SIZE];
    private int last = -1;
    private int turn = Point.BLACK;
    private String outcome = "playing";
    private UUID playerId;
    private UUID searchingMaid;
    private Future<Integer> reply;

    public int pieceAt(int x, int z) { return grid[x][z]; }
    public int latestX() { return last < 0 ? -1 : last % SIZE; }
    public int latestZ() { return last < 0 ? -1 : last / SIZE; }
    public String result() { return outcome; }

    void resetGame() {
        cancelSearch();
        grid = new byte[SIZE][SIZE];
        last = -1;
        turn = Point.BLACK;
        outcome = "playing";
        playerId = null;
        changed();
        world.playSound(null, pos, SoundEvents.BLOCK_WOOD_BUTTON_CLICK_OFF, SoundCategory.BLOCKS, 1, 1);
    }

    void setupStone(int x, int z) {
        if (grid[x][z] != Point.EMPTY || !"playing".equals(outcome)) return;
        cancelSearch();
        grid[x][z] = (byte)turn;
        last = z * SIZE + x;
        turn = 3 - turn;
        playerId = null;
        changed();
    }

    void play(EntityPlayer player, EntityMaid maid, int x, int z) {
        if (turn != Point.BLACK || !"playing".equals(outcome) || grid[x][z] != Point.EMPTY) return;
        playerId = player.getUniqueID();
        place(x,z,Point.BLACK);
        if ("player_win".equals(outcome) && maid.isOwnedBy(player)) {
            maid.applyJoy("GomokuWin");
            int wins = maid.getEntityData().getInteger(WIN_COUNT);
            if (wins < Integer.MAX_VALUE) maid.getEntityData().setInteger(WIN_COUNT, wins + 1);
            MaidAchievements.triggerForOwner(maid, MaidAchievements.WIN_GOMOKU);
            if (wins < Integer.MAX_VALUE && MaidGomokuAI.rank(wins + 1) > MaidGomokuAI.rank(wins))
                player.sendStatusMessage(new TextComponentTranslation("message.touhou_little_maid.gomoku.rank_up.subtitle"), false);
        }
    }

    private void place(int x, int z, int color) {
        last = z * SIZE + x;
        grid[x][z] = (byte)color;
        Statue result = MaidGomokuAI.getStatue(grid, new Point(x,z,color));
        if (result == Statue.WIN) outcome = color == Point.BLACK ? "player_win" : "maid_win";
        else if (result == Statue.DRAW) outcome = "draw";
        turn = 3 - color;
        world.playSound(null, pos, SoundEvents.BLOCK_STONE_BUTTON_CLICK_ON, SoundCategory.BLOCKS, 0.75f,
                0.8f + world.rand.nextFloat() * 0.4f);
        if (!"playing".equals(outcome) && playerId != null) {
            EntityPlayer player = world.getPlayerEntityByUUID(playerId);
            String message = "draw".equals(outcome) ? "draw" : color == Point.BLACK ? "win" : "lose";
            if (player != null) player.sendStatusMessage(new TextComponentTranslation(
                    "message.touhou_little_maid.gomoku." + message), false);
        }
        changed();
    }

    @Override
    public void update() {
        if (world.isRemote || turn != Point.WHITE || playerId == null || !"playing".equals(outcome)) return;
        EntityMaid maid = boardMaid(world);
        if (maid == null || (searchingMaid != null && !maid.getUniqueID().equals(searchingMaid))) {
            cancelSearch();
            return;
        }
        if (reply == null) {
            if ((world.getTotalWorldTime() + pos.toLong()) % 6 != 0) return;
            final byte[][] copy = new byte[SIZE][];
            for (int x = 0; x < SIZE; x++) copy[x] = grid[x].clone();
            final int x = latestX(), z = latestZ();
            final int wins = maid.getEntityData().getInteger(WIN_COUNT);
            reply = BoardSearchQueue.submit(() -> MaidGomokuAI.next(copy, x, z, wins));
            if (reply != null) searchingMaid = maid.getUniqueID();
            return;
        }
        if (!reply.isDone()) return;
        int move = -1;
        try {
            move = reply.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return;
        } catch (ExecutionException failed) {
            TouhouLittleMaid.LOGGER.warn("Gomoku search failed at {}", pos, failed.getCause());
        } catch (CancellationException cancelled) {
            return;
        } finally {
            reply = null;
            searchingMaid = null;
        }
        if (move < 0 || move >= SIZE * SIZE || grid[move % SIZE][move / SIZE] != Point.EMPTY) {
            // A constrained endgame sometimes leaves the evaluator with no heuristic candidate.
            move = firstEmpty();
        }
        if (move >= 0) {
            place(move % SIZE, move / SIZE, Point.WHITE);
            maid.swingArm(EnumHand.MAIN_HAND);
        }
    }

    private int firstEmpty() {
        for (int i = 0; i < SIZE * SIZE; i++) if (grid[i % SIZE][i / SIZE] == Point.EMPTY) return i;
        return -1;
    }

    private void changed() {
        markDirty();
        IBlockState state = world.getBlockState(pos);
        world.notifyBlockUpdate(pos, state, state, 3);
    }

    private void cancelSearch() {
        if (reply != null) reply.cancel(true);
        reply = null;
        searchingMaid = null;
    }

    @Override public void invalidate() { cancelSearch(); super.invalidate(); }
    @Override public void onChunkUnload() { cancelSearch(); super.onChunkUnload(); }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound nbt) {
        super.writeToNBT(nbt);
        byte[] flat = new byte[SIZE * SIZE];
        for (int x = 0; x < SIZE; x++) System.arraycopy(grid[x],0,flat,x*SIZE,SIZE);
        nbt.setByteArray("ChessData", flat);
        nbt.setInteger("LatestChessPoint", last);
        nbt.setBoolean("PlayerTurn", turn == Point.BLACK);
        nbt.setString("Outcome",outcome);
        if (playerId != null) nbt.setUniqueId("PlayingPlayer", playerId);
        return nbt;
    }

    @Override
    public void readFromNBT(NBTTagCompound nbt) {
        super.readFromNBT(nbt);
        cancelSearch();
        byte[] flat = nbt.getByteArray("ChessData");
        grid = new byte[SIZE][SIZE];
        if (flat.length == SIZE * SIZE) for (int i = 0; i < flat.length; i++)
            if (flat[i] == Point.BLACK || flat[i] == Point.WHITE) grid[i / SIZE][i % SIZE] = flat[i];
        last = nbt.hasKey("LatestChessPoint") ? nbt.getInteger("LatestChessPoint") : -1;
        if (last < 0 || last >= SIZE * SIZE || pieceAt(latestX(),latestZ()) == 0) last = -1;
        turn = !nbt.hasKey("PlayerTurn") || nbt.getBoolean("PlayerTurn") || last < 0 ? Point.BLACK : Point.WHITE;
        String value = nbt.getString("Outcome");
        outcome = "player_win".equals(value) || "maid_win".equals(value) || "draw".equals(value) ? value : "playing";
        playerId = nbt.hasUniqueId("PlayingPlayer") ? nbt.getUniqueId("PlayingPlayer") : null;
    }

    @Override public NBTTagCompound getUpdateTag() { return writeToNBT(new NBTTagCompound()); }
    @Override public SPacketUpdateTileEntity getUpdatePacket() { return new SPacketUpdateTileEntity(pos, 1, getUpdateTag()); }
    @Override public void onDataPacket(NetworkManager net, SPacketUpdateTileEntity pkt) { readFromNBT(pkt.getNbtCompound()); }
    @Override public AxisAlignedBB getRenderBoundingBox() { return new AxisAlignedBB(pos).grow(1.1); }
}
