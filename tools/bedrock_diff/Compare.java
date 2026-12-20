package com.github.tartaricacid.touhoulittlemaid.client.bedrock;

import com.github.tartaricacid.simplebedrockmodel.client.bedrock.*;
import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart;
import com.github.tartaricacid.simplebedrockmodel.client.bedrock.pojo.BedrockModelPOJO;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.zip.ZipFile;
import javax.vecmath.Point3f;

public final class Compare extends VertexConsumer {
    private record Vertex(float x, float y, float z, float u, float v) {}
    private final ArrayList<Vertex> expected = new ArrayList<>();
    private float x,y,z;
    private int total;
    private float maxPos, maxUv;

    public VertexConsumer addVertex(float x,float y,float z) {
        this.x=x; this.y=y; this.z=z;
        return this;
    }

    public VertexConsumer setUv(float u,float v) {
        expected.add(new Vertex(x,y,z,u,v));
        return this;
    }

    private void check(String id, String json) {
        var pojo = BedrockModelUtil.GSON.fromJson(json, BedrockModelPOJO.class);
        var root = new BedrockPart();
        var parts = (pojo.getGeometryModelNew() == null
                ? LegacyModelReader.load(pojo, root) : NewModelReader.load(pojo, root)).getLeft();
        var model = BedrockNativeModel.parse(json, id);
        int start = total;
        for (int pass = 0; pass < 2; pass++) {
            if (pass == 1) {
                root.offsetY = 0.3f;
                model.root.oy = 4.8f;
                for (String key : new String[]{"head","armRight","legLeft"}) {
                    if (!parts.containsKey(key)) continue;
                    var bone = model.byName.get(key);
                    var part = parts.get(key);
                    bone.rx = part.xRot = -0.73f;
                    bone.ry = part.yRot = 0.51f;
                    bone.rz = part.zRot = 0.29f;
                }
                if (parts.containsKey("blink")) {
                    model.byName.get("blink").visible = parts.get("blink").visible = false;
                }
            }
            expected.clear();
            root.render(new PoseStack(), this, 0, 0, -1);
            model.updatePose();
            int count = 0;
            for (var node : model.drawOrder) {
                if (!node.drawn) continue;
                for (var q : node.quads) for (int i = 0; i < 4; i++) {
                    var p = new Point3f(q.v[i]);
                    p.scale(1f/16);
                    node.pose.transform(p);
                    var e = expected.get(count++);
                    float dp = Math.max(Math.abs(p.x-e.x),Math.max(Math.abs(p.y-e.y),Math.abs(p.z-e.z)));
                    float du = Math.max(Math.abs(q.uv[i][0]-e.u),Math.abs(q.uv[i][1]-e.v));
                    if (!(dp <= 1e-5f && du <= 1e-6f))
                        throw new AssertionError(id+" pass="+pass+" bone="+node.name+" vertex="+count+" pos="+dp+" uv="+du);
                    maxPos=Math.max(dp,maxPos);
                    maxUv=Math.max(du,maxUv);
                }
            }
            if (count == 0 || count != expected.size()) throw new AssertionError(id+" count="+count+" expected="+expected.size());
            total += count;
        }
        System.out.println("PASS "+id+" vertices="+(total-start));
    }

    public static void main(String[] args) throws Exception {
        var c = new Compare();
        int models = 0;
        for (String file : args) try (var zip = new ZipFile(file)) {
            int before = models;
            for (var it = zip.entries();it.hasMoreElements();) {
                var entry = it.nextElement();
                var name = entry.getName();
                if (!name.contains("/models/entity/") || !name.endsWith(".json")) continue;
                try (var in = zip.getInputStream(entry)) {
                    c.check(name, new String(in.readAllBytes(), StandardCharsets.UTF_8));
                }
                models++;
            }
            if (before == models) throw new AssertionError("No models/entity/*.json in "+file);
        }
        System.out.println("packs models="+models+" vertices="+c.total+" maxPos="+c.maxPos+" maxUV="+c.maxUv);
        c.check("synthetic-new", """
            {"format_version":"1.12.0","minecraft:geometry":[{"description":{
             "texture_width":96,"texture_height":64,"visible_bounds_offset":[0,1,0],
             "visible_bounds_width":4,"visible_bounds_height":4},"bones":[
             {"name":"head","pivot":[1,14,2],"rotation":[10,20,30],"mirror":true,"cubes":[
              {"origin":[-1,12,0],"size":[4.5,3,2],"inflate":0.2,"uv":[2,3]},
              {"origin":[1,14,0],"size":[2,3,4],"pivot":[0,16,0],"rotation":[25,20,15],
               "uv":{"up":{"uv":[1,2],"uv_size":[3,4],"uv_rotation":90},
                     "east":{"uv":[8,9],"uv_size":[3,4],"uv_rotation":180},
                     "south":{"uv":[5,6],"uv_size":[2,3],"uv_rotation":270}}}]},
             {"name":"blink","parent":"head","pivot":[0,14,1],"cubes":[
              {"origin":[0,14,1],"size":[3,2,1],"uv":[12,12]}]}]}]}
            """);
        System.out.println("combined vertices="+c.total+" maxPos="+c.maxPos+" maxUV="+c.maxUv);
    }
}
