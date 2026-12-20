package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.model.MaidModelSpec;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.entity.Entity;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * <b>女仆实体模型（1.12.2 {@code ModelBase} 实现）</b>。
 *
 * <p>26.1 用 GeckoLib 3 的 {@code GeoModel} + {@code .geo.json} 骨骼 +
 * Molang 动画文件；1.12.2 只有 {@code ModelRenderer.addBox} +
 * {@code setRotationAngles(float...)}。这里<b>不搬上游资源</b>（格式不兼容，
 * 且上游资源包里也没有），而是把 {@link MaidModelSpec} 的 12 个部件逐条
 * 喂给 {@code ModelRenderer}，并用 {@link MaidModelSpec#poseAngles} 把
 * 26.1 的动画语义（WORK/REST/PANIC/RIDE/JOY/WALK/IDLE）换算成关节角。
 *
 * <p>姿态来源是服务端同步过来的 {@code ACTIVITY} / {@code PANICKING}
 * 数据参数（由 {@code MaidBrainEngine} 决策产生），因此<b>渲染与 AI 是联动的</b>：
 * 女仆受伤会举起双臂、工作会前伸手臂、休息会低头坐下。这正是「没有渲染
 * 就没意义」的落点 —— 不是显示一个静态占位方块。
 *
 * <p>本类只在客户端由 {@code ClientProxy} 加载；构造 {@code ModelRenderer}
 * 本身不触碰 OpenGL，所以模型结构能在无 GPU 的测试环境里被构造验证。
 */
public final class ModelMaid extends ModelBase {

    private final Map<String, ModelRenderer> parts = new LinkedHashMap<>();

    public ModelMaid() {
        this.textureWidth = MaidModelSpec.TEXTURE_WIDTH;
        this.textureHeight = MaidModelSpec.TEXTURE_HEIGHT;
        for (var p : MaidModelSpec.PARTS) {
            var renderer = new ModelRenderer(this, p.texU(), p.texV());
            float[] box = p.boxOffset();
            renderer.addBox(box[0], box[1], box[2], p.width(), p.height(), p.depth());
            float[] pivot = p.rotationPoint();
            renderer.setRotationPoint(pivot[0], pivot[1], pivot[2]);
            renderer.setTextureSize(this.textureWidth, this.textureHeight);
            // 背包默认隐藏：只有 EntityMaid 真正装备了背包（level>0）才在
            // applyPose 里打开。独立冒烟测试直接调 applyPoseAngles 时也应保持隐藏。
            if ("backpack".equals(p.name())) renderer.isHidden = true;
            parts.put(p.name(), renderer);
        }
    }

    /** 供 JUnit / 运行时自检：构造出的部件数量与 cube 数量。 */
    public int rendererCount() { return parts.size(); }

    public int cubeCount() {
        return parts.values().stream().mapToInt(r -> r.cubeList.size()).sum();
    }

    public Map<String, ModelRenderer> parts() { return parts; }

    @Override
    public void render(Entity entity, float limbSwing, float limbSwingAmount,
                       float ageInTicks, float netHeadYaw, float headPitch, float scale) {
        applyPose(entity, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);
        for (var renderer : parts.values()) {
            renderer.render(scale);
        }
    }

    @Override
    public void setRotationAngles(float limbSwing, float limbSwingAmount, float ageInTicks,
                                  float netHeadYaw, float headPitch, float scale, Entity entity) {
        applyPose(entity, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);
    }

    /**
     * 从实体的 Brain 决策结果取姿态 → 26.1 动画语义 → 1.12.2 关节角。
     * 走路幅度大时用 WALK 覆盖静态姿态；头部再叠加原版视线角。
     */
    private void applyPose(Entity entity, float limbSwing, float limbSwingAmount,
                           float ageInTicks, float netHeadYaw, float headPitch) {
        String poseName = "IDLE";
        boolean panicking = false;
        if (entity instanceof EntityMaid maid) {
            panicking = maid.isRenderPanicking();
            poseName = maid.getRenderPose();
            if (limbSwingAmount > 0.15F && !panicking) poseName = "WALK";
            applyBackpack(maid);
        }
        applyPoseAngles(poseName, limbSwing, limbSwingAmount, ageInTicks,
                netHeadYaw, headPitch);
    }

    /**
     * 旧模型背包显隐：直接反映 {@code EntityMaid} 的背包等级，
     * 与 GeckoLib 主路径 {@code LayerMaidEquipment#renderBackpack} 的语义对齐 ——
     * 没装备就看不见，装备了（小/中/大任一档）就在背上显示。
     *
     * <p>本 MCP stable_39 映射的 {@code ModelRenderer} 没有 scale 字段，
     * 故三档共用同一个中档尺寸的 box；档位的大小差异属于外观细节，
     * 不影响「背上能看到背包」这一可玩性目标。
     */
    private void applyBackpack(EntityMaid maid) {
        var bag = parts.get("backpack");
        if (bag == null) return;
        bag.isHidden = maid.getBackpackLevel() <= 0;
    }

    /**
     * 纯姿态链（不引用 {@code EntityMaid}），供无 GPU 的独立冒烟直接调用：
     * 把姿态名换算成每个部件的关节角并叠加头部视线角。
     */
    public void applyPoseAngles(String poseName, float limbSwing, float limbSwingAmount,
                                 float ageInTicks, float netHeadYaw, float headPitch) {
        var angles = MaidModelSpec.poseAngles(
                MaidModelSpec.poseOf(poseName), limbSwing, limbSwingAmount, ageInTicks);
        for (var entry : angles.entrySet()) {
            var renderer = parts.get(entry.getKey());
            if (renderer == null) continue;
            renderer.rotateAngleX = entry.getValue().x();
            renderer.rotateAngleY = entry.getValue().y();
            renderer.rotateAngleZ = entry.getValue().z();
        }
        var head = parts.get("head");
        if (head != null) {
            head.rotateAngleY += netHeadYaw * 0.017453292F;
            head.rotateAngleX += headPitch * 0.017453292F;
        }
    }
}
