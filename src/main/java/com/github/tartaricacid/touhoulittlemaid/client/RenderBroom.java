package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityBroom;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.util.ResourceLocation;

/**
 * <b>扫帚渲染器</b>（1.12.2 程序化模型）。
 *
 * <p>上游用 bedrock 模型；本包的资源里没有 {@code broom.geo}，所以用
 * {@link ModelBroom} 的三块长方体近似。渲染只做三件事：平移到实体位置、
 * 按 yaw 转向、按俯仰做小幅倾斜——不复用任何全局 GL 状态，
 * 进出成对使用 {@code pushMatrix/popMatrix}，不会污染后续实体渲染。
 */
public class RenderBroom extends Render<EntityBroom> {

    private static final ResourceLocation TEXTURE =
            new ResourceLocation(TouhouLittleMaid.MOD_ID, "textures/entity/broom.png");

    private final ModelBroom model = new ModelBroom();

    public RenderBroom(RenderManager renderManager) {
        super(renderManager);
        // 上游 RenderLiving 的阴影半径 0.5
        this.shadowSize = 0.5F;
    }

    @Override
    public void doRender(EntityBroom entity, double x, double y, double z,
                         float entityYaw, float partialTicks) {
        GlStateManager.pushMatrix();
        GlStateManager.translate((float) x, (float) y + 0.05F, (float) z);
        // 与 RenderLivingBase 相同的朝向约定：模型 -Z 为正面
        GlStateManager.rotate(180.0F - entityYaw, 0.0F, 1.0F, 0.0F);

        // 飞行时按视角俯仰轻微抬头/低头，静止时不倾斜
        float pitch = entity.prevRotationPitch
                + (entity.rotationPitch - entity.prevRotationPitch) * partialTicks;
        if (entity.isBeingRidden()) {
            GlStateManager.rotate(-pitch * 0.55F, 1.0F, 0.0F, 0.0F);
        }

        this.bindEntityTexture(entity);
        this.model.render(entity, 0.0F, 0.0F, entity.ticksExisted + partialTicks, 0.0F, 0.0F, 0.0625F);
        GlStateManager.popMatrix();

        super.doRender(entity, x, y, z, entityYaw, partialTicks);
    }

    @Override
    protected ResourceLocation getEntityTexture(EntityBroom entity) {
        return TEXTURE;
    }
}
