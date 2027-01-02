package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.network.FoxScrollPackage;
import com.github.tartaricacid.touhoulittlemaid.network.MaidSkinNetwork;
import com.github.tartaricacid.touhoulittlemaid.network.SetScrollPackage;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 红/白狐卷轴列表界面：左侧维度分组，右侧坐标卡片（分页 5 条）与追踪按钮。 */
public final class GuiFoxScroll extends GuiScreen {

    private static final int PER_PAGE = 5;
    private static final int DIMS_PER_PAGE = 8;
    private final boolean tombstone;
    private final Map<Integer, List<FoxScrollPackage.Entry>> byDim = new LinkedHashMap<>();
    private final List<Integer> dims = new ArrayList<>();
    private int selectedDim = Integer.MIN_VALUE;
    private int page = 0;
    private int dimPage = 0;

    public GuiFoxScroll(boolean tombstone, List<FoxScrollPackage.Entry> entries) {
        this.tombstone = tombstone;
        if (entries != null) {
            for (FoxScrollPackage.Entry e : entries) {
                byDim.computeIfAbsent(e.dim, k -> new ArrayList<>()).add(e);
            }
        }
        this.dims.addAll(byDim.keySet());
        if (!this.dims.isEmpty()) this.selectedDim = this.dims.get(0);
    }

    @Override
    public void initGui() {
        rebuildButtons();
    }

    private void rebuildButtons() {
        this.buttonList.clear();
        int left = (this.width - 420) / 2;
        int top = (this.height - 236) / 2;
        int maxDimPage = dims.isEmpty() ? 0 : (dims.size() - 1) / DIMS_PER_PAGE;
        if (dimPage > maxDimPage) dimPage = maxDimPage;
        if (dimPage < 0) dimPage = 0;
        int startDim = dimPage * DIMS_PER_PAGE;
        for (int i = 0; i < DIMS_PER_PAGE && startDim + i < dims.size(); i++) {
            int dim = dims.get(startDim + i);
            boolean selected = dim == selectedDim;
            String label = (selected ? "* " : "") + I18n.format(
                    "gui.touhou_little_maid.fox_scroll.dimension", dim);
            GuiButton b = new GuiButton(100 + (startDim + i), left, top + i * 20, 146, 18, label);
            b.enabled = !selected;
            this.buttonList.add(b);
        }
        if (maxDimPage > 0) {
            GuiButton prevDim = new GuiButton(1000, left, top + 162, 70, 18, "<");
            prevDim.enabled = dimPage > 0;
            this.buttonList.add(prevDim);
            GuiButton nextDim = new GuiButton(1001, left + 76, top + 162, 70, 18, ">");
            nextDim.enabled = dimPage < maxDimPage;
            this.buttonList.add(nextDim);
        }
        List<FoxScrollPackage.Entry> current = byDim.get(selectedDim);
        if (current != null && current.size() > PER_PAGE) {
            GuiButton prev = new GuiButton(900, left + 205, top + 194, 24, 20, "<");
            prev.enabled = page > 0;
            this.buttonList.add(prev);
            GuiButton next = new GuiButton(901, left + 233, top + 194, 24, 20, ">");
            next.enabled = (page + 1) * PER_PAGE < current.size();
            this.buttonList.add(next);
        }
        if (current != null) {
            for (int i = 0; i < PER_PAGE; i++) {
                int idx = page * PER_PAGE + i;
                if (idx >= current.size()) break;
                this.buttonList.add(new GuiButton(200 + i, left + 350, top + 7 + i * 38, 60, 20,
                        I18n.format("gui.touhou_little_maid.fox_scroll.track")));
            }
        }
        this.buttonList.add(new GuiButton(999, left + 275, top + 194, 140, 20,
                I18n.format("gui.touhou_little_maid.return")));
    }

    @Override
    public void actionPerformed(GuiButton button) {
        if (button.id == 999) { this.mc.displayGuiScreen(null); return; }
        if (button.id == 1000) { if (dimPage > 0) { dimPage--; rebuildButtons(); } return; }
        if (button.id == 1001) { dimPage++; rebuildButtons(); return; }
        if (button.id == 900) { if (page > 0) { page--; rebuildButtons(); } return; }
        if (button.id == 901) { page++; rebuildButtons(); return; }
        if (button.id >= 100 && button.id < 1100) {
            int idx = button.id - 100;
            if (idx >= 0 && idx < dims.size()) {
                selectedDim = dims.get(idx);
                page = 0;
                dimPage = idx / DIMS_PER_PAGE;
                rebuildButtons();
            }
            return;
        }
        if (button.id >= 200 && button.id < 300) {
            List<FoxScrollPackage.Entry> current = byDim.get(selectedDim);
            int idx = page * PER_PAGE + (button.id - 200);
            if (current != null && idx >= 0 && idx < current.size()) {
                FoxScrollPackage.Entry e = current.get(idx);
                MaidSkinNetwork.CHANNEL.sendToServer(new SetScrollPackage(e.dim, e.x, e.y, e.z));
            }
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == 1) this.mc.displayGuiScreen(null);
    }

    @Override
    public boolean doesGuiPauseGame() { return false; }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        int left = (this.width - 420) / 2;
        int top = (this.height - 236) / 2;
        drawRect(left - 4, top - 22, left + 422, top + 220, 0xB010141C);
        String title = I18n.format(tombstone
                ? "gui.touhou_little_maid.fox_scroll.title_tombstone"
                : "gui.touhou_little_maid.fox_scroll.title_maid");
        drawCenteredString(this.fontRenderer, title, left + 210, top - 15, 0xFFAA00);

        List<FoxScrollPackage.Entry> current = byDim.get(selectedDim);
        if (current == null || current.isEmpty()) {
            drawCenteredString(this.fontRenderer,
                    I18n.format("gui.touhou_little_maid.fox_scroll.empty"),
                    left + 285, top + 90, 0xFF5555);
        } else {
            int totalPages = (current.size() - 1) / PER_PAGE + 1;
            drawString(this.fontRenderer, (page + 1) + "/" + totalPages,
                    left + 160, top + 200, 0xAAAAAA);
            int curDim = this.mc.player != null ? this.mc.player.dimension : 0;
            int rowTop = top;
            for (int i = page * PER_PAGE; i < Math.min(current.size(), page * PER_PAGE + PER_PAGE); i++) {
                FoxScrollPackage.Entry e = current.get(i);
                drawRect(left + 152, rowTop, left + 416, rowTop + 34, 0xEF38404A);
                drawString(this.fontRenderer, e.name, left + 158, rowTop + 3, 0xFFAA00);
                drawString(this.fontRenderer, I18n.format(
                        "gui.touhou_little_maid.fox_scroll.position", e.x, e.y, e.z),
                        left + 158, rowTop + 13, 0xAAAAAA);
                String dist = e.dim == curDim && this.mc.player != null
                        ? I18n.format("gui.touhou_little_maid.fox_scroll.distance", (int) Math.sqrt(
                            (e.x - this.mc.player.posX) * (e.x - this.mc.player.posX)
                          + (e.z - this.mc.player.posZ) * (e.z - this.mc.player.posZ)))
                        : I18n.format("gui.touhou_little_maid.fox_scroll.other_dim");
                drawString(this.fontRenderer, dist, left + 158, rowTop + 23, 0xAAAAAA);
                rowTop += 38;
            }
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }
}
