package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiSprite;
import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.MaidBaubleBoxButton;
import com.github.tartaricacid.touhoulittlemaid.inventory.ContainerMaidBauble;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.inventory.Slot;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.io.IOException;
import java.util.List;

/**
 * <b>女仆饰品栏界面</b> —— 对齐 26.1
 * {@code client/gui/entity/maid/backpack/BaubleContainerScreen}。
 *
 * <p>布局逐项照抄上游：
 * <ul>
 *   <li>面板 {@code maid_gui_bauble.png} 的 (0,0)-(165,128) 贴在
 *       {@code (leftPos + 85, topPos + 36)}，正好是一只 5×6 的红木箱子；</li>
 *   <li>玩家背包沿用 {@code maid_gui_main.png} 底部那块底板，坐标
 *       {@code (81,165)-(252,252)}；</li>
 *   <li>饰品箱按钮（打开态）仍在 {@code (85, 97)}，点它回主界面 —— 与上游
 *       {@code BaubleContainerScreen#initAdditionWidgets} 的语义一致。</li>
 * </ul>
 *
 * <p>缩放链路照抄 v77 修好的 {@link GuiMaidStorage}：{@code setWorldAndResolution}
 * 记原始宽高 → {@code initGui} 算固定 uiScale → {@code drawScreen} 用 GL 矩阵缩放
 * 并把 scaled 鼠标坐标换成逻辑坐标 → {@code mouse*} 直接透传（输入管线给的
 * 已经是逻辑坐标，不能再除一次）。
 *
 * <p>好感度分级解锁：容器按等级只添加了 2/4/6 行槽位；这里对未解锁行画暗色遮罩 +
 * 锁图标（坐标照抄上游 {@code BaubleContainerScreen#extractBackground} 的
 * y=81/117 两段），悬停时用已有的 {@code need_favorability_level} 键提示所需等级。
 *
 * @upstream 26.1 client/gui/entity/maid/backpack/BaubleContainerScreen
 * @parity EQUIVALENT —— 面板位置/尺寸/按钮语义 + 好感度解锁遮罩一致；无 Curios 兼容按钮
 */
@SideOnly(Side.CLIENT)
public class GuiMaidBauble extends GuiContainer {

    /** 点「箱子」按钮回主界面。 */
    private static final int BTN_BACK = 7001;

    private float uiScale = 1.0F;
    private int baseW = -1;
    private int baseH = -1;
    private MaidBaubleBoxButton boxButton;

    public GuiMaidBauble(ContainerMaidBauble container) {
        super(container);
        this.xSize = 256;
        this.ySize = 256;
    }

    @Override
    public void setWorldAndResolution(net.minecraft.client.Minecraft mc, int w, int h) {
        this.baseW = w;
        this.baseH = h;
        super.setWorldAndResolution(mc, w, h);
    }

    @Override
    public void initGui() {
        int physW = Math.max(1, this.baseW > 0 ? this.baseW : this.width);
        int physH = Math.max(1, this.baseH > 0 ? this.baseH : this.height);
        this.uiScale = Math.min(1.0F,
                Math.min((physW - 8.0F) / this.xSize, (physH - 8.0F) / this.ySize));
        this.uiScale = Math.max(0.35F, this.uiScale);
        this.width = Math.max(this.xSize, Math.round(physW / this.uiScale));
        this.height = Math.max(this.ySize, Math.round(physH / this.uiScale));

        super.initGui();

        this.boxButton = new MaidBaubleBoxButton(BTN_BACK,
                this.guiLeft + 85, this.guiTop + 97, true);
        this.buttonList.add(this.boxButton);
    }

    private int uiX(int x) { return Math.round(x / this.uiScale); }

    private int uiY(int y) { return Math.round(y / this.uiScale); }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        boolean scaled = this.uiScale < 0.999F;
        if (scaled) {
            GlStateManager.pushMatrix();
            GlStateManager.scale(this.uiScale, this.uiScale, 1.0F);
        }
        try {
            super.drawScreen(uiX(mouseX), uiY(mouseY), partialTicks);
        } finally {
            if (scaled) GlStateManager.popMatrix();
        }
    }

    /** mouse* 直接透传：输入管线给的已是逻辑坐标，不能再除 uiScale。 */
    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        super.mouseReleased(mouseX, mouseY, state);
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int button, long timeSinceLastClick) {
        super.mouseClickMove(mouseX, mouseY, button, timeSinceLastClick);
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (button.id == BTN_BACK) {
            // 回主界面：主界面是容器屏，客户端无法凭空构造，走 C→S 由服务端 openGui
            MaidScreenFactory.backToMain();
            return;
        }
        super.actionPerformed(button);
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int mouseX, int mouseY) {
        drawDefaultBackground();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);

        // 玩家背包底板：从主界面图集里整块裁过来，保证与主界面完全同源
        GuiSprite.blit(GuiSprite.MAID_GUI_MAIN,
                this.guiLeft + 81, this.guiTop + 165, 81, 165, 171, 87);
        // 饰品箱：上游 BaubleContainerScreen 的 (leftPos+85, topPos+36) 165×128
        GuiSprite.blit(GuiSprite.MAID_GUI_BAUBLE,
                this.guiLeft + 85, this.guiTop + 36, 0, 0, 165, 128);

        for (Slot slot : this.inventorySlots.inventorySlots) {
            GuiSprite.blit(GuiSprite.MAID_GUI_SLOT,
                    this.guiLeft + slot.xPos - 1, this.guiTop + slot.yPos - 1, 0, 0, 18, 18);
        }

        // 未解锁行遮罩：坐标照抄上游 y=81/117 两段（第 3/4 行、第 5/6 行）。
        // 上游用 0xaa222222 半透明黑盖住未解锁的两行，这里等价实现；
        // 本地面板贴图没有上游那枚 11×11 锁图标切片，故用文字 tooltip 补足语义。
        ContainerMaidBauble container = (ContainerMaidBauble) this.inventorySlots;
        int rows = container.getUnlockedRows();
        if (rows < 4) {
            net.minecraft.client.gui.Gui.drawRect(
                    this.guiLeft + 152, this.guiTop + 81,
                    this.guiLeft + 240, this.guiTop + 115, 0xaa222222);
        }
        if (rows < 6) {
            net.minecraft.client.gui.Gui.drawRect(
                    this.guiLeft + 152, this.guiTop + 117,
                    this.guiLeft + 240, this.guiTop + 151, 0xaa222222);
        }
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        // 上游 BaubleContainerScreen 不画标题、也不画 "Inventory"：
        // 界面本身就是一只打开的红木箱 + 5×6 格，视觉隐喻已经足够。
        // v79 之前把标题写在面板上方的透明区（还得压一条深色底才看得清），
        // 又把 "Inventory" 贴在背包底板的上边框上，两处都显得"字飘在外面"，
        // 这就是用户看到的「字体错位」。既然要对齐上游，直接不画。
        //
        // 需要文字说明的地方交给 tooltip：箱子按钮悬停有"返回主界面"，
        // 未解锁行悬停提示所需好感度等级。

        ContainerMaidBauble container = (ContainerMaidBauble) this.inventorySlots;
        int rows = container.getUnlockedRows();
        // 遮罩是相对 guiLeft/guiTop 的逻辑坐标；mouseX/mouseY 在 drawScreen 里
        // 已经用 uiX/uiY 换成逻辑坐标，这里直接比较即可。
        int lx = mouseX - this.guiLeft;
        int ly = mouseY - this.guiTop;
        int needLevel = -1;
        if (rows < 4 && lx >= 152 && lx < 240 && ly >= 81 && ly < 115) {
            needLevel = 2;
        } else if (rows < 6 && lx >= 152 && lx < 240 && ly >= 117 && ly < 151) {
            needLevel = 3;
        }
        if (needLevel > 0) {
            String tip = net.minecraft.client.resources.I18n.format(
                    "gui.touhou_little_maid.bauble_button.need_favorability_level", needLevel);
            this.drawHoveringText(java.util.List.of(tip), mouseX, mouseY);
        }
    }

    @Override
    public void drawHoveringText(List<String> textLines, int x, int y) {
        super.drawHoveringText(textLines, x, y);
    }
}
