package com.github.tartaricacid.touhoulittlemaid.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IResource;
import net.minecraft.util.ResourceLocation;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * <b>上游家具方块 Bedrock 网格在 1.12.2 的等价运行时</b>。
 *
 * <p>用户反馈「有些物品只有贴图，放出来没有建模」——garage_kit / picnic_basket /
 * snack_cabinet 三个方块此前只是 {@code block/cube_all} 单图立方体。上游 26.1.2
 * 用完整的 Bedrock 3D 几何（手办展台 / 铺开的野餐垫 / 零食柜）。本类和
 * {@link RenderBedrockFurniture} 把构建期由 {@code tools/gen_bedrock_furniture.py}
 * 编译出的 quad 网格画在方块实体上，与 {@link BedrockBedModel}（女仆床）同构。
 *
 * <p>每个 quad = 4 个顶点（1.12.2 方块局部 0..1 格）+ 4 个 UV（0..1）+ 面亮度。
 */
public final class BedrockFurnitureModel {

    private static final Logger LOGGER = LogManager.getLogger("TLM/BedrockFurniture");
    private static final Map<String, BedrockFurnitureModel> CACHE = new HashMap<>();

    public static final class Quad {
        public final double[][] v;
        public final float[][] uv;
        public final float light;

        Quad(double[][] v, float[][] uv, float light) {
            this.v = v;
            this.uv = uv;
            this.light = light;
        }
    }

    public final List<Quad> quads;
    public final ResourceLocation texture;

    private BedrockFurnitureModel(List<Quad> quads, ResourceLocation texture) {
        this.quads = quads;
        this.texture = texture;
    }

    /** r47：资源重载时清空缓存，避免旧网格/贴图路径一直留在内存里。 */
    public static void clearCache() {
        CACHE.clear();
    }

    /** 家具 id → 模型。加载失败返回 EMPTY，绝不抛异常中断渲染。 */
    public static BedrockFurnitureModel get(String id) {
        BedrockFurnitureModel cached = CACHE.get(id);
        if (cached != null) {
            return cached;
        }
        try {
            BedrockFurnitureModel loaded = load(id);
            CACHE.put(id, loaded);
            LOGGER.info("[TLM/BedrockFurniture] 载入上游 Bedrock 家具 {}：{} 个 quad",
                    id, loaded.quads.size());
            return loaded;
        } catch (Exception e) {
            LOGGER.error("[TLM/BedrockFurniture] 载入 Bedrock 家具 " + id + " 失败", e);
            CACHE.put(id, EMPTY);
            return EMPTY;
        }
    }

    private static final BedrockFurnitureModel EMPTY =
            new BedrockFurnitureModel(new ArrayList<>(),
                    new ResourceLocation("touhou_little_maid", "textures/bedrock_furniture/garage_kit.png"));

    private static BedrockFurnitureModel load(String id) throws Exception {
        ResourceLocation loc = new ResourceLocation(
                "touhou_little_maid", "models/bedrock_furniture/" + id + ".json");
        JsonObject root;
        try (IResource res = Minecraft.getMinecraft().getResourceManager().getResource(loc);
             Reader reader = new InputStreamReader(res.getInputStream(), StandardCharsets.UTF_8)) {
            JsonElement parsed = new JsonParser().parse(reader);
            root = parsed.getAsJsonObject();
        }
        List<Quad> quads = new ArrayList<>();
        for (JsonElement qe : root.getAsJsonArray("quads")) {
            JsonObject q = qe.getAsJsonObject();
            double[][] v = new double[4][3];
            JsonArray va = q.getAsJsonArray("v");
            for (int i = 0; i < 4; i++) {
                JsonArray p = va.get(i).getAsJsonArray();
                v[i][0] = p.get(0).getAsDouble();
                v[i][1] = p.get(1).getAsDouble();
                v[i][2] = p.get(2).getAsDouble();
            }
            float[][] uv = new float[4][2];
            JsonArray ua = q.getAsJsonArray("uv");
            for (int i = 0; i < 4; i++) {
                JsonArray p = ua.get(i).getAsJsonArray();
                uv[i][0] = p.get(0).getAsFloat();
                uv[i][1] = p.get(1).getAsFloat();
            }
            quads.add(new Quad(v, uv, q.get("l").getAsFloat()));
        }
        // snack_cabinet_full / _half 复用 snack_cabinet.png 图集：
        // 编译产物用可选字段 texture 指定贴图路径，缺省仍是 <id>.png。
        String texPath = root.has("texture")
                ? root.get("texture").getAsString()
                : "textures/bedrock_furniture/" + id + ".png";
        ResourceLocation texture = new ResourceLocation("touhou_little_maid", texPath);
        return new BedrockFurnitureModel(quads, texture);
    }
}
