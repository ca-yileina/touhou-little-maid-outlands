package com.github.tartaricacid.touhoulittlemaid.client.bedrock;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * <b>Bedrock {@code .animation.json} 关键帧求值器（原生引擎用）</b>。
 *
 * <p>原生 BEDROCK 路径此前只跑 Java 行为脚本（{@code BedrockAnimation.REGISTRY}），
 * 第三方 BEDROCK 包自带的 {@code animations.<名>.bones.<骨骼>.rotation/position}
 * 关键帧时间轴从不求值 —— 这是「非 GeckoLib 模型看不见动画」的系统性根因（GECKO 由
 * SauriaLib 求值所以没事）。本类解析这些时间轴并按时间采样出每骨骼的旋转(度)/位移，
 * 供 {@code BedrockAnimation} 写回 {@link BedrockNativeModel.Node}。
 *
 * <p>支持 Bedrock 动画常见形态：
 * <ul>
 *   <li>{@code rotation / position} 既可是常量三元组，也可是 {@code {"0.0":[..],"0.5":[..]}} 时间轴；</li>
 *   <li>关键帧时间升序、线性插值（Bedrock 的 catmullrom 以线性近似，误差对姿态影响小，见注释）；</li>
 *   <li>{@code loop} + {@code animation_length}；时间落在范围外的处理（loop 取模 / 否则钳到末帧）。</li>
 * </ul>
 * Molang 表达式、morph、粒子/音效等非几何通道不在本类范围（后续扩展）。
 */
public final class BedrockClip {

    /** 一个关键帧时间点 + 三维值。 */
    private record Key(float t, float[] v) {}

    /** 一条时间轴（按 t 升序）+ 曲线模式。 */
    private record Track(List<Key> keys, Curve curve) {
        boolean empty() { return keys.isEmpty(); }
    }

    /** Bedrock 支持的插值模式（linear 默认、catmullrom 平滑、hold 阶梯）。 */
    public enum Curve { LINEAR, CATMULLROM, HOLD }

    /** 单个动画片段里一根骨骼的旋转/位移轨道（可缺省）。 */
    private static final class BoneTrack {
        Track rot;   // 度
        Track pos;   // 格（Bedrock 位移单位）
        Track scale; // r43：骨骼缩放轨道（独立于 pos）
        float[] staticRot;   // 无时间轴时的常量旋转
        float[] staticPos;
        float[] staticScale;
    }

    /** 一个具名动画。 */
    public static final class Clip {
        public final String name;
        final boolean loop;
        final float length;          // 秒；<=0 视为 1
        final float blendWeight;     // r43：可选 blend_weight（0..1，未知表达式保守取 1）
        final Map<String, BoneTrack> bones;
        Clip(String name, boolean loop, float length, float blendWeight, Map<String, BoneTrack> bones) {
            this.name = name; this.loop = loop; this.length = length > 0 ? length : 1f;
            this.blendWeight = Math.max(0f, Math.min(1f, blendWeight));
            this.bones = bones;
        }
    }

    private final Map<String, Clip> clips;

    private BedrockClip(Map<String, Clip> clips) { this.clips = clips; }

    public boolean isEmpty() { return clips.isEmpty(); }

    public Clip clip(String name) { return clips.get(name); }

    public java.util.Set<String> names() { return clips.keySet(); }

    /** 解析整份 animation.json（{@code {"animations": {...}}}）。解析失败返回空对象，绝不抛。 */
    public static BedrockClip parse(JsonObject root) {
        Map<String, Clip> out = new HashMap<>();
        try {
            JsonElement anims = root == null ? null : root.get("animations");
            if (anims == null || !anims.isJsonObject()) return new BedrockClip(out);
            for (Map.Entry<String, JsonElement> e : anims.getAsJsonObject().entrySet()) {
                JsonElement av = e.getValue();
                if (av == null || !av.isJsonObject()) continue;
                JsonObject a = av.getAsJsonObject();
                // r43：loop 可为布尔 / "loop" / Molang 字符串；未知表达式保守取不循环，
                // 避免无法求值的第三方包把姿态无限取模到错误帧。
                JsonElement loopEl = a.get("loop");
                boolean loop = loopEl != null && loopEl.isJsonPrimitive()
                        ? (loopEl.getAsJsonPrimitive().isBoolean()
                            ? loopEl.getAsBoolean()
                            : "loop".equals(str(loopEl)) || MolangEval.truth(str(loopEl), Map.of()))
                        : "loop".equals(str(loopEl));
                float len = a.has("animation_length") ? num(a.get("animation_length"), 1f) : 1f;
                float weight = 1f;
                if (a.has("blend_weight")) {
                    JsonElement w = a.get("blend_weight");
                    if (w != null && w.isJsonPrimitive() && w.getAsJsonPrimitive().isNumber()) {
                        weight = num(w, 1f);
                    } else if (w != null && w.isJsonPrimitive() && !w.getAsJsonPrimitive().isBoolean()) {
                        // 字符串 blend_weight（Molang 表达式或数字串）走求值器；未知即 0。
                        weight = (float) MolangEval.eval(str(w), Map.of());
                    }
                }
                Map<String, BoneTrack> bones = new HashMap<>();
                JsonElement bEl = a.get("bones");
                if (bEl != null && bEl.isJsonObject()) {
                    for (Map.Entry<String, JsonElement> be : bEl.getAsJsonObject().entrySet()) {
                        JsonElement bv = be.getValue();
                        if (bv == null || !bv.isJsonObject()) continue;
                        BoneTrack bt = new BoneTrack();
                        JsonObject bo = bv.getAsJsonObject();
                        Curve boneCurve = bo.has("curve") ? parseCurve(str(bo.get("curve")), Curve.LINEAR) : Curve.LINEAR;
                        if (bo.has("lerp_mode")) boneCurve = parseCurve(str(bo.get("lerp_mode")), boneCurve);
                        readTrack(bo, "rotation", bt, 0, boneCurve);
                        readTrack(bo, "position", bt, 1, boneCurve);
                        readTrack(bo, "scale", bt, 2, boneCurve);
                        bones.put(be.getKey(), bt);
                    }
                }
                out.put(e.getKey(), new Clip(e.getKey(), loop, len, weight, bones));
            }
        } catch (RuntimeException ex) {
            TouhouLittleMaid.LOGGER.warn("[TLM/anim] Bedrock 动画解析失败: {}", ex.toString());
            return new BedrockClip(new HashMap<>());
        }
        return new BedrockClip(out);
    }

    /** channel: 0=rotation, 1=position, 2=scale。 */
    private static void readTrack(JsonObject bone, String field, BoneTrack bt, int channel, Curve defCurve) {
        JsonElement el = bone.get(field);
        if (el == null) return;
        if (el.isJsonArray()) {                 // 常量三元组
            float[] v = vec(el);
            if (channel == 0) bt.staticRot = v;
            else if (channel == 1) bt.staticPos = v;
            else bt.staticScale = v;
            return;
        }
        if (!el.isJsonObject()) return;
        JsonObject obj = el.getAsJsonObject();
        Curve curve = obj.has("curve") ? parseCurve(str(obj.get("curve")), defCurve) : defCurve;
        if (obj.has("lerp_mode")) curve = parseCurve(str(obj.get("lerp_mode")), curve);
        List<Key> keys = new ArrayList<>();
        for (Map.Entry<String, JsonElement> ke : obj.entrySet()) {
            String k = ke.getKey();
            if ("curve".equals(k) || "lerp_mode".equals(k)) continue;
            JsonElement kv = ke.getValue();
            float t = floatOr(k, -1f);
            if (t < 0f) continue;
            float[] v = null;
            // r43：Bedrock 关键帧可带 pre/post 步进值（{"0.0":{"post":[..]}}）。
            if (kv != null && kv.isJsonObject()) {
                JsonObject ko = kv.getAsJsonObject();
                if (ko.has("vector")) v = vec(ko.get("vector"));
                else if (ko.has("post")) v = vec(ko.get("post"));
                else if (ko.has("pre")) v = vec(ko.get("pre"));
            } else {
                v = vec(kv);
            }
            if (v == null) continue;
            keys.add(new Key(t, v));
        }
        keys.sort((x, y) -> Float.compare(x.t, y.t));
        if (!keys.isEmpty()) {
            Track tr = new Track(keys, curve);
            if (channel == 0) bt.rot = tr;
            else if (channel == 1) bt.pos = tr;
            else bt.scale = tr;
        }
    }

    private static Curve parseCurve(String s, Curve def) {
        if (s == null) return def;
        switch (s.toLowerCase()) {
            case "catmullrom": return Curve.CATMULLROM;
            case "hold": return Curve.HOLD;
            case "linear": return Curve.LINEAR;
            default: return def;
        }
    }

    /** 采样结果：某骨骼本帧的旋转(度，可为 null)与位移(格，可为 null)。 */
    public static final class Sample {
        public final float[] rotDeg;   // 可空
        public final float[] pos;      // 可空
        Sample(float[] rotDeg, float[] pos) { this.rotDeg = rotDeg; this.pos = pos; }
    }

    /** 时间轴采样。返回 Map：boneName → Sample（仅含该动画覆盖到的骨骼）。 */
    public Map<String, Sample> sample(String clipName, float timeSeconds) {
        Map<String, Sample> out = new HashMap<>();
        Clip c = clips.get(clipName);
        if (c == null) return out;
        float t = c.loop ? mod(timeSeconds, c.length) : Math.min(Math.max(timeSeconds, 0f), c.length);
        for (Map.Entry<String, BoneTrack> e : c.bones.entrySet()) {
            BoneTrack bt = e.getValue();
            float[] rot = sampleTrack(bt.rot, bt.staticRot, t);
            float[] pos = sampleTrack(bt.pos, bt.staticPos, t);
            if (rot != null || pos != null) out.put(e.getKey(), new Sample(rot, pos));
        }
        return out;
    }

    /** r43：某动画某时刻的骨骼缩放轨道（供控制器/骨骼矩阵按需使用）。 */
    public Map<String, float[]> sampleScale(String clipName, float timeSeconds) {
        Map<String, float[]> out = new HashMap<>();
        Clip c = clips.get(clipName);
        if (c == null) return out;
        float t = c.loop ? mod(timeSeconds, c.length) : Math.min(Math.max(timeSeconds, 0f), c.length);
        for (Map.Entry<String, BoneTrack> e : c.bones.entrySet()) {
            float[] s = sampleTrack(e.getValue().scale, e.getValue().staticScale, t);
            if (s != null) out.put(e.getKey(), s);
        }
        return out;
    }

    /** 某动画覆盖的骨骼集合（供按名字找 Node）。 */
    public java.util.Set<String> bones(String clipName) {
        Clip c = clips.get(clipName);
        return c == null ? java.util.Collections.emptySet() : c.bones.keySet();
    }

    private static float[] sampleTrack(Track track, float[] staticV, float t) {
        if (track != null && !track.empty()) return interp(track, t);
        return staticV;   // 常量或 null
    }

    private static float[] interp(Track tr, float t) {
        List<Key> k = tr.keys;
        if (k.size() == 1 || t <= k.get(0).t) return clone3(k.get(0).v);
        if (t >= k.get(k.size() - 1).t) return clone3(k.get(k.size() - 1).v);
        int seg = 0;
        for (int i = 0; i + 1 < k.size(); i++) {
            if (t >= k.get(i).t && t <= k.get(i + 1).t) { seg = i; break; }
        }
        Key a = k.get(seg), b = k.get(seg + 1);
        float span = b.t - a.t;
        float u = span <= 1e-6f ? 0f : (t - a.t) / span;
        if (tr.curve == Curve.HOLD) return clone3(a.v);
        if (tr.curve == Curve.CATMULLROM && k.size() >= 3) {
            // 取前后各一控制点（端点处复制），标准 centripetal-agnostic Catmull-Rom。
            float[] p0 = k.get(Math.max(0, seg - 1)).v;
            float[] p1 = a.v, p2 = b.v;
            float[] p3 = k.get(Math.min(k.size() - 1, seg + 2)).v;
            float u2 = u * u, u3 = u2 * u;
            float[] out = new float[3];
            for (int j = 0; j < 3; j++) {
                out[j] = 0.5f * ((2 * p1[j])
                        + (-p0[j] + p2[j]) * u
                        + (2 * p0[j] - 5 * p1[j] + 4 * p2[j] - p3[j]) * u2
                        + (-p0[j] + 3 * p1[j] - 3 * p2[j] + p3[j]) * u3);
            }
            return out;
        }
        return new float[]{
                a.v[0] + (b.v[0] - a.v[0]) * u,
                a.v[1] + (b.v[1] - a.v[1]) * u,
                a.v[2] + (b.v[2] - a.v[2]) * u};
    }

    private static float mod(float a, float b) {
        float r = a % b;
        return r < 0 ? r + b : r;
    }

    private static float[] clone3(float[] v) { return new float[]{v[0], v[1], v[2]}; }

    private static float[] vec(JsonElement el) {
        if (el == null || !el.isJsonArray()) return null;
        List<JsonElement> a = el.getAsJsonArray().asList();
        if (a.size() < 3) return null;
        return new float[]{num(a.get(0), 0), num(a.get(1), 0), num(a.get(2), 0)};
    }

    private static float num(JsonElement el, float def) {
        try { return el == null ? def : el.getAsFloat(); } catch (RuntimeException e) { return def; }
    }

    private static String str(JsonElement el) { return el == null ? "" : el.getAsString(); }

    private static float floatOr(String s, float def) {
        try { return Float.parseFloat(s); } catch (RuntimeException e) { return def; }
    }
}
