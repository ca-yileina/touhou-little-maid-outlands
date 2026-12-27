package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.client.bedrock.AnimBone;
import com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockNativeModel;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.util.EnumHand;
import software.bernie.geckolib3.geo.render.built.GeoBone;
import software.bernie.geckolib3.geo.render.built.GeoModel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * <b>SIMPLE_BEDROCK 模型的上游动画脚本引擎（v99）</b>。
 *
 * <p>上游 26.1.2 里 {@code is_gecko:false} 的模型由
 * {@code EntityMaidModel#setupAnim} 逐条执行模型自己的
 * {@code animation} 脚本列表，脚本来自
 * {@code InnerAnimation.INNER_ANIMATION}（81 个内置 Java {@code IAnimation}）
 * 与资源包里的自定义 {@code .js}。{@code MaidModelInfo} 还规定：没有显式配置
 * 脚本的模型注入 15 条默认脚本。
 *
 * <p>v98 把这套机制整个丢掉了：207 个 BEDROCK 模型的 {@code animation} 全是
 * {@code null}，只剩一个硬编码十余根骨骼的 {@link BedrockPose}。v99 做了三件事：
 * <ol>
 *   <li>用 {@code tools/gen_animation_scripts.py} 从上游 {@code maid_model.json}
 *       把「模型 → 脚本列表」原样搬进 {@code maid_models.json} 的
 *       {@code animations} 字段（37 个显式 / 170 个默认）；</li>
 *   <li>本类把上游 81 个脚本 key 逐一映射到 1.12.2 的 {@link GeoBone} 操作，
 *       另补 {@code music_shake}、2 个资源包自定义 {@code .js} 与
 *       {@code maid.default.js} 复合脚本；</li>
 *   <li>{@link MaidGeoModel#setLivingAnimations} 按<b>当前模型的脚本列表</b>
 *       逐条求值，而不是所有模型共用一套硬编码姿态。</li>
 * </ol>
 *
 * <p>上游直接赋值的轴使用绝对角。显式读取 getInitRotX/Y/Z 的轴才叠加模型初始角。
 * 每次渲染先复位，防止共用骨架的其他实体继承姿势。
 *
 * <p>只在客户端调用；骨骼缺失一律跳过，单条脚本异常只记一次日志并降级，
 * 绝不影响渲染线程。
 */
public final class BedrockAnimation {

    private BedrockAnimation() {}

    /** 上游 {@code MaidModelInfo} 第 170~186 行：未显式配置脚本的模型用这 15 条。 */
    public static final List<String> DEFAULT_SCRIPTS = List.of(
            "touhou_little_maid:animation/maid/default/head/default.js",
            "touhou_little_maid:animation/maid/default/head/blink.js",
            "touhou_little_maid:animation/maid/default/head/beg.js",
            "touhou_little_maid:animation/maid/default/head/music_shake.js",
            "touhou_little_maid:animation/maid/default/leg/default.js",
            "touhou_little_maid:animation/maid/default/arm/default.js",
            "touhou_little_maid:animation/maid/default/arm/swing.js",
            "touhou_little_maid:animation/maid/default/arm/vertical.js",
            "touhou_little_maid:animation/maid/default/sit/default.js",
            "touhou_little_maid:animation/maid/default/armor/default.js",
            "touhou_little_maid:animation/maid/default/armor/reverse.js",
            "touhou_little_maid:animation/maid/default/wing/default.js",
            "touhou_little_maid:animation/maid/default/tail/default.js",
            "touhou_little_maid:animation/maid/default/sit/skirt_rotation.js",
            "touhou_little_maid:animation/base/float/default.js"
    );

    private static final float DEG = 0.017453292F;

    /**
     * build239：动画位移单位换算（格 → 像素）。
     *
     * <p>上游 {@code BedrockPart.translateAndRotate} 的 {@code offsetY} 直接加到
     * 格坐标 {@code y/16}，即脚本里的位移是「格」；本引擎两条骨骼实现的 posY 都是
     * 像素（原生 oy 渲染时 /16、GeckoLib setPositionY 同为像素），故写入前必须 ×16。
     * 此前 {@code sinkAll(0.3)} 只沉 0.3 像素（应 4.8 像素），坐/骑/睡姿下沉与
     * 走路浮动几乎不可见 —— 与用户「动画有问题」的实机反馈一致。
     *
     * <p>实机若发现过冲，可用 {@code TLM_NATIVE_ANIM_OFFSET_SCALE=1} 回退到旧的
     * 1:1 行为，便于 A/B 取证；默认 16 为对齐上游的正确值。
     */
    private static final float OFFSET_TO_PX = readOffsetScale();

    private static float readOffsetScale() {
        try {
            String v = System.getenv("TLM_NATIVE_ANIM_OFFSET_SCALE");
            if (v != null && !v.isEmpty()) {
                float f = Float.parseFloat(v);
                if (f > 0.0F) return f;
            }
        } catch (NumberFormatException ignored) {
            // 非法值回退默认 16
        }
        return 16.0F;
    }

    /** 脚本 key → 行为。与上游 INNER_ANIMATION 一一对应，另加 4 个补充 key。 */
    private static final Map<String, Script> REGISTRY = new LinkedHashMap<>();

    /** 每个骨骼的初始变换 {rotX, rotY, rotZ, posX, posY, posZ}（模型首次注册时捕获）。 */
    private static final Map<GeoBone, float[]> INITIAL =
            Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * build218：核心骨骼等价命名组（对齐大佬版 + 我 build198 的历史修复，本独立分支曾丢失）。
     * 内置 207 个模型用 armLeft/legLeft，但第三方 Bedrock 皮肤常见 left_arm/LeftArm/arm_left
     * 等写法。旧实现 Ctx.bone() 只 bones.get(name)，名字对不上就静默跳过 → 模型有手臂但
     * 走路/持物动画完全僵直。精确名优先，组内按内置名为先，对现存模型零影响。
     */
    private static final String[][] BONE_ALIASES = {
            {"armLeft", "left_arm", "LeftArm", "leftArm", "arm_left"},
            {"armRight", "right_arm", "RightArm", "rightArm", "arm_right"},
            {"legLeft", "left_leg", "LeftLeg", "legLeft0", "leg_left"},
            {"legRight", "right_leg", "RightLeg", "legRight0", "leg_right"},
            {"head", "Head", "headRoot"},
            {"body", "Body", "torso"},
            {"tail", "Tail"}
    };

    /** 未知脚本 / 脚本异常只记一次，避免每帧刷日志。 */
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    static {
        registerMaidBase();
        registerMaidExtra();
        registerMaidArmor();
        registerMaidTask();
        registerEntityBase();
        registerFestival();
        registerSpecial();
        registerChair();
        registerPlayerMaid();
        registerCustomPack();
    }

    /** 供校验脚本/探针查询：注册表大小。 */
    public static int scriptCount() { return REGISTRY.size(); }

    /** 供校验脚本/探针查询：已注册的脚本 key。 */
    public static Set<String> knownKeys() { return Collections.unmodifiableSet(REGISTRY.keySet()); }

    /**
     * 某根骨骼的<b>几何初始</b> positionY（模型像素空间）。
     *
     * <p>{@link #apply} 每帧先 {@code resetToInitial}，再由脚本写
     * {@code init + delta}（见第 957 行），所以 {@code getPositionY()} 返回的是
     * <b>绝对值</b>（含骨骼 pivot），不是本帧增量。装备层需要的是「躯干相对
     * 站立姿态下沉了多少」，必须减去这个初始值；否则默认模型 body 的 pivot
     * （10.5px）会被当成下沉量，背包整体抬高 0.65 格。
     *
     * <p>没有快照（模型未经注册路径）时退回当前值：调用方得到 0 增量，
     * 等价于「按站立位置摆放」，不会突然跳位。
     */
    public static float initialPositionY(GeoBone bone) {
        if (bone == null) return 0.0F;
        float[] in = INITIAL.get(bone);
        return in != null ? in[4] : bone.getPositionY();
    }

    /** 某个 key 是否有对应实现。 */
    public static boolean isKnown(String key) { return key != null && REGISTRY.containsKey(key); }

    /**
     * 在模型首次注册进 {@code AnimationProcessor} 时捕获初始变换。
     * 此时骨骼刚从 geo JSON 构造出来，绝对干净 —— 比等第一帧再读可靠。
     */
    public static void captureInitial(GeoModel model) {
        if (model == null || model.topLevelBones == null) return;
        for (GeoBone bone : model.topLevelBones) capture(bone);
    }

    private static void capture(GeoBone bone) {
        if (bone == null) return;
        // 第 7 位存初始显隐（0/1）。build146 只复位了角度与位移，漏了显隐 ——
        // MODEL_CACHE 是 static，同 modelId 共享同一批 GeoBone；A 模型跑 hurt.js
        // 把 hurtBlink 设成可见后，B 模型若不跑该脚本就永远继承这个「可见」。
        // build224：快照必须与 initialTransform() 的 9 位 supplier 一致。此前这里只存
        // 7 位、先占住 INITIAL 的键，导致 initialTransform() 的 9 位 computeIfAbsent
        // 永不执行，resetBone 读到 len==7 走 else 每帧强制 cubesHidden=false/alpha=1，
        // 把模型作者刻意初始隐藏/半透明的部件（纱裙、替换件）强行显示出来。
        // 这里补齐第 8/9 位，与 initialTransform() 保持同一份 9 位布局。
        INITIAL.computeIfAbsent(bone, b -> new float[]{
                b.getRotationX(), b.getRotationY(), b.getRotationZ(),
                b.getPositionX(), b.getPositionY(), b.getPositionZ(),
                b.isHidden() ? 1.0F : 0.0F,
                b.cubesAreHidden() ? 1.0F : 0.0F,
                b.getAlpha()});
        if (bone.childBones == null) return;
        for (GeoBone child : bone.childBones) capture(child);
    }

    /**
     * 按模型的脚本列表逐条求值（SauriaLib 路径）。
     *
     * @param model        本次真正要渲染的 GeoModel
     * @param maid         实体（状态源）
     * @param partialTicks 渲染插值
     * @param scripts      {@code MaidModelCatalog} 读到的脚本列表；null/空 → 15 条默认
     */
    public static void apply(GeoModel model, EntityMaid maid, float partialTicks,
                             List<String> scripts) {
        if (model == null || maid == null || model.topLevelBones == null) return;
        apply(skeletonOf(model), maid, partialTicks, scripts, null, null);
    }

    /**
     * 按模型的脚本列表逐条求值（<b>原生引擎路径</b>，build210）。
     *
     * <p>几何来自 {@link BedrockNativeModel}（解析/烘焙与上游 26.1.2 同构），
     * 骨骼变换直接写在 {@link BedrockNativeModel.Node} 上。脚本注册表、默认脚本列表、
     * 权重过渡、手臂/护甲兜底全部与 SauriaLib 路径共用同一份实现 —— 两条渲染链
     * 的姿态语义由此保证一致。
     */
    public static void apply(BedrockNativeModel model, EntityMaid maid, float partialTicks,
                             List<String> scripts) {
        apply(model, maid, partialTicks, scripts, null);
    }

    /**
     * r28：把模型自带 {@code animation.json} 的旋转关键帧叠加到当前姿态上。
     * 选动画：优先脚本列表里第一个能在 clip 中命中的名字；否则用 clip 的第一个动画。
     * 时间：{@code age / 20} 秒（20 tick = 1 秒，与 Bedrock {@code animation_length} 对齐）。
     * 旋转与缩放按片段权重写回；位移仍需开启位置轨道（默认关）才启用。
     * 任何异常/空 clip 一律静默跳过，回落到 r27 行为，绝不让渲染更糟。
     */
    /**
     * r47：每个（女仆, 模型, 动画）的播放时钟。
     *
     * <p>旧版把绝对 {@code maid.ticksExisted / 20} 当动画时间：非循环动画在出生一瞬间就播完并
     * 永远停在末帧，循环动画进入状态时相位随机。这里在切到新动画（或控制器层切换）时把起点
     * 归零，并按秒推进；一次性动画到末帧后保持（可重播），循环动画按片段长度取模。
     *
     * <p>状态切换以「(maid 实体, 当前动画名列表, 控制器状态)」签名判断，签名不变则时钟继续走。
     * 用 WeakHashMap 避免内存泄漏；所有访问同步。
     */
    private static final class ClipClock {
        String signature = "";
        float startTicks = Float.NaN;
        float nowTicks = 0f;
        boolean oneShotDone;
    }
    private static final Map<EntityMaid, ClipClock> CLIP_CLOCKS = new java.util.WeakHashMap<>();

    private static synchronized float clipTimeTicks(EntityMaid maid, String animation, float ageTicks,
                                                    boolean loop) {
        ClipClock clock = CLIP_CLOCKS.computeIfAbsent(maid, k -> new ClipClock());
        String sig = animation + (loop ? "|L" : "|O");
        if (!sig.equals(clock.signature) || Float.isNaN(clock.startTicks)) {
            clock.signature = sig;
            clock.startTicks = ageTicks;
            clock.nowTicks = 0f;
            clock.oneShotDone = false;
        }
        if (clock.startTicks <= ageTicks) {
            clock.nowTicks = ageTicks - clock.startTicks;
        }
        return clock.nowTicks;
    }

    /** r47：控制器/状态切换时清空该女仆的片段时钟，使对应动画从头播放。 */
    static void resetClipClock(EntityMaid maid) {
        if (maid == null) return;
        synchronized (CLIP_CLOCKS) {
            CLIP_CLOCKS.remove(maid);
        }
    }

    private static void applyClips(Ctx c,
                                   com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip clip,
                                   List<String> scripts, float ageTicks, EntityMaid maid,
                                   Map<String, Double> controllerVars) {
        if (clip == null || clip.isEmpty()) return;
        try {
            // r32：状态选动画（walk/idle/attack…）。r47：scripts 是 Java 脚本路径，
            // 先经 BedrockAnimState.canonicalizeScript 归一到状态名，再选 animation 片段。
            String name = com.github.tartaricacid.touhoulittlemaid.client.bedrock
                    .BedrockAnimState.pick(scripts, clip.names());
            if (name == null) {
                // controller 已开启时不再叠加一个与控制器无关的字母序首条 clip，
                // 否则控制器层和 fallback 层会同时把两支动画加到同一骨骼上。
                if (controllerEnabled()) return;
                name = com.github.tartaricacid.touhoulittlemaid.client.bedrock
                        .BedrockAnimState.fallback(clip.names());
            }
            if (name == null) return;
            var def = clip.clip(name);
            boolean looping = def != null && def.loop;
            float timeTicks = clipTimeTicks(maid, name, ageTicks, looping);
            Map<String, Double> vars = animationVars(c, timeTicks, maid);
            // r47：把控制器变量（v.*）传给普通片段层，让 blend_weight / 字符串关键帧能读到；
            // 控制器没开或没有变量时仍是普通 vars。
            if (controllerVars != null) vars.putAll(controllerVars);
            com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClipPlayer.apply(
                    clip, name, timeTicks / 20.0F, 1, vars, c::bone,
                    positionEnabled(), OFFSET_TO_PX);
        } catch (Throwable t) {
            warnOnce("clipfail:" + (maid == null ? "?" : maid.getModelId()) + ":" + t.getClass().getName(),
                    "[TLM/anim] BEDROCK animation.json 播放降级: {}", t.toString());
        }
    }

    /**
     * r43：控制器状态层（默认关闭，净新增能力非上游 parity）。r45 起可在全局配置
     * {@code BedrockAnimController} 里开，环境变量 {@code TLM_MODEL_CONTROLLER=1} 仍可强制开。
     * 在 {@link #applyClips} 的确定性 pick/fallback 之前叠加按 Molang 条件选出的
     * {@code blend_weight} 动画层；任何异常或空控制器一律静默跳过，保持 r42 行为。
     */
    private static Map<String, Double> applyControllers(Ctx c,
                                         com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip clip,
                                         List<String> scripts, float ageTicks, EntityMaid maid) {
        if (!controllerEnabled() || clip == null || clip.isEmpty() || maid == null) return null;
        try {
            var def = CONTROLLER_RESOLVER.apply(maid.getModelId());
            if (def == null || def.isEmpty()) { lastControllerState = ""; return null; }
            var runtime = controllerRuntime(maid, def);
            Map<String, Double> vars = animationVars(c, ageTicks, maid);
            lastControllerState = "";
            Map<String, Double> outVars = null;
            for (String ctrl : def.controllerNames()) {
                var step = runtime.step(ctrl, vars);
                lastControllerState = step.state();
                outVars = runtime.variables(vars);
                for (var layer : step.layers()) {
                    com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClipPlayer.apply(
                            clip, layer.animation(), ageTicks / 20.0F, (float) layer.weight(),
                            runtime.variables(vars), c::bone, positionEnabled(), OFFSET_TO_PX);
                }
            }
            return outVars;
        } catch (Throwable t) {
            warnOnce("ctrl:" + maid.getModelId() + ":" + t.getClass().getName(),
                    "[TLM/anim] 控制器状态层降级: {}", t.toString());
            return null;
        }
    }

    private static Map<String, Double> animationVars(Ctx c, float ageTicks, EntityMaid maid) {
        Map<String, Double> vars = com.github.tartaricacid.touhoulittlemaid.client.bedrock
                .MolangEval.standardVars(ageTicks / 20.0F, c.headYaw, c.headPitch,
                        maid.getHealth(), maid.getMaxHealth(), c.amount,
                        maid.motionY, false, !maid.getHeldItemMainhand().isEmpty(),
                        !maid.getHeldItemOffhand().isEmpty());
        vars.put("query.swing", (double) c.swing);
        vars.put("query.use_weight", (double) c.useWeight);
        vars.put("query.sit_weight", (double) c.sitWeight);
        vars.put("query.sleep_weight", (double) c.sleepWeight);
        vars.put("query.swim_weight", (double) c.swimWeight);
        return vars;
    }

    /** 与上游 EntityMaidRenderState 一致，消费渲染器已经按骑乘等状态计算的姿态。 */
    record RenderFrame(float limbSwing, float amount, float headYaw, float headPitch) {}

    /** r30：环境变量强制开 position 通道（自检 / A/B 取证用）。 */
    private static final boolean BEDROCK_POS_ENV = "1".equals(System.getenv("TLM_BEDROCK_ANIM_POS"));

    /** r45：position 通道是否启用 —— 环境变量强制开，否则读全局配置 {@code BedrockAnimPosition}（默认关）。 */
    static boolean positionEnabled() {
        return BEDROCK_POS_ENV || TouhouLittleMaid.BEDROCK_ANIM_POSITION;
    }

    /** r28：模型 id → 其自带 animation.json 的求值结果，由 ClientProxy 注入（避免引擎直接依赖目录）。 */
    private static java.util.function.Function<String, com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip>
            CLIP_RESOLVER = id -> null;

    public static void setClipResolver(
            java.util.function.Function<String, com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip> r) {
        if (r != null) CLIP_RESOLVER = r;
    }

    /**
     * r43：标准 .animation_controllers.json 状态机开关（默认关闭，净新增能力非上游 parity）。
     * 环境变量 {@code TLM_MODEL_CONTROLLER=1} 强制开（自检 / A/B 取证用）。
     */
    private static final boolean CONTROLLER_ENV = "1".equals(System.getenv("TLM_MODEL_CONTROLLER"));
    private static java.util.function.Function<String, com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockController>
            CONTROLLER_RESOLVER = id -> null;
    /** 每只女仆的控制器运行时。渲染线程写、资源重载线程清，所有访问都在 {@code synchronized} 块里。 */
    private static final java.util.Map<EntityMaid, com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockController.Runtime>
            CONTROLLER_RUNTIME = new java.util.WeakHashMap<>();

    /** r45：控制器状态层是否启用 —— 环境变量强制开，否则读全局配置 {@code BedrockAnimController}（默认关）。 */
    static boolean controllerEnabled() {
        return CONTROLLER_ENV || TouhouLittleMaid.BEDROCK_ANIM_CONTROLLER;
    }

    /** 取或建该女仆的控制器运行时（同一条路径上查、建、放，避免两帧之间被清空后各拿一份）。 */
    private static com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockController.Runtime
            controllerRuntime(EntityMaid maid,
                              com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockController def) {
        synchronized (CONTROLLER_RUNTIME) {
            var runtime = CONTROLLER_RUNTIME.get(maid);
            // 同一女仆切换模型后不能沿用旧定义（资源重载也会换 def 实例）。
            if (runtime == null || !runtime.matches(def)) {
                runtime = new com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockController.Runtime(def);
                CONTROLLER_RUNTIME.put(maid, runtime);
            }
            return runtime;
        }
    }

    public static void setControllerResolver(
            java.util.function.Function<String, com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockController> r) {
        if (r != null) CONTROLLER_RESOLVER = r;
    }

    public static void clearControllerCache() {
        synchronized (CONTROLLER_RUNTIME) { CONTROLLER_RUNTIME.clear(); }
    }

    /**
     * r45：把全局配置里的关键帧语义开关同步到引擎。渲染线程每帧调用，平时只读一个
     * volatile；真正切换的那一刻让已解析的 clip 失效，下一帧按新语义重解析。
     */
    static void syncToggles() {
        boolean ext = TouhouLittleMaid.BEDROCK_CLIP_EXTENDED;
        if (ext != com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip.isExtended()) {
            com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip.setExtended(ext);
            com.github.tartaricacid.touhoulittlemaid.client.MaidModelCatalog.invalidateClips();
        }
    }

    /** r43：控制器层解析结果供真机数值断言与诊断读取。 */
    private static String lastControllerState = "";

    public static String lastControllerState() { return lastControllerState; }

    static void apply(BedrockNativeModel model, EntityMaid maid, float partialTicks,
                      List<String> scripts, RenderFrame frame) {
        if (model == null || maid == null) return;
        try {
            // r45：先把全局配置里的关键帧语义开关同步到引擎（变化时才做事）
            syncToggles();
            // r43：解析器以目录 modelId（ns:name）为键，而 model.modelId 是几何
            // ResourceLocation.toString()（可能含 ":assets/.../geo/" 路径后缀），
            // 直接拿它查目录恒为 null —— 207 个 BEDROCK 模型的 applyClips 因此全是死链。
            apply(skeletonOf(model), maid, partialTicks, scripts, frame,
                    CLIP_RESOLVER.apply(maid.getModelId()));
        } catch (Throwable t) {
            // 姿态算错绝不能连累渲染线程：退化为静态姿态
            warnOnce("native:" + model.modelId + ":" + t.getClass().getName(),
                    "[TLM/anim] 原生引擎姿态计算失败，模型 {} 退化为静态: {}",
                    model.modelId, t.toString());
        }
    }

    private static void apply(Skeleton sk, EntityMaid maid, float partialTicks,
                              List<String> scripts, RenderFrame frame,
                              com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip clip) {
        if (sk == null || sk.roots.isEmpty()) return;
        // v146：先把整棵树复位，再跑脚本。
        // 顺序是契约：靠后的脚本用 rot() 覆盖前面的结果，但"不写"的骨骼
        // 只能靠这里的复位回到初始，否则会留着上一帧/上一个女仆的角度。
        resetToInitial(sk);
        Ctx c = new Ctx(sk, maid, partialTicks, frame);
        List<String> list = (scripts == null || scripts.isEmpty()) ? DEFAULT_SCRIPTS : scripts;
        // 系统性修复（非单个模型）：第三方 BEDROCK 包的 animations 列表若非空、但里面的 id
        // 全都对不上本引擎 Java REGISTRY，旧逻辑会一条行为脚本都不跑，只剩 applyHardcoded 的
        // 游泳/三叉戟 —— 走路、待机、眨眼、受击全缺，玩家看到「模型像静止雕像、有时看不出有动画」。
        // 内置女仆的 id 都在 REGISTRY 里所以不受影响。这里：整张列表没有任何可执行脚本时，
        // 回落到 DEFAULT_SCRIPTS，保证所有原生 BEDROCK 模型至少具备基本行为动画。
        if (list != DEFAULT_SCRIPTS) {
            boolean anyKnown = false;
            for (String k : list) {
                if (REGISTRY.get(k) != null) { anyKnown = true; break; }
            }
            if (!anyKnown) {
                warnOnce("fallback:" + (list.isEmpty() ? "empty" : list.get(0)),
                        "[TLM/anim] 模型 {} 的动画脚本 {} 均不在已注册表，回落到 DEFAULT_SCRIPTS 保证基本动画",
                        maid.getModelId(), list);
                list = DEFAULT_SCRIPTS;
            }
        }
        for (String key : list) {
            Script script = REGISTRY.get(key);
            if (script == null) {
                warnOnce("unknown:" + key,
                        "[TLM/anim] 未知动画脚本 {}，已跳过（模型 {}）", key, maid.getModelId());
                continue;
            }
            try {
                script.run(c);
            } catch (Throwable t) {
                warnOnce("fail:" + key + ":" + t.getClass().getName(),
                        "[TLM/anim] 动画脚本 {} 执行失败，已降级: {}", key, t.toString());
            }
        }
        // build248：上游 HardcodedAnimation 用 MaidPackLoaderEvent.Legacy 给
        // 所有 SIMPLE_BEDROCK 模型强制 append 两条动画（游泳 + 三叉戟蓄力）。
        // 它们是 Java 硬编码、不出现在 maid_model.json 的 animations 列表里，
        // 所以 key 覆盖统计抓不到 —— 本机此前整块缺失。必须在脚本列表末尾执行，
        // 与上游 animations.add(...) 的追加顺序一致（会覆盖前面的手臂姿态）。
        applyHardcoded(c);
        // r28：第三方 BEDROCK 包自带 animation.json 的关键帧求值，旋转叠加到 Java 脚本结果之上。
        // 失败/无 clip 时静默跳过 —— 不会比 r27（DEFAULT_SCRIPTS 回落）更差。
        Map<String, Double> controllerVars = applyControllers(c, clip, scripts, c.age, maid);
        applyClips(c, clip, scripts, c.age, maid, controllerVars);
        // 脚本跑完必须补这一步，否则「只提供一份护甲骨骼」的模型会丢手臂/腿，
        // 详见方法注释。
        ensureSoleArmorPartsVisible(sk);
        // build198：第三方皮肤的手臂骨骼若写了 "hidden":true，会被 resetToInitial
        // 每帧复位成隐藏、而默认脚本只 rot() 不 vis()，导致整条手臂永久消失。
        // 这是最后一道兜底：仅当整个模型没有任何可见手臂几何时才恢复，绝不碰正常模型。
        ensureArmBonesVisible(sk);
        // build249：真机姿态诊断 TLM_ANIM_DIAG=1 —— 每 30 tick 打印关键骨骼的
        // 最终角度/位移/显隐与输入状态，供用户用真实客户端一次性采到「动画到底
        // 哪里不对」的确凿数据。沙箱无客户端，这是把视觉问题转成可比对数值的
        // 唯一通道。默认关闭，零开销；与 BedrockNativeRenderer 的 TLM_NATIVE_DIAG
        // 命名约定一致。
        // build252：原采样每 30 tick 一次，而挥砍只有 6 tick（getArmSwingAnimationEnd
        // 默认 6），大概率整段错过 —— 攻击动画从未被诊断捕获。改为攻击窗口内
        // 每 2 tick 补采一次，仍能抓到 2~3 帧挥砍姿态，日志量可控。
        if (DIAG_ANIM && (maid.ticksExisted % 30 == 0 || (c.useWeight > 0 && c.useWeight < 1) || (c.swing > 0.0F && maid.ticksExisted % 2 == 0))) {
            dumpPose(c, maid);
        }
    }

    /** 真机动画姿态诊断开关（默认关闭）。 */
    private static final boolean DIAG_ANIM = "1".equals(System.getenv("TLM_ANIM_DIAG"));

    /** 关键骨骼诊断名单：覆盖头/四肢/整体根/翅膀尾巴与常见替换件。 */
    private static final String[] DIAG_BONES = {
            "head", "armLeft", "armRight", "legLeft", "legRight",
            "__root__", "blink", "hat", "wingLeft", "tail"
    };

    /**
     * 打印一帧的关键姿态。角度用「度」便于肉眼对照上游 Molang 常量，位移用像素。
     * 只写 System.out，不进模组日志，避免污染正常游戏日志；不抛异常影响渲染。
     */
    private static void dumpPose(Ctx c, EntityMaid maid) {
        StringBuilder sb = new StringBuilder(512);
        sb.append("[TLM/animDiag] t=").append(maid.ticksExisted)
          .append(" model=").append(maid.getModelId())
          .append(" task=").append(c.taskId)
          .append(" w(sit=").append(f2(c.sitWeight))
          .append(",ride=").append(f2(c.rideWeight))
          .append(",beg=").append(f2(c.begWeight))
          .append(",sleep=").append(f2(c.sleepWeight))
          .append(",use=").append(f2(c.useWeight))
          .append(",main=").append(f2(c.mainUse))
          .append(",off=").append(f2(c.offUse))
          .append(",swim=").append(f2(c.swimWeight)).append(')')
          .append(" in(swing=").append(f2(c.swing))
          .append(",amount=").append(f2(c.amount))
          .append(",headYaw=").append(f2(c.headYaw))
          .append(",headPitch=").append(f2(c.headPitch)).append(')');
        for (String name : DIAG_BONES) {
            AnimBone b = c.bone(name);
            if (b == null) continue;
            sb.append(" | ").append(name)
              .append(" r(").append(deg(b.rotX())).append(',').append(deg(b.rotY())).append(',').append(deg(b.rotZ())).append(')')
              .append(" o(").append(f2(b.posX())).append(',').append(f2(b.posY())).append(',').append(f2(b.posZ())).append(')')
              .append(b.hidden() ? " HIDDEN" : "");
        }
        // build252：手臂命中诊断 —— 上报 armRight/armLeft 实际映射到的骨骼真名，
        // 以及模型里所有含 arm/hand 的骨骼名。用于判定「第三方包手臂完全不动」
        // 究竟是骨骼命名不匹配（rot 静默跳过）还是别的环节。
        AnimBone ar = c.bone("armRight"), al = c.bone("armLeft");
        sb.append(" | armHit(R=").append(ar == null ? "NULL" : ar.name())
          .append(",L=").append(al == null ? "NULL" : al.name()).append(')');
        StringBuilder armNames = new StringBuilder();
        for (String key : c.bones.keySet()) {
            String low = key == null ? "" : key.toLowerCase(java.util.Locale.ROOT);
            if (low.contains("arm") || low.contains("hand")) {
                if (armNames.length() > 0) armNames.append('/');
                armNames.append(key);
            }
        }
        sb.append(" armBones=[").append(armNames).append(']');
        System.out.println(sb);
    }

    private static String f2(float v) { return String.format(java.util.Locale.ROOT, "%.2f", v); }

    private static String deg(float rad) { return f2(rad * (float) (180.0 / Math.PI)); }

    // =====================================================================
    // build248：上游 HardcodedAnimation 强制注入的两条动画
    // =====================================================================

    /**
     * 上游 26.1.2 {@code client/animation/special/HardcodedAnimation} 在
     * {@code MaidPackLoaderEvent.Legacy} 里对<b>所有</b> Legacy（SIMPLE_BEDROCK）
     * 模型执行 {@code animations.add(SWIM_ANIMATION)} 与
     * {@code animations.add(TRIDENT_ANIMATION)}。这两条不是资源脚本，写不进
     * {@code maid_models.json}，所以 v99 搬脚本列表时整块漏掉了 —— 女仆下水
     * 仍是直立的、蓄力投三叉戟时右臂毫无动作。
     *
     * <p><b>作用域诚实说明</b>：{@code SwimAnimation} 作用于 {@code __root__}，
     * 只有原生引擎有这根虚拟根且渲染器会应用它的变换（build248 补齐）。
     * SauriaLib 路径的 {@code topLevelBones} 没有根骨骼，{@code c.bone("__root__")}
     * 返回 null，游泳动画在该路径不生效 —— 要给那条链补整体变换必须改
     * {@code GeoRenderMaid} 的 GL 矩阵与装备层挂点，超出本轮范围，不假装已覆盖。
     * {@code TridentAnimation} 只写 {@code armRight}，两条链都生效。
     */
    private static void applyHardcoded(Ctx c) {
        // ---- SwimAnimation（上游 client/animation/special/SwimAnimation.java）----
        AnimBone root = c.bone("__root__");
        if (root != null) {
            // 上游逐值：
            //   xRot      = 90 + (isSwimming ? state.xRot : 0)          [度]
            //   xRotLerp  = Mth.lerp(swimAmount, 0, -xRot) = -swimAmount*xRot
            //   root.xRot = -DEG_TO_RAD * xRotLerp = DEG_TO_RAD * swimAmount * xRot
            // 1.12.2 没有 state.isSwimming / state.swimAmount，用客户端 4 tick 平滑的
            // animSwimWeight + 「深水离地」判据等价；state.xRot 对应 headPitch。
            float xRotDeg = 90.0F + (c.visuallySwimming ? c.headPitch : 0.0F);
            c.rotBone(root, Ctx.X, DEG * c.swimWeight * xRotDeg);
            if (c.visuallySwimming) {
                // 上游 root.offsetX=0 / offsetY=1.25 / offsetZ=-0.5，单位「格」；
                // Ctx.offsetY/offsetZ 会按 OFFSET_TO_PX 换算成像素。
                c.offsetZ(root, -0.5F);
                c.offsetY(root, 1.25F);
            }
        }

        // ---- TridentAnimation（上游 client/animation/special/TridentAnimation.java）----
        if (!c.sleeping && c.usingItem && c.activeHand == EnumHand.MAIN_HAND
                && com.github.tartaricacid.touhoulittlemaid.compat.FfdRangedWeapons
                        .isTrident(c.maid.getActiveItemStack())) {
            float charge = c.itemUseTicks / 10.0F;
            // 上游原式：armRight.xRot = (getInitRotX() - 80) - min(rot, PI/2) - 10
            //          armRight.zRot = -min(rot, PI/6)
            // 注意上游这里单位混用：BedrockPart.xRot 是弧度，min(rot,PI/2) 也是弧度，
            // 但 -80 / -10 显然是「度」。直接照抄会得到 -90 弧度（≈ -5156°）。
            // 本引擎按语义等价写成 -(80+10)°（转弧度） - min(rot, PI/2)，
            // 并用 rot() 的 init + delta 语义对齐上游 getInitRotX() 的基准。
            float deltaX = -(80.0F + 10.0F) * DEG - Math.min(charge, (float) (Math.PI / 2));
            c.rot("armRight", Ctx.X, deltaX);
            c.rot("armRight", Ctx.Z, -Math.min(charge, (float) (Math.PI / 6)));
        }
    }

    // =====================================================================
    // build210：骨骼抽象层 —— 同一套脚本同时驱动 GeoBone 与原生 Node
    // =====================================================================

    /** 以「几何对象」为键缓存骨架（GeoModel / BedrockNativeModel 各自一份）。 */
    private static final Map<Object, Skeleton> SKELETONS =
            Collections.synchronizedMap(new WeakHashMap<>());

    /** 一棵可动画的骨架：顶层骨骼 + 全量骨骼 + 名字索引。 */
    private static final class Skeleton {
        final List<AnimBone> roots = new ArrayList<>();
        final List<AnimBone> all = new ArrayList<>();
        final Map<String, AnimBone> byName = new HashMap<>(64);
        /**
         * build248：模型的虚拟根（仅原生路径有）。上游叫 {@code __root__}，
         * 是作用于「整个模型」的旋转/位移的载体。SauriaLib 路径没有这根骨骼，
         * 保持 null —— 该路径不提供整体变换能力，见 {@link #applyHardcoded}。
         */
        AnimBone modelRoot;

        void collect(AnimBone bone, int depth) {
            if (bone == null || depth > 64) return;
            all.add(bone);
            String n = bone.name();
            if (n != null && !n.isEmpty()) byName.putIfAbsent(n, bone);
            for (AnimBone child : bone.children()) collect(child, depth + 1);
        }
    }

    private static Skeleton skeletonOf(GeoModel model) {
        return SKELETONS.computeIfAbsent(model, key -> {
            Skeleton sk = new Skeleton();
            for (GeoBone bone : model.topLevelBones) {
                GeoBoneRef ref = wrapGeoBone(bone, null);
                sk.roots.add(ref);
                sk.collect(ref, 0);
            }
            return sk;
        });
    }

    private static Skeleton skeletonOf(BedrockNativeModel model) {
        return SKELETONS.computeIfAbsent(model, key -> {
            Skeleton sk = new Skeleton();
            // build248：把虚拟 root 纳入骨架。上游 ROOT_NAME="__root__" 是真实
            // BedrockPart，SwimAnimation 靠它做整体翻转；本引擎的 root 是虚拟容器，
            // 但 attachMatrix 的 parent 链本来就走到它，BedrockNativeRenderer.render
            // 也已应用它的变换，所以只要让它「可复位 + 可按名字取到」即可。
            // 放进 all 是为了每帧 resetToInitial 把 root 的 rx/ox 清回 0，
            // 避免上一帧的游泳角度残留到下一帧 / 下一个共用同一模型的女仆。
            sk.modelRoot = model.root;
            sk.all.add(model.root);
            sk.byName.put("__root__", model.root);
            for (BedrockNativeModel.Node node : model.root.children) {
                sk.roots.add(node);
                sk.collect(node, 0);
            }
            return sk;
        });
    }

    /** GeoBone → AnimBone 的纯委托适配器（不改变 SauriaLib 路径的任何数值语义）。 */
    private static GeoBoneRef wrapGeoBone(GeoBone bone, GeoBoneRef parent) {
        GeoBoneRef ref = new GeoBoneRef(bone, parent);
        if (bone.childBones != null) {
            for (GeoBone child : bone.childBones) ref.kids.add(wrapGeoBone(child, ref));
        }
        return ref;
    }

    private static final class GeoBoneRef implements AnimBone {
        private final GeoBone b;
        private final GeoBoneRef parent;
        private final List<GeoBoneRef> kids = new ArrayList<>();

        GeoBoneRef(GeoBone b, GeoBoneRef parent) {
            this.b = b;
            this.parent = parent;
        }

        @Override
        public String name() {
            return b.getName();
        }

        @Override
        public float rotX() {
            return b.getRotationX();
        }

        @Override
        public void rotX(float rad) {
            b.setRotationX(rad);
        }

        @Override
        public float rotY() {
            return b.getRotationY();
        }

        @Override
        public void rotY(float rad) {
            b.setRotationY(rad);
        }

        @Override
        public float rotZ() {
            return b.getRotationZ();
        }

        @Override
        public void rotZ(float rad) {
            b.setRotationZ(rad);
        }

        @Override
        public float posX() {
            return b.getPositionX();
        }

        @Override
        public void posX(float px) {
            b.setPositionX(px);
        }

        @Override
        public float posY() {
            return b.getPositionY();
        }

        @Override
        public void posY(float px) {
            b.setPositionY(px);
        }

        @Override
        public float posZ() {
            return b.getPositionZ();
        }

        @Override
        public void posZ(float px) {
            b.setPositionZ(px);
        }

        @Override
        public boolean hidden() {
            return b.isHidden();
        }

        @Override
        public void hidden(boolean hidden) {
            b.setHidden(hidden);
        }

        @Override
        public boolean cubesHidden() {
            return b.cubesAreHidden();
        }

        @Override
        public void cubesHidden(boolean hidden) {
            b.setCubesHidden(hidden);
        }

        @Override
        public float alpha() {
            return b.getAlpha();
        }

        @Override
        public void alpha(float alpha) {
            b.setAlpha(alpha);
        }

        @Override
        public boolean childrenHidden() {
            return b.childBonesAreHiddenToo();
        }

        @Override
        public int ownCubeCount() {
            return b.childCubes == null ? 0 : b.childCubes.size();
        }

        @Override
        public List<? extends AnimBone> children() {
            return kids;
        }

        @Override
        public AnimBone parent() {
            return parent;
        }

        @Override
        public float[] initialTransform() {
            // build218：快照扩到 9 位（对齐大佬版 + 我 build198 历史修复），补存
            // cubesHidden / alpha。旧模型（第三方皮肤尤甚）有初始就 cubesHidden=true
            // 或 alpha<1 的骨骼（半透明纱裙、默认隐藏替换件），只存 isHidden 会让
            // resetBone 每帧把这些部件强行显示出来。
            return INITIAL.computeIfAbsent(b, x -> new float[]{
                    x.getRotationX(), x.getRotationY(), x.getRotationZ(),
                    x.getPositionX(), x.getPositionY(), x.getPositionZ(),
                    x.isHidden() ? 1.0F : 0.0F,
                    x.cubesAreHidden() ? 1.0F : 0.0F,
                    x.getAlpha()});
        }
    }

    /**
     * <b>护甲部件「单版本」兜底 —— 修「手臂凭空消失」。</b>
     *
     * <p>上游 26.1 的约定是每件护甲都准备两份骨骼：
     * {@code chestPlateLeft}（穿着护甲时显示）与 {@code _chestPlateLeft}
     * （没穿时显示），由 {@code armor/default.js} 与 {@code armor/reverse.js}
     * 各自「显示一份、隐藏另一份」。两条脚本<b>同时</b>生效才能保证任何时刻
     * 都有且只有一个版本可见。
     *
     * <p>但内置模型里就存在只写了一份、而且把手臂几何整个放进护甲骨骼的：
     * {@code touhou_little_maid_old:yuugen_magan} 的 {@code armLeft/armRight}
     * <b>没有任何 cube</b>（只是空容器），手臂本体挂在
     * {@code chestPlateLeft/Right} 上，而且<b>没有</b> {@code _chestPlate*}。
     * 于是没穿护甲时：{@code default.js} 把 {@code chestPlateLeft} 隐藏
     * （因为护甲槽是空的），{@code reverse.js} 要显示的 {@code _chestPlateLeft}
     * 又不存在 —— 两条路都落空，女仆两只手臂彻底不见。第三方皮肤包里这种
     * 「只写一个版本」的命名不规范更常见。
     *
     * <p>兜底规则刻意保守：<b>只处理整组只有一份骨骼的模型</b>。两份都在时
     * 完全交给脚本，正常模型的换装显隐、穿甲外观一个字节都不变；
     * 两个版本都不存在的骨骼直接跳过（例如多数模型没有 {@code bootsLeft}）。
     */
    private static void ensureSoleArmorPartsVisible(Skeleton sk) {
        if (sk == null || sk.byName.isEmpty()) return;
        // build243 根因修复：这个兜底本只为 yuugen_magan 一类「arm 是空容器、整条手臂
        // 挂在 chestPlateLeft/Right 上且没有 _ 版本」的模型设计 —— 那类模型若不强制
        // 显示唯一的护甲骨骼，armor/default.js 在没穿护甲时会把手臂一起藏掉。
        // 但旧实现不区分模型，对任何「单版本护甲骨骼」都无条件 force visible：内置
        // 21 个命中模型里 20 个（kaku_seiga / shanghai_doll / reiuji_utsuho …）的
        // armLeft/armRight 自身就带手臂几何，这些 chestPlate* 只是真正的护甲外观，
        // armor/default.js 没穿甲时本应隐藏它们 —— 兜底把它们强行显示出来，实机
        // 表现就是「没穿护甲却一直穿着胸甲/头盔/靴子」（用户反馈的皮肤小问题之一）。
        //
        // 判据：只有 armLeft 与 armRight 自身 cube 数都为 0（空容器）时才启用兜底。
        // 这与兜底的设计初衷精确一致，且不会漏判 yuugen_magan（实测 L=0/R=0）；
        // 有手臂几何的模型一律跳过，护甲显隐完全交回 armor 脚本，零行为改变。
        // 漏判风险说明：若某第三方包 arm 空容器但护甲骨骼只是装饰，强显最多多显示
        // 一件装饰，不会让手臂消失；真正的反面事故（漏掉 yuugen_magan）不会发生。
        if (!hasEmptyArmBones(sk)) return;
        for (String[] group : ARMOR_GROUPS) {
            for (String part : group) {
                AnimBone armor = sk.byName.get(part);
                AnimBone bare = sk.byName.get("_" + part);
                if (armor == null && bare == null) continue;
                // 两版齐全 → 由 armor/default.js + reverse.js 决定，绝不插手
                if (armor != null && bare != null) continue;
                AnimBone only = armor != null ? armor : bare;
                // build167：与妖精 ensureVisible 对齐，三项全复位。
                // 只复位 isHidden 时，若该骨骼的 cubesHidden/alpha 被残留，
                // 手臂几何仍然画不出来（渲染循环三个条件缺一不可）。
                if (only.hidden()) only.hidden(false);
                if (only.cubesHidden()) only.cubesHidden(false);
                if (only.alpha() <= 0.0F) only.alpha(1.0F);
            }
        }
    }

    /**
     * build243：模型的 armLeft/armRight 是否都是「无自身几何的空容器」。
     * 骨骼不存在（如某些模型压根没有 armLeft）也视为空容器，与兜底初衷一致。
     * 只要任一侧自身带 cube（手臂几何挂在 arm 骨骼上），就说明这个模型的护甲骨骼
     * 不是手臂的唯一载体，兜底不该介入。
     */
    private static boolean hasEmptyArmBones(Skeleton sk) {
        AnimBone left = sk.byName.get("armLeft");
        AnimBone right = sk.byName.get("armRight");
        boolean leftEmpty = left == null || left.ownCubeCount() == 0;
        boolean rightEmpty = right == null || right.ownCubeCount() == 0;
        return leftEmpty && rightEmpty;
    }

    /**
     * <b>build198：第三方皮肤「手臂整条消失」兜底。</b>
     *
     * <p>根因：上游模型常用骨骼的 {@code "hidden": true} 来切换手臂/服装版本。
     * 下载包里这种写法很常见，而内置 234 个模型没有一个用 hidden（已全量验证）。
     * 本地 {@link #captureInitial} 把该 hidden 存进初始快照，于是每帧
     * {@code resetToInitial} 都把手臂复位成隐藏；默认动画脚本 {@code arm/default.js}
     * 只做 {@code rot()}（旋转）不做 {@code vis()}（显隐），没有任何一步把这条
     * 手臂重新显示 —— 结果就是整条手臂永久消失。
     *
     * <p>修法刻意保守，避免破坏「用 hidden 正常换装」的皮肤（穿衣手/裸手二选一）：
     * 只有确认<b>整个模型没有任何可见的手臂几何</b>、但确实存在被隐藏的手臂几何时，
     * 才把这些隐藏手臂恢复。只要有一组手臂可见就完全不插手。
     *
     * <p>可见性按 SauriaLib 渲染循环的三个条件判定：{@code alpha>0 && !isHidden &&
     * !cubesAreHidden}，并且父骨骼隐藏会让整棵子树都不可见，所以沿 parent 链回溯。
     */
    private static void ensureArmBonesVisible(Skeleton sk) {
        if (sk == null || sk.byName.isEmpty()) return;

        // 1) 找出所有「手臂几何骨骼」：名字含 arm/hand 的骨骼，自身或子孙带 cube。
        //    排除 arm*PositioningBone / *Locator 这类无 cube 的纯定位骨。
        List<AnimBone> armGeoBones = new ArrayList<>();
        for (AnimBone bone : sk.all) {
            String name = bone.name();
            if (name == null) continue;
            // build207：不能只认 "arm"——内置模型里就有大量带 cube 的
            // LeftHand/RightHand（foxmaid / winefox 系列 20+ 模型），第三方皮肤同样
            // 常用 hand 命名切换手部版本；这些骨骼被 hidden 时同样「整只手消失」，
            // 旧逻辑完全覆盖不到。扩展为 arm/hand/中文手臂，仍排除纯定位骨。
            if (!isArmLikeBone(name)) continue;
            if (hasOwnOrChildCube(bone, 0)) armGeoBones.add(bone);
        }
        if (armGeoBones.isEmpty()) return;

        // 2) 若已有任一手臂几何骨骼可见 → 皮肤在正常工作（或故意只留一组），不插手。
        for (AnimBone bone : armGeoBones) {
            if (isEffectivelyVisible(bone)) return;
        }

        // 3) 全部手臂几何都不可见 → 判定为「缺手臂」，逐个恢复三项可见性。
        //    这里可能同时命中穿衣手/裸手两套隐藏骨骼；全部恢复最坏是出现两组重叠手臂，
        //    好过玩家看到一条手臂都没有。正常皮肤在第 2 步已返回，不会走到这里。
        for (AnimBone bone : armGeoBones) {
            // 先确保祖先链可见，否则子骨骼恢复了仍被父骨骼 hidden 吞掉。
            AnimBone cur = bone;
            int guard = 0;
            while (cur != null && guard++ < 64) {
                if (cur.hidden()) cur.hidden(false);
                if (cur.cubesHidden()) cur.cubesHidden(false);
                if (cur.alpha() <= 0.0F) cur.alpha(1.0F);
                cur = cur.parent();
            }
        }
    }

    /**
     * build207：手臂/手部骨骼命名识别。
     *
     * <p>原实现只认 {@code low.contains("arm")}，漏掉了内置模型里大量带 cube 的
     * {@code LeftHand/RightHand}（foxmaid、winefox 等 20+ 模型）以及第三方皮肤
     * 常见的 {@code hand} 命名——这些同样用来切换手部/服装版本，被 hidden 时
     * 整只手消失。这里统一识别 arm / hand / 中文「手/臂/腕」，但仍排除
     * {@code *Locator / *PositioningBone / anchor} 这类无几何的定位骨（即便异常包里
     * 给它们塞了 cube，也不该在这里被当成手臂恢复）。
     */
    private static boolean isArmLikeBone(String name) {
        if (name == null) return false;
        String low = name.toLowerCase(java.util.Locale.ROOT);
        // 纯定位骨：不把手臂显示兜底浪费在锚点上
        if (low.contains("locator") || low.contains("positioning")
                || low.equals("anchor") || low.startsWith("anchor")) return false;
        return low.contains("arm") || low.contains("hand")
                || name.contains("手") || name.contains("臂") || name.contains("腕");
    }

    /** 骨骼自身或其后代是否带 cube（深度上限防自引用）。 */
    private static boolean hasOwnOrChildCube(AnimBone bone, int depth) {
        if (bone == null || depth > 64) return false;
        if (bone.ownCubeCount() > 0) return true;
        for (AnimBone child : bone.children()) {
            if (hasOwnOrChildCube(child, depth + 1)) return true;
        }
        return false;
    }

    /**
     * 骨骼是否「有效可见」：自身三项可见，且整条祖先链都可见（父隐藏会吞掉子）。
     * 几何可见性以自身为准：带 cube 的骨骼自身可见即可画出几何。
     */
    private static boolean isEffectivelyVisible(AnimBone bone) {
        if (bone == null) return false;
        if (bone.hidden() || bone.cubesHidden() || bone.alpha() <= 0.0F) return false;
        AnimBone cur = bone.parent();
        int guard = 0;
        while (cur != null && guard++ < 64) {
            if (cur.hidden() || cur.childrenHidden()) return false;
            cur = cur.parent();
        }
        return true;
    }

    /**
     * <b>v146：每帧把骨骼复位到几何初始值。</b>
     *
     * <p>为什么必须自己做：SauriaLib 的 {@code AnimationProcessor#preAnimationSetup}
     * 只调用 {@code setMolangQueries}，<b>不复位骨骼</b>（javap 实证，见
     * {@code tools/probe_anim_reset.py}）。BEDROCK 模型的 {@code poseController}
     * 一律返回 {@code STOP}，没有任何控制器会写骨骼，于是上一帧留下的角度会
     * 一直保留：
     * <ul>
     *   <li>只有坐着才写的裙摆（{@code skirt_rotation}）、只有乞食才歪的头
     *       （{@code head/beg}）在条件结束后<b>永久残留</b>；</li>
     *   <li>{@code MaidGeoModel.MODEL_CACHE} 是 static，同 modelId 的女仆
     *       共享同一批骨骼 —— 渲染 B 时 A 的姿态还在骨头上，
     *       B 的脚本若不写某根骨骼，就会继承 A 的角度。</li>
     * </ul>
     * 复位之后「脚本不写 = 回初始」，这也正是上游
     * {@code EntityMaidModel#setupAnim} 每帧从模型默认值开始的语义。
     *
     * <p>build210：原生引擎的 {@code BedrockNativeStore} 同样按 geo 缓存模型、
     * 多个女仆共享同一棵树，因此这条复位对原生路径<b>同样必需</b>。
     *
     * <p>只遍历、只写 float，不分配对象；60 根骨骼 × 每帧 × 女仆数可以忽略。
     */
    private static void resetToInitial(Skeleton sk) {
        for (AnimBone bone : sk.all) resetBone(bone);
    }

    private static void resetBone(AnimBone bone) {
        bone.resetAnimationScale();
        float[] in = bone.initialTransform();
        if (in != null) {
            bone.rotX(in[0]);
            bone.rotY(in[1]);
            bone.rotZ(in[2]);
            bone.posX(in[3]);
            bone.posY(in[4]);
            bone.posZ(in[5]);
            // 显隐也要复位（数组长度判断兼容旧缓存快照）
            if (in.length > 6) bone.hidden(in[6] != 0.0F);
            // build218：cubesHidden / alpha 按快照还原，而不是无条件 false/1。
            // SauriaLib 渲染循环用三个独立条件决定画不画 cube：alpha>0、!isHidden、
            // !cubesAreHidden。旧实现每帧强制 cubesHidden=false、alpha=1，会把模型作者
            // 刻意设成初始隐藏/半透明的部件（旧模型的替换件、纱裙）强行显示出来。
            // 新快照存了初始值：脚本动过就还原到初始，没动过则零变化。
            // 数组长度判断兼容 build167 的 7 位旧缓存（走原有强制复位兜底）。
            if (in.length > 7) {
                bone.cubesHidden(in[7] != 0.0F);
                if (in.length > 8) bone.alpha(in[8]);
            } else {
                if (bone.cubesHidden()) bone.cubesHidden(false);
                if (bone.alpha() <= 0.0F) bone.alpha(1.0F);
            }
        }
        // INITAL 为空说明该模型没走 registerBones 的捕获路径；
        // 此时保持现状（而不是用可能已被污染的当前值当基准）。
    }

    private static void warnOnce(String tag, String format, Object... args) {
        if (WARNED.add(tag)) TouhouLittleMaid.LOGGER.warn(format, args);
    }

    // =====================================================================
    // 上游 MaidBaseAnimation / MaidExtraAnimation
    // =====================================================================

    private static void registerMaidBase() {
        reg("touhou_little_maid:animation/maid/default/head/default.js", c -> {
            // 上游 getHeadDefault：head.xRot = state.xRot * DEG_TO_RAD，睡觉 15°
            // v146：睡觉不是"立刻躺平"——按 sleepWeight 在 4 tick 内从当前俯仰过渡，
            // 转头上限同步收窄（平躺还扭头 75° 很违和，但突然归零同样突兀）。
            c.pose("head", Ctx.X, Ctx.lerp(c.headPitch, 15.0F, c.sleepWeight) * DEG, 1.0F);
            c.pose("head", Ctx.Y, c.headYaw * DEG * (1.0F - c.sleepWeight), 1.0F);
            c.vis("hat", !c.sleeping);
        });
        reg("touhou_little_maid:animation/maid/default/head/blink.js", c -> {
            c.vis("blink", c.blinking);
            c.vis("blink2", c.blinking);
        });
        reg("touhou_little_maid:animation/maid/default/head/beg.js", c -> {
            // v146：乞食也是阶跃 —— 头歪 8° 一步到位、结束一步归零。
            // 改成按 begWeight 过渡；显隐在权重过半时切，避免 0.01 就露脸。
            if (c.begWeight > 0.0F) {
                c.pose("head", Ctx.Z, 0.139F, c.begWeight);
                c.rot("ahoge", Ctx.X, (float) (Math.cos(c.age * 1.0) * 0.05 * c.begWeight));
                c.rot("ahoge", Ctx.Z, (float) (Math.sin(c.age * 1.0) * 0.05 * c.begWeight));
            }
            c.vis("begShow", c.begWeight > 0.5F);
        });
        // 上游默认清单引用此名称，但没有对应实现。保留识别，避免给所有皮肤强加摇头。
        reg("touhou_little_maid:animation/maid/default/head/music_shake.js", c -> {});
        reg("touhou_little_maid:animation/maid/default/leg/default.js", c -> {
            boolean isFarm = "farm".equals(c.taskId) && c.swinging;
            float delta = (float) (Math.cos(c.limbSwing * 0.67) * 0.3 * c.amount);
            float farm = isFarm ? -0.3927F : 0.0F;
            c.pose("legLeft", Ctx.X, delta + farm, 1.0F);
            c.pose("legRight", Ctx.X, -delta + farm, 1.0F);
        });
        reg("touhou_little_maid:animation/maid/default/arm/default.js", c -> {
            double f1 = 1.0 - Math.pow(1.0 - c.swing, 4);
            double f2 = Math.sin(f1 * Math.PI);
            double f3 = Math.sin(c.swing * Math.PI) * -0.7 * 0.75;
            float cos = (float) (Math.cos(c.limbSwing * 0.67) * 0.7 * c.amount);
            float idle = (float) (Math.cos(c.age * 0.05) * 0.05);
            c.pose("armLeft", Ctx.X, -cos, 1.0F);
            c.rot("armLeft", Ctx.Z, idle);
            c.pose("armRight", Ctx.X, cos, 1.0F);
            c.rot("armRight", Ctx.Z, -idle);
            if (c.swing > 0.0F) {  // 上游 isSwingLeftHand：只给正在挥动的那只手追加挥击
                float hit = (float) (f2 * 1.2 + f3);
                float zHit = (float) (Math.sin(c.swing * Math.PI) * -0.4);
                if (c.swingingHand == EnumHand.OFF_HAND) {
                    c.addRot("armLeft", Ctx.X, -hit);
                    c.addRot("armLeft", Ctx.Z, zHit);
                } else {
                    c.addRot("armRight", Ctx.X, -hit);
                    c.addRot("armRight", Ctx.Z, zHit);
                }
            }
            c.useArms("armLeft", "armRight", -20 * DEG);
        });
        reg("touhou_little_maid:animation/maid/default/arm/swing.js", c -> {
            // backport.5 (build199 根因修复)：上游 MaidBaseAnimation.getArmSwing 用
            // swingingArms（仅远程/投掷任务置位）。旧代码误用 c.swinging（任意挥臂含
            // 近战），且本脚本排在 arm/default.js 之后用覆盖式 rot()，把近战挥砍整帧
            // 覆盖成"双手前伸持物"——手臂僵直、攻击动画丢失。改用 swingingArms 后
            // 近战回归 arm/default.js 的 swing 分支，投掷/射击保留双手前伸。
            if (!c.mainHandEmpty && c.swingingArms) {
                if (com.github.tartaricacid.touhoulittlemaid.compat.WizardryCompat.isWand(
                        c.maid.getHeldItemMainhand())) {
                    // NPC 单手法杖向前指（模型前方为 -Z）：只转右臂，避免双肩向后翻。
                    c.rot("armRight", Ctx.X, 75 * DEG);
                    c.rot("armRight", Ctx.Y, -8 * DEG);
                    return;
                }
                c.pose("armLeft", Ctx.X, -1.396F, 1.0F);
                c.pose("armLeft", Ctx.Y, 0.785F, 1.0F);
                c.pose("armRight", Ctx.X, -1.396F, 1.0F);
                c.pose("armRight", Ctx.Y, -0.174F, 1.0F);
            }
        });
        reg("touhou_little_maid:animation/maid/default/sit/default.js", c -> {
            // v146：坐/骑不再用 if 硬切。权重驱动后，站起的 4 tick 里
            // 腿从 -1.134 rad 连续回到走路摆动，不会"啪"地弹直。
            c.sittingPosture(c.sitWeight, c.rideWeight);
            // v147：内置模型没有 root 骨骼，按名字找必然落空 —— 改为整体下沉
            c.sinkAll(0.3F * c.sitLegWeight());
        });
        reg("touhou_little_maid:animation/maid/default/sit/no_leg.js", c -> {
            // 无腿模型：骑乘仍有腿部件，坐姿只动手臂
            c.ridingPosture(c.rideWeight);
            c.sittingArmsOnly(c.sitWeight);
        });
        reg("touhou_little_maid:animation/maid/default/sit/skirt_hidden.js", c ->
                c.pair("sittingHiddenSkirt", "_sittingHiddenSkirt", !(c.sitting || c.riding)));
        reg("touhou_little_maid:animation/maid/default/sit/skirt_rotation.js", c ->
                c.pose("sittingRotationSkirt", Ctx.X, -0.567F, c.sitLegWeight()));
        reg("touhou_little_maid:animation/maid/default/sit/skirt_rotation_swing.js", c -> {
            // 坐姿角度与待机摇摆按权重互补：w=1 全坐姿，w=0 全摇摆
            float w = c.sitLegWeight();
            c.pose("sittingRotationSwingSkirt", Ctx.X, -0.567F, w);
            c.rot("sittingRotationSwingSkirt", Ctx.Z,
                    (float) (Math.sin(c.age * 0.05) * 0.03 * (1.0F - w)));
        });
        reg("touhou_little_maid:animation/maid/default/status/backpack.js", c ->
                c.pair("backpackShow", "backpackHidden", c.hasBackpack));
        reg("touhou_little_maid:animation/maid/default/sleep/default.js", c ->
                c.pair("sleepHide", "sleepShow", !c.sleeping));
        reg("touhou_little_maid:animation/maid/default/wing/default.js", c -> {
            c.rot("wingLeft", Ctx.Y, (float) (-Math.cos(c.age * 0.3) * 0.2));
            c.rot("wingRight", Ctx.Y, (float) (Math.cos(c.age * 0.3) * 0.2));
            c.vis("wingLeft", !c.sleeping);
            c.vis("wingRight", !c.sleeping);
        });
        reg("touhou_little_maid:animation/maid/default/tail/default.js", c -> {
            c.rot("tail", Ctx.X, (float) (Math.sin(c.age * 0.2) * 0.05));
            c.rot("tail", Ctx.Z, (float) (Math.cos(c.age * 0.2) * 0.1));
            c.vis("tail", !c.sleeping);
        });
        reg("touhou_little_maid:animation/maid/default/head/ear_shake.js", c -> {
            float time = (c.age + Math.abs(c.randomNumber) % 10) % 40;
            if (time < Math.PI * 4) {
                float r = (float) (Math.abs(Math.sin(time * 0.25)) * 0.4);
                c.rot("earLeftShake", Ctx.Z, r);
                c.rot("earRightShake", Ctx.Z, -r);
            }
        });
        reg("touhou_little_maid:animation/maid/default/head/ear_beg_shake.js", c -> {
            float time = (c.age + Math.abs(c.randomNumber) % 10) % 40;
            if (c.begging && time < Math.PI * 4) {
                float r = (float) (Math.abs(Math.sin(time * 0.25)) * 0.4);
                c.rot("earLeftBegShake", Ctx.Z, r);
                c.rot("earRightBegShake", Ctx.Z, -r);
            }
        });
        reg("touhou_little_maid:animation/maid/default/head/hair_swing.js", c -> {
            float r = (float) (Math.sin(c.age * 0.05) * 0.04);
            c.rot("hairLeftSwing", Ctx.Z, r);
            c.rot("hairRightSwing", Ctx.Z, -r);
        });
        reg("touhou_little_maid:animation/maid/default/head/hair_ponytail_swing.js", c ->
                c.rot("hairPonytailSwing", Ctx.Z, (float) (Math.sin(c.age * 0.05) * 0.06)));

        // 上游 getMaidDefault()：把 15 条默认脚本组合成一个复合脚本。
        reg("touhou_little_maid:animation/maid.default.js", c -> {
            for (String key : DEFAULT_SCRIPTS) {
                Script s = REGISTRY.get(key);
                if (s != null) s.run(c);
            }
        });
    }

    private static void registerMaidExtra() {
        reg("touhou_little_maid:animation/maid/default/arm/extra.js", c -> {
            double f1 = 1.0 - Math.pow(1.0 - c.swing, 4);
            double f2 = Math.sin(f1 * Math.PI);
            double f3 = Math.sin(c.swing * Math.PI) * -0.7 * 0.75;
            float cos = (float) (Math.cos(c.limbSwing * 0.67) * 0.7 * c.amount);
            float idle = (float) (Math.cos(c.age * 0.05) * 0.05);
            c.pose("armLeftExtraA", Ctx.X, -cos, 1.0F);
            c.pose("armLeftExtraA", Ctx.Y, 0.0F, 1.0F);
            c.pose("armLeftExtraA", Ctx.Z, idle - 0.4F, 1.0F);
            c.pose("armRightExtraA", Ctx.X, cos, 1.0F);
            c.pose("armRightExtraA", Ctx.Y, 0.0F, 1.0F);
            c.pose("armRightExtraA", Ctx.Z, -idle + 0.4F, 1.0F);
            if (c.swing > 0.0F) {
                float hit = (float) (f2 * 1.2 + f3);
                if (c.swingingHand == EnumHand.OFF_HAND) {
                    c.addRot("armLeftExtraA", Ctx.X, -hit);
                    c.addRot("armLeftExtraA", Ctx.Z, (float) (Math.sin(c.swing * Math.PI) * -0.4));
                } else {
                    c.addRot("armRightExtraA", Ctx.X, -hit);
                    c.addRot("armRightExtraA", Ctx.Z, (float) (Math.sin(c.swing * Math.PI) * -0.4));
                }
            }
            c.useArms("armLeftExtraA", "armRightExtraA", -20 * DEG);
        });
        reg("touhou_little_maid:animation/maid/default/arm/vertical.js", c -> {
            c.mirrorRot("armLeftVertical", "armLeft");
            c.mirrorRot("armRightVertical", "armRight");
        });
        reg("touhou_little_maid:animation/maid/default/leg/vertical.js", c -> {
            c.mirrorRot("legLeftVertical", "legLeft");
            c.mirrorRot("legRightVertical", "legRight");
        });
        reg("touhou_little_maid:animation/maid/default/leg/extra.js", c -> {
            float delta = (float) (Math.cos(c.limbSwing * 0.67) * 0.3 * c.amount);
            c.pose("legLeftExtraA", Ctx.X, delta, 1.0F);
            c.pose("legLeftExtraA", Ctx.Y, 0.0F, 1.0F);
            c.pose("legLeftExtraA", Ctx.Z, 0.0F, 1.0F);
            c.pose("legRightExtraA", Ctx.X, -delta, 1.0F);
            c.pose("legRightExtraA", Ctx.Y, 0.0F, 1.0F);
            c.pose("legRightExtraA", Ctx.Z, 0.0F, 1.0F);
        });
        reg("touhou_little_maid:animation/maid/default/head/extra.js", c -> {
            c.pose("headExtraA", Ctx.X, c.headPitch * DEG, 1.0F);
            c.pose("headExtraA", Ctx.Y, c.headYaw * DEG, 1.0F);
            c.pose("headExtraB", Ctx.X, c.headPitch * DEG, 1.0F);
            c.pose("headExtraB", Ctx.Y, c.headYaw * DEG, 1.0F);
            c.pose("headExtraC", Ctx.X, c.headPitch * DEG, 1.0F);
            c.pose("headExtraC", Ctx.Y, c.headYaw * DEG, 1.0F);
        });
        reg("touhou_little_maid:animation/maid/default/head/hurt.js", c ->
                c.vis("hurtBlink", c.hurt));
        reg("touhou_little_maid:animation/maid/default/head/reverse_blink.js", c -> {
            boolean visible = !(55 < c.blinkRemainder() && c.blinkRemainder() < 60);
            c.vis("_bink", visible);
            c.vis("_blink", visible);
        });
        reg("touhou_little_maid:animation/maid/default/health/less_show.js", c -> {
            c.vis("healthLessQuarterShow", c.healthRatio <= 0.25);
            c.vis("healthLessHalfShow", c.healthRatio <= 0.5);
            c.vis("healthLessThreeQuartersShow", c.healthRatio <= 0.75);
        });
        reg("touhou_little_maid:animation/maid/default/health/more_show.js", c -> {
            c.vis("healthMoreQuarterShow", c.healthRatio > 0.25);
            c.vis("healthMoreHalfShow", c.healthRatio > 0.5);
            c.vis("healthMoreThreeQuartersShow", c.healthRatio > 0.75);
        });
        reg("touhou_little_maid:animation/maid/default/health/rotation.js", c ->
                c.rot("healthRotationX90", Ctx.X,
                        (float) (Math.PI / 4 - Math.PI / 2 * c.healthRatio)));
    }

    // =====================================================================
    // 上游 MaidArmorAnimation / MaidTaskAnimation
    // =====================================================================

    private static final String[] HELMET = {"helmet"};
    private static final String[] CHEST = {"chestPlate", "chestPlateLeft", "chestPlateMiddle", "chestPlateRight"};
    private static final String[] LEGS = {"leggings", "leggingsLeft", "leggingsMiddle", "leggingsRight"};
    private static final String[] BOOTS = {"bootsLeft", "bootsRight"};
    /**
     * 四个护甲部件组。必须声明在 {@link #HELMET} 等常量<b>之后</b> ——
     * 静态字段按文本顺序初始化，放前面会拿到 null 元素。
     */
    private static final String[][] ARMOR_GROUPS = {HELMET, CHEST, LEGS, BOOTS};

    private static void registerMaidArmor() {
        reg("touhou_little_maid:animation/maid/default/armor/default.js", c -> {
            boolean head = !c.equipEmpty(EntityEquipmentSlot.HEAD);
            boolean chest = !c.equipEmpty(EntityEquipmentSlot.CHEST);
            boolean legs = !c.equipEmpty(EntityEquipmentSlot.LEGS);
            boolean feet = !c.equipEmpty(EntityEquipmentSlot.FEET);
            c.armorParts("", "", head, chest, legs, feet);
        });
        reg("touhou_little_maid:animation/maid/default/armor/reverse.js", c -> {
            boolean head = c.equipEmpty(EntityEquipmentSlot.HEAD);
            boolean chest = c.equipEmpty(EntityEquipmentSlot.CHEST);
            boolean legs = c.equipEmpty(EntityEquipmentSlot.LEGS);
            boolean feet = c.equipEmpty(EntityEquipmentSlot.FEET);
            c.armorParts("_", "", head, chest, legs, feet);
        });
        reg("touhou_little_maid:animation/maid/default/armor/value/value_full.js", c ->
                c.armorSuffix("ValueFull", c.armorValue > 15));
        reg("touhou_little_maid:animation/maid/default/armor/value/value_high.js", c ->
                c.armorSuffix("ValueHigh", 10 < c.armorValue && c.armorValue <= 15));
        reg("touhou_little_maid:animation/maid/default/armor/value/value_low.js", c ->
                c.armorSuffix("ValueLow", 0 < c.armorValue && c.armorValue <= 5));
        reg("touhou_little_maid:animation/maid/default/armor/value/value_normal.js", c ->
                c.armorSuffix("ValueNormal", 5 < c.armorValue && c.armorValue <= 10));
        reg("touhou_little_maid:animation/maid/default/armor/weather/raining.js", c ->
                c.armorSuffix("WeatherRaining", c.raining));
        reg("touhou_little_maid:animation/maid/default/armor/weather/thundering.js", c ->
                c.armorSuffix("WeatherThundering", c.thundering));
    }

    private static void registerMaidTask() {
        task("attack", "attackHidden", "attackShow");
        task("danmaku_attack", "danmakuAttackHidden", "danmakuAttackShow");
        task("farm", "farmHidden", "farmShow");
        task("feed_animal", "feedAnimalHidden", "feedAnimalShow");
        task("idle", "idleHidden", "idleShow");
        task("milk", "milkHidden", "milkShow");
        task("shears", "shearsHidden", "shearsShow");
        task("sugar_cane", "sugarCaneHidden", "sugarCaneShow");
        task("cocoa", "cocoaHidden", "cocoaShow");
        task("extinguishing", "extinguishingHidden", "extinguishingShow");
        task("feed", "feedHidden", "feedShow");
        task("grass", "grassHidden", "grassShow");
        task("melon", "melonHidden", "melonShow");
        task("ranged_attack", "rangedAttackHidden", "rangedAttackShow");
        task("snow", "snowHidden", "snowShow");
        task("torch", "torchHidden", "torchShow");
    }

    private static void task(String id, String hidden, String show) {
        reg("touhou_little_maid:animation/maid/default/task/" + id + ".js",
                c -> c.pair(show, hidden, id.equals(c.taskId)));
    }

    // =====================================================================
    // 上游 EntityBaseAnimation
    // =====================================================================

    private static void registerEntityBase() {
        reg("touhou_little_maid:animation/base/float/default.js", c -> {
            float s = (float) (Math.sin(c.age * 0.1) * 0.05);
            float co = (float) (Math.cos(c.age * 0.1) * 0.05);
            c.offsetY("sinFloat", s);
            c.offsetY("cosFloat", co);
            c.offsetY("_sinFloat", -s);
            c.offsetY("_cosFloat", -co);
        });
        reg("touhou_little_maid:animation/base/dimension/default.js", c -> {
            c.pair("overWorldShow", "overWorldHidden", c.dimension == 0);
            c.pair("netherWorldShow", "netherWorldHidden", c.dimension == -1);
            c.pair("endWorldShow", "endWorldHidden", c.dimension == 1);
        });
        reg("touhou_little_maid:animation/base/time/day_night_hidden.js", c -> {
            long dayTime = c.gameTime % 24000;
            c.vis("dayShow", dayTime < 13000);
            c.vis("nightShow", dayTime >= 13000);
        });
        reg("touhou_little_maid:animation/base/time/game_rotation.js", c -> {
            long time = c.gameTime % 24000;
            double hour = Math.PI + ((time / 1000.0) % 12) * (Math.PI / 6);
            double min = ((time % 1000) / (50 / 3.0)) * (Math.PI / 30);
            for (String axis : new String[]{"X", "Y", "Z"}) {
                c.rot("gameHourRotation" + axis, axis(axis), (float) hour);
                c.rot("gameMinuteRotation" + axis, axis(axis), (float) min);
            }
        });
        reg("touhou_little_maid:animation/base/time/system_rotation.js", c -> {
            java.time.LocalTime now = java.time.LocalTime.now();
            float hour = (float) (((now.getHour() + now.getMinute() / 60F) % 12) * (Math.PI / 6));
            float min = (float) ((now.getMinute() + now.getSecond() / 60F) * (Math.PI / 30));
            float sec = (float) (now.getSecond() * (Math.PI / 30));
            for (String axis : new String[]{"X", "Y", "Z"}) {
                c.rot("systemHourRotation" + axis, axis(axis), hour);
                c.rot("systemMinuteRotation" + axis, axis(axis), min);
                c.rot("systemSecondRotation" + axis, axis(axis), sec);
            }
        });
        reg("touhou_little_maid:animation/base/rotation/reciprocate.js", c -> {
            float angle = (float) (Math.cos(c.age * 0.3) * 0.2);
            c.rot("xReciprocate", Ctx.X, angle);
            c.rot("yReciprocate", Ctx.Y, angle);
            c.rot("zReciprocate", Ctx.Z, angle);
        });
        // 9 个 base/rotation/*：上游按 speed 与 axis 对 A~E 五个骨骼施加匀速旋转
        String[] axes = {"x", "y", "z"};
        String[] speeds = {"high", "normal", "low"};
        for (String ax : axes) {
            for (String sp : speeds) {
                final int axis = axis(ax.toUpperCase(java.util.Locale.ROOT));
                final float factor = "high".equals(sp) ? 4.0F : "low".equals(sp) ? 0.25F : 1.0F;
                final String label = upperFirst(ax);
                final String speedLabel = upperFirst(sp);
                reg("touhou_little_maid:animation/base/rotation/" + ax + "_" + sp + "_speed.js", c -> {
                    float angle = (c.age * factor) % 360 * DEG;
                    for (char suffix = 'A'; suffix <= 'E'; suffix++) {
                        c.rot(ax + "Rotation" + speedLabel + suffix, axis, angle);
                    }
                    // 兼容上游命名（部分模型用 label 前缀），不存在时自动跳过
                    for (char suffix = 'A'; suffix <= 'E'; suffix++) {
                        c.rot(label + "Rotation" + speedLabel + suffix, axis, angle);
                    }
                });
            }
        }
        reg("touhou_little_maid:animation/base/random/select.js", c -> {
            List<AnimBone> found = new ArrayList<>();
            for (int i = 1; i <= 5; i++) {
                AnimBone b = c.bone("randomSelect" + i);
                if (b != null) found.add(b);
            }
            if (found.isEmpty()) return;
            int index = Math.abs(c.randomNumber) % found.size();
            for (int i = 0; i < found.size(); i++) found.get(i).hidden(i != index);
        });
    }

    private static int axis(String name) {
        return switch (name) {
            case "X" -> Ctx.X;
            case "Y" -> Ctx.Y;
            default -> Ctx.Z;
        };
    }

    private static String upperFirst(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // =====================================================================
    // 上游 FestivalAnimation（1.12.2 无 ICU 农历，用公历窗口近似）
    // =====================================================================

    private static void registerFestival() {
        // 这些 key 在 234 个内置模型里没有被引用，注册它们是为了脚本表完整；
        // 上游用 ChineseCalendar（ICU），这里退化为公历近似窗口并注明。
        festival("new_year", c -> c.monthDay(1, 1));
        festival("christmas", c -> c.month() == 12 && (c.day() == 24 || c.day() == 25));
        festival("spring_festival", c -> (c.month() == 1 && c.day() >= 20)
                || (c.month() == 2 && c.day() <= 10));
        festival("duanwu", c -> c.month() == 6 && c.day() <= 10);
        festival("mid_autumn", c -> (c.month() == 9 && c.day() >= 20)
                || (c.month() == 10 && c.day() <= 5));
    }

    private interface FestivalCheck { boolean test(Ctx c); }

    private static void festival(String name, FestivalCheck check) {
        reg("touhou_little_maid:animation/base/festival/" + name + ".js", c -> {
            boolean active = check.test(c);
            String camel = switch (name) {
                case "new_year" -> "newYear";
                case "spring_festival" -> "springFestival";
                case "mid_autumn" -> "midAutumn";
                default -> name;
            };
            c.pair(camel + "Show", camel + "Hidden", active);
        });
    }

    // =====================================================================
    // 上游 SpecialAnimation / ChairBaseAnimation / PlayerMaidAnimation
    // =====================================================================

    private static void registerSpecial() {
        reg("touhou_little_maid:animation/special/hecatia_dimension.js", c -> {
            // 上游按维度在三套部件间切换：OVERWORLD=earth, NETHER=moon, 其它=other
            boolean earth = c.dimension == 0, moon = c.dimension == -1, other = !earth && !moon;
            c.vis("earthHair", earth); c.vis("logoEarth", earth); c.vis("earthTop", earth);
            // build217：上游 SpecialAnimation 真值表里 earthSideRight 三维恒为 false；
            // 旧代码用 moon 会在 NETHER 维多显示一块部件（真值表核对见 build199）。
            c.vis("earthSideLeft", !earth); c.vis("earthSideRight", false);
            c.vis("moonHair", moon); c.vis("logoMoon", moon); c.vis("moonTop", moon);
            c.vis("moonSideRight", !moon); c.vis("moonSideLeft", false);
            c.vis("otherHair", other); c.vis("logoOther", other); c.vis("otherTop", other);
            c.vis("otherSideLeft", earth); c.vis("otherSideRight", moon);
            if (!c.equipEmpty(EntityEquipmentSlot.HEAD)) {
                c.vis("earthTop", false); c.vis("moonTop", false); c.vis("otherTop", false);
            }
        });
        reg("touhou_little_maid:animation/special/wakasagihime_sit.js", c ->
                c.sittingArmsOnly(c.sitWeight));
    }

    private static void registerChair() {
        reg("touhou_little_maid:animation/chair/passenger/hidden.js", c ->
                c.pair("passengerShow", "passengerHidden", c.riding));
        reg("touhou_little_maid:animation/chair/passenger/rotation.js", c -> {
            if (c.riding) c.rot("passengerRotationYaw", Ctx.Y, c.headYaw * DEG);
        });
    }

    private static void registerPlayerMaid() {
        reg("touhou_little_maid:animation/maid/player/arm/default.js", c -> {
            // build217：对齐上游 PlayerMaidAnimation.getPlayerArmDefault —— 除待机摆动外，
            // 还要有 attackTime 挥击（按左右手）与 isUsingItem 举臂（±80°）。旧实现只有
            // 摆动，用这套脚本的玩家女仆攻击/用物时手臂毫无反应（动画"有但不完善"）。
            double f1 = 1.0 - Math.pow(1.0 - c.swing, 4);
            double f2 = Math.sin(f1 * Math.PI);
            double f3 = Math.sin(c.swing * Math.PI) * -0.7 * 0.75;
            float cos = (float) (Math.cos(c.limbSwing * 0.67) * 0.7 * c.amount);
            float idle = (float) (Math.cos(c.age * 0.05) * 0.025);
            c.rot("armLeft", Ctx.X, -cos);
            c.rot("armLeft", Ctx.Z, idle - 0.05F);
            c.rot("armRight", Ctx.X, cos);
            c.rot("armRight", Ctx.Z, -idle + 0.05F);
            // 挥击：上游 attackTime>0 时按 swingingHand 给对应手臂叠加前挥。
            if (c.swing > 0.0F) {
                float hit = (float) (f2 * 1.2 + f3);
                float zHit = (float) (Math.sin(c.swing * Math.PI) * -0.4);
                if (c.swingingHand == EnumHand.OFF_HAND) {
                    c.addRot("armLeft", Ctx.X, -hit);
                    c.addRot("armLeft", Ctx.Z, zHit);
                } else {
                    c.addRot("armRight", Ctx.X, -hit);
                    c.addRot("armRight", Ctx.Z, zHit);
                }
            }
            // 举臂：上游 isUsingItem 时按 useItemHand 把对应手臂抬到 ±80°。
            c.useArms("armLeft", "armRight", 20 * DEG);
        });
        reg("touhou_little_maid:animation/maid/player/sit/default.js", c -> {
            c.sittingPosture(c.sitWeight, c.rideWeight);
            // v147：内置模型没有 root 骨骼，按名字找必然落空 —— 改为整体下沉
            c.sinkAll(0.3F * c.sitLegWeight());
        });
    }

    // =====================================================================
    // 资源包自带的 2 个自定义 .js（authors_and_credits）
    // =====================================================================

    private static void registerCustomPack() {
        reg("authors_and_credits:animation/arm.js", c -> {
            // 上游 arm.js：手臂待机 + 挥击；isHoldTrolley / isHoldVehicle 在
            // 1.12.2 无对应状态，退化为通用挥臂分支。
            double f1 = 1.0 - Math.pow(1.0 - c.swing, 4);
            double f2 = Math.sin(f1 * Math.PI);
            double f3 = Math.sin(c.swing * Math.PI) * -0.7 * 0.75;
            c.rot("armLeft", Ctx.X, 0.0F);
            c.rot("armLeft", Ctx.Y, 0.0F);
            c.rot("armLeft", Ctx.Z, (float) (Math.cos(c.age * 0.05) * 0.05 - 0.4));
            c.rot("armRight", Ctx.X, 0.0F);
            c.rot("armRight", Ctx.Y, 0.0F);
            c.rot("armRight", Ctx.Z, (float) (-Math.cos(c.age * 0.05) * 0.05 + 0.4));
            if (c.swing > 0.0F) {
                float hit = (float) (f2 * 1.2 + f3);
                if (c.swingingHand == EnumHand.OFF_HAND) {
                    c.addRot("armLeft", Ctx.X, -hit);
                    c.addRot("armLeft", Ctx.Z, (float) (Math.sin(c.swing * Math.PI) * -0.4));
                } else {
                    c.addRot("armRight", Ctx.X, -hit);
                    c.addRot("armRight", Ctx.Z, (float) (Math.sin(c.swing * Math.PI) * -0.4));
                }
            }
        });
        reg("authors_and_credits:animation/float.js", c -> {
            // 上游 float.js 用 GlWrapper.translate 做整体上下浮动；1.12.2 侧
            // 没有脚本级 GL 钩子，等价近似为给 floatLeg 与顶层骨骼加位移。
            float lift = (float) (Math.atan(c.amount) * 1.25);
            c.rot("floatLeg", Ctx.X, lift);
            c.rot("left", Ctx.Z, (float) (Math.atan(c.amount) * 0.75));
            c.rot("right", Ctx.Z, (float) (-Math.atan(c.amount) * 0.75));
            // v146：睡觉整体下沉 0.5 也是阶跃，按 sleepWeight 过渡
            float bob = Ctx.lerp((float) (0.1 * Math.sin(c.age * 0.075) - 0.1),
                    0.5F, c.sleepWeight);
            for (AnimBone root : c.roots) c.offsetY(root, bob);
        });
    }

    private static void reg(String key, Script script) {
        if (REGISTRY.put(key, script) != null) {
            throw new IllegalStateException("重复的动画脚本 key: " + key);
        }
    }

    @FunctionalInterface
    private interface Script { void run(Ctx c); }

    /** 一次渲染的上下文：状态快照 + 骨骼操作工具。 */
    private static final class Ctx {
        static final int X = 0, Y = 1, Z = 2;

        final Map<String, AnimBone> bones;
        final List<AnimBone> roots;
        final EntityMaid maid;

        final float partial, age, limbSwing, amount, swing, headPitch, headYaw;
        final boolean sleeping, sitting, riding, begging, hurt, hasBackpack, blinking;
        final boolean swinging, swingingArms, usingItem, mainHandEmpty;
        /**
         * 状态权重（v146）：布尔状态在 4 tick 内 0↔1 过渡，渲染时按
         * {@code partialTicks} 插值。姿态用权重乘角度，切换就不再"啪"地跳。
         */
        final float mainUse, offUse;
        final float sitWeight, rideWeight, begWeight, sleepWeight, useWeight, swimWeight;
        /**
         * build248：1.12.2 没有上游的 {@code state.isVisuallySwimming}，
         * 用「不在床上 / 不在坐骑上 / 主动横渡水路 / 在水中 / 未着地」等价实现。
         * 主动游泳由服务端 {@code MaidWater} 写入同步标志，浮水踩水不再误判为游泳。
         */
        final boolean visuallySwimming;
        /** 上游 {@code state.ticksUsingItem} 的 1.12.2 等价量（已蓄力 tick 数）。 */
        final int itemUseTicks;
        final EnumHand activeHand, swingingHand;
        final String taskId;
        final double healthRatio;
        final int armorValue, randomNumber, dimension;
        final boolean raining, thundering;
        final long gameTime;

        Ctx(Skeleton sk, EntityMaid maid, float partial, RenderFrame frame) {
            this.maid = maid;
            this.partial = partial;
            this.bones = sk.byName;
            this.roots = sk.roots;
            this.sleeping = maid.isInBed();
            this.sitting = maid.isSitting() || "REST".equals(maid.getRenderPose());
            this.riding = maid.isRiding();
            this.begging = maid.isBegging();
            this.sitWeight = maid.animSitWeight(partial);
            this.rideWeight = maid.animRideWeight(partial);
            this.begWeight = maid.animBegWeight(partial);
            this.sleepWeight = maid.animSleepWeight(partial);
            this.mainUse = maid.animMainUseWeight(partial);
            this.offUse = maid.animOffUseWeight(partial);
            this.useWeight = maid.animUseWeight(partial);
            // 对齐 26.1 MaidSwimManager.updatePose：wantToSwim && !onGround 才游泳。
            this.visuallySwimming = !this.sleeping && !this.riding
                    && maid.isWaterSwimming() && maid.isInWater() && !maid.onGround;
            this.swimWeight = maid.animSwimWeight(partial);
            // 与 FfdRangedWeapons:215 同一套 1.12.2 已验证 API：
            // maxUseDuration - getItemInUseCount() = 已经使用的 tick 数。
            net.minecraft.item.ItemStack active = maid.getActiveItemStack();
            this.itemUseTicks = (maid.isHandActive() && active != null && !active.isEmpty())
                    ? active.getMaxItemUseDuration() - maid.getItemInUseCount() : 0;
            this.hurt = maid.hurtTime > 0;
            this.hasBackpack = maid.getBackpackLevel() > 0;
            this.randomNumber = maid.getEntityId();
            this.age = maid.ticksExisted + partial;
            this.blinking = BedrockPose.isBlinking(age, randomNumber, sleeping);
            this.limbSwing = frame != null ? frame.limbSwing : maid.limbSwing - maid.limbSwingAmount * (1.0F - partial);
            this.amount = frame != null ? frame.amount : Math.min(1.0F,
                    maid.prevLimbSwingAmount + (maid.limbSwingAmount - maid.prevLimbSwingAmount) * partial);
            this.swing = maid.getSwingProgress(partial);
            this.swinging = maid.isSwingInProgress;
            this.swingingHand = maid.swingingHand;
            this.usingItem = maid.isHandActive();
            this.activeHand = maid.getActiveHand();
            this.mainHandEmpty = maid.getHeldItemMainhand().isEmpty();
            this.taskId = maid.getTaskId();
            // backport.5 (build199 根因修复)：swingingArms 只在远程/投掷任务且正在挥臂时
            // 置位，近战挥砍一律 false。arm/swing.js 用它替代 c.swinging，避免近战
            // 动画被"双手前伸持物"覆盖导致手臂僵直（影响 170+ 默认脚本模型）。
            this.swingingArms = isRangedTask(this.taskId) && this.swinging;
            this.healthRatio = maid.getMaxHealth() <= 0 ? 1.0
                    : maid.getHealth() / maid.getMaxHealth();
            this.armorValue = maid.getTotalArmorValue();
            this.dimension = maid.world == null ? 0 : maid.world.provider.getDimension();
            this.raining = maid.world != null && maid.world.getWorldInfo().isRaining();
            this.thundering = maid.world != null && maid.world.getWorldInfo().isThundering();
            this.gameTime = maid.world == null ? 0L : maid.world.getWorldTime();

            if (frame != null) {
                this.headPitch = frame.headPitch;
                this.headYaw = clamp(wrapDegrees(frame.headYaw), 75.0F);
            } else {
                float pitch = maid.prevRotationPitch + (maid.rotationPitch - maid.prevRotationPitch) * partial;
                float head = interpolateAngle(maid.prevRotationYawHead, maid.rotationYawHead, partial);
                float body = interpolateAngle(maid.prevRenderYawOffset, maid.renderYawOffset, partial);
                this.headPitch = pitch;
                this.headYaw = clamp(wrapDegrees(head - body), 75.0F);
            }
        }

        AnimBone bone(String name) {
            if (name == null) return null;
            AnimBone exact = bones.get(name);
            if (exact != null) return exact;
            // build218：精确名不存在时按等价命名组回退（兼容第三方旧模型）。
            // 仅对已知核心骨骼回退，避免把两个不同骨骼误认成同一个。
            for (String[] group : BONE_ALIASES) {
                boolean inGroup = false;
                for (String alias : group) {
                    if (alias.equals(name)) { inGroup = true; break; }
                }
                if (!inGroup) continue;
                for (String alias : group) {
                    AnimBone found = bones.get(alias);
                    if (found != null) return found;
                }
            }
            // build252：别名组仍失败时，对四类核心骨骼做保守的模糊匹配。
            // 背景：下载包里常见 armRightArm / rightUpperArm / arm_R / handRight 等
            // 命名，精确名与别名组都命不中，arm/default.js 的 rot() 静默跳过 ——
            // 手臂（含攻击挥砍）永久静止，而 head/leg 因命名标准仍正常，正是
            // 「第三方包手臂完全不动、其他动画部分正常」的根因。
            // 只在能明确判定「同一部位 + 同一左右」时才回退，绝不跨左右、跨部位。
            // 护甲、附属关节、定位骨骼须精确匹配。leggingsLeft 不能复用 legLeft，
            // armLeftVertical 也不能指回 armLeft 并把主手臂的角度反向覆盖。
            if (!name.equals("armLeft") && !name.equals("armRight")
                    && !name.equals("legLeft") && !name.equals("legRight")) return null;
            String fz = fuzzyBone(name);
            if (fz != null) {
                // r47：HashMap 遍历顺序不确定，第三方包同时有多个 armRight* 时每帧可能选到
                // 不同骨骼。按名字排序后取第一个候选，保证离线/真机结果可复现。
                java.util.List<String> candidates = new java.util.ArrayList<>();
                for (String candidate : bones.keySet()) {
                    if (candidate != null && samePartAndSide(name, candidate)) {
                        candidates.add(candidate);
                    }
                }
                if (!candidates.isEmpty()) {
                    java.util.Collections.sort(candidates);
                    return bones.get(candidates.get(0));
                }
            }
            return null;
        }

        /** name 是否属于需要模糊兜底的四类骨骼。 */
        private static String fuzzyBone(String name) {
            String n = name.toLowerCase(java.util.Locale.ROOT);
            if (n.contains("arm") || n.contains("hand")) return "arm";
            if (n.contains("leg") || n.contains("foot")) return "leg";
            return null;
        }

        /**
         * 保守判定 a、b 是否同一部位同一侧：两侧都必须含部位词根（arm/hand 或
         * leg/foot）且左右标记一致（right/r 对 right/r，left/l 对 left/l）。
         * 无法判定左右（既无 right 也无 left）时不回退，避免把装饰骨当成手臂。
         */
        private static boolean samePartAndSide(String a, String b) {
            String na = a.toLowerCase(java.util.Locale.ROOT);
            String nb = b.toLowerCase(java.util.Locale.ROOT);
            if (nb.contains("leggings") || nb.contains("positioning") || nb.contains("vertical")
                    || nb.contains("armor") || nb.contains("extra") || nb.startsWith("_")) return false;
            boolean armA = na.contains("arm") || na.contains("hand");
            boolean armB = nb.contains("arm") || nb.contains("hand");
            if (armA != armB) return false;
            boolean legA = na.contains("leg") || na.contains("foot");
            boolean legB = nb.contains("leg") || nb.contains("foot");
            if (legA != legB) return false;
            int sa = side(na), sb = side(nb);
            return sa != 0 && sa == sb;
        }

        /** +1 右，-1 左，0 无法判定。 */
        private static int side(String n) {
            if (n.contains("right") || n.endsWith("r") || n.contains("_r") || n.contains("r_")) return 1;
            if (n.contains("left") || n.endsWith("l") || n.contains("_l") || n.contains("l_")) return -1;
            return 0;
        }

        /** 骨骼初始变换；captureInitial 没覆盖到时现场取值兜底。 */
        private float[] init(AnimBone b) {
            return b.initialTransform();
        }

        /** 上游直接赋角，过渡时从本帧已求得的值平滑插值。 */
        void pose(String name, int axis, float target, float weight) {
            AnimBone b = bone(name);
            if (b != null && weight > 0) setAxis(b, axis, lerp(getAxis(b, axis), target, weight));
        }

        /** 上游显式叠加 getInitRotX/Y/Z 的旋转。 */
        void rot(String name, int axis, float delta) {
            rotBone(bone(name), axis, delta);
        }

        /** build248：直接对 AnimBone 写「初始 + 增量」，供 __root__ 整体变换使用。 */
        void rotBone(AnimBone b, int axis, float delta) {
            if (b == null) return;
            float[] in = init(b);
            switch (axis) {
                case X -> b.rotX(in[0] + delta);
                case Y -> b.rotY(in[1] + delta);
                default -> b.rotZ(in[2] + delta);
            }
        }

        /** 在当前值上继续叠加（上游 armDefault 里 xRot = xRot - hit 的写法）。 */
        void addRot(String name, int axis, float delta) {
            AnimBone b = bone(name);
            if (b == null) return;
            switch (axis) {
                case X -> b.rotX(b.rotX() + delta);
                case Y -> b.rotY(b.rotY() + delta);
                default -> b.rotZ(b.rotZ() + delta);
            }
        }

        /** 上游 getArmVertical / getLegVertical：镜像骨骼取反。 */
        void mirrorRot(String mirror, String source) {
            AnimBone m = bone(mirror), s = bone(source);
            if (m == null || s == null) return;
            m.rotX(-s.rotX());
            m.rotZ(-s.rotZ());
        }

        void vis(String name, boolean visible) {
            AnimBone b = bone(name);
            if (b != null) b.hidden(!visible);
        }

        /** show/hidden 成对显隐。 */
        void pair(String show, String hidden, boolean showWhen) {
            vis(show, showWhen);
            vis(hidden, !showWhen);
        }

        void offsetY(String name, float delta) { offsetY(bone(name), delta); }
        void offsetX(String name, float delta) { offsetX(bone(name), delta); }
        void offsetX(AnimBone b, float delta) {
            if (b != null) b.posX(init(b)[3] + delta * OFFSET_TO_PX);
        }
        /** build248：上游 SwimAnimation 的 root.offsetZ 也需要格 → 像素换算。 */
        void offsetZ(String name, float delta) { offsetZ(bone(name), delta); }
        void offsetZ(AnimBone b, float delta) {
            if (b != null) b.posZ(init(b)[5] + delta * OFFSET_TO_PX);
        }

        /** 坐姿用虚拟根，跟随装备一起下沉。旧适配器没有虚拟根才遍历顶层。 */
        void sinkAll(float dy) {
            if (dy == 0.0F) return;
            AnimBone root = bone("__root__");
            if (root != null) offsetY(root, dy);
            else for (AnimBone b : this.roots) offsetY(b, dy);
        }

        void offsetY(AnimBone b, float delta) {
            // build239：delta 是「格」，posY 是像素，必须 ×16；可被
            // TLM_NATIVE_ANIM_OFFSET_SCALE 覆盖做 A/B（详见类顶部 OFFSET_TO_PX）。
            if (b != null) b.posY(init(b)[4] + delta * OFFSET_TO_PX);
        }

        boolean equipEmpty(EntityEquipmentSlot slot) {
            return maid.getItemStackFromSlot(slot).isEmpty();
        }

        void armorParts(String prefix, String suffix,
                        boolean helmet, boolean chest, boolean legs, boolean boots) {
            armorGroup(prefix, suffix, helmet, HELMET);
            armorGroup(prefix, suffix, chest, CHEST);
            armorGroup(prefix, suffix, legs, LEGS);
            armorGroup(prefix, suffix, boots, BOOTS);
        }

        void armorSuffix(String suffix, boolean visible) {
            armorGroup("", suffix, visible, HELMET);
            armorGroup("", suffix, visible, CHEST);
            armorGroup("", suffix, visible, LEGS);
            armorGroup("", suffix, visible, BOOTS);
        }

        private void armorGroup(String prefix, String suffix, boolean visible, String[] parts) {
            for (String p : parts) vis(prefix + p + suffix, visible);
        }

        /**
         * 按权重把骨骼朝「初始 + delta」插值。
         *
         * <p>为什么要混合而不是直接覆盖：坐/骑脚本排在走路摆动之后，
         * 直接 {@link #rot} 会把这一帧的摆腿整个抹掉，过渡期看起来是
         * "腿先僵住再慢慢收"。这里读当前值做 lerp，权重 0.4 就是
         * 六成摆腿 + 四成坐姿，跟得上身体的动。
         */
        void rotBlend(String name, int axis, float delta, float weight) {
            if (weight <= 0.0F) return;
            AnimBone b = bone(name);
            if (b == null) return;
            float target = init(b)[axis] + delta;
            setAxis(b, axis, lerp(getAxis(b, axis), target, weight));
        }

        // 默认手臂、附加手臂和玩家骨架共用，保留各自的主手偏航约定。
        void useArms(String left, String right, float rightYaw) {
            rotBlend(left, X, -80 * DEG, offUse);
            rotBlend(left, Y, 25 * DEG, offUse);
            rotBlend(right, X, -80 * DEG, mainUse);
            rotBlend(right, Y, rightYaw, mainUse);
        }

        private static float getAxis(AnimBone b, int axis) {
            return switch (axis) {
                case X -> b.rotX();
                case Y -> b.rotY();
                default -> b.rotZ();
            };
        }

        private static void setAxis(AnimBone b, int axis, float v) {
            switch (axis) {
                case X -> b.rotX(v);
                case Y -> b.rotY(v);
                default -> b.rotZ(v);
            }
        }

        /** 0..1 线性插值（夹紧，防权重越界）。实现在 playbook，与实体侧共用一份。 */
        static float lerp(float from, float to, float w) {
            return com.github.tartaricacid.touhoulittlemaid.playbook.AnimWeights.lerp(from, to, w);
        }

        /** 坐/骑的腿权重：两者腿角相同，取较大者避免叠加成两倍。 */
        float sitLegWeight() {
            return com.github.tartaricacid.touhoulittlemaid.playbook.AnimWeights
                    .max(this.sitWeight, this.rideWeight);
        }

        void ridingPosture(float weight) {
            pose("legLeft", X, -1.134F, weight);
            pose("legLeft", Z, -0.262F, weight);
            pose("legRight", X, -1.134F, weight);
            pose("legRight", Z, 0.262F, weight);
        }

        void sittingArmsOnly(float weight) {
            pose("armLeft", X, -0.798F, weight);
            pose("armLeft", Z, 0.274F, weight);
            pose("armRight", X, -0.798F, weight);
            pose("armRight", Z, -0.274F, weight);
        }

        /** 坐姿总成：腿按 sit/ride 较大权重，手臂只跟 sit（骑乘时手要握缰）。 */
        void sittingPosture(float sit, float ride) {
            ridingPosture(Math.max(sit, ride));
            sittingArmsOnly(sit);
        }

        float blinkRemainder() { return (age + Math.abs(randomNumber) % 10) % 60; }

        /** 远程/投掷任务 id —— 对齐上游会置位 swingingArms 的那一类 AI 任务。 */
        static boolean isRangedTask(String id) {
            return "ranged_attack".equals(id) || "crossbow_attack".equals(id)
                    || "danmaku_attack".equals(id) || "trident_attack".equals(id);
        }

        int month() { return java.time.LocalDate.now().getMonthValue(); }
        int day() { return java.time.LocalDate.now().getDayOfMonth(); }
        boolean monthDay(int m, int d) { return month() == m && day() == d; }

        private static float interpolateAngle(float prev, float current, float partial) {
            return prev + wrapDegrees(current - prev) * partial;
        }

        private static float wrapDegrees(float angle) {
            angle = angle % 360.0F;
            if (angle >= 180.0F) angle -= 360.0F;
            if (angle < -180.0F) angle += 360.0F;
            return angle;
        }

        private static float clamp(float v, float limit) {
            return Math.max(-limit, Math.min(limit, v));
        }
    }
}
