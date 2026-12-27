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
 *   <li>关键帧时间升序，linear / catmullrom / hold 三种插值；关键帧可带 pre/post 步进值
 *       （进入用 pre、离开用 post，缺一侧复用另一侧）；</li>
 *   <li>{@code loop} + {@code animation_length}；时间落在范围外的处理（loop 取模 / 否则钳到末帧）；</li>
 *   <li>{@code scale} 轨道；clip 级 {@code blend_weight}（常量或 Molang 表达式，运行帧由
 *       {@link MolangEval} 求值）。</li>
 * </ul>
 * 粒子 / 音效等非几何通道仍不在本类范围。
 */
public final class BedrockClip {

    /**
     * r45：关键帧 pre/post 双侧语义开关（应急回退用，默认开）。
     *
     * <p>关闭时每个关键帧的 post 按 pre 取值，即 r43「一个关键帧一个值」的旧语义；
     * 同一个开关也管 {@link BedrockClipPlayer} 里的片段权重与缩放轨道。
     * 已解析的 clip 是按切换前的语义建的，切换后要丢掉重解析
     * （{@code BedrockAnimation#syncToggles} 负责）。
     */
    private static volatile boolean extended = true;

    public static void setExtended(boolean value) { extended = value; }

    public static boolean isExtended() { return extended; }

    /** 一个关键帧时间点；pre 用于进入该关键帧，post 用于离开该关键帧。 */
    private record Key(float t, float[] pre, float[] post) {}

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
        // r47：关键帧表达式（字符串型关键帧，按帧求值，不能解析期静态求值）
        Map<Float, String[]> exprRot;
        Map<Float, String[]> exprPos;
        Map<Float, String[]> exprScale;
        boolean hasExpr() {
            return (exprRot != null && !exprRot.isEmpty())
                || (exprPos != null && !exprPos.isEmpty())
                || (exprScale != null && !exprScale.isEmpty());
        }
    }

    /** 一个具名动画。 */
    public static final class Clip {
        public final String name;
        public final boolean loop;
        final float length;          // 秒；<=0 视为 1
        final float blendWeight;
        final String blendWeightExpr;
        final Map<String, BoneTrack> bones;
        Clip(String name, boolean loop, float length, float blendWeight, String blendWeightExpr,
             Map<String, BoneTrack> bones) {
            this.name = name; this.loop = loop; this.length = length > 0 ? length : 1f;
            this.blendWeight = Math.max(0f, Math.min(1f, blendWeight));
            this.blendWeightExpr = blendWeightExpr;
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
                String weightExpr = "";
                if (a.has("blend_weight")) {
                    JsonElement w = a.get("blend_weight");
                    if (w != null && w.isJsonPrimitive() && w.getAsJsonPrimitive().isNumber()) {
                        weight = num(w, 1f);
                    } else if (w != null && w.isJsonPrimitive() && !w.getAsJsonPrimitive().isBoolean()) {
                        // 保留表达式，在播放帧读取 query/控制器变量，不能加载时用空变量求值。
                        weightExpr = str(w);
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
                out.put(e.getKey(), new Clip(e.getKey(), loop, len, weight, weightExpr, bones));
            }
        } catch (RuntimeException ex) {
            TouhouLittleMaid.LOGGER.warn("[TLM/anim] Bedrock 动画解析失败: {}", ex.toString());
            return new BedrockClip(new HashMap<>());
        }
        return new BedrockClip(out);
    }

    /** r47：是否是纯数值字符串（含 NaN/Infinity）—— 这类保持旧的常量语义，不当表达式。 */
    private static boolean isNumericString(String s) {
        if (s == null || s.isBlank()) return false;
        try {
            Double.parseDouble(s.trim());
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** channel: 0=rotation, 1=position, 2=scale。 */
    private static void readTrack(JsonObject bone, String field, BoneTrack bt, int channel, Curve defCurve) {
        JsonElement el = bone.get(field);
        if (el == null) return;
        // r47：Bedrock 1.8+ 允许关键帧值为 Molang 字符串（或含字符串的数组），
        // 例如 "0.0": "Math.sin(query.anim_time * 3) * 10"。解析期无 vars，保留表达式待采样时求值。
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()
                && !isNumericString(el.getAsString())) {
            putExpr(bt, channel, 0f, el.getAsString());
            return;
        }
        if (el.isJsonArray() || (channel == 2 && el.isJsonPrimitive())) {
            // 数组里混有非数值字符串表达式时，按三轴表达式保存；否则按常量向量。
            if (el.isJsonArray() && containsString(el)) {
                // 若数组只是纯数值（无表达式），走常量向量
                boolean hasExpr = false;
                for (JsonElement e : el.getAsJsonArray()) {
                    if (e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()
                            && !isNumericString(e.getAsString())) {
                        hasExpr = true;
                        break;
                    }
                }
                if (hasExpr) {
                    putExpr(bt, channel, 0f, stringAxis(el, 0), stringAxis(el, 1), stringAxis(el, 2));
                    return;
                }
            }
            float[] v = channelVector(el, channel);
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
            // r47：字符串关键帧（或字符串数组 / pre/post 里的字符串）走表达式通道
            if (kv != null && kv.isJsonPrimitive() && kv.getAsJsonPrimitive().isString()
                    && !isNumericString(kv.getAsString())) {
                putExpr(bt, channel, t, kv.getAsString());
                keys.add(null);
                continue;
            }
            if (kv != null && kv.isJsonArray() && containsString(kv)) {
                putExpr(bt, channel, t, stringAxis(kv, 0), stringAxis(kv, 1), stringAxis(kv, 2));
                keys.add(null);
                continue;
            }
            if (kv != null && kv.isJsonObject()) {
                JsonObject ko = kv.getAsJsonObject();
                if (ko.has("pre") || ko.has("post") || ko.has("vector")) {
                    String preS = exprFromElement(ko.has("pre") ? ko.get("pre") : ko.get("vector"));
                    String postS = exprFromElement(ko.has("post") ? ko.get("post") : ko.get("vector"));
                    if (preS != null || postS != null) {
                        putExpr(bt, channel, t, postS != null ? postS : preS);
                        keys.add(null);
                        continue;
                    }
                }
            }
            float[] pre = null;
            float[] post = null;
            // Bedrock 关键帧可带 pre/post 步进值；缺一侧时复用另一侧。
            if (kv != null && kv.isJsonObject()) {
                JsonObject ko = kv.getAsJsonObject();
                if (ko.has("vector")) {
                    pre = post = channelVector(ko.get("vector"), channel);
                } else {
                    pre = ko.has("pre") ? channelVector(ko.get("pre"), channel) : null;
                    post = ko.has("post") ? channelVector(ko.get("post"), channel) : null;
                }
            } else {
                pre = post = channelVector(kv, channel);
            }
            if (pre == null && post == null) continue;
            if (pre == null) pre = post;
            if (post == null) post = pre;
            // 扩展语义关闭时把 post 折叠成 pre：每个关键帧只剩一个值（r43 行为）
            keys.add(extended ? new Key(t, pre, post) : new Key(t, pre, pre));
        }
        keys.removeIf(java.util.Objects::isNull);
        keys.sort((x, y) -> Float.compare(x.t, y.t));
        if (!keys.isEmpty()) {
            Track tr = new Track(keys, curve);
            if (channel == 0) bt.rot = tr;
            else if (channel == 1) bt.pos = tr;
            else bt.scale = tr;
        }
        // r47：同一条轨道混合了数值关键帧与字符串关键帧时，把数值关键帧也并入表达式表，
        // 让 sampleExpr 仍然按时间插值（否则只有字符串关键帧会被当成常量）。
        boolean hasExpr = channel == 0 ? bt.exprRot != null
                : (channel == 1 ? bt.exprPos != null : bt.exprScale != null);
        if (hasExpr && !keys.isEmpty()) {
            for (Key k : keys) {
                String[] axes = {fmt(k.pre[0]), fmt(k.pre[1]), fmt(k.pre[2])};
                putExpr(bt, channel, k.t, axes[0] + "\u0001" + axes[1] + "\u0001" + axes[2]);
            }
        }
    }

    private static String fmt(float v) {
        return Float.isFinite(v) ? Float.toString(v) : "0";
    }

    private static boolean containsString(JsonElement el) {
        if (el == null || !el.isJsonArray()) return false;
        for (JsonElement e : el.getAsJsonArray()) {
            if (e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()) return true;
        }
        return false;
    }

    private static String stringAxis(JsonElement el, int axis) {
        if (el != null && el.isJsonArray()) {
            List<JsonElement> a = el.getAsJsonArray().asList();
            if (a.size() > axis && a.get(axis) != null && a.get(axis).isJsonPrimitive()
                    && a.get(axis).getAsJsonPrimitive().isString()) {
                return a.get(axis).getAsString();
            }
        }
        if (el != null && el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
            String s = el.getAsString();
            // 标量字符串按 X 轴使用（Bedrock 约定），Y/Z 为 0
            return axis == 0 ? s : "0";
        }
        return "0";
    }

    private static String exprFromElement(JsonElement el) {
        if (el == null) return null;
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()
                && !isNumericString(el.getAsString())) return el.getAsString();
        if (el.isJsonArray() && containsString(el)) {
            boolean hasExpr = false;
            for (JsonElement e : el.getAsJsonArray()) {
                if (e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()
                        && !isNumericString(e.getAsString())) { hasExpr = true; break; }
            }
            if (hasExpr) {
                return stringAxis(el, 0) + "\u0001" + stringAxis(el, 1) + "\u0001" + stringAxis(el, 2);
            }
        }
        return null;
    }

    private static void putExpr(BoneTrack bt, int channel, float t, String... exprs) {
        String a = exprs.length > 0 && exprs[0] != null ? exprs[0] : "0";
        String b = exprs.length > 1 && exprs[1] != null ? exprs[1] : "0";
        String c = exprs.length > 2 && exprs[2] != null ? exprs[2] : "0";
        // 字符串数组形式用 \u0001 拼接（三轴独立表达式）；单字符串表示按 X 轴（y/z 0）
        String[] axes = a.indexOf('\u0001') >= 0 ? a.split("\u0001", -1) : new String[]{a, b, c};
        if (axes.length < 3) {
            String[] tmp = new String[]{"0", "0", "0"};
            System.arraycopy(axes, 0, tmp, 0, axes.length);
            axes = tmp;
        }
        Map<Float, String[]> target;
        if (channel == 0) target = bt.exprRot = bt.exprRot == null ? new HashMap<>() : bt.exprRot;
        else if (channel == 1) target = bt.exprPos = bt.exprPos == null ? new HashMap<>() : bt.exprPos;
        else target = bt.exprScale = bt.exprScale == null ? new HashMap<>() : bt.exprScale;
        target.put(t, axes);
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
        public final float[] scale;    // 可空；绝对缩放因子，单位值为 1
        Sample(float[] rotDeg, float[] pos, float[] scale) {
            this.rotDeg = rotDeg; this.pos = pos; this.scale = scale;
        }
    }

    /** 片段权重在当前帧求值；缺省为 1，非法/未知表达式安全返回 0。 */
    public float weight(String clipName, Map<String, Double> vars) {
        Clip c = clips.get(clipName);
        if (c == null) return 0;
        float weight = c.blendWeightExpr.isEmpty() ? c.blendWeight
                : (float) MolangEval.eval(c.blendWeightExpr, vars);
        return Float.isFinite(weight) ? Math.max(0, Math.min(1, weight)) : 0;
    }

    /** 时间轴采样。返回 Map：boneName → Sample（仅含该动画覆盖到的骨骼）。 */
    public Map<String, Sample> sample(String clipName, float timeSeconds) {
        return sample(clipName, timeSeconds, Map.of(), timeSeconds);
    }

    /**
     * r47：带 vars 的采样。字符串/Molang 关键帧以 {@code exprTime}（秒）求值，
     * 常量轨道与表达式同时存在时以表达式为准（Bedrock 语义：表达式覆盖静态值）。
     */
    public Map<String, Sample> sample(String clipName, float timeSeconds, Map<String, Double> vars, float exprTime) {
        Map<String, Sample> out = new HashMap<>();
        Clip c = clips.get(clipName);
        if (c == null) return out;
        float t = c.loop ? mod(timeSeconds, c.length) : Math.min(Math.max(timeSeconds, 0f), c.length);
        Map<String, Double> v = new HashMap<>(vars == null ? Map.of() : vars);
        v.put("query.anim_time", (double) exprTime);
        v.put("q.anim_time", (double) exprTime);
        v.put("query.life_time", (double) exprTime);
        v.put("q.life_time", (double) exprTime);
        for (Map.Entry<String, BoneTrack> e : c.bones.entrySet()) {
            BoneTrack bt = e.getValue();
            float[] rot = sampleTrack(bt.rot, bt.staticRot, t);
            float[] pos = sampleTrack(bt.pos, bt.staticPos, t);
            float[] scale = sampleTrack(bt.scale, bt.staticScale, t);
            float[] er = sampleExpr(bt.exprRot, v, 0f);
            float[] ep = sampleExpr(bt.exprPos, v, 0f);
            float[] es = sampleExpr(bt.exprScale, v, 1f);
            if (er != null) rot = er;
            if (ep != null) pos = ep;
            if (es != null) scale = es;
            if (rot != null || pos != null || scale != null) out.put(e.getKey(), new Sample(rot, pos, scale));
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

    /** r47：按关键帧时间点求出所有已记录字符串关键帧的三轴值（线性取最近段；无则 null）。 */
    private static float[] sampleExpr(Map<Float, String[]> exprs, Map<String, Double> vars, float def) {
        if (exprs == null || exprs.isEmpty()) return null;
        List<Float> times = new ArrayList<>(exprs.keySet());
        java.util.Collections.sort(times);
        double time = vars.getOrDefault("query.anim_time", 0.0D);
        String[] a = exprs.get(times.get(0));
        String[] b = exprs.get(times.get(times.size() - 1));
        double t0 = times.get(0), t1 = times.get(times.size() - 1);
        double u = 0.0D;
        if (times.size() > 1 && t1 > t0) {
            for (int i = 0; i + 1 < times.size(); i++) {
                if (time >= times.get(i) && time <= times.get(i + 1)) {
                    a = exprs.get(times.get(i));
                    b = exprs.get(times.get(i + 1));
                    t0 = times.get(i); t1 = times.get(i + 1);
                    break;
                }
            }
            u = Math.max(0.0D, Math.min(1.0D, (time - t0) / (t1 - t0)));
        }
        float[] out = new float[3];
        for (int i = 0; i < 3; i++) {
            float va = evalExpr(a == null ? "0" : a[i], vars, def);
            float vb = evalExpr(b == null ? "0" : b[i], vars, def);
            out[i] = (float) (va + (vb - va) * u);
        }
        return out;
    }

    private static float evalExpr(String expr, Map<String, Double> vars, float def) {
        if (expr == null || expr.isBlank()) return def;
        double v = MolangEval.eval(expr, vars);
        return Double.isFinite(v) ? (float) v : def;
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
        if (k.size() == 1) return clone3(t < k.get(0).t ? k.get(0).pre : k.get(0).post);
        if (t < k.get(0).t) return clone3(k.get(0).pre);
        if (t >= k.get(k.size() - 1).t) return clone3(k.get(k.size() - 1).post);
        int seg = 0;
        for (int i = 0; i + 1 < k.size(); i++) {
            if (t >= k.get(i).t && t <= k.get(i + 1).t) { seg = i; break; }
        }
        Key a = k.get(seg), b = k.get(seg + 1);
        float span = b.t - a.t;
        float u = span <= 1e-6f ? 0f : (t - a.t) / span;
        if (tr.curve == Curve.HOLD) return clone3(a.post);
        if (tr.curve == Curve.CATMULLROM && k.size() >= 3) {
            // 取前后各一控制点（端点处复制），标准 centripetal-agnostic Catmull-Rom。
            float[] p0 = k.get(Math.max(0, seg - 1)).post;
            float[] p1 = a.post, p2 = b.pre;
            float[] p3 = k.get(Math.min(k.size() - 1, seg + 2)).pre;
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
                a.post[0] + (b.pre[0] - a.post[0]) * u,
                a.post[1] + (b.pre[1] - a.post[1]) * u,
                a.post[2] + (b.pre[2] - a.post[2]) * u};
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

    private static float[] channelVector(JsonElement el, int channel) {
        if (channel == 2 && el != null && el.isJsonPrimitive()) {
            float value = num(el, 1);
            return new float[]{value, value, value};
        }
        if (channel == 2 && el != null && el.isJsonArray()) {
            List<JsonElement> values = el.getAsJsonArray().asList();
            if (values.size() < 3) return null;
            return new float[]{num(values.get(0), 1), num(values.get(1), 1), num(values.get(2), 1)};
        }
        return vec(el);
    }

    private static float num(JsonElement el, float def) {
        try {
            float value = el == null ? def : el.getAsFloat();
            return Float.isFinite(value) ? value : def;
        } catch (RuntimeException e) { return def; }
    }

    private static String str(JsonElement el) { return el == null ? "" : el.getAsString(); }

    private static float floatOr(String s, float def) {
        try { return Float.parseFloat(s); } catch (RuntimeException e) { return def; }
    }
}
