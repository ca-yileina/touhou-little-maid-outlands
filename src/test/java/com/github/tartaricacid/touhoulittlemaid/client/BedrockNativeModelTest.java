package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockNativeModel;
import com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockNativeModel.Node;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BedrockNativeModelTest {
    private static final Path BUILTIN_MAID_MODELS =
            Path.of("src/main/resources/assets/touhou_little_maid/models/entity");

    private static BedrockNativeModel joint(float bodyX) {
        return BedrockNativeModel.parse("""
                {"geometry.model":{"bones":[
                  {"name":"head","pivot":[0,18,0],"cubes":[
                    {"origin":[-4,18,-4],"size":[8,8,8],"uv":[0,0]}]},
                  {"name":"body","pivot":[0,10.5,0],"cubes":[
                    {"origin":[%s,8.999,-3],"size":[6,9,6],"uv":[0,16]}]}
                ]}}
                """.formatted(bodyX), "joint");
    }

    @Test
    void contactLightingTracksHeadPoseAndDoesNotDarkenOtherFaces() {
        var model = joint(-3);
        var head = model.byName.get("head");
        var body = model.byName.get("body");
        var top = body.quads.getFirst();
        float rest = top.contactLight(body, 2);
        assertTrue(rest > 0 && rest < 0.5F);
        head.rx = (float) Math.toRadians(-12);
        model.attachMatrix("head");
        float tilted = top.contactLight(body, 2);
        assertTrue(tilted > rest && tilted < 1);
        for (var q : body.quads.subList(1, 6)) assertEquals(1, q.contactLight(body, 2));
        head.visible = false;
        model.attachMatrix("head");
        assertEquals(1, top.contactLight(body, 2));
        head.visible = true;
        head.ox = 20;
        model.attachMatrix("head");
        assertEquals(1, top.contactLight(body, 2));
    }

    @Test
    void partiallyExposedShoulderKeepsOriginalLight() {
        var body = joint(-5).byName.get("body");
        assertEquals(1, body.quads.getFirst().contactLight(body, 0));
    }

    @Test
    void planarClothRetainsBothUvRegionsAndSolidTrimIsCulledSeparately() {
        var model = BedrockNativeModel.parse("""
                {"geometry.model":{"texturewidth":256,"textureheight":256,"bones":[
                  {"name":"cloth","pivot":[0,0,0],"cubes":[
                    {"origin":[0,0,0],"size":[5,6,0],"uv":[94,0]},
                    {"origin":[0,0,-0.25],"size":[5,0.5,0.5],"uv":[126,20]}
                  ]}
                ]}}
                """, "cloth");
        var faces = model.root.children.getFirst().quads;
        assertEquals(12, faces.size());
        assertTrue(faces.subList(0, 6).stream().allMatch(q -> q.thin));
        assertTrue(faces.subList(6, 12).stream().noneMatch(q -> q.thin));
        assertEquals("north", faces.get(2).face);
        assertEquals("south", faces.get(3).face);
        assertEquals(94, faces.get(2).uv[1][0] * 256);
        assertEquals(99, faces.get(3).uv[1][0] * 256);
    }

    @Test
    void everyBundledMaidGeometryParsesIntoAReachableSingleParentTree() throws IOException {
        Path assets = Path.of("src/main/resources/assets");
        var manifest = JsonParser.parseString(Files.readString(assets.resolve("touhou_little_maid/maid_models.json")))
                .getAsJsonObject().getAsJsonArray("models");
        var files = new java.util.ArrayList<Path>();
        for (var entry : manifest) {
            var model = entry.getAsJsonObject();
            if (!"BEDROCK".equals(model.get("kind").getAsString())) continue;
            files.add(assets.resolve(model.get("geo").getAsString().replace(':', '/')));
            assertTrue(Files.isRegularFile(assets.resolve(model.get("texture").getAsString().replace(':', '/'))));
        }
        assertEquals(207, files.size());
        assertEquals(205, files.stream().distinct().count());

        for (Path file : files) {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            var doc = JsonParser.parseString(json).getAsJsonObject();
            var geometry = doc.getAsJsonArray("minecraft:geometry")
                    .get(0).getAsJsonObject();
            int declaredBones = geometry.getAsJsonArray("bones").size();
            BedrockNativeModel model = assertDoesNotThrow(
                    () -> BedrockNativeModel.parse(json, file.getFileName().toString()),
                    file.getFileName().toString());

            Set<Node> visited = Collections.newSetFromMap(new IdentityHashMap<>());
            ArrayDeque<Node> pending = new ArrayDeque<>(model.root.children);
            int quadCount = 0;
            while (!pending.isEmpty()) {
                Node node = pending.removeLast();
                assertTrue(visited.add(node), file.getFileName() + " 节点被重复挂接或形成环");
                quadCount += node.quads.size();
                for (Node child : node.children) {
                    assertSame(node, child.parent, file.getFileName() + " 子节点父引用不一致");
                    pending.addLast(child);
                }
            }
            assertTrue(Float.isFinite(model.topPx()) && model.topPx() > 0);
            assertEquals(declaredBones, visited.stream().filter(n -> !n.name.isEmpty()).count(), file.getFileName() + " 存在不可达骨骼");
            assertTrue(quadCount > 0, file.getFileName() + " 没有可绘制面");
            assertTrue(model.texWidth > 0 && model.texHeight > 0);
        }
    }

    @Test
    void duplicateBoneNamesKeepTheirOwnChildrenAndPivots() {
        String json = """
                {"format_version":"1.12.0","minecraft:geometry":[{
                  "description":{"identifier":"test","texture_width":64,"texture_height":64},
                  "bones":[
                    {"name":"root","pivot":[0,0,0]},
                    {"name":"leftHair","parent":"root","pivot":[-4,10,0],"rotation":[0,0,-15]},
                    {"name":"firstTip","parent":"leftHair","pivot":[-5,8,0]},
                    {"name":"leftHair","parent":"root","pivot":[4,10,0],"rotation":[0,0,15]},
                    {"name":"secondTip","parent":"leftHair","pivot":[5,8,0]}
                  ]
                }]}
                """;
        BedrockNativeModel model = BedrockNativeModel.parse(json, "test:duplicate");
        Node declaredRoot = model.byName.get("root");
        assertNotNull(declaredRoot);
        List<Node> hairs = declaredRoot.children.stream()
                .filter(node -> node.name.equals("leftHair")).toList();

        assertEquals(2, hairs.size());
        assertNotSame(hairs.get(0), hairs.get(1));
        assertEquals(-4.0F, hairs.get(0).rawPx);
        assertEquals(4.0F, hairs.get(1).rawPx);
        assertEquals("firstTip", hairs.get(0).children.get(0).name);
        assertEquals("secondTip", hairs.get(1).children.get(0).name);
        assertNotEquals(hairs.get(0).rz, hairs.get(1).rz);
    }

    @Test
    void forwardParentCycleFallsBackToRootWithoutLosingEitherBone() {
        String json = """
                {"format_version":"1.12.0","minecraft:geometry":[{
                  "description":{"identifier":"test","texture_width":16,"texture_height":16},
                  "bones":[
                    {"name":"first","parent":"second","pivot":[0,0,0]},
                    {"name":"second","parent":"first","pivot":[0,1,0]}
                  ]
                }]}
                """;
        BedrockNativeModel model = BedrockNativeModel.parse(json, "test:cycle");
        assertEquals(1, model.root.children.size());
        assertEquals("second", model.root.children.get(0).name);
        assertSame(model.root, model.root.children.get(0).parent);
        assertEquals("first", model.root.children.get(0).children.get(0).name);
        assertSame(model.root.children.get(0), model.root.children.get(0).children.get(0).parent);
    }

    private static BedrockNativeModel builtin(String id) throws IOException {
        return BedrockNativeModel.parse(Files.readString(BUILTIN_MAID_MODELS.resolve(id + ".json")), id);
    }

    @Test
    void duplicateNamesInRealModelsPreserveBothBranches() throws IOException {
        var kisume = builtin("kisume");
        var bodies = kisume.root.children.stream().filter(n -> n.name.equals("body")).toList();
        assertEquals(2, bodies.size());
        assertSame(bodies.get(0), kisume.byName.get("bucket").parent);
        assertFalse(bodies.get(1).quads.isEmpty());
        var hairs = builtin("kurokoma_saki").byName.get("hair").children.stream()
                .filter(n -> n.name.equals("leftHair")).toList();
        assertEquals(2, hairs.size());
        assertEquals(3, hairs.get(0).children.size());
        assertEquals(3, hairs.get(1).children.size());
        assertTrue(hairs.get(0).rz * hairs.get(1).rz < 0);
    }

    @Test
    void negativeInflateShrinksDecorationInsteadOfCoveringFace() throws IOException {
        var head = builtin("chimi_houjuu").byName.get("head");
        var front = head.quads.get(8);
        assertEquals("north", front.face);
        assertEquals(1, Math.abs(front.v[0][0] - front.v[1][0]), 1e-5);
        assertEquals(25 / 128f, Math.abs(front.uv[0][0] - front.uv[1][0]), 1e-5);
        assertTrue(builtin("nareko_michigami").topPx() < 34);
    }

    @Test
    void perFaceRotationDoesNotInventAnOppositeFace() {
        var model = BedrockNativeModel.parse("""
                {"geometry.test":{"texturewidth":16,"textureheight":16,"bones":[{"name":"head",
                "cubes":[{"size":[2,3,1],"origin":[0,0,0],"uv":{
                "north":{"uv":[2,4],"uv_size":[2,3],"uv_rotation":90}}}]}]}}
                """, "face");
        var quads = model.byName.get("head").quads;
        assertEquals(1, quads.size());
        assertEquals("north", quads.get(0).face);
        assertArrayEquals(new float[]{2/16f, 7/16f}, quads.get(0).uv[1]);
    }

    @Test
    void deepRigSharesRootPoseWithAttachmentAndResetsBetweenEntities() {
        var bones = new java.util.StringJoiner(",");
        for (int i = 0; i < 90; i++) {
            bones.add("{\"name\":\"b" + i + "\",\"parent\":\"b" + (i-1) + "\",\"pivot\":[1,24,0]}");
        }
        var model = BedrockNativeModel.parse("{\"geometry.test\":{\"bones\":[" + bones + "]}}", "deep");
        model.root.rz = (float) (Math.PI / 2);
        model.root.oy = 8;
        var hand = model.attachMatrix("b89");
        assertEquals(0, hand.m03, 1e-5);
        assertEquals(0.5625, hand.m13, 1e-5);
        assertEquals(hand, model.posedAttachment("b89"));
        model.root.rz = model.root.oy = 0;
        assertEquals(0.0625, model.attachMatrix("b89").m03, 1e-5);
        assertEquals(0, model.posedAttachment("b89").m13, 1e-5);
    }
}
