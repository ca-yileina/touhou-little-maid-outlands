package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.Loader;
import org.lwjgl.opengl.GL11;

import java.lang.reflect.Method;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 拔刀剑（SlashBlade r33）第三人称剑鞘渲染（build214）。
 *
 * <p>纯反射：不 import 任何 SlashBlade 类，Mod 缺席时 {@link #load()} 返回 null，
 * 所有公开方法安全短路。r33 把第三人称物品交给双足层的 {@code renderPart}，
 * 这里委托其 {@code BladeModelManager} 画本体 + 发光部件，并按 NBT 的
 * {@code adjustX/Y/Z}（十分之一格，Y 向下）修正鞘位置。
 *
 * <p>{@code palm} / {@code waist} 两个回调由调用方（LayerMaidEquipment）提供，
 * 分别讲「握在掌心」和「挂在腰间」的骨骼矩阵压栈，本类只做部件级变换。
 */
final class SlashBladeModelRenderer {
    private static final SlashBladeModelRenderer API = load();

    private final Class<?> blade;
    private final Class<?> wrapper;
    private final Object models;
    private final Method modelLocation;
    private final Method texture;
    private final Method swordTypes;
    private final Method getModel;
    private final Method renderPart;
    private final Method hasWrappedItem;

    private SlashBladeModelRenderer() throws ReflectiveOperationException {
        String prefix = "mods.flammpfeil.slashblade.";
        blade = Class.forName(prefix + "item.ItemSlashBlade");
        wrapper = Class.forName(prefix + "ItemSlashBladeWrapper");
        var manager = Class.forName(prefix + "client.model.BladeModelManager");
        models = manager.getMethod("getInstance").invoke(null);
        modelLocation = blade.getMethod("getModelLocation", ItemStack.class);
        texture = blade.getMethod("getModelTexture", ItemStack.class);
        swordTypes = blade.getMethod("getSwordType", ItemStack.class);
        hasWrappedItem = wrapper.getMethod("hasWrapedItem", ItemStack.class);
        getModel = manager.getMethod("getModel", modelLocation.getReturnType());
        renderPart = getModel.getReturnType().getMethod("renderPart", String.class);
    }

    private static SlashBladeModelRenderer load() {
        if (!Loader.isModLoaded("flammpfeil.slashblade")) return null;
        try {
            return new SlashBladeModelRenderer();
        } catch (ReflectiveOperationException | LinkageError ex) {
            TouhouLittleMaid.LOGGER.warn("[TLM/SlashBlade] Could not load the blade model API", ex);
            return null;
        }
    }

    private static final Set<Item> WARNED = ConcurrentHashMap.newKeySet();

    static boolean accepts(ItemStack stack) {
        return API != null && API.blade.isInstance(stack.getItem());
    }

    static boolean render(EntityMaid maid, ItemStack stack, boolean mainHand, Runnable palm, Runnable waist) {
        if (API == null) return false;
        try {
            API.draw(maid, stack, mainHand, palm, waist);
            return true;
        } catch (ReflectiveOperationException ex) {
            if (WARNED.add(stack.getItem())) {
                TouhouLittleMaid.LOGGER.warn("[TLM/SlashBlade] Could not draw {}", stack, ex);
            }
            return false;
        }
    }

    private boolean emptySheath(ItemStack stack) throws ReflectiveOperationException {
        return wrapper.isInstance(stack.getItem()) && !(boolean) hasWrappedItem.invoke(null, stack);
    }

    private void draw(EntityMaid maid, ItemStack stack, boolean mainHand, Runnable palm, Runnable waist)
            throws ReflectiveOperationException {
        boolean onlySheath = emptySheath(stack);
        ItemStack source = onlySheath && !mainHand && accepts(maid.getHeldItemMainhand())
                ? maid.getHeldItemMainhand() : stack;
        Object item = source.getItem();
        Object model = getModel.invoke(models, modelLocation.invoke(item, source));
        ResourceLocation skin = (ResourceLocation) texture.invoke(item, source);
        boolean broken = false;
        boolean noSheath = false;
        for (Object type : (Set<?>) swordTypes.invoke(item, source)) {
            String name = ((Enum<?>) type).name();
            broken |= "Broken".equals(name);
            noSheath |= "NoScabbard".equals(name);
        }
        boolean separateSheath = mainHand && emptySheath(maid.getHeldItemOffhand());
        boolean swinging = maid.swingingHand == (mainHand ? EnumHand.MAIN_HAND : EnumHand.OFF_HAND)
                && (maid.isSwingInProgress
                    || maid.getSwingProgress(Minecraft.getMinecraft().getRenderPartialTicks()) > 0);
        boolean drawn = noSheath || separateSheath || swinging;
        Minecraft.getMinecraft().getTextureManager().bindTexture(skin);
        String edge = broken ? "blade_damaged" : "blade";
        if (!onlySheath && !noSheath && !separateSheath) {
            GlStateManager.pushMatrix();
            try {
                waist.run();
                NBTTagCompound tag = stack.getTagCompound();
                if (tag != null) {
                    GlStateManager.translate(-tag.getFloat("adjustX") / 10,
                            tag.getFloat("adjustY") / 10, -tag.getFloat("adjustZ") / 10);
                }
                GlStateManager.rotate(mainHand ? 65 : 115, 0, 1, 0);
                GlStateManager.rotate(25, 0, 0, 1);
                GlStateManager.scale(0.0048F, 0.0048F, 0.0048F);
                part(model, "sheath");
                if (!drawn) part(model, edge);
            } finally {
                GlStateManager.popMatrix();
            }
        }
        if (onlySheath || drawn) {
            GlStateManager.pushMatrix();
            try {
                palm.run();
                GlStateManager.rotate(mainHand ? -120 : -60, 0, 0, 1);
                GlStateManager.scale(0.0048F, 0.0048F, 0.0048F);
                part(model, onlySheath ? "sheath" : edge);
                if (!onlySheath) part(model, edge + "_unsheathe");
            } finally {
                GlStateManager.popMatrix();
            }
        }
    }

    private void part(Object model, String name) throws ReflectiveOperationException {
        renderPart.invoke(model, name);
        float x = OpenGlHelper.lastBrightnessX;
        float y = OpenGlHelper.lastBrightnessY;
        boolean lighting = GL11.glIsEnabled(GL11.GL_LIGHTING);
        boolean blending = GL11.glIsEnabled(GL11.GL_BLEND);
        try {
            GlStateManager.disableLighting();
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240, 240);
            renderPart.invoke(model, name + "_luminous");
        } finally {
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, x, y);
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                    GL11.GL_ONE, GL11.GL_ZERO);
            if (!blending) GlStateManager.disableBlend();
            if (lighting) GlStateManager.enableLighting();
        }
    }
}
