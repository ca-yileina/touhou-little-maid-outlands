package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import software.bernie.geckolib3.geo.render.built.GeoBone;
import software.bernie.geckolib3.geo.render.built.GeoModel;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * <b>SIMPLE_BEDROCK 模型的程序化姿态 + 状态层可见性</b>。
 *
 * <p><b>为什么要自己算</b>：上游 26.1 里 {@code is_gecko:false} 的模型走
 * {@code EntityMaidModel}（simplebedrockmodel），姿态与「眨眼 / 换脸 / 背包 /
 * 翅膀 / 尾巴」的显隐由 {@code animation/maid/default/**.js} 驱动 —— 那是一套
 * Rhino + Molang 解释器。1.12.2 侧没有这套运行时，于是 v92 之前这些模型是
 * 静止雕像，而 v92~v96 虽然补了四肢摆动，<b>却完全没实现状态层</b>。
 *
 * <p><b>这就是「眼睛一直闭着」的根因</b>：Touhou Little Maid 的每个内置模型
 * 都有一个 {@code blink} 骨骼 —— 一片贴在脸前 0.001 像素处的 8×8 薄片，
 * 画的是闭眼贴图。上游 {@code MaidBaseAnimation.getHeadBlink()} 只在
 * {@code (ageInTicks + random%10) % 60} 落在 55~60、或睡觉时才让它可见：
 *
 * <pre>{@code
 * float remainder = (state.ageInTicks + Math.abs(state.randomNumber) % 10) % 60;
 * boolean visible = state.sleeping || (55 < remainder && remainder < 60);
 * }</pre>
 *
 * <p>而所有骨骼在 geo 里默认就是可见的，所以不做这件事，153 个内置模型的
 * 闭眼片会<b>永久盖住正常眼睛</b>。同类问题还有 {@code hat}（睡觉要摘）、
 * {@code sleepHide/sleepShow}、{@code backpackShow/backpackHidden}、
 * {@code sittingHiddenSkirt}、{@code wingLeft/wingRight/tail}（睡觉收起）、
 * {@code hurtBlink}（受伤脸）、{@code begShow}（讨要脸）、{@code _blink}
 * （反向眨眼：默认显示、眨眼时隐藏）。
 *
 * <p><b>关节角公式</b>直接照抄上游 {@code MaidBaseAnimation} 的弧度值
 * （0.3 / 0.7 / 0.05），不再用自造的 52°，避免摆幅比上游大一倍。
 *
 * <p><b>初始旋转必须叠加</b>：上游 {@code BedrockPart.xRot} 是动画增量，
 * 渲染时与 JSON 里的 {@code rotation} 相加；而 {@link GeoBone#setRotationX}
 * 写的是绝对值。satori 的 {@code armRight} 就带 {@code rotation:[0,0,25]}，
 * 若直接覆盖会把模型自带的外张角抹平，手臂穿进身体 —— 也是「贴图/几何看着
 * 错位」的一种。这里用 {@link WeakHashMap} 记住每个骨骼的首帧值当初始角。
 *
 * <p>只在客户端调用；骨骼缺失直接跳过（不同模型部件不同）。
 */
public final class BedrockPose {

    private static final float DEG_TO_RAD = 0.017453292F;

    private BedrockPose() {}

    /** 骨骼首帧的 JSON 初始旋转，作为动画增量的基准（模型缓存后对象稳定）。 */
    private static final Map<GeoBone, float[]> INIT_ROT =
            Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * 把当前姿态与状态层显隐写进骨骼。
     *
     * @param model        本次要渲染的几何（{@code getModel(getModelLocation(maid))} 的返回值）
     * @param maid         实体
     * @param partialTicks 渲染插值系数
     */
    public static void apply(GeoModel model, EntityMaid maid, float partialTicks) {
        if (model == null || maid == null || model.topLevelBones == null) return;
        Map<String, GeoBone> bones = new HashMap<>();
        for (GeoBone bone : model.topLevelBones) collect(bone, bones);

        boolean sleeping = maid.isInBed();
        // build219：入睡时睡姿骨骼与坐姿/骑姿骨骼互斥。躺床时坐垫 EntitySit 会让
        // isRiding() 为 true，若不额外门控，下面的「坐姿腿」分支会把睡姿覆盖掉——
        // 这正是发行记录里「去睡觉途中出现坐姿」的成因。对齐 backport 的 !sleeping。
        boolean sitting = !sleeping && (maid.isSitting() || "REST".equals(maid.getRenderPose()));
        boolean riding = !sleeping && maid.isRiding();
        float ageInTicks = maid.ticksExisted + partialTicks;

        applyVisibility(bones, maid, sleeping, sitting, riding, ageInTicks);

        // ---- 头部：俯仰 + 转头（与身体朝向的差值，超过 75° 就是「扭断脖子」）
        GeoBone head = bones.get("head");
        if (head != null) {
            float pitch = lerp(maid.prevRotationPitch, maid.rotationPitch, partialTicks);
            float headYaw = interpolateAngle(maid.prevRotationYawHead, maid.rotationYawHead, partialTicks);
            float bodyYaw = interpolateAngle(maid.prevRenderYawOffset, maid.renderYawOffset, partialTicks);
            float netHeadYaw = clamp(wrapDegrees(headYaw - bodyYaw), 75.0F);
            // 上游 head.xRot = state.xRot * DEG（度转弧度，不加系数）
            if (sleeping) {
                setRotX(head, 15.0F);
            } else {
                setRotX(head, pitch);
            }
            setRotY(head, netHeadYaw);
        }

        if (sitting || riding) {
            // 上游 getSitDefault / ridingPosture（弧度常量）
            setRot(bones, "legLeft", -65.0F, 0.0F, -15.0F);   // -1.134rad, zRot -0.262
            setRot(bones, "legRight", -65.0F, 0.0F, 15.0F);
            setRot(bones, "armLeft", -45.7F, 0.0F, 15.7F);    // -0.798rad, zRot 0.274
            setRot(bones, "armRight", -45.7F, 0.0F, -15.7F);
            return;
        }

        // ---- 走路：上游 getLegDefault / getArmDefault（cos(limbSwing*0.67)）
        float limbSwing = maid.limbSwing - maid.limbSwingAmount * (1.0F - partialTicks);
        float amount = Math.min(1.0F,
                lerp(maid.prevLimbSwingAmount, maid.limbSwingAmount, partialTicks));
        float cos = (float) Math.cos(limbSwing * 0.67F) * amount;

        // 腿 ±0.3rad ≈ ±17.2°，手臂 ∓0.7rad ≈ ∓40.1°
        setRotX(bones.get("legLeft"), cos * 17.2F);
        setRotX(bones.get("legRight"), -cos * 17.2F);
        setRotX(bones.get("armLeft"), -cos * 40.1F);
        setRotX(bones.get("armRight"), cos * 40.1F);

        // 待机时手臂轻微前后摆（上游 getArmDefault 的 zRot 项）
        float idle = (float) Math.cos(ageInTicks * 0.05F) * 2.9F;   // 0.05rad ≈ 2.9°
        setRotZ(bones.get("armLeft"), idle);
        setRotZ(bones.get("armRight"), -idle);
    }

    /**
     * 状态层显隐 —— 逐条对齐 {@code MaidBaseAnimation} / {@code MaidExtraAnimation}。
     *
     * <p>必须<b>每帧显式写入</b>：geo 里没有 {@code visible} 字段，所有骨骼默认
     * 可见，只有主动设置才能让闭眼片 / 睡觉替换件 / 隐藏背包等按状态切换。
     */
    private static void applyVisibility(Map<String, GeoBone> bones, EntityMaid maid,
                                        boolean sleeping, boolean sitting, boolean riding,
                                        float ageInTicks) {
        boolean blinking = isBlinking(ageInTicks, maid.getEntityId(), sleeping);

        // 正向眨眼片：闭眼贴图，平时必须隐藏
        show(bones, "blink", blinking);
        show(bones, "blink2", blinking);
        // 反向眨眼（MaidExtraAnimation.getHeadReverseBlink）：默认显示「睁眼片」，
        // 眨眼那 5 帧切成闭眼
        show(bones, "_blink", !blinking);
        show(bones, "_bink", !blinking);

        // 帽子：睡觉摘掉（MaidBaseAnimation.getHeadDefault）
        show(bones, "hat", !sleeping);
        // 睡觉替换件
        show(bones, "sleepHide", !sleeping);
        show(bones, "sleepShow", sleeping);
        // 受伤脸
        show(bones, "hurtBlink", maid.hurtTime > 0);
        // 讨要脸
        show(bones, "begShow", maid.isBegging());

        // 背包（getStatusBackpack）
        boolean hasBackpack = maid.getBackpackLevel() > 0;
        show(bones, "backpackShow", hasBackpack);
        show(bones, "backpackHidden", !hasBackpack);

        // 坐姿裙摆替换（getSitSkirtHidden）
        boolean seated = sitting || riding;
        show(bones, "sittingHiddenSkirt", !seated);
        show(bones, "_sittingHiddenSkirt", seated);

        // 翅膀 / 尾巴：睡觉收起（getWingDefault / getTailDefault）
        show(bones, "wingLeft", !sleeping);
        show(bones, "wingRight", !sleeping);
        show(bones, "tail", !sleeping);
    }

    /**
     * <b>眨眼时序（上游 {@code MaidBaseAnimation.getHeadBlink()} 逐字对应）</b>。
     *
     * <pre>{@code
     * float remainder = (state.ageInTicks + Math.abs(state.randomNumber) % 10) % 60;
     * boolean visible = state.sleeping || (55 < remainder && remainder < 60);
     * }</pre>
     *
     * <p>每 60 帧只有 5 帧闭眼（约 8%），随机相位由实体 id 决定 —— 所以一群
     * 女仆不会同时眨眼。抽成独立静态方法是为了能被探针/离线判据直接调用，
     * 不必构造完整渲染栈。
     *
     * @param ageInTicks 已含插值的存活刻数
     * @param entityId   实体 id（上游的 randomNumber）
     * @param sleeping   睡觉时恒闭眼
     */
    public static boolean isBlinking(float ageInTicks, int entityId, boolean sleeping) {
        float remainder = (ageInTicks + Math.abs(entityId) % 10) % 60;
        return sleeping || (55 < remainder && remainder < 60);
    }

    /** 上游 {@code setVisible}：骨骼不存在就跳过。 */
    private static void show(Map<String, GeoBone> bones, String name, boolean visible) {
        GeoBone bone = bones.get(name);
        if (bone != null) bone.setHidden(!visible);
    }

    private static void collect(GeoBone bone, Map<String, GeoBone> out) {
        if (bone == null) return;
        if (bone.getName() != null) out.putIfAbsent(bone.getName(), bone);
        if (bone.childBones == null) return;
        for (GeoBone child : bone.childBones) collect(child, out);
    }

    /** 每个骨骼的 JSON 初始旋转（首帧值），动画角以它为基准相加。 */
    private static float[] init(GeoBone bone) {
        return INIT_ROT.computeIfAbsent(bone,
                b -> new float[]{b.getRotationX(), b.getRotationY(), b.getRotationZ()});
    }

    private static void setRotX(GeoBone bone, float deg) {
        if (bone != null) bone.setRotationX(init(bone)[0] + deg * DEG_TO_RAD);
    }

    private static void setRotY(GeoBone bone, float deg) {
        if (bone != null) bone.setRotationY(init(bone)[1] + deg * DEG_TO_RAD);
    }

    private static void setRotZ(GeoBone bone, float deg) {
        if (bone != null) bone.setRotationZ(init(bone)[2] + deg * DEG_TO_RAD);
    }

    /** 同时设置三轴（坐姿用，上游直接覆盖 xRot/zRot）。 */
    private static void setRot(Map<String, GeoBone> bones, String name,
                               float xDeg, float yDeg, float zDeg) {
        GeoBone bone = bones.get(name);
        if (bone == null) return;
        setRotX(bone, xDeg);
        setRotY(bone, yDeg);
        setRotZ(bone, zDeg);
    }

    private static float lerp(float prev, float current, float partial) {
        return prev + (current - prev) * partial;
    }

    /** 角度线性插值（处理 350°→10° 这类跨圈情况）。 */
    private static float interpolateAngle(float prev, float current, float partial) {
        return prev + wrapDegrees(current - prev) * partial;
    }

    private static float clamp(float value, float limit) {
        return Math.max(-limit, Math.min(limit, value));
    }

    /** 等价于 1.12.2 的 {@code MathHelper.wrapDegrees}，避免为一个常量再拉依赖。 */
    private static float wrapDegrees(float angle) {
        angle = angle % 360.0F;
        if (angle >= 180.0F) angle -= 360.0F;
        if (angle < -180.0F) angle += 360.0F;
        return angle;
    }

    /** 供探针/日志使用：说明本类接管了哪些骨骼。 */
    public static String managedBones() {
        return "head, armLeft, armRight, legLeft, legRight, blink, blink2, _blink, hat, "
                + "sleepHide, sleepShow, backpackShow, backpackHidden, sittingHiddenSkirt, "
                + "wingLeft, wingRight, tail, hurtBlink, begShow";
    }
}
