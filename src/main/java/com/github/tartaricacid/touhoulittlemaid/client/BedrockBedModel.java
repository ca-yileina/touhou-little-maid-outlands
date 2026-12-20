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
 * <b>上游 26.1.2 Bedrock 床网格在 1.12.2 的等价运行时</b>。
 *
 * <p>上游 {@code MaidBedRenderer} 用第三方库 {@code simplebedrockmodel} 的
 * {@code SimpleBedrockModel} 在 HEAD 的 BlockEntity 上画整张跨两格网格，
 * 贴图是 128×128 atlas、像素级 UV、带 bone/cube rotation 与负 uv_size 镜像。
 * 1.12.2 没有这套运行时（这正是用户问「是不是少了 API」的答案：缺的是
 * 这层库，不是 MC 的渲染 API）。
 *
 * <p>{@code tools/gen_v96_bedrock_bed.py} 在构建期逐行复刻上游
 * {@code NewModelReader} / {@code BedrockModelUtil} / {@code FaceItem} 的
 * 变换链，把 geo 编译成 quad（顶点 + 归一化 UV + 面亮度）。本类只负责
 * 加载与缓存，渲染在 {@link RenderMaidBed}。
 */
public final class BedrockBedModel {

    private static final Logger LOGGER = LogManager.getLogger("TLM/BedrockBed");
    private static final Map<String, BedrockBedModel> CACHE = new HashMap<>();

    /** 一个面：4 个顶点（格单位）+ 4 个 UV（0..1）+ 固定面亮度。 */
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
    public final int textureWidth;
    public final int textureHeight;

    private BedrockBedModel(List<Quad> quads, int textureWidth, int textureHeight) {
        this.quads = quads;
        this.textureWidth = textureWidth;
        this.textureHeight = textureHeight;
    }

    public static BedrockBedModel get(String color) {
        BedrockBedModel cached = CACHE.get(color);
        if (cached != null) {
            return cached;
        }
        try {
            BedrockBedModel loaded = load(color);
            CACHE.put(color, loaded);
            LOGGER.info("[TLM/BedrockBed] 载入上游 Bedrock 床 {}：{} 个 quad，贴图 {}x{}",
                    color, loaded.quads.size(), loaded.textureWidth, loaded.textureHeight);
            return loaded;
        } catch (Exception e) {
            LOGGER.error("[TLM/BedrockBed] 载入 Bedrock 床 " + color + " 失败", e);
            CACHE.put(color, EMPTY);
            return EMPTY;
        }
    }

    private static final BedrockBedModel EMPTY =
            new BedrockBedModel(new ArrayList<>(), 128, 128);

    private static BedrockBedModel load(String color) throws Exception {
        ResourceLocation loc = new ResourceLocation(
                "touhou_little_maid", "models/bedrock_bed/" + color + ".json");
        JsonObject root;
        try (IResource res = Minecraft.getMinecraft().getResourceManager().getResource(loc);
             Reader reader = new InputStreamReader(res.getInputStream(), StandardCharsets.UTF_8)) {
            JsonElement parsed = new JsonParser().parse(reader);
            root = parsed.getAsJsonObject();
        }
        int texW = root.get("texture_width").getAsInt();
        int texH = root.get("texture_height").getAsInt();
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
        return new BedrockBedModel(quads, texW, texH);
    }
}
