package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.entity.ChairVariant;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.tileentity.TileEntityItemStackRenderer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import software.bernie.geckolib3.model.provider.GeoModelProvider;
import software.bernie.geckolib3.renderers.geo.IGeoRenderer;

/** The inventory, model picker and world use the same geometry and texture. */
public final class ChairModelRenderer extends TileEntityItemStackRenderer implements IGeoRenderer<ChairVariant> {
    public static final ChairModelRenderer INSTANCE = new ChairModelRenderer();
    private final MaidGeoModel geometry = new MaidGeoModel();

    @Override
    public GeoModelProvider getGeoModelProvider() {
        return geometry;
    }

    @Override
    public ResourceLocation getTextureLocation(ChairVariant variant) {
        return variant.texture;
    }

    public void draw(ChairVariant variant) {
        Minecraft mc = Minecraft.getMinecraft();
        float age = mc.player == null ? 0 : mc.player.ticksExisted + mc.getRenderPartialTicks();
        draw(variant, age);
    }

    public void draw(ChairVariant variant, float age) {
        boolean wasCulling = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean wasRescaling = GL11.glIsEnabled(GL12_RESCALE_NORMAL);
        Minecraft.getMinecraft().getTextureManager().bindTexture(variant.texture);
        try {
            software.bernie.geckolib3.geo.render.built.GeoModel model = geometry.getModel(variant.geometry);
            ChairAnimations.apply(variant, model, age);
            render(model, variant, 0, 1, 1, 1, 1);
        } finally {
            if (!wasCulling) GlStateManager.disableCull();
            if (wasRescaling) GlStateManager.enableRescaleNormal();
        }
    }

    private static final int GL12_RESCALE_NORMAL = org.lwjgl.opengl.GL12.GL_RESCALE_NORMAL;

    @Override
    public void renderByItem(ItemStack stack, float partialTicks) {
        ChairVariant variant = ChairVariant.fromStack(stack);
        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(0.5, 0, 0.5);
            GlStateManager.scale(variant.itemScale, variant.itemScale, variant.itemScale);
            draw(variant);
        } finally {
            GlStateManager.popMatrix();
        }
    }
}
