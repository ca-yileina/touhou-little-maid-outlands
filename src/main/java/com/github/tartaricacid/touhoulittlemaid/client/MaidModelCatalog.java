package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockNativeStore;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPack;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackRegistry;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IResource;
import net.minecraft.util.ResourceLocation;
import software.bernie.geckolib3.core.builder.Animation;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * <b>内置 GeckoLib 模型目录</b>。
 *
 * <p>上游 26.1.2 的默认皮肤包是 GeckoLib3 的 geo 模型 + Molang 动画 +
 * 128×128 贴图，用 {@code maid_model.json} 描述 {@code model_id →
 * geo/texture/animation/scale}。{@code tools/convert_gecko_pack.py} 把它
 * 重排成 SauriaLib 能扫描的 {@code assets/<ns>/geo/} 与
 * {@code assets/<ns>/animations/} 布局，并产出本类读取的索引
 * {@code assets/touhou_little_maid/maid_models.json}。
 *
 * <p>这一层同时把模型注册进 {@link SkinPackRegistry}，让 26.1 的换肤页
 * （依赖 {@code registry.modelIds()}）在离线状态下也有真实皮肤可点，
 * 而不是 0 个空格子。
 *
 * <p>只在客户端加载；服务端与专用服务器不会触碰 {@link Minecraft}。
 */
public final class MaidModelCatalog {

    /**
     * 一个可切换模型的资源三元组 + 上游清单里的显示名键（name_key）+ 直接显示名
     * + 26.1 的模型类型（{@code is_gecko}）+ 模型说明。
     */
    public record Def(String modelId, ResourceLocation geo, ResourceLocation texture,
                      ResourceLocation animation, float scale, String nameKey, String display,
                      com.github.tartaricacid.touhoulittlemaid.skin.SkinPack.ModelKind kind,
                      java.util.List<String> description,
                      boolean showBackpack, boolean showCustomHead, float itemScale) {

        public Def(String modelId, ResourceLocation geo, ResourceLocation texture,
                   ResourceLocation animation, float scale, String nameKey, String display,
                   com.github.tartaricacid.touhoulittlemaid.skin.SkinPack.ModelKind kind,
                   java.util.List<String> description, boolean showBackpack, boolean showCustomHead) {
            this(modelId, geo, texture, animation, scale, nameKey, display, kind, description,
                    showBackpack, showCustomHead, 1.0F);
        }

        /** 内置模型来自 26.1 默认 GeckoLib 皮肤包。 */
        public Def(String modelId, ResourceLocation geo, ResourceLocation texture,
                   ResourceLocation animation, float scale, String nameKey) {
            this(modelId, geo, texture, animation, scale, nameKey, null,
                    com.github.tartaricacid.touhoulittlemaid.skin.SkinPack.ModelKind.GECKO,
                    java.util.List.of(), true, true);
        }

        /** 运行时（下载包）条目：只要类型，不要描述。 */
        public Def(String modelId, ResourceLocation geo, ResourceLocation texture,
                   ResourceLocation animation, float scale, String nameKey, String display,
                   com.github.tartaricacid.touhoulittlemaid.skin.SkinPack.ModelKind kind) {
            this(modelId, geo, texture, animation, scale, nameKey, display, kind,
                    java.util.List.of(), true, true);
        }

        /** 内置清单条目（v93 读取 show_backpack / show_custom_head，默认 true）。 */
        public Def(String modelId, ResourceLocation geo, ResourceLocation texture,
                   ResourceLocation animation, float scale, String nameKey, String display,
                   com.github.tartaricacid.touhoulittlemaid.skin.SkinPack.ModelKind kind,
                   java.util.List<String> description) {
            this(modelId, geo, texture, animation, scale, nameKey, display, kind,
                    description, true, true);
        }

        /**
         * 非 GeckoLib 模型（26.1 的 SIMPLE_BEDROCK）。
         *
         * <p>上游 {@code is_gecko:false} 的模型由 {@code EntityMaidModel} 渲染，
         * 并用一组 {@code animation/maid/default/**.js} 脚本做姿态；1.12.2 侧
         * 没有那套 Rhino 运行时，因此改用骨骼名约定的<b>程序化姿态</b>
         * （见 {@link BedrockPose}），至少让头会转、手脚会摆，而不是一尊雕像。
         */
        public boolean isBedrock() {
            return kind == com.github.tartaricacid.touhoulittlemaid.skin.SkinPack.ModelKind.BEDROCK;
        }
    }

    private static final MaidModelCatalog INSTANCE = new MaidModelCatalog();
    private final Map<String, Def> defs = new LinkedHashMap<>();
    /** 从 tlm_custom_pack/ 加载的模型（含下载来的 geo），按注册表版本号惰性重建。 */
    private final Map<String, Def> runtime = new LinkedHashMap<>();
    private final Map<String, Map<String, Animation>> runtimeClips = new LinkedHashMap<>();
    private final Map<String, List<String>> runtimeScripts = new LinkedHashMap<>();
    private volatile int syncedVersion = -1;
    private volatile ResourceLocation defaultAnimation;
    /** r19：内置 BEDROCK 模型的默认几何（几何缺失的 legacy / SIMPLE_BEDROCK 皮肤回退用）。 */
    private volatile ResourceLocation defaultBedrockGeo;
    /**
     * 首个内置模型的缓存。{@code defs} 是 {@link LinkedHashMap}，且只在
     * {@link #load()} 里整体 clear + 重建，因此「第一个 Def」在两次 load 之间
     * 是不变量。以前 {@code findOrDefault / defaultGeo / defaultTexture /
     * defaultModelId} 每帧各自 {@code stream().findFirst()}（渲染器每帧多次调用
     * {@code findOrDefault}），现在统一读这个字段，省掉临时 Stream/迭代器分配。
     */
    private volatile Def firstDef;
    /** v99：modelId → 上游动画脚本列表（BEDROCK 模型用，见 BedrockAnimation）。 */
    private final Map<String, List<String>> scripts = new java.util.HashMap<>();
    /** v99：modelId → 该 GECKO 模型动画文件里真实存在的动画名（poseController 校验用）。 */
    private final Map<String, java.util.Set<String>> animationNames = new java.util.HashMap<>();

    private MaidModelCatalog() {}

    public static MaidModelCatalog get() { return INSTANCE; }

    /** 从 jar 内资源读索引；失败只记日志，不抛异常，由 ClientProxy 决定是否回退旧渲染器。 */
    public void load() {
        syncedVersion = -1;
        defs.clear();
        scripts.clear();
        animationNames.clear();
        try {
            ResourceLocation index = new ResourceLocation(TouhouLittleMaid.MOD_ID, "maid_models.json");
            IResource res = Minecraft.getMinecraft().getResourceManager().getResource(index);
            String text = readAll(res.getInputStream());
            JsonObject root = JsonParser.parseString(text).getAsJsonObject();
            for (JsonElement el : root.getAsJsonArray("models")) {
                JsonObject o = el.getAsJsonObject();
                String id = o.get("model_id").getAsString();
                ResourceLocation geo = rl(o, "geo");
                ResourceLocation tex = rl(o, "texture");
                if (geo == null || tex == null) continue;
                ResourceLocation anim = rl(o, "animation");
                float scale = o.has("scale") ? o.get("scale").getAsFloat() : 1.0F;
                String nameKey = (o.has("name_key") && !o.get("name_key").isJsonNull())
                        ? o.get("name_key").getAsString() : null;
                // v93：上游 280 个内置模型里 250+ 是 is_gecko:false 的
                // SIMPLE_BEDROCK —— 类型必须从清单读，不能一律当 GECKO。
                var kind = parseKind(o);
                var desc = new ArrayList<String>();
                if (o.has("description") && o.get("description").isJsonArray()) {
                    for (JsonElement d : o.getAsJsonArray("description")) {
                        if (d.isJsonPrimitive()) desc.add(d.getAsString());
                    }
                }
                // v99：把上游「模型 → 动画脚本列表」契约读进来。BEDROCK 模型由
                // BedrockAnimation 逐条求值；GECKO 模型由 SauriaLib 动画文件驱动，
                // 这里存空列表即可。清单由 tools/gen_animation_scripts.py 生成。
                List<String> animScripts = new ArrayList<>();
                if (o.has("animations") && o.get("animations").isJsonArray()) {
                    for (JsonElement a : o.getAsJsonArray("animations")) {
                        if (a.isJsonPrimitive()) animScripts.add(a.getAsString());
                    }
                }
                scripts.put(id, List.copyOf(animScripts));
                // 旧皮肤修复：读上游 show_backpack / show_custom_head 特例
                // （如 geckolib:genjii 不显示背包），默认 true 兼容老清单。
                boolean showBackpack = !o.has("show_backpack") || o.get("show_backpack").getAsBoolean();
                boolean showCustomHead = !o.has("show_custom_head") || o.get("show_custom_head").getAsBoolean();
                defs.put(id, new Def(id, geo, tex, anim, scale, nameKey, null, kind,
                        List.copyOf(desc), showBackpack, showCustomHead,
                        o.has("render_item_scale") ? o.get("render_item_scale").getAsFloat() : 1.0F));
            }
        } catch (Exception ex) {
            TouhouLittleMaid.LOGGER.warn("[TLM/gecko] 读取内置模型索引失败: {}", ex.toString());
        }
        // v99：扫一遍 27 个 GeckoLib 动画文件，让 poseController 只挑真实存在的动画名。
        loadAnimationNames();
        defaultAnimation = defs.values().stream()
                .map(Def::animation).filter(java.util.Objects::nonNull)
                .findFirst().orElse(null);
        // defs 只在这里整体重建，首个 Def 随之固定；后续热路径直接读缓存。
        firstDef = defs.values().stream().findFirst().orElse(null);
        // r19：首个 BEDROCK 模型几何（上游默认模型是 BEDROCK 的 hakurei_reimu）。
        defaultBedrockGeo = defs.values().stream().filter(Def::isBedrock)
                .map(Def::geo).findFirst().orElse(null);
        long bedrock = defs.values().stream().filter(Def::isBedrock).count();
        TouhouLittleMaid.LOGGER.info(
                "[TLM/gecko] 内置模型目录: {} 个模型 [GeckoLib={} / SIMPLE_BEDROCK={}]",
                defs.size(), defs.size() - bedrock, bedrock);
    }

    /**
     * v99：扫描内置 GeckoLib 动画文件，记下每个 GECKO 模型实际支持的动画名。
     * 上游 27 个动画文件并不是每份都含全部 219 个动画名，直接挑不存在的名字
     * 会让 {@code AnimationController} 拿着空壳 Animation 跑，因此这里提供校验依据。
     */
    private void loadAnimationNames() {
        java.util.Set<String> commonNames = new java.util.HashSet<>();
        try {
            IResource res = Minecraft.getMinecraft().getResourceManager().getResource(MaidGeoModel.COMMON_ANIM);
            JsonObject root = JsonParser.parseString(readAll(res.getInputStream())).getAsJsonObject();
            JsonElement common = root.get("animations");
            if (common != null && common.isJsonObject()) commonNames.addAll(common.getAsJsonObject().keySet());
        } catch (Exception ex) {
            TouhouLittleMaid.LOGGER.debug("[TLM/gecko] 读取公共动画清单失败: {}", ex.toString());
        }
        for (Def d : defs.values()) {
            if (d.isBedrock() || d.animation() == null) continue;
            try {
                IResource res = Minecraft.getMinecraft().getResourceManager().getResource(d.animation());
                JsonObject root = JsonParser.parseString(readAll(res.getInputStream())).getAsJsonObject();
                JsonElement el = root.get("animations");
                if (el == null || !el.isJsonObject()) continue;
                java.util.Set<String> names = new java.util.HashSet<>(el.getAsJsonObject().keySet());
                names.addAll(commonNames);
                if (!names.isEmpty()) animationNames.put(d.modelId(), names);
            } catch (Exception ex) {
                // 读不到就乐观放行（hasAnimation 返回 true），不改变旧版行为；
                // 质量门禁 P1：记录模型 id，避免异常被静默吞掉后无从排查。
                TouhouLittleMaid.LOGGER.debug("[TLM/gecko] 读取动画清单失败 {}: {}",
                        d.modelId(), ex.toString());
            }
        }
    }

    /**
     * v99：某个模型要执行的 Bedrock 动画脚本列表。
     * 内置清单里没有显式脚本的模型回落到上游 {@code MaidModelInfo} 的 15 条默认脚本。
     */
    public List<String> scriptsFor(Def d) {
        if (d == null || !d.isBedrock()) return java.util.List.of();
        List<String> s = runtime.get(d.modelId()) == d
                ? runtimeScripts.get(d.modelId()) : scripts.get(d.modelId());
        return (s == null || s.isEmpty()) ? BedrockAnimation.DEFAULT_SCRIPTS : s;
    }

    /**
     * r28：某个 BEDROCK 模型自带的 {@code .animation.json} 关键帧求值结果（懒解析 + 缓存）。
     * 原生引擎此前完全不求值包自带动画时间轴（第三方 BEDROCK 包「看不见动画」的根因），
     * 这里把 animation.json 解析成 {@link com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip}
     * 供 {@code BedrockAnimation} 按状态采样。GECKO 模型返回 null（由 SauriaLib 驱动）。
     * 读不到 / 解析失败 → 返回空 clip，绝不抛。
     */
    public com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip bedrockClip(Def d) {
        if (d == null || !d.isBedrock()) return EMPTY_CLIP;
        var runtimeClip = runtimeBedrockAnimations.get(d.modelId());
        if (runtimeClip != null) return runtimeClip;
        if (d.animation() == null) return EMPTY_CLIP;
        String key = d.modelId() + "@" + d.animation();
        com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip cached = bedrockClips.get(key);
        if (cached != null) return cached;
        com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip clip;
        try {
            IResource res = Minecraft.getMinecraft().getResourceManager().getResource(d.animation());
            JsonObject root = JsonParser.parseString(readAll(res.getInputStream())).getAsJsonObject();
            clip = com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip.parse(root);
        } catch (Exception ex) {
            TouhouLittleMaid.LOGGER.debug("[TLM/anim] 读取 BEDROCK 动画失败 {}: {}", d.modelId(), ex.toString());
            clip = EMPTY_CLIP;
        }
        bedrockClips.put(key, clip);
        return clip;
    }

    /**
     * r45：关键帧语义（{@code BedrockClip#isExtended()}）切换后调用。
     * 内置模型的 clip 是懒解析的，清空缓存即可；运行时皮肤包的 clip 是在
     * {@link #rebuildRuntime} 里编译的，这里把已同步的版本号作废，下次访问目录时
     * 走与资源重载相同的整表重建。渲染线程调用，代价是一次性的。
     */
    public static void invalidateClips() {
        INSTANCE.bedrockClips.clear();
        INSTANCE.syncedVersion = -1;
    }

    /** 空 clip 单例（模型没有可用 animation.json 时）。 */
    private static final com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip EMPTY_CLIP =
            com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip.parse(null);

    private final Map<String, com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip> bedrockClips =
            new java.util.concurrent.ConcurrentHashMap<>();
    /** r43：运行时 BEDROCK 皮肤包 modelId → 已编译的 .animation.json 时间轴。 */
    private final Map<String, com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip> runtimeBedrockAnimations =
            new java.util.concurrent.ConcurrentHashMap<>();
    /** r43：运行时 BEDROCK 皮肤包 modelId → 标准 .animation_controllers.json 状态机。 */
    private final Map<String, com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockController> runtimeControllers =
            new java.util.concurrent.ConcurrentHashMap<>();

    public com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockController controllerFor(String modelId) {
        return runtimeControllers.get(modelId);
    }

    public boolean isGecko(String modelId) {
        return !findOrDefault(modelId).isBedrock();
    }

    /** 与分派器使用同一份模型定义。动态模型只允许已成功编译的片段和公共动作。 */
    public boolean hasAnimation(String modelId, String name) {
        Def d = findOrDefault(modelId);
        if (d.isBedrock()) return false;
        Map<String, Animation> clips = runtimeClips.get(d.modelId());
        if (clips != null) return clips.containsKey(name) || MaidGeoModel.commonClip(name) != null;
        java.util.Set<String> names = animationNames.get(d.modelId());
        return names == null || names.contains(name);
    }

    Map<String, Animation> runtimeClips(String modelId) {
        syncRuntime();
        return runtimeClips.get(modelId);
    }

    public boolean isEmpty() { return defs.isEmpty(); }

    public List<String> modelIds() { return List.copyOf(defs.keySet()); }

    /** 已完成动态注册的模型，含覆盖内置 id 的第三方定义。 */
    public List<String> customModelIds() {
        syncRuntime();
        return List.copyOf(runtime.keySet());
    }

    public Def find(String modelId) {
        if (modelId == null) return null;
        syncRuntime();
        // 旧皮肤修复：运行时下载/本地皮肤包优先，允许覆盖 jar 内置的同 id 模型。
        // 上游 CustomPackLoader.reloadPacks 按文件夹顺序全部 putInfo，后加载的自然覆盖先加载的。
        // 旧实现先查 defs（内置）导致用户下载的"修正版旧皮肤"注册表说换了、画面却没变。
        // jar 内置几何仍作为兜底（rebuildRuntime 里对没有几何的条目回填 defaultGeo）。
        Def d = runtime.get(modelId);
        return d != null ? d : defs.get(modelId);
    }

    /** 内置模型的默认动画（第三方包没有动画文件时兜底）。 */
    public ResourceLocation defaultAnimation() { return defaultAnimation; }

    /** 内置模型的默认几何（legacy 包只给贴图 / 几何解析失败时兜底）。 */
    public ResourceLocation defaultGeo() {
        Def f = firstDef;
        return f == null ? null : f.geo();
    }

    /**
     * r19：内置 BEDROCK 模型的默认几何。只给贴图的 legacy / SIMPLE_BEDROCK 包
     * （{@code is_gecko=false}，kind=BEDROCK）必须回退到 BEDROCK 几何，不能回退到
     * GECKO 的 winefox —— 那会被原生引擎当成 Bedrock 模型解析，渲染出狐狸耳朵/尾巴，
     * 而且 64/128 的老贴图与 256 的 per-face UV 对不上（上游默认是 BEDROCK 的
     * {@code touhou_little_maid:hakurei_reimu}）。
     */
    public ResourceLocation defaultBedrockGeo() {
        ResourceLocation g = defaultBedrockGeo;
        return g != null ? g : defaultGeo();
    }

    /** 内置模型的默认贴图（legacy 包贴图损坏时兜底）。 */
    public ResourceLocation defaultTexture() {
        Def f = firstDef;
        return f == null ? null : f.texture();
    }

    /**
     * 注册表内容变了才重建运行时模型索引。
     * 只在渲染热路径读一个 volatile int，代价可忽略。
     */
    private void syncRuntime() {
        var skins = TouhouLittleMaid.SKINS;
        if (skins == null) return;
        int version = skins.registry().version();
        if (version == syncedVersion) return;
        synchronized (this) {
            if (version == syncedVersion) return;
            rebuildRuntime(skins.registry());
            syncedVersion = version;
        }
    }

    /**
     * 把 {@code tlm_custom_pack/} 里带 Bedrock 几何的皮肤注册进 GeckoLib 索引。
     *
     * <p>这就是「下载的模型能在游戏里显示」的关键一步：几何进
     * {@link DynamicGeoStore}（内存，不写盘），贴图进 {@link SkinTextureBinder}
     * （动态贴图），{@code modelId} 与上游完全一致，因此换肤包的 id 直接可用。
     */
    private void rebuildRuntime(SkinPackRegistry registry) {
        runtime.clear();
        runtimeClips.clear();
        runtimeScripts.clear();
        // r43：换包/重载时一并失效 BEDROCK 动画时间轴缓存与姿态失败去重集合，
        // 否则新包的 animation.json 或修好的模型仍沿用旧 clip / 旧黑名单。
        bedrockClips.clear();
        runtimeBedrockAnimations.clear();
        runtimeControllers.clear();
        com.github.tartaricacid.touhoulittlemaid.client.MaidGeoModel.clearPoseFailureCache();
        com.github.tartaricacid.touhoulittlemaid.client.BedrockAnimation.clearControllerCache();
        DynamicGeoStore store = DynamicGeoStore.get();
        store.clear();
        // 几何解析缓存也要跟着清，否则换肤包热加载后还会用旧的 tlm_dynamic 几何。
        // build206：两套引擎的缓存必须一起失效。此前只清了 MaidGeoModel（SauriaLib 路径），
        // 原生 Bedrock 引擎的 BedrockNativeStore 从未被清理 —— 换包/重载后原生引擎仍拿
        // 旧 quad，且曾解析失败被记入 BROKEN 的模型永远不再重试，表现为「换了模型画面不变」。
        MaidGeoModel.clearDynamicCache();
        BedrockNativeStore.clearDynamicCache();
        // build208：换包/重下后同样要清空 GeckoLib 渲染器的「坏模型」黑名单。
        // 该集合此前永不失效，导致曾因瞬时异常被拉黑的皮肤换包后仍永久回退旧模型。
        GeoRenderMaid.clearBrokenCache();
        ResourceLocation fallbackTexture = defaultTexture();
        ResourceLocation fallbackGeo = defaultGeo();
        ResourceLocation fallbackBedrockGeo = defaultBedrockGeo();
        int added = 0;
        int gecko = 0;
        int bedrock = 0;
        int textureOnly = 0;
        for (SkinPack pack : registry.packs().values()) {
            // 内置包已经在 defs 里、几何也在 jar 里，绝不能当「下载包」再注册一遍：
            // 那会白建 234 条运行时条目 + 234 张动态贴图，日志还会显示
            // 「仅贴图回退内置几何 234」，看着像内置模型全都没几何。
            if (com.github.tartaricacid.touhoulittlemaid.skin.BuiltinModelPack.PACK_ID
                    .equals(pack.packId())) {
                continue;
            }
            for (SkinPack.SkinEntry entry : pack.models()) {
                // 与贴图绑定器共用注册表最终胜出的条目，避免同 ID 的贴图、几何与动画串包。
                if (registry.find(entry.modelId()).orElse(null) != entry) continue;
                ResourceLocation tex = SkinTextureBinder.get().bind(entry.modelId());
                if (tex == null) tex = fallbackTexture;
                if (tex == null) continue;

                ResourceLocation geo;
                if (entry.hasGeometry()) {
                    // 保留原始几何，各引擎在读取时分别适配。实图尺寸仅用于补齐缺失字段。
                    int[] texSize = entry.textureSize();
                    geo = store.register(entry.modelId(), entry.geometryJson(), entry.kind(),
                            texSize == null ? 0 : texSize[0],
                            texSize == null ? 0 : texSize[1]);
                    if (entry.isGecko()) gecko++; else bedrock++;
                } else {
                    // 26.1 的 legacy 包允许只给贴图（几何由内置 EntityMaidModel 提供）。
                    // 旧实现在这里整条 continue，导致换肤页少一大半模型 ——
                    // 这正是「除 GeckoLib 之外的模型支持被删掉」的直接原因。
                    // r19：按模型类型回退 —— BEDROCK 包用 BEDROCK 默认几何，不能用 GECKO 的 winefox。
                    geo = entry.isGecko() ? fallbackGeo : fallbackBedrockGeo;
                    textureOnly++;
                }
                if (geo == null) continue;
                String id = entry.modelId();
                if (entry.isGecko()) {
                    runtimeClips.put(id, PackAnimations.compile(entry));
                } else {
                    runtimeClips.remove(id);
                    runtimeScripts.put(id, entry.animations().stream().map(SkinPack.AnimationSource::id)
                            .filter(BedrockAnimation.knownKeys()::contains).toList());
                    // r43：把 BEDROCK 包自带的 .json 动画内容编译为 BedrockClip 并按 modelId 缓存，
                    // 与 ClientProxy 注入的 CLIP_RESOLVER(maid.getModelId()) 闭环。
                    for (SkinPack.AnimationSource src : entry.animations()) {
                        if (!src.id().endsWith(".json") || src.json() == null || src.json().isEmpty()) continue;
                        try {
                            JsonObject root = JsonParser.parseString(src.json()).getAsJsonObject();
                            if (root.has("animation_controllers")) {
                                var ctrl = com.github.tartaricacid.touhoulittlemaid.client.bedrock
                                        .BedrockController.parse(root);
                                if (!ctrl.isEmpty()) runtimeControllers.put(id, ctrl);
                            } else {
                                var clip = com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip.parse(root);
                                if (!clip.isEmpty()) runtimeBedrockAnimations.put(id, clip);
                            }
                        } catch (Exception ex) {
                            TouhouLittleMaid.LOGGER.debug("[TLM/anim] 运行时 BEDROCK 动画解析失败 {}: {}",
                                    id, ex.toString());
                        }
                    }
                }
                runtime.put(id, new Def(id, geo, tex, entry.isGecko() ? MaidGeoModel.COMMON_ANIM : null,
                        entry.scale(), null, entry.name(), entry.kind(),
                        entry.description().isBlank() ? List.of() : List.of(entry.description()),
                        entry.showBackpack(), entry.showCustomHead(), entry.itemScale()));
                added++;
            }
        }
        if (added > 0) {
            TouhouLittleMaid.LOGGER.info(
                    "[TLM/gecko] 运行时模型索引: {} 个 [GeckoLib={} / SIMPLE_BEDROCK={} / 仅贴图回退内置几何={}]（来自 tlm_custom_pack/）",
                    added, gecko, bedrock, textureOnly);
        }
    }

    /**
     * 换肤页 hover 用的本地化显示名。上游 maid_model.json 的 name_key 是
     * {@code {model.geckolib.winefox.name}} 这种带花括号的引用；同一个 name_key
     * 会被多个模型共享（如 zhiban_hanfu / zhiban_new_year 都用 zhiban.name）。
     * 依次尝试：name_key → model.&lt;ns&gt;.&lt;name&gt;.name → 原始 modelId。
     */
    public String displayName(String modelId) {
        Def d = find(modelId);
        if (d != null && d.display() != null && !d.display().isBlank()) return d.display();
        String raw = null;
        if (d != null && d.nameKey() != null && !d.nameKey().isBlank()) {
            raw = stripBraces(d.nameKey());
        }
        String localized = tryFormat(raw);
        if (localized != null) return localized;
        if (d != null) {
            String[] parts = modelId.split(":", 2);
            String ns = parts.length > 1 ? parts[0] : "geckolib";
            String name = parts.length > 1 ? parts[1] : parts[0];
            localized = tryFormat("model." + ns + "." + name + ".name");
            if (localized != null) return localized;
        }
        return modelId;
    }

    private static String stripBraces(String s) {
        String t = s.trim();
        if (t.startsWith("{") && t.endsWith("}")) return t.substring(1, t.length() - 1);
        return t;
    }

    /** I18n.format 找不到键时会原样返回键名，据此判定是否真的命中。 */
    private static String tryFormat(String key) {
        if (key == null || key.isBlank()) return null;
        String v = net.minecraft.client.resources.I18n.format(key);
        return (v == null || v.isBlank() || v.equals(key)) ? null : v;
    }

    /**
     * 保证存在的兜底模型（winefox，geo/贴图/动画都在 jar 内、构建期已验证）。
     *
     * <p>紫色错误（紫黑棋盘贴图）在 1.12.2 只有一个来源：渲染器拿到的
     * {@code ResourceLocation} 指向的资源不存在，或干脆是 {@code null}。
     * 此前 {@link #findOrDefault} 在目录尚未 {@link #load()} 完成、或加载失败
     * （资源重载竞态 / 坏档 / 禁用内置包）时会返回 {@code firstDef==null}，
     * 于是 {@code MaidGeoModel.getTextureLocation} 返回 null → 女仆变紫。
     * 魂符「放出来」恰好在实体刚生成的第一帧就可能渲染，最容易撞上这个窗口。
     * 有了这个硬兜底，任何时刻渲染器都拿得到一套真实存在的资源，结构上杜绝紫错。
     */
    private static final Def EMERGENCY_DEF = new Def(
            "geckolib:winefox",
            new ResourceLocation("geckolib", "geo/winefox.json"),
            new ResourceLocation("geckolib", "textures/entity/winefox.png"),
            new ResourceLocation("geckolib", "animations/winefox.json"),
            0.65F,
            "model.geckolib.winefox");

    /** 未知 modelId（含老存档的默认 id）回落到第一个内置模型，保证渲染器永远拿得到资源。 */
    public Def findOrDefault(String modelId) {
        Def d = find(modelId);
        if (d != null && d.texture() != null) return d;
        Def f = firstDef;
        if (f != null && f.texture() != null) return f;
        return EMERGENCY_DEF;
    }

    public String defaultModelId() {
        Def f = firstDef;
        return f != null ? f.modelId() : EMERGENCY_DEF.modelId();
    }

    /** 渲染链最后一环：即使目录为空或条目贴图损坏也返回一个真实存在的贴图，绝不返回 null。 */
    public ResourceLocation safeTexture() {
        Def f = firstDef;
        if (f != null && f.texture() != null) return f.texture();
        return EMERGENCY_DEF.texture();
    }

    /** 把内置模型注册成皮肤包，换肤页与 /tlm skin 立刻能列举出真实模型。 */
    public void registerBuiltin(SkinPackRegistry registry) {
        if (registry == null || defs.isEmpty()) return;
        List<SkinPack.SkinEntry> entries = new ArrayList<>();
        for (Def d : defs.values()) {
            // v93：内置包不再只有 GeckoLib —— 250+ 个是 26.1 的 SIMPLE_BEDROCK
            // （灵梦、魔理沙这些最基础的皮肤都在里面）。类型必须如实标注，
            // 否则换肤页会把它们和 GeckoLib 混在一起、渲染侧也选错姿态策略。
            entries.add(new SkinPack.SkinEntry(d.modelId(), d.modelId(), readResource(d.texture()),
                    null, 1.0F, String.join("\n", d.description()), d.kind()));
        }
        // 用 setBuiltin 而非 register：这一版带真实 PNG，替换 Common 侧的空贴图版本。
        // 之后任何 reload（refresh / 服务端下发 URL）都会重新注入这一版，
        // 换肤页预览与动态贴图绑定不会因热加载而丢。
        registry.setBuiltin(new SkinPack(
                com.github.tartaricacid.touhoulittlemaid.skin.BuiltinModelPack.PACK_ID,
                "内置默认模型包（GeckoLib + SIMPLE_BEDROCK）",
                List.of("TartaricAcid", "模型包贡献者"),
                List.of("来自 TouhouLittleMaid 26.1.2 内置默认皮肤包"),
                "1.0.0", "2026-11-08",
                "CC BY-NC-SA 4.0 (美术) / MIT (代码)",
                entries));
        TouhouLittleMaid.LOGGER.info("[TLM/gecko] 内置模型包已注册: {} 个可切换皮肤", entries.size());
    }

    /** 清单里的模型类型：优先 {@code kind}（我们自己生成的索引），否则看 {@code is_gecko}。 */
    private static com.github.tartaricacid.touhoulittlemaid.skin.SkinPack.ModelKind parseKind(JsonObject o) {
        if (o.has("kind") && o.get("kind").isJsonPrimitive()) {
            String k = o.get("kind").getAsString();
            if ("BEDROCK".equalsIgnoreCase(k) || "SIMPLE_BEDROCK".equalsIgnoreCase(k)) {
                return com.github.tartaricacid.touhoulittlemaid.skin.SkinPack.ModelKind.BEDROCK;
            }
            if ("GECKO".equalsIgnoreCase(k)) {
                return com.github.tartaricacid.touhoulittlemaid.skin.SkinPack.ModelKind.GECKO;
            }
        }
        // 26.1 MaidModelInfo：is_gecko 缺省 false → SIMPLE_BEDROCK
        boolean gecko = o.has("is_gecko") && o.get("is_gecko").isJsonPrimitive()
                && o.get("is_gecko").getAsBoolean();
        return gecko ? com.github.tartaricacid.touhoulittlemaid.skin.SkinPack.ModelKind.GECKO
                : com.github.tartaricacid.touhoulittlemaid.skin.SkinPack.ModelKind.BEDROCK;
    }

    private static ResourceLocation rl(JsonObject o, String key) {        if (!o.has(key) || o.get(key).isJsonNull()) return null;
        String s = o.get(key).getAsString();
        return s.isBlank() ? null : new ResourceLocation(s);
    }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static byte[] readResource(ResourceLocation loc) {
        try {
            IResource res = Minecraft.getMinecraft().getResourceManager().getResource(loc);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            try (InputStream in = res.getInputStream()) {
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            }
            return out.toByteArray();
        } catch (Exception ex) {
            TouhouLittleMaid.LOGGER.warn("[TLM/gecko] 读取贴图失败 {}: {}", loc, ex.toString());
            return new byte[0];
        }
    }
}
