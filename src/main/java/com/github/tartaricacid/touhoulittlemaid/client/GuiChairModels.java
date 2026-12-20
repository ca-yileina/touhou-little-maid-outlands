package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.entity.ChairVariant;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityChair;
import com.github.tartaricacid.touhoulittlemaid.network.ChairModelPacket;
import com.github.tartaricacid.touhoulittlemaid.network.MaidSkinNetwork;
import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;

public final class GuiChairModels extends GuiScreen {
    private static final int COLUMNS = 3;
    private static final int ROWS = 5;
    private static final int PAGE_SIZE = COLUMNS * ROWS;
    private static final int PREVIOUS = -1;
    private static final int NEXT = -2;
    private final EntityChair chair;
    private final ChairVariant[] models = ChairVariant.values();
    private final ItemStack[] icons = new ItemStack[models.length];
    private final int pageCount = (models.length + PAGE_SIZE - 1) / PAGE_SIZE;
    private int page;
    private int top;
    private int pageY;

    public GuiChairModels(EntityChair chair) {
        this.chair = chair;
        this.page = chair.getVariant().ordinal() / PAGE_SIZE;
        for (int i = 0; i < models.length; i++) {
            icons[i] = new ItemStack(MaidItems.CHAIR);
            models[i].apply(icons[i]);
        }
    }

    @Override
    public void initGui() {
        buttonList.clear();
        int w = Math.min(147, (width - 12) / COLUMNS);
        int rowHeight = Math.min(26, (height - 54) / ROWS);
        top = (height - ROWS * rowHeight - 24) / 2 + 6;
        pageY = top + ROWS * rowHeight + 2;
        for (int slot = 0; slot < PAGE_SIZE; slot++) {
            int index = page * PAGE_SIZE + slot;
            if (index >= models.length) break;
            GuiButton b = new GuiButton(index, (width - w * COLUMNS) / 2 + (slot % COLUMNS) * w,
                    top + (slot / COLUMNS) * rowHeight, w - 3, Math.min(20, rowHeight - 2), "");
            b.enabled = models[index] != chair.getVariant();
            buttonList.add(b);
        }
        GuiButton previous = new GuiButton(PREVIOUS, width / 2 - 54, pageY, 23, 18, "<");
        GuiButton next = new GuiButton(NEXT, width / 2 + 31, pageY, 23, 18, ">");
        previous.enabled = page > 0;
        next.enabled = page + 1 < pageCount;
        buttonList.add(previous);
        buttonList.add(next);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawCenteredString(fontRenderer, I18n.format("gui.touhou_little_maid.chair.models"),
                width / 2, top - 16, 0xffffff);
        super.drawScreen(mouseX, mouseY, partialTicks);
        drawCenteredString(fontRenderer, (page + 1) + " / " + pageCount, width / 2, pageY + 5, 0xffffff);
        for (GuiButton button : buttonList) {
            if (button.id < 0) continue;
            int y = button.y + button.height / 2;
            RenderHelper.enableGUIStandardItemLighting();
            GlStateManager.pushMatrix();
            GlStateManager.translate(button.x + 11, y + 1, 0);
            GlStateManager.scale(0.62F, 0.62F, 1.0F);
            itemRender.renderItemAndEffectIntoGUI(icons[button.id], -8, -8);
            GlStateManager.popMatrix();
            RenderHelper.disableStandardItemLighting();
            String name = I18n.format(models[button.id].translationKey);
            fontRenderer.drawStringWithShadow(fontRenderer.trimStringToWidth(name, button.width - 25),
                    button.x + 22, y - 4, button.enabled ? 0xffffff : 0x99dd99);
        }
        for (GuiButton button : buttonList) {
            if (button.id >= 0 && button.isMouseOver()) {
                drawHoveringText(I18n.format(models[button.id].translationKey), mouseX, mouseY);
                break;
            }
        }
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == PREVIOUS || button.id == NEXT) {
            page = Math.max(0, Math.min(pageCount - 1, page + (button.id == NEXT ? 1 : -1)));
            initGui();
            return;
        }
        MaidSkinNetwork.CHANNEL.sendToServer(new ChairModelPacket(chair, models[button.id]));
        mc.displayGuiScreen(null);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
