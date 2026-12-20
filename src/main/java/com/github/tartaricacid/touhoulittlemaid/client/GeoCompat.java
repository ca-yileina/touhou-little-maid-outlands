package com.github.tartaricacid.touhoulittlemaid.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;

/**
 * <b>Bedrock geo 运行时降级</b> —— 把 26.1 资源包里的 {@code format_version 1.21.0}
 * 几何改写成 SauriaLib（GeckoLib 3）能读的 1.12 布局。
 *
 * <p>内置默认模型在构建期由 {@code tools/convert_gecko_pack.py} 处理过；
 * 但<b>下载来的第三方包不可能在构建期处理</b>，所以这里在运行时做等价降级。
 * 四步，严格按「SauriaLib 认什么」来定，绝不凭猜测删数据：
 * <ol>
 *   <li>{@code format_version}：1.21.0 → 1.12.0（几何结构本身向下兼容）；</li>
 *   <li>删 {@code uv_rotation}：SauriaLib 的 {@code FaceUv} 只有
 *       {@code uv / uv_size / material_instance} 三个字段，多出 {@code uv_rotation}
 *       会让 Jackson 抛 {@code UnrecognizedPropertyException}，整个模型解析失败；</li>
 *   <li>补 {@code description.texture_width/texture_height}：缺字段会让
 *       {@code GeoCube} 拆箱 NPE，整模型失效（见 {@link #ensureTextureSize}）；</li>
 *   <li>per-face UV 缺面补齐：{@code GeoCube.quads} 是定长 6 数组，缺面会让
 *       {@code renderCube} 读到 null 而崩客户端。</li>
 *   <li>r16：{@code uv_size:[0,0]} 的零尺寸面按模型类型落位（见
 *       {@link #settleFlatFaces}）—— GECKO 照画并把采样点挪到像素中心，
 *       BEDROCK 改写成缺面占位（上游 {@code BedrockCubePerFace} 同样跳过）。</li>
 * </ol>
 *
 * <p><b>v98：不再剥离 cube 级 pivot/rotation/inflate。</b>
 * v88 曾把 {@code is_gecko:false} 模型的 cube {@code pivot/rotation/inflate}
 * 和骨骼 {@code inflate} 全部删掉，理由是「装饰件被展开成巨大扇形面片」。
 * 但读 SauriaLib 字节码可以确认这些值是<b>被正确支持的</b>：
 * {@code GeoCube.createFromPojoCube} 把 {@code rotation} 转成弧度、
 * {@code pivot.x} 与 {@code origin.x} 一样取负、{@code inflate} 直接参与
 * 顶点构建；{@code IGeoRenderer.renderCube} 会依次
 * {@code moveToPivot(cube) → rotate(cube) → moveBackFromPivot(cube)}。
 * 删掉它们等于把模型里 30% 的几何压平：下载包 739 个 cube 里 226 个有旋转、
 * 182 个有 inflate（发丝、呆毛、裙摆、袖口全在内）。
 * {@code tools/render_geo_preview.py --strip} 的离线对比图可以直接看出差别：
 * 保留时发丝自然垂在脸侧，剥掉后发丝笔直戳出脸外、额头浮出黑方块。
 * 当年"巨大扇形"的真凶更可能是 Box UV 展开错误（v97 已修），
 * 而不是这些变换本身。
 *
 * <p><b>v91 贴图修复（勿回退）</b>：SauriaLib 的 {@code UvUnion$Deserializer}
 * 按 JSON token 自动区分两种 UV —— {@code [u,v]} 数组走 boxUV、
 * {@code {"north":{"uv","uv_size"}, ...}} 对象走 faceUV；
 * {@code GeoCube.createFromPojoCube} 会<b>逐面</b>读
 * {@code FaceUv.getUv()/getUvSize()} 精确建 6 个 quad。也就是说
 * <b>per-face UV 对象是原生支持的，绝不能塌平</b>。
 *
 * <p>v88 曾把每个 cube 的 6 面 UV 全塌成单个 {@code [u,v]}（取第一个面），
 * 导致下载模型的头饰、发丝、翅膀等装饰件六面贴同一块纹理 —— 实机就是用户
 * 反馈的「下载模型有明显的贴图错误、完全没做支持」。实测下载包每个模型有
 * 24~28 个 per-face UV cube 被这样毁掉。现在原样保留每面 UV，只补缺面，
 * 让 SauriaLib 如实还原上游贴图对位。
 *
 * <p><b>v97 Box UV 修正（下载包与内置包同构）</b>：SauriaLib 的 Box UV 展开
 * 与上游 {@code simplebedrockmodel.BedrockCubeBox} <b>不一致</b> ——
 * {@code west}/{@code east} 的起点互换、{@code south} 少偏移一个 depth。
 * 上游表是：
 * <pre>
 *   west  (u,        v+dz)      east  (u+dz+dx,   v+dz)
 *   north (u+dz,     v+dz)      south (u+dz+dx+dz, v+dz)
 *   up    (u+dz+dx,  v)         down  (u+dz,      v)
 * </pre>
 * 内置 153 个模型里 151 个、14076 个 cube 用 Box UV，照 SauriaLib 展开会让
 * 每个非 GeckoLib 模型的左右侧面与背面取到错误贴图区域 —— 即用户反馈的
 * 「贴图错位」。这里把它按上游公式展开成 6 个 per-face（SauriaLib 的
 * per-face 分支是正确的），构建期脚本 {@code convert_boxuv_to_perface.py}
 * 对内置模型做同一件事。
 *
 * <p>任何一步失败都原样返回原始字节，让上层走「解析失败 → 回落内置模型」，
 * 绝不把游戏搞崩。
 */
public final class GeoCompat {

    private static final String[] FACES = {"north", "east", "south", "west", "up", "down"};
    private static final String[] SUPPORTED = {"1.12.0", "1.12.2", "1.14.0"};

    /** r16：延迟到真正打日志时才取 logger —— 单测类路径上没有 log4j，纯几何适配要能脱离它运行。 */
    private static final class Log {
        static final org.apache.logging.log4j.Logger LOG =
                org.apache.logging.log4j.LogManager.getLogger("TLM/uv");
    }

    private GeoCompat() {}

    public static byte[] adapt(byte[] raw) {
        return adapt(raw, false);
    }

    /**
     * 按 26.1 的模型类型选择几何降级策略。
     *
     * @param raw     包内 {@code models/entity/*.json} 原始字节
     * @param bedrock {@code true} 表示 {@code is_gecko:false} 的 SIMPLE_BEDROCK
     *                （Legacy）模型。v98 起两种模型走<b>完全相同</b>的降级路径 ——
     *                SauriaLib 已经原生支持 cube 级 pivot/rotation/inflate，
     *                不再按类型区别对待。参数保留只为兼容既有调用点。
     */
    public static byte[] adapt(byte[] raw, boolean bedrock) {
        return adapt(raw, bedrock, 0, 0);
    }

    /**
     * @param texW/texH 贴图的真实像素宽高（PNG 实测）；{@code <=0} 表示未知。
     *                  见 {@link #applyActualTextureSize}。
     */
    public static byte[] adapt(byte[] raw, boolean bedrock, int texW, int texH) {
        return adapt(raw, bedrock, texW, texH, false);
    }

    /**
     * build211：棋盘方块的几何适配。
     *
     * <p>与女仆模型唯一的差别是 {@code up}/{@code down} 两个面要对调：
     * 上游棋盘渲染器把竖直轴反着用（棋盘朝上画），SauriaLib 这边是标准 Y-up，
     * 不对调会出现「棋盘底面朝上、格线完全看不见」。实测只影响棋盘，不能全局套用。
     */
    public static byte[] adaptBoard(byte[] raw) {
        // 棋盘几何是 Bedrock 来源：零尺寸面按 BEDROCK 语义隐藏（见 settleFlatFaces）。
        return adapt(raw, true, 0, 0, true);
    }

    /** 原生支持 box UV、旋转及缺面。这里只补尺寸，避免 SauriaLib 的补面改变模型。 */
    static byte[] forNative(byte[] raw, int texW, int texH) {
        try {
            JsonObject root = JsonParser.parseString(new String(raw, StandardCharsets.UTF_8)).getAsJsonObject();
            if (!root.has("minecraft:geometry")) {
                for (String key : root.keySet()) {
                    if (!key.startsWith("geometry.") || !root.get(key).isJsonObject()) continue;
                    JsonObject legacy = root.getAsJsonObject(key);
                    if (texW > 0 && !positive(legacy, "texturewidth")) legacy.addProperty("texturewidth", texW);
                    if (texH > 0 && !positive(legacy, "textureheight")) legacy.addProperty("textureheight", texH);
                }
            } else {
                ensureTextureSize(root, texW, texH);
            }
            return root.toString().getBytes(StandardCharsets.UTF_8);
        } catch (RuntimeException ignored) {
            return raw;
        }
    }

    private static byte[] adapt(byte[] raw, boolean bedrock, int texW, int texH, boolean board) {
        if (raw == null || raw.length == 0) return raw;
        try {
            JsonElement parsed = JsonParser.parseString(new String(raw, StandardCharsets.UTF_8));
            if (!parsed.isJsonObject()) return raw;
            JsonObject root = parsed.getAsJsonObject();

            // ★ 第一步永远是「结构归一」：1.10.0 legacy 的根级 `geometry.xxx`
            //   必须先包成 1.12.0 的 `minecraft:geometry` 数组，后面所有步骤
            //   （以及 SauriaLib 的 Converter）才看得见 bones。
            root = legacyToModern(root);
            adaptVersion(root);
            // build208：必须在 stripUnsupported 删除 uv_rotation 之前，先把旋转
            // 烘焙进 per-face 的四角 UV —— SauriaLib 的 FaceUv 不支持旋转字段，
            // 直接删会让第三方包(如 dbe_virtuareal 雪女头/帽 uv_rotation:180)纹理倒置。
            bakeUvRotation(root);
            stripUnsupported(root);
            // Box UV 必须在任何几何改动之前展开：要用原始 size 算 dx/dy/dz。
            // （v98 起不再剥 cube 变换，这里的顺序仍要保持 —— 展开只读 size）
            // v111：先按上游 GeometryModelLegacy/New#deco() 把「骨骼级 mirror」
            //   继承给未显式声明 mirror 的 cube —— 否则裙摆这类靠骨骼镜像的
            //   部件会走错 UV 分支（NO_MIRROR），整片贴图取错区域。
            inheritBoneMirror(root);
            // v114：原生 per-face 的镜像改用负 uv_size 表达，并把 mirror 置 false。
            // 必须在 expandBoxUv 之前 —— Box UV 分支自己就会生成负宽度。
            normalizeMirror(root);
            expandBoxUv(root);
            // build211：棋盘专用 —— 见 adaptBoard 的注释
            if (board) {
                walkBonesAndCubes(root, GeoCompat::exchangeBoardFaces);
            }
            // v98：不再调用 stripCubeTransforms。见该方法上的说明。
            // build202：rotation 一律原样透传，绝不补偿。SauriaLib 自带 X/Y 取负 /
            //   pivot.x 取负的坐标约定，内置 234 个模型原样 rotation 渲染正常即铁证；
            //   v201 的「Y/Z 取负补偿」是误判，已删除（详见 MaidGeoModel.getModel）。
            // v115：缺失/为 0 时优先补贴图实际尺寸，没有实际尺寸才退回 64。
            ensureTextureSize(root, texW, texH);
            // v115：只做诊断，不再按实际尺寸反推（见方法注释）
            applyActualTextureSize(root, texW, texH);
            fillMissingFaces(root);
            settleFlatFaces(root, bedrock);

            return root.toString().getBytes(StandardCharsets.UTF_8);
        } catch (Exception e) {
            return raw;
        }
    }

    /**
     * <b>1.10.0（Legacy）→ 1.12.0 结构转换</b> —— 对齐 26.1
     * {@code LegacyModelReader} 与 {@code NewModelReader} 的差异。
     *
     * <p>两代的 <b>bones / cubes 结构完全一致</b>（name / parent / pivot /
     * rotation / cubes{origin, size, uv, inflate, mirror}），差别只有外层：
     * <ul>
     *   <li>1.10 把几何直接挂在根上：{@code "geometry.model": { ... }}；</li>
     *   <li>1.12 收进数组：{@code "minecraft:geometry": [{description, bones}]}；</li>
     *   <li>贴图尺寸字段名 {@code texturewidth/textureheight} →
     *       {@code description.texture_width/texture_height}。
     *       读不到就按 64×64 算 UV —— 这正是「下载的 1.10 模型贴图明显错位」的根因。</li>
     * </ul>
     *
     * <p>上游 26.1 内置的 280 个模型里，<b>超过一半是 1.10.0</b>
     * （{@code touhou_little_maid} 包 154 个里 122 个），不转就是「模型加载不出来」。
     */
    private static JsonObject legacyToModern(JsonObject root) {
        if (root.has("minecraft:geometry")) return root;
        java.util.List<String> legacyKeys = new java.util.ArrayList<>();
        for (String key : root.keySet()) {
            if (key.startsWith("geometry.") && root.get(key).isJsonObject()) legacyKeys.add(key);
        }
        if (legacyKeys.isEmpty()) return root;

        // 一个文件里偶尔有多个 geometry（官方规范允许），GeckoLib 只认第一个。
        JsonObject legacy = root.getAsJsonObject(legacyKeys.get(0));
        JsonObject description = new JsonObject();
        description.addProperty("identifier", legacyKeys.get(0));
        description.addProperty("texture_width", positiveNum(legacy, "texturewidth", 64));
        description.addProperty("texture_height", positiveNum(legacy, "textureheight", 64));
        for (String key : new String[]{"visible_bounds_width", "visible_bounds_height", "visible_bounds_offset"}) {
            if (legacy.has(key)) description.add(key, legacy.get(key));
        }

        JsonObject geometry = new JsonObject();
        geometry.add("description", description);
        JsonArray bones = new JsonArray();
        if (legacy.has("bones") && legacy.get("bones").isJsonArray()) {
            // 深拷贝，避免调用方复用同一个 JsonObject 时被下游步骤二次修改
            bones = legacy.getAsJsonArray("bones").deepCopy();
        }
        geometry.add("bones", bones);

        JsonObject out = new JsonObject();
        out.addProperty("format_version", "1.12.0");
        JsonArray list = new JsonArray();
        list.add(geometry);
        out.add("minecraft:geometry", list);
        return out;
    }

    private static double num(JsonObject o, String key, double fallback) {
        try {
            return o.has(key) ? o.get(key).getAsDouble() : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    /** 字段存在且 > 0 才算有效；Bedrock 包里写 0 等同于没写。 */
    private static boolean positive(JsonObject o, String key) {
        try {
            return o.has(key) && o.get(key).getAsDouble() > 0;
        } catch (Exception e) {
            return false;
        }
    }

    private static double positiveNum(JsonObject o, String key, double fallback) {
        double v = num(o, key, fallback);
        return v > 0 ? v : fallback;
    }

    /**
     * <b>v98：补齐 {@code description.texture_width/texture_height}，防止整模型解析失败。</b>
     *
     * <p>SauriaLib 的 {@code GeoCube.createFromPojoCube} 对这两个字段是
     * <b>直接拆箱</b>（{@code properties.getTextureWidth().floatValue()}），
     * 缺字段就是 {@code NullPointerException}，整份几何解析失败 → 渲染器回落成
     * 内置 winefox 模型。第三方包漏写这两个字段并不罕见，这里补 64×64（Bedrock 默认），
     * 至少保住几何，UV 顶多偏，不会整只女仆换脸。
     *
     * <p>老式 1.10 布局把尺寸写在根上的 {@code texturewidth/textureheight}，
     * {@link #legacyToModern(JsonObject)} 已经搬过来了；这里兜的是「新布局但漏写」
     * 和「老布局也漏写」两种情况。
     */
    private static void ensureTextureSize(JsonObject root, int texW, int texH) {
        if (!root.has("minecraft:geometry") || !root.get("minecraft:geometry").isJsonArray()) return;
        for (JsonElement g : root.getAsJsonArray("minecraft:geometry")) {
            if (!g.isJsonObject()) continue;
            JsonObject geo = g.getAsJsonObject();
            JsonObject desc = geo.get("description") instanceof JsonObject d ? d : new JsonObject();
            // v114：0 / 缺失都要补。texWidth=0 会让 SauriaLib 的 UV 变成 Infinity，
            // 整块贴图采样到 (0,0)，肉眼看就是「整片发白」。
            // v115：优先用贴图实际尺寸，只有不知道实际尺寸时才退回 64。
            if (!positive(desc, "texture_width")) {
                desc.addProperty("texture_width",
                        texW > 0 ? texW : positiveNum(geo, "texturewidth", 64));
            }
            if (!positive(desc, "texture_height")) {
                desc.addProperty("texture_height",
                        texH > 0 ? texH : positiveNum(geo, "textureheight", 64));
            }
            geo.add("description", desc);
        }
    }

    /**
     * <b>v115：只修「声明缺失 / 为 0」，绝不再按贴图实际尺寸反推。</b>
     *
     * <p>v114 曾用「UV 越界就用 PNG 实际尺寸覆盖声明」的规则，结果在第三方包上
     * 反而把贴图搞坏：作者的 geo 声明 64、贴图给 128（2 倍高清），UV 却是按
     * 128 画的（越界 64），一改 {@code texture_width=128}，所有 UV 分母翻倍、
     * 整张脸被压到贴图左上角那一小块空白 —— 实机就是「整只女仆发白 / 发灰」。
     *
     * <p>现在只处理一种确定有害的情况：{@code texture_width/height} 缺失或
     * 写成 0。SauriaLib 拿到 0 会做 {@code u / 0}，UV 变成 Infinity，那一帧的
     * 顶点数据全废（画面直接灰掉）。声明只要 &gt; 0，就完全尊重作者原值，
     * 一个字节都不改 —— 与上游 26.1 的行为一致。
     */
    private static void applyActualTextureSize(JsonObject root, int texW, int texH) {
        if (texW <= 0 && texH <= 0) return;
        if (!root.has("minecraft:geometry") || !root.get("minecraft:geometry").isJsonArray()) return;
        for (JsonElement g : root.getAsJsonArray("minecraft:geometry")) {
            if (!g.isJsonObject()) continue;
            JsonObject geo = g.getAsJsonObject();
            if (!(geo.get("description") instanceof JsonObject desc)) continue;
            double declaredW = num(desc, "texture_width", 0);
            double declaredH = num(desc, "texture_height", 0);
            double[] max = maxUv(geo);
            boolean fixW = texW > 0 && declaredW <= 0;
            boolean fixH = texH > 0 && declaredH <= 0;
            if (fixW) desc.addProperty("texture_width", texW);
            if (fixH) desc.addProperty("texture_height", texH);
            // 总是打一行：这是第三方包「贴图对不上」唯一不需要拿到包就能定位的数据。
            String verdict = fixW || fixH ? "声明缺失，已补实际尺寸"
                    : (max[0] > declaredW + 0.5 || max[1] > declaredH + 0.5
                       ? "UV 越界但声明有效，按作者原值未改动" : "声明有效，未改动");
            Log.LOG.info("[TLM/uv] tex 声明 {}x{} / 贴图实际 {}x{} / UV 最大 {}/{} | {}",
                    (int) declaredW, (int) declaredH, texW, texH,
                    (int) Math.ceil(max[0]), (int) Math.ceil(max[1]), verdict);
        }
    }

    /** 返回 {maxU, maxV}：所有面 {@code u+w} / {@code v+h} 的最大值。 */
    private static double[] maxUv(JsonObject geo) {
        final double[] max = {0, 0};
        JsonElement bones = geo.get("bones");
        if (bones == null || !bones.isJsonArray()) return max;
        walkBonesOnly(bones, bone -> {
            JsonElement cubes = bone.get("cubes");
            if (cubes == null || !cubes.isJsonArray()) return;
            for (JsonElement c : cubes.getAsJsonArray()) {
                if (!c.isJsonObject()) continue;
                JsonObject cube = c.getAsJsonObject();
                JsonElement uvElement = cube.get("uv");
                if (uvElement == null) continue;
                if (uvElement.isJsonObject()) {
                    for (String face : FACES) {
                        JsonElement f = uvElement.getAsJsonObject().get(face);
                        if (f == null || !f.isJsonObject()) continue;
                        JsonObject fo = f.getAsJsonObject();
                        JsonElement a = fo.get("uv");
                        JsonElement b = fo.get("uv_size");
                        if (a == null || b == null || !a.isJsonArray() || !b.isJsonArray()) continue;
                        double u = a.getAsJsonArray().get(0).getAsDouble();
                        double v = a.getAsJsonArray().get(1).getAsDouble();
                        double w = b.getAsJsonArray().get(0).getAsDouble();
                        double h = b.getAsJsonArray().get(1).getAsDouble();
                        max[0] = Math.max(max[0], Math.max(u, u + w));
                        max[1] = Math.max(max[1], Math.max(v, v + h));
                    }
                } else if (uvElement.isJsonArray() && uvElement.getAsJsonArray().size() >= 2) {
                    double u = uvElement.getAsJsonArray().get(0).getAsDouble();
                    double v = uvElement.getAsJsonArray().get(1).getAsDouble();
                    JsonElement sizeElement = cube.get("size");
                    double dx = 0, dz = 0;
                    if (sizeElement != null && sizeElement.isJsonArray()
                            && sizeElement.getAsJsonArray().size() >= 3) {
                        dx = Math.floor(sizeElement.getAsJsonArray().get(0).getAsDouble());
                        dz = Math.floor(sizeElement.getAsJsonArray().get(2).getAsDouble());
                    }
                    max[0] = Math.max(max[0], u + dx + dx + dz + dz);
                    max[1] = Math.max(max[1], v + dz);
                }
            }
        });
        return max;
    }

    private static void walkBonesOnly(JsonElement bones, java.util.function.Consumer<JsonObject> action) {
        if (bones == null || !bones.isJsonArray()) return;
        for (JsonElement b : bones.getAsJsonArray()) {
            if (!b.isJsonObject()) continue;
            JsonObject bone = b.getAsJsonObject();
            action.accept(bone);
            walkBonesOnly(bone.get("children"), action);
        }
    }

    /** 1.21 / 1.14+ 的 geometry 与 1.12 同为 minecraft:geometry 布局，可直接降级。 */
    private static void adaptVersion(JsonObject root) {
        JsonElement v = root.get("format_version");
        if (v == null || !v.isJsonPrimitive()) return;
        String version = v.getAsString();
        for (String ok : SUPPORTED) {
            if (ok.equals(version)) return;
        }
        if (root.has("minecraft:geometry")) {
            root.addProperty("format_version", "1.12.0");
        }
    }

    /**
     * build200：递归删除 SauriaLib 的 Jackson POJO 不认识、但 Bedrock 包常见的字段。
     *
     * <p><b>hidden 是「其他皮肤根本问题」的真凶。</b>实测证据（SauriaLib 3.2.0 自带
     * shaded Jackson）：{@code Converter} 的 ObjectMapper <b>没有</b>关闭
     * {@code FAIL_ON_UNKNOWN_PROPERTIES}（默认 true），而它的 {@code Bone} POJO 只有
     * {@code neverRender}、<b>没有 hidden</b>。任何带 {@code "hidden": true/false} 的
     * 第三方模型 JSON 都会让 {@code Converter.fromJsonString} 抛
     * {@code UnrecognizedPropertyException}，<b>整份几何解析失败</b> → 渲染层回落到
     * 内置 winefox 模型 → 玩家看到「缺手臂 / 缺下半身 / 贴图张冠李戴」。
     *
     * <p>上游 26.1 用 Gson 读同源 POJO（{@code BonesItem}/{@code CubesItem} 都没有
     * hidden 字段），Gson 对未知字段是<b>静默忽略</b>，所以同一个包在上游正常、
     * 在我们这里整模型废掉 —— 这就是用户反复说的「根子没解决」。这里显式删除
     * hidden，行为与上游 Gson 完全对齐：能解析、部件按 upstream 规则全部显示。
     *
     * <p>注意：删 hidden 后，原本「靠 hidden 做穿衣手/裸手二选一」的皮肤会显示两套
     * 重叠部件 —— 但这正是上游的渲染结果（上游从不读 hidden），比「整只女仆变回
     * 默认模型」好得多。build198 在动画层做的 hidden 兜底保留无害（它防的是动画
     * 运行时把骨骼隐藏后没恢复，与这里的 JSON 解析是两回事）。
     *
     * <p>uv_rotation 依旧要删：SauriaLib 的 {@code FaceUv} 只有
     * {@code uv / uv_size / material_instance}，见类注释第 2 条。
     */
    /**
     * <b>build208：把 per-face {@code uv_rotation} 烘焙进四角 UV，再交给
     * {@link #stripUnsupported} 删除该字段。</b>
     *
     * <p>背景：SauriaLib 的 {@code FaceUv} 只有 {@code uv/uv_size/material_instance}，
     * 不支持旋转；旧实现直接删 {@code uv_rotation}，导致第三方包里带旋转的面
     * （实测 {@code dbe_virtuareal_model} 雪女头部/帽子 8 处 {@code uv_rotation:180}）
     * 纹理整体倒置 —— 用户看到的「某几块贴图方向不对」。原生引擎
     * {@code BedrockNativeModel.faceUvSized} 会正确读四档旋转，两条路径行为不一致。
     *
     * <p>可精确烘焙的范围：SauriaLib 非镜像时四角 UV 固定映射为
     * {@code v0=(u+du,v) v1=(u,v) v2=(u,v+dv) v3=(u+du,v+dv)}（见 GeoQuad 构造）。
     * 上游 {@code FaceItem.getRotatedUVs} 的 180° 恰好等于「起点移到右下 + 两轴取负」：
     * {@code (u',v')=(u+du,v+dv), (du',dv')=(-du,-dv)}，代回上式四角逐点吻合。
     * 90°/270° 会交换 U/V 轴语义，矩形 uv_size 无法无损表达，保持原行为（删除）
     * 并记 debug 日志，绝不猜测以免重蹈 build203 覆辙。
     */
    private static void bakeUvRotation(JsonObject root) {
        walkBonesAndCubes(root, cube -> {
            JsonElement uvEl = cube.get("uv");
            if (uvEl == null || !uvEl.isJsonObject()) return;
            JsonObject faces = uvEl.getAsJsonObject();
            for (String face : FACES) {
                JsonElement fEl = faces.get(face);
                if (fEl == null || !fEl.isJsonObject()) continue;
                JsonObject fo = fEl.getAsJsonObject();
                JsonElement rotEl = fo.get("uv_rotation");
                if (rotEl == null || !rotEl.isJsonPrimitive()) continue;
                int rot;
                try {
                    rot = rotEl.getAsInt();
                } catch (Exception ignored) {
                    continue;
                }
                if (rot % 180 == 0 && rot != 0) {
                    // 180°（含 -180/540…）：起点右下 + 双轴取负
                    JsonElement uvArr = fo.get("uv"), sizeArr = fo.get("uv_size");
                    if (uvArr == null || sizeArr == null
                            || !uvArr.isJsonArray() || !sizeArr.isJsonArray()
                            || uvArr.getAsJsonArray().size() < 2
                            || sizeArr.getAsJsonArray().size() < 2) continue;
                    double u = uvArr.getAsJsonArray().get(0).getAsDouble();
                    double v = uvArr.getAsJsonArray().get(1).getAsDouble();
                    double du = sizeArr.getAsJsonArray().get(0).getAsDouble();
                    double dv = sizeArr.getAsJsonArray().get(1).getAsDouble();
                    uvArr.getAsJsonArray().set(0, new com.google.gson.JsonPrimitive(u + du));
                    uvArr.getAsJsonArray().set(1, new com.google.gson.JsonPrimitive(v + dv));
                    sizeArr.getAsJsonArray().set(0, new com.google.gson.JsonPrimitive(-du));
                    sizeArr.getAsJsonArray().set(1, new com.google.gson.JsonPrimitive(-dv));
                }
                // 90/270 无法用矩形表达：交给 stripUnsupported 删除（原行为）。
                // 统一移除字段，避免 stripUnsupported 之后残留。
                fo.remove("uv_rotation");
            }
        });
    }

    private static void stripUnsupported(JsonElement element) {
        if (element.isJsonObject()) {
            JsonObject obj = element.getAsJsonObject();
            obj.remove("uv_rotation");
            obj.remove("hidden");
            for (String key : obj.keySet().toArray(new String[0])) {
                stripUnsupported(obj.get(key));
            }
        } else if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) stripUnsupported(child);
        }
    }

    /**
     * <b>v97：Box UV → per-face UV，按上游 {@code BedrockCubeBox} 的 uvs[] 表。</b>
     *
     * <p>SauriaLib 的 boxUV 分支把 {@code west} 与 {@code east} 的起点写反，
     * 且 {@code south} 少加一个 {@code depth}，导致侧面/背面贴图整体错位。
     * 展开成 per-face 后走 SauriaLib 正确的 per-face 分支，两个库的差异被抹平。
     *
     * <p>尺寸用 {@code floor(size)}，与上游 {@code Mth.floor(width/height/depth)}
     * 一致（像素级 UV 只有整数格才有意义）。已经是对象型 per-face 的 cube 跳过。
     */
    private static void expandBoxUv(JsonObject root) {
        walkBonesAndCubes(root, GeoCompat::expandCube);
    }

    /**
     * <b>v111：骨骼级 mirror 继承，对齐上游
     * {@code GeometryModelLegacy#deco()} / {@code GeometryModelNew#deco()}。</b>
     *
     * <pre>{@code
     * for (CubesItem cube : bone.getCubes())
     *     if (!cube.isHasMirror()) cube.setMirror(bone.isMirror());
     * }</pre>
     *
     * <p>Bedrock 模型允许在 <b>bone</b> 上写 {@code "mirror": true}，其下所有
     * 未单独声明 mirror 的 cube 都按镜像展开 UV。我们之前只读
     * {@code cube.mirror}，把骨骼级的标记整个忽略了 —— 这类立方体因此走了
     * NO_MIRROR 分支，6 个面的 u 起点全部偏移，贴图整片取错区域。
     * 内置模型里 {@code yakumo_ran} / {@code kochiya_sanae} 各有一批这样的
     * cube，第三方长裙包更常见（裙摆左右对称通常就靠骨骼镜像）。
     *
     * <p>边界与上游一致：只看<b>本骨骼</b>的 mirror，不向父骨骼递归
     * （Bedrock 的 bones 是平铺数组，层级由 {@code parent} 字段表达，
     * 而上游 deco() 也只处理当前 bone 的 cubes）。
     */
    private static void inheritBoneMirror(JsonObject root) {
        java.util.List<JsonElement> boneLists = new java.util.ArrayList<>();
        if (root.has("minecraft:geometry") && root.get("minecraft:geometry").isJsonArray()) {
            for (JsonElement g : root.getAsJsonArray("minecraft:geometry")) {
                if (g.isJsonObject()) boneLists.add(g.getAsJsonObject().get("bones"));
            }
        }
        boneLists.add(root.get("bones"));
        for (JsonElement bones : boneLists) {
            if (bones == null || !bones.isJsonArray()) continue;
            for (JsonElement b : bones.getAsJsonArray()) {
                if (!b.isJsonObject()) continue;
                JsonObject bone = b.getAsJsonObject();
                boolean boneMirror = bone.has("mirror") && bone.get("mirror").isJsonPrimitive()
                        && bone.get("mirror").getAsBoolean();
                JsonElement cubes = bone.get("cubes");
                if (cubes == null || !cubes.isJsonArray()) continue;
                for (JsonElement c : cubes.getAsJsonArray()) {
                    if (!c.isJsonObject()) continue;
                    JsonObject cube = c.getAsJsonObject();
                    if (!cube.has("mirror")) cube.addProperty("mirror", boneMirror);
                }
            }
        }
    }

    /**
     * <b>v114：把「镜像」从 SauriaLib 的 {@code mirror} 字段改写成负 {@code uv_size}。</b>
     *
     * <p>真机一次性诊断工具打印出了确定的证据：
     * <pre>
     *   mirror=false → west=x_min, east=x_max, up=y_max, down=y_min  （几何正确）
     *   mirror=true  → up 跑到 y=0、down 跑到 y=max                 （几何被换掉）
     * </pre>
     * 而 {@code GeoQuad} 的 {@code mirror=true} 分支只是把 UV 顺序从
     * {@code (u2,v1)(u1,v1)(u1,v2)(u2,v2)} 换成 {@code (u1,v1)(u2,v1)(u2,v2)(u1,v2)}。
     * 上游 {@code BedrockCubeBox} 的 mirror <b>只改 uvOrder、绝不动几何</b>，
     * 所以 SauriaLib 这条分支对我们是净损害：镜像立方体的上下两面几何与
     * 光照方向全错（内置 829 个）。
     *
     * <p>规避方式：所有 cube 统一 {@code mirror=false}（几何正确），需要镜像的面
     * 用「起点移到右端 + 负宽度」表达 —— {@code GeoQuad} 会算出 {@code u2 < u1}，
     * 四个顶点的 UV 顺序恰好等于上游 MIRRORED。
     */
    private static void normalizeMirror(JsonObject root) {
        walkBonesAndCubes(root, cube -> {
            JsonElement uv = cube.get("uv");
            if (uv == null || !uv.isJsonObject()) return; // 数组型交给 expandCube
            boolean mirror = cube.has("mirror") && cube.get("mirror").isJsonPrimitive()
                    && cube.get("mirror").getAsBoolean();
            if (mirror) {
                JsonObject faces = uv.getAsJsonObject();
                for (String face : FACES) {
                    JsonElement f = faces.get(face);
                    if (f == null || !f.isJsonObject()) continue;
                    JsonObject fo = f.getAsJsonObject();
                    JsonElement uvArr = fo.get("uv");
                    JsonElement sizeArr = fo.get("uv_size");
                    if (uvArr == null || sizeArr == null
                            || !uvArr.isJsonArray() || !sizeArr.isJsonArray()) continue;
                    double w = sizeArr.getAsJsonArray().get(0).getAsDouble();
                    if (w == 0) continue;
                    uvArr.getAsJsonArray().set(0, new com.google.gson.JsonPrimitive(
                            uvArr.getAsJsonArray().get(0).getAsDouble() + w));
                    sizeArr.getAsJsonArray().set(0, new com.google.gson.JsonPrimitive(-w));
                }
            }
            cube.addProperty("mirror", false);
        });
    }

    private static void expandCube(JsonObject cube) {
        JsonElement uvElement = cube.get("uv");
        if (uvElement == null || !uvElement.isJsonArray()) return;
        JsonArray boxUv = uvElement.getAsJsonArray();
        if (boxUv.size() < 2) return;
        double u = boxUv.get(0).getAsDouble();
        double v = boxUv.get(1).getAsDouble();

        double sx = 1, sy = 1, sz = 1;
        JsonElement sizeElement = cube.get("size");
        if (sizeElement != null && sizeElement.isJsonArray()) {
            JsonArray size = sizeElement.getAsJsonArray();
            if (size.size() >= 3) {
                sx = size.get(0).getAsDouble();
                sy = size.get(1).getAsDouble();
                sz = size.get(2).getAsDouble();
            }
        }
        int dx = (int) Math.floor(sx);
        int dy = (int) Math.floor(sy);
        int dz = (int) Math.floor(sz);

        // v102：上游 BedrockCubeBox 有 UV_ORDER_NO_MIRROR / UV_ORDER_MIRRORED
        // 两套布局，cube 的 "mirror":true 决定用哪套。v97 的展开只读 uv+size，
        // 把 mirror 整个丢了 —— 内置 128 个模型、829 个镜像立方体的侧面贴图
        // 因此左右/前后错位，正是「皮肤依旧有一点问题」一直修不掉的根因。
        boolean mirror = cube.has("mirror") && cube.get("mirror").isJsonPrimitive()
                && cube.get("mirror").getAsBoolean();

        JsonObject faces = new JsonObject();
        // ★ v114 定案（真机顶点实测 + 上游 BedrockCubeBox 双向对齐，勿再改）：
        //   1) SauriaLib per-face 的字段名【就是】MC 面名，不翻转：
        //      dump 实测 west→x_min、east→x_max、up→y_max、down→y_min，
        //      与上游唯一差异被 GeckoLib 的 origin.x 取负抵消，所以直接写面名。
        //   2) SauriaLib mirror=false 的顶点 UV 顺序是
        //      (u2,v1)(u1,v1)(u1,v2)(u2,v2)，与上游 UV_ORDER_NO_MIRROR 逐位一致。
        //      因此镜像不能用 mirror 字段（它会破坏 up/down 几何），
        //      一律用「起点右移 + 负宽度」，并保持 mirror=false。
        //   3) 上游 UP 面是 {2,3,7,6}，v 索引 7→6，即顶面纹理【上下翻转】。
        //      旧实现用正高度，顶面是倒的 —— 这里写成 v+dz 配 -dz。
        if (mirror) {
            addFace(faces, "down",  u + dz + dx,            v,      -dx,  dz);
            addFace(faces, "up",    u + dz + dx + dx,       v + dz, -dx, -dz);
            addFace(faces, "north", u + dz + dx,            v + dz, -dx,  dy);
            addFace(faces, "south", u + dz + dx + dz + dx,  v + dz, -dx,  dy);
            addFace(faces, "west",  u + dz + dx + dz,       v + dz, -dz,  dy);
            addFace(faces, "east",  u + dz,                 v + dz, -dz,  dy);
        } else {
            addFace(faces, "down",  u + dz,             v,      dx,  dz);
            addFace(faces, "up",    u + dz + dx,        v + dz, dx, -dz);
            addFace(faces, "north", u + dz,             v + dz, dx,  dy);
            addFace(faces, "south", u + dz + dx + dz,   v + dz, dx,  dy);
            addFace(faces, "west",  u,                  v + dz, dz,  dy);
            addFace(faces, "east",  u + dz + dx,        v + dz, dz,  dy);
        }

        cube.add("uv", faces);
        // 镜像已经用负宽度表达完毕，绝不能再让 SauriaLib 走 mirror 分支。
        cube.addProperty("mirror", false);
    }

    private static void addFace(JsonObject faces, String name,
                                double u, double v, double w, double h) {
        JsonObject face = new JsonObject();
        JsonArray uv = new JsonArray();
        uv.add(u);
        uv.add(v);
        JsonArray size = new JsonArray();
        size.add(w);
        size.add(h);
        face.add("uv", uv);
        face.add("uv_size", size);
        faces.add(name, face);
    }

    // build204：build203 的「X/Z 旋转补偿」相关方法已全部删除。
    //   SauriaLib/GeckoLib 的 geo 格式本身就是 Bedrock 语义，内置 234 个模型
    //   原样 rotation 渲染正常即铁证；补偿只会把本来正确的 rotation 转错，
    //   Elaina 273 个带旋转骨骼被补偿后实机就是一堆图形错误。rotation 一律
    //   原样透传，绝不在这一层做任何改写。

    /**
     * build211：棋盘专用 —— 把 {@code up}/{@code down} 两个 UV 面对调。
     * 上游棋盘渲染器反向使用竖直轴，SauriaLib 是标准 Y-up，不换会底面朝上。
     */
    private static void exchangeBoardFaces(JsonObject cube) {
        JsonElement uv = cube.get("uv");
        if (uv == null || !uv.isJsonObject()) return;
        JsonObject faces = uv.getAsJsonObject();
        JsonElement up = faces.get("up");
        JsonElement down = faces.get("down");
        if (up == null || down == null) return;
        faces.add("up", down);
        faces.add("down", up);
    }

    /** 遍历所有 geometry→bones→cubes（含 children），对每个 cube 执行操作。 */
    private static void walkBonesAndCubes(JsonObject root, java.util.function.Consumer<JsonObject> action) {
        if (root.has("minecraft:geometry") && root.get("minecraft:geometry").isJsonArray()) {
            for (JsonElement g : root.getAsJsonArray("minecraft:geometry")) {
                if (g.isJsonObject()) walkBonesForCubes(g.getAsJsonObject().get("bones"), action);
            }
        }
        walkBonesForCubes(root.get("bones"), action);
    }

    private static void walkBonesForCubes(JsonElement bones, java.util.function.Consumer<JsonObject> action) {
        if (bones == null || !bones.isJsonArray()) return;
        for (JsonElement b : bones.getAsJsonArray()) {
            if (!b.isJsonObject()) continue;
            JsonObject bone = b.getAsJsonObject();
            JsonElement cubes = bone.get("cubes");
            if (cubes != null && cubes.isJsonArray()) {
                for (JsonElement c : cubes.getAsJsonArray()) {
                    if (c.isJsonObject()) action.accept(c.getAsJsonObject());
                }
            }
            walkBonesForCubes(bone.get("children"), action);
        }
    }

    /**
     * 给「对象型 per-face UV」补齐 6 个面，防止 {@code GeoCube.quads} 出现 null。
     * 简写 {@code [u,v]}（boxUV）由 {@link #expandBoxUv(JsonObject)} 先行展开。
     */
    private static void fillMissingFaces(JsonObject root) {
        if (root.has("minecraft:geometry") && root.get("minecraft:geometry").isJsonArray()) {
            for (JsonElement g : root.getAsJsonArray("minecraft:geometry")) {
                if (g.isJsonObject()) walkBones(g.getAsJsonObject().get("bones"));
            }
        }
        walkBones(root.get("bones"));
    }

    private static void walkBones(JsonElement bones) {
        if (bones == null || !bones.isJsonArray()) return;
        for (JsonElement b : bones.getAsJsonArray()) {
            if (!b.isJsonObject()) continue;
            JsonObject bone = b.getAsJsonObject();
            JsonElement cubes = bone.get("cubes");
            if (cubes != null && cubes.isJsonArray()) {
                for (JsonElement c : cubes.getAsJsonArray()) {
                    if (c.isJsonObject()) fillCube(c.getAsJsonObject());
                }
            }
            walkBones(bone.get("children"));
        }
    }

    /**
     * <b>v94：缺面补「零尺寸面」，不再复制首个有效面的花纹</b>。
     *
     * <p>老实现把同 cube 里第一个有效面的 uv 复制到缺失面，而上游 Bedrock
     * 几何里「不声明某个面」正是表达<b>该面镂空 / 隐藏</b>的语义
     * （{@code BedrockCubePerFace} 对 {@code uv_size == 0} 或 face==null 设
     * {@code emptyFacesMask} 直接跳过渲染）。复制一整块有花纹的 uv 过去，
     * 会把被褥条纹、帽子花纹等错误颜色画到本该透明隐藏的面上 —— 这是用户
     * 截图里「肩膀 / 手臂出现成片错误色块」的另一半来源。
     *
     * <p>现在缺面统一补 {@code uv:[0,0], uv_size:[0,0]}：SauriaLib 的
     * {@code GeoQuad} 会把四角 uv 全部算成同一点，退化成零面积纹理采样，
     * 渲染结果等价于上游的「跳过该面」，同时 quad 非 null，
     * 不会触发 {@code renderCube} 读 {@code quad.normal} 的空指针崩溃。
     *
     * <p>完整 6 面的 cube（下载包绝大多数）一个字节都不改。
     *
     * <p>r16 勘误：括号里引用的 {@code BedrockCubePerFace} 是上游 <b>BEDROCK</b> 模型的
     * 渲染链，只说明「不声明的面 = 镂空」对两种模型都成立；作者<b>声明</b>的
     * {@code uv_size:[0,0]} 面在 GECKO 模型里是纯色面，上游照画，见
     * {@link #settleFlatFaces}。占位签名由 {@link MaidGeoBatch#isFillFace} 识别并隐藏。
     */
    private static void fillCube(JsonObject cube) {
        JsonElement uvElement = cube.get("uv");
        if (uvElement == null || !uvElement.isJsonObject()) return; // 简写 [u,v] 交给 SauriaLib
        JsonObject uv = uvElement.getAsJsonObject();

        for (String face : FACES) {
            JsonElement f = uv.get(face);
            if (f != null && f.isJsonObject()) continue;
            JsonObject empty = new JsonObject();
            JsonArray origin = new JsonArray();
            origin.add(0); origin.add(0);
            JsonArray zeroSize = new JsonArray();
            zeroSize.add(0); zeroSize.add(0);
            empty.add("uv", origin);
            empty.add("uv_size", zeroSize);
            uv.add(face, empty);
        }
    }

    /**
     * <b>r16：作者声明的 {@code uv_size == [0,0]} 零尺寸面，按模型类型落位。</b>
     *
     * <p>同一个写法在上游两条渲染链里语义相反，此前被当成一回事：
     * <ul>
     *   <li><b>GECKO</b>（上游 vendored geckolib3 {@code GeoMesh.Builder.addCube}）：
     *       只要 {@code FaceUv} 非 null 就设面位照画，{@code uv_size} 不参与判定。
     *       四角 UV 相同等于整面取 {@code uv} 所指像素的颜色 —— 模型作者用它画纯色面。
     *       内置 {@code geckolib/geo} 有 1985 个这种面，444 个落在不透明像素上
     *       （{@code winefox_tactics} 占 424），丢了就是「GECKO 模型只显示一部分」。
     *       这里把采样点挪到该像素中心：SauriaLib 算的是 {@code u / textureWidth}，
     *       正好落在像素边界上，{@link MaidRenderState#beginGeo} 的 NEAREST 采样在
     *       非 2 次幂贴图上会因 float 舍入采到左 / 上邻像素（100 宽贴图的 53/100f
     *       乘回 100 是 52.99999，取整成 52），换线性滤波则混成四色平均。</li>
     *   <li><b>BEDROCK</b>（上游 simplebedrockmodel {@code BedrockCubePerFace.fillUV}）：
     *       {@code equalZero(uvSize)} 直接设 {@code emptyFacesMask} 跳过，{@code uv} 指哪都一样。
     *       所以 Bedrock 来源的零尺寸面统一改写成缺面占位签名，由
     *       {@link MaidGeoBatch#isFillFace} 跳过 —— 与原生引擎
     *       {@code BedrockNativeModel}（同样复刻 emptyFacesMask）一致。</li>
     * </ul>
     *
     * <p>{@code uv:[0,0], uv_size:[0,0]} 一律保持为缺面占位：它既是 {@link #fillCube}
     * 和构建期补面脚本的签名，也是 Blockbench 对「未贴图面」的导出写法，分不清是谁写的，
     * 宁可隐藏（上游 GECKO 会把它画成贴图 (0,0) 像素的颜色，这是唯一一处有意的不一致）。
     * 本步幂等，{@code adapt} 重复执行、或资源已被构建期脚本补过面，结果都不变。
     */
    private static void settleFlatFaces(JsonObject root, boolean bedrock) {
        walkBonesAndCubes(root, cube -> {
            JsonElement uvEl = cube.get("uv");
            if (uvEl == null || !uvEl.isJsonObject()) return;
            JsonObject faces = uvEl.getAsJsonObject();
            for (String face : FACES) {
                if (!(faces.get(face) instanceof JsonObject fo)) continue;
                JsonElement uvArr = fo.get("uv"), sizeArr = fo.get("uv_size");
                if (uvArr == null || sizeArr == null || !uvArr.isJsonArray() || !sizeArr.isJsonArray()
                        || uvArr.getAsJsonArray().size() < 2 || sizeArr.getAsJsonArray().size() < 2) continue;
                JsonArray size = sizeArr.getAsJsonArray();
                if (Math.abs(size.get(0).getAsDouble()) > 1e-9
                        || Math.abs(size.get(1).getAsDouble()) > 1e-9) continue;
                JsonArray uv = uvArr.getAsJsonArray();
                double u = uv.get(0).getAsDouble(), v = uv.get(1).getAsDouble();
                if (u == 0 && v == 0) continue;
                uv.set(0, new com.google.gson.JsonPrimitive(bedrock ? 0 : Math.floor(u) + 0.5));
                uv.set(1, new com.google.gson.JsonPrimitive(bedrock ? 0 : Math.floor(v) + 0.5));
            }
        });
    }
}
