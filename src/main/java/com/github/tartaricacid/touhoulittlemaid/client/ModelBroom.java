package com.github.tartaricacid.touhoulittlemaid.client;

import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.entity.Entity;

/**
 * <b>扫帚的 1.12.2 程序化模型</b>。
 *
 * <p>上游 {@code EntityBroomRender} 用的是 {@code InternalBedrockModelRegistry.BROOM}
 * （bedrock 几何 + 贴图）。本交接包只带了 Java 与 data json，没有该
 * {@code geo} 与贴图，因此这里用三块长方体拼出等价轮廓：
 * 手柄（木）、束带（金属）、帚头（稻草）。
 *
 * <p>模型朝向为 <b>-Z 是帚头（前方）</b>，渲染器按
 * {@code 180 - yaw} 旋转后与实体朝向一致（与 {@code RenderLivingBase} 同一约定）。
 * 贴图 {@code textures/entity/broom.png} 是按 {@link ModelRenderer} 的
 * Box-UV 展开规则生成的，三个部件的 UV 区域互不重叠。
 */
public class ModelBroom extends ModelBase {

    /** 手柄：2×2×26 像素，z ∈ [-8, 18]。 */
    private final ModelRenderer handle;
    /** 束带：4×4×3 像素，套在手柄前段。 */
    private final ModelRenderer band;
    /** 帚头：10×7×8 像素，z ∈ [-16, -8]。 */
    private final ModelRenderer bristles;

    public ModelBroom() {
        // Box-UV 的展开宽度 = 2*(dx+dz)，高度 = dy+dz：
        //   手柄 56×28 @(0,0) / 帚头 36×15 @(0,32) / 束带 14×7 @(40,32)
        this.textureWidth = 128;
        this.textureHeight = 128;

        this.handle = new ModelRenderer(this, 0, 0);
        this.handle.addBox(-1.0F, 6.0F, -8.0F, 2, 2, 26);

        this.band = new ModelRenderer(this, 40, 32);
        this.band.addBox(-2.0F, 5.0F, -8.0F, 4, 4, 3);

        this.bristles = new ModelRenderer(this, 0, 32);
        this.bristles.addBox(-5.0F, 3.0F, -16.0F, 10, 7, 8);
    }

    @Override
    public void render(Entity entity, float limbSwing, float limbSwingAmount,
                       float ageInTicks, float netHeadYaw, float headPitch, float scale) {
        this.handle.render(scale);
        this.band.render(scale);
        this.bristles.render(scale);
    }
}
