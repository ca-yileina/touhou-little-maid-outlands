package com.github.tartaricacid.touhoulittlemaid.client.hud;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.item.ItemSmartSlab;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidTipsSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemLingeringPotion;
import net.minecraft.item.ItemSplashPotion;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.RayTraceResult;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.List;

/**
 * <b>r45：准星指着女仆、手持特定物品时提示「右键能做什么」</b> —— 对齐 26.1
 * {@code MaidTipsOverlay}。
 *
 * <p>语言文本（{@code overlay.touhou_little_maid.*.tips}）和图标贴图早就随上游
 * 资源进了包，但一直没有代码读它们：玩家拿着金苹果对着女仆，不知道要潜行右键。
 * 版式与上游一致：准星右侧 32px 起画「手持物品图标 + 提示图标 + 折行文本（宽 120）」。
 *
 * <p>显示条件对齐上游：第一人称、非旁观、准星命中的是活着的女仆、且没有和女仆
 * 同骑一个实体（同骑时准星在人与女仆之间跳动，会闪）。提示内容查
 * {@link MaidTipsSpec}，只收录本工程真正实现的交互。
 */
@SideOnly(Side.CLIENT)
public final class MaidTipsHud {

    private static final ResourceLocation ICON = new ResourceLocation(
            TouhouLittleMaid.MOD_ID, "textures/gui/maid_tips_icon.png");
    private static final int TEXT_WIDTH = 120;

    @SubscribeEvent
    public void onRenderOverlay(RenderGameOverlayEvent.Post event) {
        if (event.getType() != RenderGameOverlayEvent.ElementType.ALL) return;
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayerSP player = mc.player;
        if (player == null || mc.world == null || mc.gameSettings.hideGUI) return;
        if (mc.gameSettings.thirdPersonView != 0 || player.isSpectator()) return;
        RayTraceResult hit = mc.objectMouseOver;
        if (hit == null || hit.typeOfHit != RayTraceResult.Type.ENTITY
                || !(hit.entityHit instanceof EntityMaid maid) || !maid.isEntityAlive()) return;
        if (player.getRidingEntity() != null && player.getRidingEntity() == maid.getRidingEntity()) return;

        ItemStack held = player.getHeldItemMainhand();
        String key = tipKey(maid, player, held);
        if (key == null) return;

        ScaledResolution res = event.getResolution();
        List<String> lines = mc.fontRenderer.listFormattedStringToWidth(I18n.format(key), TEXT_WIDTH);
        int x = res.getScaledWidth() / 2 + 32;
        int y = res.getScaledHeight() / 2 - 5 - lines.size() * 10;
        HudItems.drawItem(mc, held, x, y);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        mc.getTextureManager().bindTexture(ICON);
        Gui.drawModalRectWithCustomSizedTexture(x + 10, y - 4, 0, 0, 16, 16, 16, 16);
        y += 18;
        for (String line : lines) {
            mc.fontRenderer.drawStringWithShadow(line, x, y, 0xFFFFFFFF);
            y += 10;
        }
    }

    /**
     * 先按 {@code EntityMaid#applyHeldItem} 的消费条件过滤，再查映射：
     * 提示了却不会被消费的操作（喷溅药水、非空魂符）一律不提示。
     */
    static String tipKey(EntityMaid maid, EntityPlayerSP player, ItemStack held) {
        if (held.isEmpty()) return null;
        Item item = held.getItem();
        if (item instanceof ItemSplashPotion || item instanceof ItemLingeringPotion) return null;
        if (item instanceof ItemSmartSlab slab && slab.type() != ItemSmartSlab.Type.EMPTY) return null;
        ResourceLocation id = item.getRegistryName();
        return MaidTipsSpec.tipKey(maid.isOwnedBy(player), id == null ? null : id.toString());
    }
}
