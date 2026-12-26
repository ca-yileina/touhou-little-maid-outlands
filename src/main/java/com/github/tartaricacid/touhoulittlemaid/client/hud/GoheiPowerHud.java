package com.github.tartaricacid.touhoulittlemaid.client.hud;

import com.github.tartaricacid.touhoulittlemaid.data.MaidPower;
import com.github.tartaricacid.touhoulittlemaid.item.ItemGohei;
import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.item.ItemStack;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.Locale;

/**
 * <b>r45：手持御币时在左上角显示 P 点</b> —— 对齐 26.1 {@code ShowPowerOverlay}。
 *
 * <p>条件与上游完全一致：<b>只有主手是御币</b>且玩家没有按 F1 隐藏 HUD 时才画；
 * 位置 (5,5) 放 P 点物品图标，(20,10) 放粗体 {@code ×数值}。r44 删掉的那条占位条
 * 是「P 点大于 0 就常驻」的分段条，与上游行为不同；这里恢复的是上游的展示方式。
 *
 * <p>数值读 {@link MaidPower#clientValue}（登录与每次变动时由服务端下发，
 * 见 {@code MaidPlayerEvents#onPlayerLoggedIn}）。
 */
@SideOnly(Side.CLIENT)
public final class GoheiPowerHud {

    private static ItemStack powerIcon;
    /** 上次画出的百分位数值；没变就不重建字符串，HUD 每帧都跑。 */
    private static int shownCents = Integer.MIN_VALUE;
    private static String shownText = "";

    @SubscribeEvent
    public void onRenderOverlay(RenderGameOverlayEvent.Post event) {
        if (event.getType() != RenderGameOverlayEvent.ElementType.ALL) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null || mc.gameSettings.hideGUI) return;
        if (!ItemGohei.isGohei(mc.player.getHeldItemMainhand())) return;
        if (powerIcon == null) powerIcon = new ItemStack(MaidItems.POWER_POINT);

        int cents = Math.round(MaidPower.clientValue * 100.0F);
        if (cents != shownCents) {
            shownCents = cents;
            shownText = String.format(Locale.ROOT, "%.2f", cents / 100.0D);
        }
        ScaledResolution res = event.getResolution();
        HudItems.drawItem(mc, powerIcon, 5, 5);
        mc.fontRenderer.drawStringWithShadow(TextFormatting.BOLD.toString() + "×" + shownText, 20, 10, 0xFFFFFFFF);
    }
}
