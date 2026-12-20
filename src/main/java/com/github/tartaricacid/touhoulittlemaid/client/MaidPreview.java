package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockNativeModel;
import com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockNativeStore;
import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiClip;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;

/** 将上游的预览尺寸换算成 1.12.2 GuiInventory 的脚底坐标和整数缩放。 */
final class MaidPreview {
    private MaidPreview() {}

    static int scale(EntityMaid maid, int base, int width, int height, boolean skinPage, boolean rotating) {
        MaidModelCatalog.Def def = MaidModelCatalog.get().findOrDefault(maid.getModelId());
        if (def == null) return base;
        BedrockNativeModel model = def.isBedrock() ? BedrockNativeStore.get(def.geo()) : null;
        float widthPx, topPx;
        if (model != null) {
            widthPx = rotating ? model.turnWidthPx() : model.widthPx();
            topPx = model.topPx();
        } else if (!def.isBedrock()) {
            // r19：GECKO 模型此前一直按 (0,0) 参与适配 → 不应用裁剪框限制，高个模型
            // （rice_cake_fox / zhiban / winefox_wedding）在预览里被裁掉头顶。包围盒在
            // 首次渲染时由 MaidGeoBatch 记录；首帧尚未记录时按 (0,0) 处理，之后生效。
            widthPx = rotating ? MaidModelBounds.turnWidthPx(def.modelId()) : 0.0F;
            topPx = MaidModelBounds.topPx(def.modelId(), 0.0F);
        } else {
            widthPx = 0.0F;
            topPx = 0.0F;
        }
        return PreviewSizing.fit(base, skinPage ? def.itemScale() : 1.0F, GeoRenderMaid.scaleOf(maid),
                widthPx, topPx, width, height);
    }

    static void inventory(EntityMaid maid, int left, int top, float uiScale, int mouseX, int mouseY) {
        // maid_gui_main.png 预览底色的实际范围是 [6,73) × [12,107)，下方紧邻状态条。
        int centerX = left + 39;
        int feetY = top + 99;
        GuiClip.begin(left + 6, top + 12, 67, 95, uiScale);
        try {
            RenderHelper.enableGUIStandardItemLighting();
            GuiInventory.drawEntityOnScreen(centerX, feetY, scale(maid, 40, 61, 82, false, true),
                    centerX - mouseX, PreviewSizing.pitchInput(top + 60 - mouseY), maid);
        } finally {
            GuiClip.end();
            RenderHelper.disableStandardItemLighting();
            GlStateManager.color(1, 1, 1, 1);
        }
    }
}
