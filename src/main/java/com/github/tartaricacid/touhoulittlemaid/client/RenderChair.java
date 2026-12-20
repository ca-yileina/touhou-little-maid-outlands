package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityChair;
import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.culling.ICamera;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.AxisAlignedBB;
import com.github.tartaricacid.touhoulittlemaid.entity.ChairVariant;
import software.bernie.geckolib3.geo.raw.pojo.ModelProperties;
import software.bernie.geckolib3.geo.render.built.GeoModel;
import java.util.EnumMap;
import java.util.Map;

/** Placed chairs use the same model pack as the inventory and selection screen. */
public class RenderChair extends Render<EntityChair> {
    private final Map<ChairVariant, AxisAlignedBB> visibleBounds = new EnumMap<>(ChairVariant.class);

    public RenderChair(RenderManager renderManager) {
        super(renderManager);
        // 椅子本体宽 0.875，阴影比扫帚略小
        this.shadowSize = 0.45F;
    }

    @Override
    public boolean shouldRender(EntityChair chair, ICamera camera, double cameraX, double cameraY, double cameraZ) {
        if (!chair.isInRangeToRender3d(cameraX, cameraY, cameraZ)) return false;
        if (chair.ignoreFrustumCheck) return true;
        AxisAlignedBB box = visibleBounds.computeIfAbsent(chair.getVariant(), this::getModelBounds);
        if (box == null) return super.shouldRender(chair, camera, cameraX, cameraY, cameraZ);
        return camera.isBoundingBoxInFrustum(box.offset(chair.posX, chair.posY, chair.posZ));
    }

    private AxisAlignedBB getModelBounds(ChairVariant variant) {
        GeoModel model = ChairModelRenderer.INSTANCE.getGeoModelProvider().getModel(variant.geometry);
        ModelProperties properties = model == null ? null : model.properties;
        if (properties == null || properties.getVisibleBoundsWidth() == null
                || properties.getVisibleBoundsHeight() == null) return null;
        double[] offset = properties.getVisibleBoundsOffset();
        if (offset == null || offset.length < 3) return null;
        double scale = variant.entityScale;
        // Enclose an off-centre model at any of the eight supported placement angles.
        double radius = (properties.getVisibleBoundsWidth() / Math.sqrt(2) + Math.hypot(offset[0], offset[2])) * scale;
        double halfHeight = properties.getVisibleBoundsHeight() * scale / 2;
        double centerY = offset[1] * scale;
        return new AxisAlignedBB(-radius, centerY - halfHeight, -radius,
                radius, centerY + halfHeight, radius).grow(0.5D);
    }

    @Override
    public void doRender(EntityChair entity, double x, double y, double z,
                         float entityYaw, float partialTicks) {
        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(x, y, z);
            GlStateManager.rotate(180.0F - entityYaw, 0.0F, 1.0F, 0.0F);
            float scale = entity.getVariant().entityScale;
            GlStateManager.scale(scale, scale, scale);
            ChairModelRenderer.INSTANCE.draw(entity.getVariant(), entity.ticksExisted + partialTicks);
        } finally {
            GlStateManager.popMatrix();
        }

        // 对齐上游 EntityChairRenderer.canShowHitBox：主手拿着 chair_show 时
        // 画出坐垫实体 AABB 线框，方便玩家确认摆位/碰撞箱。线框在世界坐标系绘制，
        // 必须在 popMatrix 之后，避免被上面的 180-yaw 旋转带偏。
        if (this.canShowHitBox()) {
            this.drawHitBox(entity, x, y, z);
        }

        super.doRender(entity, x, y, z, entityYaw, partialTicks);
    }

    /** 上游 canShowHitBox：主手（或潜行时任意手）持有 chair_show 才显示碰撞箱。 */
    private boolean canShowHitBox() {
        EntityPlayer player = Minecraft.getMinecraft().player;
        if (player == null) {
            return false;
        }
        ItemStack main = player.getHeldItemMainhand();
        return !main.isEmpty() && main.getItem() == MaidItems.CHAIR_SHOW;
    }

    /** 用实体的真实 AABB 画青色线框（1.12.2 原生 RenderGlobal.drawBoundingBox）。 */
    private void drawHitBox(EntityChair entity, double x, double y, double z) {
        AxisAlignedBB box = entity.getEntityBoundingBox().offset(x - entity.posX, y - entity.posY, z - entity.posZ);
        GlStateManager.pushMatrix();
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.glLineWidth(2.0F);
        RenderGlobal.drawBoundingBox(
                box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ,
                0.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.enableLighting();
        GlStateManager.enableTexture2D();
        GlStateManager.popMatrix();
    }

    @Override
    protected ResourceLocation getEntityTexture(EntityChair entity) {
        return entity.getVariant().texture;
    }
}
