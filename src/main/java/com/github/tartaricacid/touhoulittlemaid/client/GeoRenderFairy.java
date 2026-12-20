package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityFairy;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderManager;
import software.bernie.geckolib3.renderers.geo.GeoEntityRenderer;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * <b>妖精的骨骼渲染器</b>（build 153）—— 取代 v126 的刷怪蛋精灵。
 *
 * <p>几何由 {@link FairyGeoModel} 提供：成年 {@code new_maid_fairy}、
 * 幼体 {@code baby_maid_fairy}、18 档发色贴图 + rick 彩蛋，与上游
 * {@code EntityFairyRenderer} / {@code EntityBabyFairyRenderer} 一致
 * （上游 {@code USE_NEW_MAID_FAIRY_MODEL} 默认为 true，即默认就是用新模型）。
 *
 * <p><b>为什么不再用 {@code RenderSnowball}</b>：那是 v126 在「没有真机验证、
 * 怕骨骼渲染崩客户端」时的占位方案，结果是妖精看起来像一个飘着的蛋。
 * 现在模型资源齐全、UV 已按上游公式展开成 per-face、摆动公式逐项对齐，
 * 继续用精灵就属于「做了却是残废功能」。
 *
 * <p><b>兜底</b>：几何解析失败或渲染抛异常时，按实体 id 记住失败，之后该实体
 * 一律回退到 {@link RenderFairy} 的精灵渲染 —— 宁可看到一个蛋，也不能让
 * 渲染线程崩掉客户端。
 */
public final class GeoRenderFairy extends GeoEntityRenderer<EntityFairy> {

    /**
     * 渲染期失败的实体 UUID：不再反复尝试骨骼渲染，避免每帧刷异常。
     *
     * <p>build238：此前用 entityId(int) 作键有两个隐患：
     * ① 实体 id 在世界重载后会被复用，健康的妖精会被永久误判为 broken；
     * ② 集合永不清理，妖精反复生成/死亡时随失败数无界增长。
     * 改用 UUID（实体全生命周期唯一、不复用）并设上限，超限直接清空重新观察。
     */
    private static final Set<UUID> BROKEN = ConcurrentHashMap.newKeySet();
    /** 失败实体上限：超过即清空，避免内存无界增长（同 GeoRenderMaid 的清理思路）。 */
    private static final int BROKEN_LIMIT = 256;

    private RenderFairy fallback;

    public GeoRenderFairy(RenderManager manager) {
        super(manager, new FairyGeoModel());
        this.shadowSize = 0.4F;
        this.shadowOpaque = 0.6F;
    }

    /**
     * 悬空前倾 —— 上游 {@code setupRotations} 的
     * {@code poseStack.mulPose(Axis.XN.rotation(8°))}。
     *
     * <p>必须放在这里而不是 {@code doRender} 外层：此时矩阵已经过身体 yaw
     * 旋转，绕 X 倾斜才是「绕着角色自己的横轴前倾」；放在外层会变成绕世界
     * X 轴，角色转向后姿态就歪了。
     */
    @Override
    protected void applyRotations(EntityFairy fairy, float ageInTicks,
                                  float rotationYaw, float partialTicks) {
        super.applyRotations(fairy, ageInTicks, rotationYaw, partialTicks);
        if (!fairy.onGround) {
            GlStateManager.rotate(-8.0F, 1.0F, 0.0F, 0.0F);
        }
    }

    @Override
    public void doRender(EntityFairy fairy, double x, double y, double z,
                         float entityYaw, float partialTicks) {
        UUID id = fairy.getUniqueID();
        if (BROKEN.contains(id)) {
            renderFallback(fairy, x, y, z, entityYaw, partialTicks);
            return;
        }
        try {
            super.doRender(fairy, x, y, z, entityYaw, partialTicks);
        } catch (Throwable t) {
            // build238：超限先清空再记，保持集合有界；UUID 不会随世界重载复用。
            if (BROKEN.size() >= BROKEN_LIMIT) BROKEN.clear();
            BROKEN.add(id);
            TouhouLittleMaid.LOGGER.warn(
                    "[TLM/fairy] 骨骼渲染失败，实体 {} 回退精灵渲染: {}",
                    fairy.getEntityId(), t.toString());
            renderFallback(fairy, x, y, z, entityYaw, partialTicks);
        }
    }

    private void renderFallback(EntityFairy fairy, double x, double y, double z,
                                float entityYaw, float partialTicks) {
        try {
            if (fallback == null) fallback = new RenderFairy(this.renderManager);
            fallback.doRender(fairy, x, y, z, entityYaw, partialTicks);
        } catch (Throwable ignored) {
            // 兜底再失败也只吞掉，绝不让异常冒泡到游戏主循环
        }
    }
}
