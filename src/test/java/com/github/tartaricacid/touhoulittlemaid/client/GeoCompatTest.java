package com.github.tartaricacid.touhoulittlemaid.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * r16：{@code uv_size:[0,0]} 零尺寸面按模型类型落位。
 * GECKO（上游 GeoMesh 照画）→ 采样点挪到像素中心；BEDROCK（上游 BedrockCubePerFace 跳过）→ 缺面占位。
 */
class GeoCompatTest {
    private static final String GEO = """
            {"format_version":"1.12.0","minecraft:geometry":[{
              "description":{"identifier":"geometry.test","texture_width":64,"texture_height":64},
              "bones":[{"name":"root","pivot":[0,0,0],"cubes":[{"origin":[0,0,0],"size":[4,4,4],"uv":{%s}}]}]}]}
            """;

    private static byte[] adapt(String faces, boolean bedrock) {
        return GeoCompat.adapt(String.format(GEO, faces).getBytes(StandardCharsets.UTF_8), bedrock);
    }

    private static JsonObject cubeUv(byte[] adapted) {
        return JsonParser.parseString(new String(adapted, StandardCharsets.UTF_8)).getAsJsonObject()
                .getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject()
                .getAsJsonArray("bones").get(0).getAsJsonObject()
                .getAsJsonArray("cubes").get(0).getAsJsonObject()
                .getAsJsonObject("uv").getAsJsonObject();
    }

    private static void assertZeroFace(JsonObject uv, String face, double u, double v) {
        JsonObject f = uv.getAsJsonObject(face);
        assertEquals(u, f.getAsJsonArray("uv").get(0).getAsDouble(), 1e-9, face + " u");
        assertEquals(v, f.getAsJsonArray("uv").get(1).getAsDouble(), 1e-9, face + " v");
        assertEquals(0, f.getAsJsonArray("uv_size").get(0).getAsDouble(), 1e-9, face + " size u");
        assertEquals(0, f.getAsJsonArray("uv_size").get(1).getAsDouble(), 1e-9, face + " size v");
    }

    @Test
    void geckoFlatFacesAreKeptAndSampledFromTheTexelCentre() {
        JsonObject uv = cubeUv(adapt("\"north\":{\"uv\":[36,67],\"uv_size\":[0,0]},"
                + "\"west\":{\"uv\":[2,2],\"uv_size\":[4,4]}", false));
        assertZeroFace(uv, "north", 36.5, 67.5);
        // 普通面一个字节不动。
        assertEquals(2, uv.getAsJsonObject("west").getAsJsonArray("uv").get(0).getAsDouble(), 1e-9);
        assertEquals(4, uv.getAsJsonObject("west").getAsJsonArray("uv_size").get(1).getAsDouble(), 1e-9);
        // 没声明的面才是占位签名，MaidGeoBatch.isFillFace 据此隐藏。
        for (String missing : new String[]{"south", "east", "up", "down"}) {
            assertZeroFace(uv, missing, 0, 0);
        }
    }

    @Test
    void bedrockFlatFacesBecomeTheHiddenPlaceholder() {
        // 上游 BedrockCubePerFace.fillUV：equalZero(uvSize) → emptyFacesMask，uv 指哪都跳过。
        JsonObject uv = cubeUv(adapt("\"north\":{\"uv\":[36,67],\"uv_size\":[0,0]},"
                + "\"east\":{\"uv\":[-1,5],\"uv_size\":[0,0]},"
                + "\"west\":{\"uv\":[2,2],\"uv_size\":[4,4]}", true));
        assertZeroFace(uv, "north", 0, 0);
        assertZeroFace(uv, "east", 0, 0);
        assertEquals(2, uv.getAsJsonObject("west").getAsJsonArray("uv").get(0).getAsDouble(), 1e-9);
        // 棋盘几何也是 Bedrock 来源。
        uv = cubeUv(GeoCompat.adaptBoard(String.format(GEO,
                "\"north\":{\"uv\":[36,67],\"uv_size\":[0,0]}").getBytes(StandardCharsets.UTF_8)));
        assertZeroFace(uv, "north", 0, 0);
    }

    @Test
    void originFlatFacesStayPlaceholdersAndSettlingIsIdempotent() {
        String faces = "\"north\":{\"uv\":[53,59],\"uv_size\":[0,0]},"
                + "\"east\":{\"uv\":[-1,5],\"uv_size\":[0,0]},"
                + "\"up\":{\"uv\":[0,0],\"uv_size\":[0,0]}";
        byte[] once = adapt(faces, false);
        // 内置资源可能已被构建期补面脚本处理过，adapt 自身也会被重复调用：结果必须逐字节相同。
        assertArrayEquals(once, GeoCompat.adapt(once, false));
        JsonObject uv = cubeUv(once);
        // floor 而不是截断：负 uv 也要落在自己那一格的中心。
        assertZeroFace(uv, "north", 53.5, 59.5);
        assertZeroFace(uv, "east", -0.5, 5.5);
        // uv:[0,0] 分不清是作者还是补面脚本写的，一律当占位，不能被挪到 (0.5,0.5) 后画出来。
        assertZeroFace(uv, "up", 0, 0);
        byte[] bedrock = adapt(faces, true);
        assertArrayEquals(bedrock, GeoCompat.adapt(bedrock, true));
    }
}
