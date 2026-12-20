package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityFairy;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.MathHelper;
import software.bernie.geckolib3.core.event.predicate.AnimationEvent;
import software.bernie.geckolib3.geo.raw.pojo.Converter;
import software.bernie.geckolib3.geo.raw.pojo.RawGeoModel;
import software.bernie.geckolib3.geo.raw.tree.RawGeometryTree;
import software.bernie.geckolib3.geo.render.GeoBuilder;
import software.bernie.geckolib3.geo.render.built.GeoBone;
import software.bernie.geckolib3.geo.render.built.GeoModel;
import software.bernie.geckolib3.model.AnimatedGeoModel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * <b>妖精的 Bedrock 模型提供者</b>（build 153）。
 *
 * <p>上游 26.1 的妖精用 {@code SimpleBedrockEntityModel} + 三个内嵌模型
 * （{@code maid_fairy} / {@code new_maid_fairy} / {@code baby_maid_fairy}），
 * 动画不是 GeckoLib 动画文件，而是模型类里的一段 <b>cos 程序化摆动</b>
 * （{@code EntityFairyModel#setupAnim}）。这里把那段公式原样搬到 1.12.2 的
 * {@link GeoBone} 上，行为与上游逐项对齐。
 *
 * <h2>三个必须自己处理的坑</h2>
 *
 * <p><b>1. 模型加载必须绕开 SauriaLib 的默认实现。</b>
 * {@code GeoModelProvider#getModel} 只查 {@code GeckoLibCache}，那张表由
 * GeckoLib 启动时扫 {@code assets/<ns>/geo/**} 填充，<b>不扫
 * {@code models/bedrock/}</b>。妖精模型正好在后者，走默认实现必抛
 * {@code GeoModelException}。这里照 {@link MaidGeoModel} 的做法自己走
 * {@code Converter → RawGeometryTree → GeoBuilder}（也就是 SauriaLib 解析
 * 磁盘 geo 的同一条链路，只是不经过它的缓存表）。
 *
 * <p><b>2. 旋转必须写「初始值 + 增量」。</b>上游 {@code BedrockPart.xRot}
 * 是动画增量，渲染时与 JSON 里的 {@code rotation} 相加；而
 * {@link GeoBone#setRotationX} 写的是<b>绝对值</b>。若直接覆盖，
 * 那些自带初始旋转的部件（裙摆、翅膀）会被拉回 0。模型首次解析时记下
 * 每根骨骼的初始弧度，之后每次摆动都写 {@code init + delta}。
 *
 * <p><b>3. 三个模型的骨骼名不统一。</b>{@code new_maid_fairy} 用的是
 * {@code left_arm/right_arm/left_leg/right_leg}，另外两个用
 * {@code armLeft/armRight/legLeft/legRight}。上游
 * {@code SimpleBedrockModel#getPart} 找不到时返回一个空的 {@code EMPTY} 对象，
 * 所以上游新模型的<b>手臂和腿其实一直没摆动过</b>（静默失效，不报错）。
 * 这里做名称回退，让三个模型都真的会动。
 */
public final class FairyGeoModel extends AnimatedGeoModel<EntityFairy> {

    private static final String NS = TouhouLittleMaid.MOD_ID;

    private static final ResourceLocation GEO_ADULT = rl("models/bedrock/entity/new_maid_fairy.json");
    private static final ResourceLocation GEO_BABY = rl("models/bedrock/entity/baby_maid_fairy.json");
    /**
     * 空动画文件。妖精没有 GeckoLib 动画，但
     * {@code AnimatedGeoModel#getAnimation} 会对返回值直接解引用，
     * 返回 {@code null} 在「有人后来加了控制器」时会 NPE。给一个真实存在的
     * 空文件，语义也明确：程序化摆动，不是动画文件。
     */
    private static final ResourceLocation ANIM = rl("animations/entity/fairy.json");

    private static final float DEG = 0.017453292F;

    /** 18 档发色的贴图路径，按目录预建，避免每帧 new ResourceLocation。 */
    private static final ResourceLocation[] TEX_ADULT = buildTextures("textures/bedrock/entity/new_maid_fairy/");
    private static final ResourceLocation[] TEX_BABY = buildTextures("textures/bedrock/entity/baby_maid_fairy/");
    private static final ResourceLocation TEX_RICK_ADULT =
            rl("textures/bedrock/entity/new_maid_fairy/maid_fairy_rick.png");
    private static final ResourceLocation TEX_RICK_BABY =
            rl("textures/bedrock/entity/baby_maid_fairy/maid_fairy_rick.png");

    /** 解析结果 + 骨骼索引 + 初始旋转，一次建好反复用。 */
    private record Entry(GeoModel model, Map<String, GeoBone> bones, Map<String, float[]> initRot) {
    }

    private static final Map<String, Entry> CACHE = new ConcurrentHashMap<>();
    /** 解析失败只记一次日志，别每帧刷。 */
    private static final Set<String> BROKEN = ConcurrentHashMap.newKeySet();
    /** 姿态计算异常只记一次。 */
    private static final Set<String> POSE_FAILED = ConcurrentHashMap.newKeySet();
    /** build167 手臂诊断：每个模型只打印一次。 */
    private static final Set<String> ARM_DIAG = ConcurrentHashMap.newKeySet();

    @Override
    public ResourceLocation getModelLocation(EntityFairy fairy) {
        return fairy.isBaby() ? GEO_BABY : GEO_ADULT;
    }

    @Override
    public ResourceLocation getAnimationFileLocation(EntityFairy fairy) {
        return ANIM;
    }

    @Override
    public ResourceLocation getTextureLocation(EntityFairy fairy) {
        boolean baby = fairy.isBaby();
        if (fairy.isRick()) {
            return baby ? TEX_RICK_BABY : TEX_RICK_ADULT;
        }
        int idx = fairy.getFairyType();
        ResourceLocation[] table = baby ? TEX_BABY : TEX_ADULT;
        if (idx < 0 || idx >= table.length) idx = 0;
        return table[idx];
    }

    /**
     * 覆写原因见类注释第 1 条：SauriaLib 的默认实现只认 {@code geo/} 目录。
     * 失败返回 {@code null}，由 {@link GeoRenderFairy} 回退到精灵渲染。
     */
    @Override
    public GeoModel getModel(ResourceLocation location) {
        if (location == null) return null;
        Entry cached = CACHE.get(location.toString());
        if (cached != null) return cached.model();

        String json = readResourceText(location);
        if (json == null) {
            if (BROKEN.add(location.toString())) {
                TouhouLittleMaid.LOGGER.warn("[TLM/fairy] 找不到几何资源 {}，妖精回退精灵渲染", location);
            }
            return null;
        }
        try {
            RawGeoModel raw = Converter.fromJsonString(json);
            RawGeometryTree tree = RawGeometryTree.parseHierarchy(raw, location);
            GeoModel model = new GeoBuilder().constructGeoModel(tree);
            Entry entry = index(model);
            CACHE.put(location.toString(), entry);
            return model;
        } catch (Exception e) {
            if (BROKEN.add(location.toString())) {
                TouhouLittleMaid.LOGGER.warn("[TLM/fairy] 几何解析失败 {}，妖精回退精灵渲染: {}",
                        location, e.toString());
            }
            return null;
        }
    }

    /**
     * 程序化摆动 —— 逐项对应上游 {@code EntityFairyModel#setupAnim}。
     *
     * <p>不依赖 GeckoLib 的 AnimationController：妖精没有动画文件，所有姿态
     * 都在这一个方法里按累加公式算出来。默认实现仍调用 {@code super}，让
     * SauriaLib 保留它自己的复位/状态机语义；随后我们按「初始值 + 增量」
     * 写绝对值，因此即便复位没发生也不会逐帧累积。
     */
    @Override
    public void setLivingAnimations(EntityFairy fairy, Integer uniqueID, AnimationEvent<?> event) {
        try {
            super.setLivingAnimations(fairy, uniqueID, event);
        } catch (Throwable ignored) {
            // 没有注册控制器时某些分支会抛，但不影响下面的绝对赋值
        }
        try {
            // 必须先走 getModel：它负责解析并建索引；直接读 CACHE 在「本帧
            // render 还没请求过模型」时会是 null，摆动就静默失效了。
            ResourceLocation loc = getModelLocation(fairy);
            GeoModel model = getModel(loc);
            if (model == null) return;
            Entry e = CACHE.get(loc.toString());
            if (e == null) return;

            float partial = event == null ? 0.0F : event.getPartialTick();
            float age = fairy.ticksExisted + partial;
            float limb = event == null ? fairy.limbSwing : event.getLimbSwing();
            float amount = event == null ? fairy.limbSwingAmount : event.getLimbSwingAmount();
            applyPose(e, fairy, age, limb, amount);
        } catch (Throwable t) {
            if (POSE_FAILED.add(getModelLocation(fairy).toString())) {
                TouhouLittleMaid.LOGGER.warn("[TLM/fairy] 姿态计算失败，模型退化为静态: {}", t.toString());
            }
        }
    }

    private static void applyPose(Entry e, EntityFairy fairy, float age, float limb, float amount) {
        boolean ground = fairy.onGround;

        // --- 头：俯仰 + 相对偏航（上游 state.xRot / state.yRot） ---
        float headPitch = fairy.rotationPitch * DEG;
        // 悬空时整体前倾 8°（上游 setupRotations 的 Axis.XN + setupAnim 的 head.xRot -= 8°）
        if (!ground) headPitch -= 8.0F * DEG;
        float netHeadYaw = MathHelper.wrapDegrees(fairy.rotationYawHead - fairy.renderYawOffset) * DEG;
        setRot(e, 0, headPitch, "head");
        setRot(e, 1, netHeadYaw, "head");

        // --- 手臂 Z 轴：常驻微摆 + 抬起（上游 armLeft/armRight.zRot） ---
        // 骨骼名三种写法：new_maid_fairy 用 left_arm/right_arm，另两个用 armLeft/armRight，
        // 第三方包还可能是 LeftArm/leftArm。逐个回退，找不到就跳过（不影响其它骨骼）。
        float armSway = MathHelper.cos(age * 0.05F) * 0.05F;
        setRot(e, 2, armSway - 0.4F, ARM_LEFT);
        setRot(e, 2, -armSway + 0.4F, ARM_RIGHT);

        if (ground) {
            // 落地状态：走路摆臂摆腿 + 翅膀小幅扇动
            float walk = MathHelper.cos(limb * 0.67F);
            setRot(e, 0, walk * 0.3F * amount, "legLeft", "left_leg");
            setRot(e, 0, -walk * 0.3F * amount, "legRight", "right_leg");
            setRot(e, 0, -walk * 0.7F * amount, ARM_LEFT);
            setRot(e, 0, walk * 0.7F * amount, ARM_RIGHT);
            setRot(e, 1, -MathHelper.cos(age * 0.3F) * 0.2F + 1.0F, "wingLeft");
            setRot(e, 1, MathHelper.cos(age * 0.3F) * 0.2F - 1.0F, "wingRight");
        } else {
            // 悬停状态：腿并拢、手臂略后张、翅膀大幅扇动
            setRot(e, 0, 0.0F, "legLeft", "left_leg");
            setRot(e, 0, 0.0F, "legRight", "right_leg");
            setRot(e, 0, -0.17453292F, ARM_LEFT);
            setRot(e, 0, -0.17453292F, ARM_RIGHT);
            setRot(e, 1, -MathHelper.cos(age * 0.5F) * 0.4F + 1.2F, "wingLeft");
            setRot(e, 1, MathHelper.cos(age * 0.5F) * 0.4F - 1.2F, "wingRight");
        }

        // --- 手臂可见性兜底 ---
        // 妖精没有任何「应该藏起手臂」的玩法（不穿护甲、不持物、没有护甲脚本），
        // 所以手臂骨骼必须始终可见。上游三个模型的 arm 骨骼默认可见；这里显式
        // 打开一次，防止「别的流程把 isHidden 留在 true」导致整条手臂不画 ——
        // 玩家看到的就是「妖精没有手臂」。只在本来隐藏时才写，正常帧零开销。
        ensureVisible(e, ARM_LEFT);
        ensureVisible(e, ARM_RIGHT);

        // build167 一次性诊断：每个模型首次摆动时打印手臂真实状态，
        // 用于确认真机「妖精没手」是骨骼状态问题还是贴图/渲染层问题。
        String diagModel = fairy.isBaby() ? "baby" : "adult";
        if (ARM_DIAG.add(diagModel)) {
            for (String name : new String[]{"armLeft", "left_arm", "armRight", "right_arm"}) {
                GeoBone b = e.bones().get(name);
                if (b != null) {
                    int cubes = b.childCubes == null ? 0 : b.childCubes.size();
                    TouhouLittleMaid.LOGGER.info(
                            "[TLM/diag] fairy arm model={} bone={} cubes={} hidden={} cubesHidden={} alpha={}",
                            diagModel, name, cubes, b.isHidden(), b.cubesAreHidden(), b.getAlpha());
                }
            }
        }

        // --- 眨眼：每 60 tick 闭眼 5 tick（上游 blink.visible） ---
        GeoBone blink = e.bones().get("blink");
        if (blink != null) {
            float rem = age % 60.0F;
            blink.setHidden(!(rem > 55.0F && rem < 60.0F));
        }
    }

    /** 手臂骨骼候选名（左）。三种内置模型 + 第三方包常见写法。 */
    private static final String[] ARM_LEFT =
            {"armLeft", "left_arm", "LeftArm", "leftArm", "arm_left"};
    /** 手臂骨骼候选名（右）。 */
    private static final String[] ARM_RIGHT =
            {"armRight", "right_arm", "RightArm", "rightArm", "arm_right"};

    /**
     * 找到第一根存在的候选骨骼并彻底打开显隐（找不到就什么都不做）。
     *
     * <p>build167：此前只复位 {@code isHidden}，但 SauriaLib 的渲染循环
     * （{@code IGeoRenderer.renderRecursively}）用三个独立条件决定是否画 cube：
     * {@code boneAlpha = alpha * bone.getAlpha() > 0}、
     * {@code !bone.isHidden()}、且 cube 未被 {@code setCubesHidden(true)}。
     * 任一项残留都会让手臂「有几何体却画不出来」——玩家看到的就是没手。
     * 上游程序化摆动只写旋转，但皮肤包/第三方动画可能改过 alpha 或 cubesHidden，
     * 妖精没有护甲脚本兜底，这里一次性把三项都复位到「可见」。
     */
    private static void ensureVisible(Entry e, String[] names) {
        for (String name : names) {
            GeoBone bone = e.bones().get(name);
            if (bone != null) {
                if (bone.isHidden()) bone.setHidden(false);
                if (bone.cubesAreHidden()) bone.setCubesHidden(false);
                if (bone.getAlpha() <= 0.0F) bone.setAlpha(1.0F);
                return;
            }
        }
    }

    /**
     * 写骨骼旋转。{@code axis}: 0=X, 1=Y, 2=Z。
     *
     * <p><b>换算规则：Bedrock 增量在 X/Y 取反，Z 不取反</b> —— 依据是
     * SauriaLib 自己的 {@code GeoBuilder#constructBone} 原文：
     * <pre>
     *   rotation.x *= -1.0F;
     *   rotation.y *= -1.0F;
     *   // Z 原样，不取反
     *   geoBone.rotationPointX = -pivot.getX();
     *   geoBone.rotationPointY = pivot.getY();
     *   geoBone.rotationPointZ = pivot.getZ();
     * </pre>
     * 也就是说骨骼空间的旋转是 {@code (-x, -y, z)}。上游 {@code BedrockPart.xRot}
     * 这类增量是在 <b>JSON/Bedrock 空间</b>累加的，写进骨骼前必须做同一换算：
     * {@code v = base + (-Δ)} 对 X/Y，{@code v = base + Δ} 对 Z。
     *
     * <p><b>初始值 base 绝不能参与取反。</b>它已经是从 {@link GeoBone} 读出的
     * 骨骼空间值（即已换算过）。旧实现写成 {@code v = -(base + delta)}，
     * 在 base≠0 的骨骼（裙摆、翅膀）上会把初始姿态整个翻掉。
     *
     * <p><b>为什么旧实现会让手臂"消失"：</b>旧代码把 Z 也取反，而手臂正是 Z 轴。
     * 用 SauriaLib 真实 {@code MatrixStack} 复现渲染矩阵实测（模型空间，单位格）：
     * <pre>
     *   left_arm Z=+0.40 → X[-0.316, +0.047]   跨过中线，整条手臂插进躯干
     *   left_arm Z=-0.40 → X[-0.455, -0.092]   完全在体外，正常外张
     * </pre>
     * 上游 {@code armLeft.zRot = -0.4} 对应后者，旧代码却写成 +0.4，
     * 于是手臂被转进身体内部、被躯干几何遮挡 —— 玩家看到的就是"妖精没有手臂"。
     * 回归断言见 {@code tools/verify_fairy_arm_rotation.py}。
     *
     * <p>骨骼名依次尝试 {@code names}（三个内置模型的命名不统一：
     * {@code new_maid_fairy} 用 {@code left_arm}，另两个用 {@code armLeft}，
     * 第三方包还可能写成 {@code LeftArm}）。
     */
    private static void setRot(Entry e, int axis, float delta, String... names) {
        GeoBone bone = null;
        for (String name : names) {
            if (name == null) continue;
            bone = e.bones().get(name);
            if (bone != null) break;
        }
        if (bone == null) return;
        float[] init = e.initRot().get(bone.getName());
        float base = init == null ? 0.0F : init[axis];
        // GeoBuilder 只对 X/Y 取反；初始值 base 已是骨骼空间值，不再取反
        float d = (axis == 0 || axis == 1) ? -delta : delta;
        float v = base + d;
        switch (axis) {
            case 0 -> bone.setRotationX(v);
            case 1 -> bone.setRotationY(v);
            default -> bone.setRotationZ(v);
        }
    }

    /** 建骨骼索引并捕获初始旋转（弧度）。模型刚解析完，此时的值最干净。 */
    private static Entry index(GeoModel model) {
        Map<String, GeoBone> bones = new HashMap<>();
        List<GeoBone> stack = new ArrayList<>(model.topLevelBones == null
                ? List.of() : model.topLevelBones);
        while (!stack.isEmpty()) {
            GeoBone b = stack.remove(stack.size() - 1);
            if (b == null) continue;
            String name = b.getName();
            if (name != null && !bones.containsKey(name)) bones.put(name, b);
            if (b.childBones != null) stack.addAll(b.childBones);
        }
        Map<String, float[]> init = new HashMap<>(bones.size() * 2);
        for (Map.Entry<String, GeoBone> en : bones.entrySet()) {
            GeoBone b = en.getValue();
            init.put(en.getKey(), new float[]{b.getRotationX(), b.getRotationY(), b.getRotationZ()});
        }
        return new Entry(model, bones, init);
    }

    private static ResourceLocation[] buildTextures(String dir) {
        ResourceLocation[] arr = new ResourceLocation[EntityFairy.TYPE_NAMES.length];
        for (int i = 0; i < arr.length; i++) {
            arr[i] = rl(dir + "maid_fairy_" + i + ".png");
        }
        return arr;
    }

    private static ResourceLocation rl(String path) {
        return new ResourceLocation(NS, path);
    }

    private static String readResourceText(ResourceLocation location) {
        try {
            net.minecraft.client.resources.IResource res = Minecraft.getMinecraft()
                    .getResourceManager().getResource(location);
            try (java.io.InputStream in = res.getInputStream()) {
                return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            return null;
        }
    }
}
