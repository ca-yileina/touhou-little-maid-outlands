package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.api.game.chess.Position;
import com.github.tartaricacid.touhoulittlemaid.block.BlockJoy;
import com.github.tartaricacid.touhoulittlemaid.block.TileEntityChineseChess;
import com.github.tartaricacid.touhoulittlemaid.block.TileEntityGomoku;
import com.github.tartaricacid.touhoulittlemaid.block.TileEntityJoy;
import com.github.tartaricacid.touhoulittlemaid.block.TileEntityWChess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import software.bernie.geckolib3.geo.render.built.GeoBone;
import software.bernie.geckolib3.geo.render.built.GeoModel;
import software.bernie.geckolib3.model.provider.GeoModelProvider;
import software.bernie.geckolib3.renderers.geo.IGeoRenderer;

import java.util.HashMap;
import java.util.Map;

/** Upstream board and piece meshes. Each chess piece is a named root in a shared atlas. */
public final class RenderGameBoard extends TileEntitySpecialRenderer<TileEntityJoy> implements IGeoRenderer<ResourceLocation> {
    private static final String[] CHINESE = {
            "ShuaiRed", "ShiRed", "XiangRed", "MaRed", "JuRed", "PaoRed", "BingRed",
            "JiangBlack", "ShiBlack", "XiangBlack", "MaBlack", "JuBlack", "PaoBlack", "ZuBlack"
    };
    private static final String[] WESTERN = {
            "KING_W", "QUEEN_W", "ROOK_W", "BISHOP_W", "KNIGHT_W", "PAWN_W",
            "KING_B", "QUEEN_B", "ROOK_B", "BISHOP_B", "KNIGHT_B", "PAWN_B"
    };

    private final MaidGeoModel provider = new MaidGeoModel();
    private final Map<String, GeoModel> models = new HashMap<>();
    private final Map<String, ResourceLocation> textures = new HashMap<>();

    @Override
    public GeoModelProvider getGeoModelProvider() {
        return provider;
    }

    @Override
    public ResourceLocation getTextureLocation(ResourceLocation texture) {
        return texture;
    }

    private GeoModel model(String name) {
        return models.computeIfAbsent(name, id -> provider.getBoardModel(
                new ResourceLocation("touhou_little_maid", "models/bedrock/block/" + id + ".json")));
    }

    private GeoModel root(String set, String name) {
        String key = set + "/" + name;
        GeoModel result = models.get(key);
        if (result != null) return result;
        GeoModel all = model(set);
        GeoBone root = all.getBone(name).orElseThrow(() -> new IllegalArgumentException("Missing root " + key));
        result = new GeoModel();
        result.topLevelBones.add(root);
        result.properties = all.properties;
        models.put(key, result);
        return result;
    }

    private void draw(GeoModel model, String texture) {
        ResourceLocation location = textures.computeIfAbsent(texture, id ->
                new ResourceLocation("touhou_little_maid", "textures/bedrock/block/" + id + ".png"));
        bindTexture(location);
        render(model, location, 0, 1, 1, 1, 1);
    }

    @Override
    public void render(TileEntityJoy tile, double x, double y, double z, float partialTicks, int destroyStage, float alpha) {
        if (tile.getWorld() == null) return;
        String board = tile instanceof TileEntityGomoku ? "gomoku" : tile instanceof TileEntityChineseChess ? "cchess" : "wchess";
        EnumFacing facing = tile.getWorld().getBlockState(tile.getPos()).getValue(BlockJoy.FACING);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean rescale = GL11.glIsEnabled(GL12.GL_RESCALE_NORMAL);
        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(x + .5, y, z + .5);
            GlStateManager.pushMatrix();
            GlStateManager.rotate(180 - facing.getHorizontalAngle(), 0, 1, 0);
            draw(model(board), board);
            GlStateManager.popMatrix();
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.getRenderViewEntity() == null || tile.getDistanceSq(mc.getRenderViewEntity().posX,
                    mc.getRenderViewEntity().posY, mc.getRenderViewEntity().posZ) > 24 * 24) return;
            if (tile instanceof TileEntityGomoku) {
                drawGomoku((TileEntityGomoku) tile);
            } else {
                GlStateManager.rotate(-facing.getHorizontalAngle(), 0, 1, 0);
                drawChess(tile, board);
            }
        } finally {
            GlStateManager.popMatrix();
            if (cull) GlStateManager.enableCull(); else GlStateManager.disableCull();
            if (rescale) GlStateManager.enableRescaleNormal(); else GlStateManager.disableRescaleNormal();
            GlStateManager.color(1, 1, 1, 1);
        }
    }

    private void drawGomoku(TileEntityGomoku tile) {
        GeoModel stone = model("gomoku_piece");
        // Gomoku operates on world X/Z; rotating its piece grid with the board would change click targets.
        for (int x = 0; x < 15; x++) {
            for (int z = 0; z < 15; z++) {
                int value = tile.pieceAt(x, z);
                if (value == 0) continue;
                GlStateManager.pushMatrix();
                GlStateManager.translate(-.92 + x * .1316, .1, -.92 + z * .1316);
                draw(stone, value == 1 ? "gomoku_black_piece" : "gomoku_white_piece");
                GlStateManager.popMatrix();
            }
        }
        if (tile.latestX() >= 0 && tile.latestZ() >= 0) {
            GlStateManager.pushMatrix();
            GlStateManager.translate(-.92 + tile.latestX() * .1316, .29, -.92 + tile.latestZ() * .1316);
            GlStateManager.rotate(-rendererDispatcher.entityYaw, 0, 1, 0);
            GlStateManager.scale(-.015625, -.015625, .015625);
            GlStateManager.disableLighting();
            String marker = "▼";
            getFontRenderer().drawString(marker, -getFontRenderer().getStringWidth(marker) / 2, -2, 0xffff3030);
            GlStateManager.enableLighting();
            GlStateManager.popMatrix();
        }
    }

    private void drawChess(TileEntityJoy tile, String board) {
        boolean chinese = tile instanceof TileEntityChineseChess;
        TileEntityChineseChess xiangqi = chinese ? (TileEntityChineseChess) tile : null;
        TileEntityWChess western = chinese ? null : (TileEntityWChess) tile;
        String atlas = board + "_pieces";
        String[] pieceNames = chinese ? CHINESE : WESTERN;
        double step = chinese ? .304 : .25;
        int selected = chinese ? xiangqi.selectedSquare() : western.getSelectChessPoint();
        for (int row = 0; row < (chinese ? 10 : 8); row++) {
            for (int col = 0; col < (chinese ? 9 : 8); col++) {
                int square = chinese ? com.github.tartaricacid.touhoulittlemaid.api.game.xqwlight.Position.COORD_XY(
                        com.github.tartaricacid.touhoulittlemaid.api.game.xqwlight.Position.FILE_LEFT + col,
                        com.github.tartaricacid.touhoulittlemaid.api.game.xqwlight.Position.RANK_TOP + row)
                        : Position.COORD_XY(Position.FILE_LEFT + col, Position.RANK_TOP + row);
                int value = chinese ? xiangqi.pieceAt(col, row) : western.getChessData().squares[square];
                if (value == 0) continue;
                int mesh = value < 16 ? value - 8 : pieceNames.length / 2 + value - 16;
                GlStateManager.pushMatrix();
                GlStateManager.translate(step * col - (chinese ? 1.365 : .875), chinese ? .125 : .1175,
                        step * row - (chinese ? 1.370 : .875));
                GlStateManager.rotate(180, 0, 1, 0);
                if (!chinese) GlStateManager.scale(.9, .9, .9);
                draw(root(atlas, pieceNames[mesh]), atlas);
                if (square == selected) draw(root(atlas, chinese ? "Selected" : "SELECT"), atlas);
                GlStateManager.popMatrix();
            }
        }
    }
}
