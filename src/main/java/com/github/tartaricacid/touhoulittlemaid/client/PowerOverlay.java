package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.data.MaidPower;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * <b>P 点 HUD</b>—— 对齐 26.1 {@code client/overlay/ShowPowerOverlay}。
 *
 * <p>上游画的是一个带纹理的弧形量表；本项目先用「5 格 + 数字」的文字条，
 * 理由：没有那张 overlay 贴图的 UV 数据就没法照着画，而文字条<b>信息完全等价</b>
 * 且不会因为贴图对不上而变成一团花屏。
 *
 * <p>显示规则：P 点为 0 时<b>不显示</b> —— 玩家没接触祭坛前不该被一段无关 HUD 干扰。
 */
public final class PowerOverlay {

    /** 每格代表 1.0 P。与 {@link MaidPower#MAX} = 5 对应。 */
    private static final int CELLS = 5;

    @SubscribeEvent
    public void onRenderOverlay(RenderGameOverlayEvent.Post event) {
        if (event.getType() != RenderGameOverlayEvent.ElementType.HOTBAR) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null || mc.world == null) {
            return;
        }
        float power = MaidPower.clientValue;
        if (power <= 0.001F) {
            return;
        }
        if (mc.player.capabilities.isCreativeMode && mc.gameSettings.hideGUI) {
            return;
        }

        ScaledResolution resolution = event.getResolution();
        int width = resolution.getScaledWidth();
        int height = resolution.getScaledHeight();

        FontRenderer font = mc.fontRenderer;
        int cellWidth = 12;
        int cellHeight = 5;
        int gap = 2;
        int totalWidth = CELLS * cellWidth + (CELLS - 1) * gap;
        int x0 = (width - totalWidth) / 2;
        int y0 = height - 46;

        // 底板：半透明黑，保证在亮色地形上也看得清
        drawRect(x0 - 3, y0 - 3, x0 + totalWidth + 3, y0 + cellHeight + 3, 0x88000000);

        for (int i = 0; i < CELLS; i++) {
            int x = x0 + i * (cellWidth + gap);
            drawRect(x, y0, x + cellWidth, y0 + cellHeight, 0xFF2A2A2A);

            float filled = Math.max(0.0F, Math.min(1.0F, power - i));
            if (filled > 0.0F) {
                int w = Math.round(cellWidth * filled);
                // 青蓝色，对应上游 P 点的冷色调
                drawRect(x, y0, x + w, y0 + cellHeight, 0xFF4FD2E8);
            }
        }

        String text = String.format("%.2f", power);
        font.drawStringWithShadow(text,
                (width - font.getStringWidth(text)) / 2.0F,
                y0 - 11,
                0xFFFFFFFF);

        if (TouhouLittleMaid.LOGGER.isTraceEnabled()) {
            TouhouLittleMaid.LOGGER.trace("[TLM/hud] power={}", power);
        }
    }

    private static void drawRect(int left, int top, int right, int bottom, int color) {
        net.minecraft.client.gui.Gui.drawRect(left, top, right, bottom, color);
    }
}
