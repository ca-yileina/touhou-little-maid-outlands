package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiClip;
import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiSprite;
import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.FlatColorButton;
import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.TouhouImageButton;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiSession;
import com.github.tartaricacid.touhoulittlemaid.network.MaidSkinNetwork;
import com.github.tartaricacid.touhoulittlemaid.network.MaidSkinPacket;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.init.Items;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ResourceLocation;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * <b>换肤页（v91 按上游 26.1 重做）</b> —— 逐项对齐
 * {@code AbstractModelGui / MaidModelGui} 的坐标与信息层。
 *
 * <p>布局全部来自上游源码（{@code startX = width/2 + 50, startY = height/2}）：
 * <pre>
 *   主背景   skin_select.png       (startX-128, startY-80, 256×180)
 *   右侧栏   skin_select_side.png  (startX+122,  startY-80, 24×180)
 *   包页签   7 个, (startX-98+28*i, startY-108/-105, 28×31/28×25)
 *   包头像   16×16, (startX-92+28*i, startY-98)  ← drawTabIcon
 *   页码     (startX, startY-118) 居中              ← drawPackInfoText
 *   关闭     (startX+122, startY-97, 21×17)
 *   翻页     (startX-119 / startX+99, startY-101, 20×20)
 *   滚动滑块 (startX+126, startY-61+127*progress, 12×15)
 *   搜索页签 (startX-121, startY+100, 24×21)
 *   搜索框   (startX-96, startY+101, 216×18)
 *   模型格   11 列 × 5 行，起点 (startX-108, startY-61)，步长 20/30，15×24
 *   左侧信息 (startX-128)/2 居中，自 startY-80 起逐行 +10 ← drawPackInfoText
 *   左侧实体 (startX-128)/2, 脚底 startY+90, scale 45      ← drawLeftEntity
 * </pre>
 *
 * <p><b>v91 三个变化</b>：
 * <ol>
 *   <li><b>顶部包头像</b>：上游每个页签画资源包自己的 {@code icon} PNG。
 *       之前这里只有纯灰页签底 + 手写序号，就是用户截图里「一排空白灰方块」。
 *       现在通过 {@link SkinTextureBinder#bindPackIcon} 绑定包内
 *       {@code maid_icon.png}，外面套白色立体边框，缺图标回落
 *       {@code empty_model_pack_icon.png}。</li>
 *   <li><b>左侧信息卡</b>：包名(白) / 描述(灰) / 作者(金) / 版本(青) /
 *       日期(绿)，居中于左半区，与上游 {@code drawPackInfoText} 同色同行高；
 *       再加一个白色「颜文字气泡」按钮，点击可展开/收起信息卡，
 *       hover 显示包的完整描述与授权信息。</li>
 *   <li><b>同屏重建</b>：所有交互改用 {@link #rebuild()}（只清按钮重建），
 *       不再 {@code MaidScreenFactory.refresh()} 换整个 Screen —— 上游
 *       {@code init()} 也是在<b>同一个 Screen 对象</b>上 {@code clearWidgets()}
 *       重建，状态字段全部保留。换屏会丢搜索框焦点、丢页签选中反馈，
 *       实机表现就是「点了没反应」。</li>
 * </ol>
 *
 * <p>模型预览仍用 {@link GuiInventory#drawEntityOnScreen} 渲染真实皮肤实体，
 * 并通过 {@link GuiClip}（LWJGL3 {@code glScissor}）裁剪，避免第三方 Bedrock
 * 模型的旋转装饰件展开成巨大扇形盖住整个界面。
 */
public final class GuiMaidSkin extends GuiMaidBase {

    private static final int BTN_FIRST_MODEL = 100;
    private static final int BTN_TAB_FIRST = 10;
    private static final int BTN_CLOSE = 20;
    private static final int BTN_SCROLL_UP = 23;
    private static final int BTN_SCROLL_DOWN = 24;
    private static final int BTN_SEARCH_TAB = 25;
    private static final int BTN_PREV_PACK_PAGE = 26;
    private static final int BTN_NEXT_PACK_PAGE = 27;
    /** v91：左侧「包信息」气泡按钮。 */
    private static final int BTN_INFO_BUBBLE = 28;

    private static final int MODEL_PER_ROW = 11;
    private static final int MODEL_ROWS = 5;
    private static final int PACK_PER_PAGE = 7;

    /** 上游 drawPackInfoText 的配色（ChatFormatting 等价 ARGB）。 */
    private static final int COLOR_PACK_NAME = 0xFFFFFFFF;
    private static final int COLOR_DESC = 0xFF777777;
    private static final int COLOR_AUTHOR = 0xFFFFAA00;   // GOLD
    private static final int COLOR_VERSION = 0xFF00AAAA;  // DARK_AQUA
    private static final int COLOR_DATE = 0xFF55FF55;     // GREEN

    private int startX;
    private int startY;
    private int packPage;
    private List<String> models = List.of();
    private EntityMaid previewEntity;
    /** 缩略图按 modelId 缓存独立实体，避免复用大预览实体导致每格显示同一皮肤且静止。 */
    private final java.util.Map<String, EntityMaid> thumbnailEntities = new java.util.HashMap<>();
    /** 信息卡是否展开；气泡按钮切换。默认展开，等同上游截图。 */
    private boolean infoExpanded = true;

    public GuiMaidSkin(MaidGuiSession session) { super(session); }

    /** 每帧推进预览/缩略实体时间，驱动眨眼、呼吸与摆臂，避免换肤页完全静止。 */
    @Override
    public void updateScreen() {
        super.updateScreen();
        if (previewEntity != null) previewEntity.ticksExisted++;
        for (EntityMaid thumbnail : thumbnailEntities.values()) thumbnail.ticksExisted++;
    }

    /** 每格缩略图用独立实体，modelId 固定；world 变更时重建（旧实体贴图绑定会失效）。 */
    private EntityMaid thumbnailFor(String id) {
        EntityMaid thumbnail = thumbnailEntities.get(id);
        if (thumbnail == null || thumbnail.world != this.mc.world) {
            thumbnail = new EntityMaid(this.mc.world);
            thumbnail.setModelId(id);
            thumbnailEntities.put(id, thumbnail);
        }
        return thumbnail;
    }

    @Override
    public void initGui() {
        // 与 GuiMaidDownload 同理：先适配逻辑尺寸再算原点
        prepareUi();
        this.startX = this.width / 2 + 50;
        this.startY = this.height / 2;
        this.packPage = session.packIndex() / PACK_PER_PAGE;
        this.refreshModels();
        super.initGui();
    }

    private void refreshModels() { this.models = session.skinPageModels(); }

    /**
     * v91：在同一个 Screen 上重建按钮，<b>不换屏</b>。
     * 搜索框由 {@code initGui()} 创建一次，这里不动它，因此输入焦点、
     * 光标位置、已输入的文字全部保留（上游 {@code init()} 同语义）。
     */
    private void rebuild() {
        this.buttonList.clear();
        this.refreshModels();
        this.buildButtons();
    }

    @Override
    protected void initSearchField() {
        this.searchField = new GuiTextField(0, this.fontRenderer,
                startX - 96, startY + 101, 216, 18);
        this.searchField.setMaxStringLength(48);
        this.searchField.setText(session.searchText());
        this.searchField.setVisible(session.isSearchMode());
        this.searchField.setFocused(session.isSearchMode());
    }

    @Override
    protected void buildButtons() {
        // 关闭（右上角）
        this.buttonList.add(new TouhouImageButton(BTN_CLOSE, startX + 122, startY - 97,
                21, 17, 58, 201, 18, GuiSprite.SKIN_SELECT));

        // 包页签：每页 7 个。外观（白色立体框 + 16×16 包图标）在 drawContent 里自绘，
        // 这里只放一个透明点击区 —— 这样图标画在 tooltip 之前、tooltip 保持在最上层。
        List<String> packs = session.packIds();
        int tabFrom = packPage * PACK_PER_PAGE;
        int tabTo = Math.min(packs.size(), tabFrom + PACK_PER_PAGE);
        for (int i = tabFrom; i < tabTo; i++) {
            boolean selected = i == session.packIndex();
            int x = startX - 98 + (i - tabFrom) * 28;
            this.buttonList.add(new TabHitButton(BTN_TAB_FIRST + (i - tabFrom), x,
                    selected ? startY - 108 : startY - 105, 28, selected ? 31 : 25));
        }

        // 包分页（上游 addPageButton 的 < / >，深灰方块）：上游总是创建，
        // 只按边界把 active/active 置 false；1.12.2 等价物是 GuiButton.enabled。
        // 之前按条件「不创建」，只有 1 页时整排翻页键消失，与上游截图不符。
        FlatColorButton prevPack = new FlatColorButton(BTN_PREV_PACK_PAGE,
                startX - 119, startY - 101, 20, 20, "<");
        prevPack.enabled = packPage > 0;
        this.buttonList.add(prevPack);
        FlatColorButton nextPack = new FlatColorButton(BTN_NEXT_PACK_PAGE,
                startX + 99, startY - 101, 20, 20, ">");
        nextPack.enabled = tabTo < packs.size();
        this.buttonList.add(nextPack);

        // 模型滚动（上下各一行）
        this.buttonList.add(new TouhouImageButton(BTN_SCROLL_UP, startX + 125, startY - 73,
                14, 10, 24, 15, 10, GuiSprite.SKIN_SELECT_SIDE));
        this.buttonList.add(new TouhouImageButton(BTN_SCROLL_DOWN, startX + 125, startY + 83,
                14, 10, 38, 15, 10, GuiSprite.SKIN_SELECT_SIDE));

        // 搜索页签
        if (session.isSearchMode()) {
            this.buttonList.add(new TouhouImageButton(BTN_SEARCH_TAB, startX - 121, startY + 96,
                    24, 26, 145, 194, 0, GuiSprite.SKIN_SELECT));
        } else {
            this.buttonList.add(new TouhouImageButton(BTN_SEARCH_TAB, startX - 121, startY + 100,
                    24, 21, 145, 220, 0, GuiSprite.SKIN_SELECT));
        }

        // v91：左侧「包信息」气泡按钮（上游截图里那个白色颜文字气泡）。
        // 放在信息卡下方、大女仆预览头顶之上；-22 是实测不压住模型头顶的位置。
        int sideMiddleX = (startX - 128) / 2;
        this.buttonList.add(new BubbleButton(BTN_INFO_BUBBLE,
                sideMiddleX - 40, startY - 22, 80, 26));

        // 55 个模型格
        int count = Math.min(models.size(), MODEL_PER_ROW * MODEL_ROWS);
        for (int i = 0; i < count; i++) {
            int col = i % MODEL_PER_ROW;
            int row = i / MODEL_PER_ROW;
            this.buttonList.add(new TouhouImageButton(BTN_FIRST_MODEL + i,
                    startX - 108 + col * 20, startY - 61 + row * 30,
                    15, 24, 41, 201, 24, GuiSprite.SKIN_SELECT));
        }
    }

    @Override
    protected void onButton(GuiButton button) throws IOException {
        if (button.id >= BTN_FIRST_MODEL) {
            String modelId = session.selectSkin(button.id - BTN_FIRST_MODEL);
            if (modelId != null) {
                // 对齐 26.1 MaidModelPackage：点击即发包换肤
                MaidSkinNetwork.CHANNEL.sendToServer(new MaidSkinPacket(session.maidId(), modelId));
            }
            return;
        }
        if (button.id >= BTN_TAB_FIRST && button.id < BTN_TAB_FIRST + PACK_PER_PAGE) {
            // 上游 addTabButton：点其他页签会清空搜索状态
            session.setSearchMode(false);
            if (this.searchField != null) {
                this.searchField.setText("");
                this.searchField.setVisible(false);
                this.searchField.setFocused(false);
            }
            session.selectPack(packPage * PACK_PER_PAGE + (button.id - BTN_TAB_FIRST));
            rebuild();
            return;
        }
        switch (button.id) {
            case BTN_CLOSE -> MaidScreenFactory.backToMain();
            case BTN_SCROLL_UP -> { session.prevSkinPage(); rebuild(); }
            case BTN_SCROLL_DOWN -> { session.nextSkinPage(); rebuild(); }
            case BTN_PREV_PACK_PAGE -> {
                packPage = Math.max(0, packPage - 1);
                session.selectPack(packPage * PACK_PER_PAGE);
                rebuild();
            }
            case BTN_NEXT_PACK_PAGE -> {
                packPage = packPage + 1;
                session.selectPack(packPage * PACK_PER_PAGE);
                rebuild();
            }
            case BTN_SEARCH_TAB -> {
                boolean mode = !session.isSearchMode();
                session.setSearchMode(mode);
                if (this.searchField != null) {
                    this.searchField.setVisible(mode);
                    this.searchField.setFocused(mode);
                    if (!mode) this.searchField.setText("");
                }
                rebuild();
            }
            case BTN_INFO_BUBBLE -> this.infoExpanded = !this.infoExpanded;
            default -> { }
        }
    }

    @Override
    protected void onSearchChanged(String text) {
        session.setSearchText(text);
        rebuild();
    }

    @Override
    protected void drawContent(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GuiSprite.blit(GuiSprite.SKIN_SELECT, startX - 128, startY - 80, 0, 0, 256, 180);
        GuiSprite.blit(GuiSprite.SKIN_SELECT_SIDE, startX + 122, startY - 80, 0, 0, 24, 180);
        drawScrollThumb();

        drawLeftEntity(mouseX, mouseY);
        drawModelEntities();

        // 文字层画在实体之后（与上游 extractRenderState 顺序一致）
        drawTopPageNumber();
        drawPackInfoCard();
        // 页签外观自绘（在按钮之前），保证 drawTooltips 的提示浮在最上层
        drawPackTabs();
    }

    /** 上游 drawScrollSide：右侧 127px 轨道里按当前进度画 12×15 滑块。 */
    private void drawScrollThumb() {
        int maxPage = session.maxSkinPage();
        float progress = maxPage <= 0 ? 0.0F : (float) session.skinPage() / maxPage;
        int thumbY = startY - 61 + Math.round(127 * progress);
        int u = maxPage > 0 ? 24 : 36;
        GuiSprite.blit(GuiSprite.SKIN_SELECT_SIDE, startX + 126, thumbY, u, 0, 12, 15);
    }

    /** 上游 drawPackInfoText 末尾：{@code pageIndex+1 / pageSize} 居中在顶部。 */
    private void drawTopPageNumber() {
        String page = (packPage + 1) + "/" + (session.maxPackIndex() / PACK_PER_PAGE + 1);
        this.fontRenderer.drawString(page,
                startX - this.fontRenderer.getStringWidth(page) / 2, startY - 118,
                COLOR_PACK_NAME, false);
    }

    /**
     * 上游 {@code drawPackInfoText}：包名(白) / 描述(灰) / 作者(金) /
     * 版本(青) / 日期(绿)，全部<b>居中于左半区</b> {@code (startX-128)/2}，
     * 从 {@code startY-80} 起逐行 +10。
     *
     * <p>搜索模式下没有「当前包」语义（{@link MaidGuiSession#currentPack()}
     * 返回 {@code null}），退化成一行「搜索结果」占位，不画空字段。
     */
    private void drawPackInfoCard() {
        int centerX = (startX - 128) / 2;
        int maxWidth = Math.max(60, (startX - 128) - 20);
        int y = startY - 80;
        SkinPack pack = session.currentPack();

        if (pack == null) {
            String hint = session.isSearchMode()
                    ? tr("gui.touhou_little_maid.skin.text.search_mode", "搜索全部模型")
                    : tr("gui.touhou_little_maid.skin.text.no_pack", "暂无资源包");
            for (String line : wrap(hint, maxWidth)) {
                y += 10;
                drawCentered(line, centerX, y, COLOR_PACK_NAME);
            }
            return;
        }

        // 包名（上游会按宽度折行）
        for (String line : wrap(pack.packName(), maxWidth)) {
            y += 10;
            drawCentered(line, centerX, y, COLOR_PACK_NAME);
        }

        if (!infoExpanded) return; // 气泡收起时只留包名

        // 描述（灰），最多 3 行，避免长描述把信息卡拉到实体上
        int descLines = 0;
        for (String raw : pack.description()) {
            if (raw == null || raw.isBlank() || descLines >= 3) break;
            for (String line : wrap(raw, maxWidth)) {
                if (descLines >= 3) break;
                y += 10;
                drawCentered(line, centerX, y, COLOR_DESC);
                descLines++;
            }
        }

        // 作者（金）：上游是 textList.toString()，即 [A, B]
        if (!pack.author().isEmpty()) {
            String authors = "[" + String.join(", ", pack.author()) + "]";
            for (String line : wrap(authors, maxWidth)) {
                y += 10;
                drawCentered(line, centerX, y, COLOR_AUTHOR);
            }
        }
        // 版本（青）/ 日期（绿）
        if (!pack.version().isBlank()) {
            y += 10;
            drawCentered(formatLine("gui.touhou_little_maid.skin.text.version",
                    "版本：%s", pack.version()), centerX, y, COLOR_VERSION);
        }
        if (!pack.date().isBlank()) {
            y += 10;
            drawCentered(formatLine("gui.touhou_little_maid.skin.text.date",
                    "日期：%s", pack.date()), centerX, y, COLOR_DATE);
        }
    }

    private void drawCentered(String text, int centerX, int y, int color) {
        if (text == null || text.isEmpty()) return;
        String t = this.fontRenderer.trimStringToWidth(text, Math.max(60, (startX - 128) - 20));
        this.fontRenderer.drawString(t, centerX - this.fontRenderer.getStringWidth(t) / 2,
                y, color, false);
    }

    /** 1.12.2 的按宽度折行（对应上游 font.getSplitter().splitLines）。 */
    private List<String> wrap(String text, int maxWidth) {
        if (text == null || text.isEmpty()) return List.of();
        return this.fontRenderer.listFormattedStringToWidth(text, maxWidth);
    }

    /**
     * 语言键里含 {@code %s}，必须<b>把参数一起传给 {@code I18n.format}</b>。
     *
     * <p>不能走基类的 {@code tr(key, fallback)}：它内部是
     * {@code I18n.format(key)}（不传参数），而 1.12.2 的 {@code I18n.format}
     * 会对取到的模板直接做 {@code String.format(s, parameters)} —— 模板含
     * {@code %s} 却没有参数时抛 {@code MissingFormatArgumentException}，
     * 被吞掉后返回字面量 {@code "Format error: 版本：%s"}。这正是 v91 首轮
     * 真机截图里「Format error: 版本:1.20.1」的来源。
     */
    private String formatLine(String key, String fallback, String arg) {
        if (I18n.hasKey(key)) {
            try {
                return I18n.format(key, arg);
            } catch (RuntimeException ignored) {
                // 语言文件损坏时落到下面的兜底
            }
        }
        try {
            return String.format(fallback, arg);
        } catch (RuntimeException e) {
            return fallback.replace("%s", arg);
        }
    }

    /**
     * 26.1 {@code MaidModelGui#drawLeftEntity}：屏幕左半区中央画当前选中的大模型。
     * 上游框是 {@code centerX±100}、{@code middleY-100 .. middleY+200}，scale 45；
     * 1.12.2 按脚底锚点换算后脚底 = {@code startY+90}。
     */
    private void drawLeftEntity(int mouseX, int mouseY) {
        EntityMaid preview = preview();
        if (preview == null) return;
        String modelId = displayModelId();
        if (modelId.isBlank()) return;
        preview.setModelId(modelId);

        int centerX = (startX - 128) / 2;
        RenderHelper.enableGUIStandardItemLighting();
        // 上方按钮占到 startY+4，给模型保留完整的可见区域。
        int available = Math.min(196, 2 * centerX - 8);
        GuiClip.begin(centerX - available / 2, startY + 5, available, 98, this.uiScale);
        try {
            GuiInventory.drawEntityOnScreen(centerX, startY + 90, MaidPreview.scale(preview, 45, available, 80, true, true),
                    (float) (centerX - mouseX), PreviewSizing.pitchInput(startY + 50 - mouseY), preview);
        } finally {
            GuiClip.end();
            RenderHelper.disableStandardItemLighting();
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    /** 每格渲染真实皮肤实体（走 SkinTextureBinder 的动态贴图）。 */
    private void drawModelEntities() {
        if (this.mc.world == null) return;
        int count = Math.min(models.size(), MODEL_PER_ROW * MODEL_ROWS);
        if (count == 0) return;
        GuiClip.begin(startX - 109, startY - 63, 18, 27, this.uiScale);
        try {
            for (int i = 0; i < count; i++) {
                int posX = startX - 100 + (i % MODEL_PER_ROW) * 20;
                int posY = startY - 38 + (i / MODEL_PER_ROW) * 30;
                GuiClip.move(posX - 9, posY - 25, 18, 27);
                RenderHelper.enableGUIStandardItemLighting();
                EntityMaid thumbnail = thumbnailFor(models.get(i));
                GuiInventory.drawEntityOnScreen(posX, posY, MaidPreview.scale(thumbnail, 12, 18, 25, true, false),
                        0.0F, 0.0F, thumbnail);
            }
        } finally {
            RenderHelper.disableStandardItemLighting();
            GuiClip.end();
        }
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** 左侧大模型要展示的皮肤：优先刚点选的，其次女仆当前皮肤，最后回落内置默认。 */
    private String displayModelId() {
        String selected = session.selectedModelId();
        if (selected != null && !selected.isBlank()) return selected;
        if (this.mc != null && this.mc.world != null) {
            net.minecraft.entity.Entity e = this.mc.world.getEntityByID(session.maidId());
            if (e instanceof EntityMaid current) {
                String id = current.getModelId();
                if (id != null && !id.isBlank()) return id;
            }
        }
        return MaidModelCatalog.get().defaultModelId();
    }

    private EntityMaid preview() {
        if (this.mc.world == null) return null;
        if (this.previewEntity == null || this.previewEntity.world != this.mc.world) {
            this.previewEntity = new EntityMaid(this.mc.world);
            // 对齐上游 MaidModelDetailsGui：预览实体默认主手钻石剑 + 副手盾，
            // 用于在换肤大预览里展示武器/防具挂点。上游靠 MAIN_HAND_SWORD /
            // OFF_HAND_SHIELD 常量在详情 GUI 里装备；这里换肤页没有那排开关，
            // 直接给展示实体装上，保证大预览能看到剑（此前一直是空手）。
            this.previewEntity.setHeldItem(EnumHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
            this.previewEntity.setHeldItem(EnumHand.OFF_HAND, new ItemStack(Items.SHIELD));
        }
        return this.previewEntity;
    }

    /**
     * 上游 {@code drawTabIcon}：在每个包页签里画资源包自己的 16×16 图标，
     * 外面套白色立体边框（选中态更亮）。之前这里只有纯灰页签底 + 手写序号，
     * 正是用户反馈的「顶部一排空白灰方块」。
     *
     * <p>刻意放在 {@code drawContent}（按钮之前）而不是 {@code drawOverlay}：
     * 基类的 {@code drawOverlay} 在 tooltip 之后执行，若在这里画图标，
     * 鼠标悬停页签时弹出的包名提示会被图标盖住。
     */
    private void drawPackTabs() {
        List<String> packs = session.packIds();
        int tabFrom = packPage * PACK_PER_PAGE;
        int tabTo = Math.min(packs.size(), tabFrom + PACK_PER_PAGE);
        for (int i = tabFrom; i < tabTo; i++) {
            boolean selected = i == session.packIndex();
            int x = startX - 98 + (i - tabFrom) * 28;
            int y = selected ? startY - 108 : startY - 105;
            int h = selected ? 31 : 25;
            drawTabFrame(x, y, 28, h, selected);

            // 图标固定 16×16，位置对齐上游 drawTabIcon 的 (startX-92+28*i, startY-98)
            int iconX = startX - 92 + (i - tabFrom) * 28;
            int iconY = startY - 98;
            ResourceLocation icon = SkinTextureBinder.get().bindPackIcon(packs.get(i));
            ResourceLocation tex = icon == null ? GuiSprite.EMPTY_MODEL_PACK : icon;
            GuiSprite.blit(tex, iconX, iconY,
                    0, 0, SkinTextureBinder.ICON_SIZE, SkinTextureBinder.ICON_SIZE,
                    SkinTextureBinder.ICON_SIZE, SkinTextureBinder.ICON_SIZE);
        }
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** 白色立体小方块：外描深灰、上/左高光、下/右阴影，选中态纯白粗边 + 淡蓝内底。 */
    private void drawTabFrame(int x, int y, int w, int h, boolean selected) {
        int outer = selected ? 0xFFFFFFFF : 0xFF3A3A3A;
        int inner = selected ? 0xFFC6DCF5 : 0xFF8C8C8C;
        int hi = selected ? 0xFFFFFFFF : 0xFFE8E8E8;
        int lo = selected ? 0xFF9FB6CC : 0xFF4A4A4A;

        Gui.drawRect(x, y, x + w, y + h, outer);
        Gui.drawRect(x + 2, y + 2, x + w - 2, y + h - 2, inner);
        // 上 / 左高光
        Gui.drawRect(x + 1, y + 1, x + w - 1, y + 2, hi);
        Gui.drawRect(x + 1, y + 1, x + 2, y + h - 1, hi);
        // 下 / 右阴影
        Gui.drawRect(x + 1, y + h - 2, x + w - 1, y + h - 1, lo);
        Gui.drawRect(x + w - 2, y + 1, x + w - 1, y + h - 1, lo);
    }

    @Override
    protected void drawTooltips(int mouseX, int mouseY) {
        // 模型格：显示本地化模型名 / id / 操作提示
        for (GuiButton button : this.buttonList) {
            if (button.id < BTN_FIRST_MODEL) continue;
            if (mouseX >= button.x && mouseX <= button.x + button.width
                    && mouseY >= button.y && mouseY <= button.y + button.height) {
                int index = button.id - BTN_FIRST_MODEL;
                if (index < models.size()) {
                    String id = models.get(index);
                    String name = MaidModelCatalog.get().displayName(id);
                    drawHoveringText(List.of(name, id,
                            tr("gui.touhou_little_maid.skin.tooltips.click", "点击立即换肤")),
                            mouseX, mouseY);
                }
                return;
            }
        }
        // 包页签：包名（上游 drawTooltips 的 tab 分支）
        List<String> packs = session.packIds();
        int tabFrom = packPage * PACK_PER_PAGE;
        int tabTo = Math.min(packs.size(), tabFrom + PACK_PER_PAGE);
        for (int i = tabFrom; i < tabTo; i++) {
            int x = startX - 98 + (i - tabFrom) * 28;
            if (mouseX >= x && mouseX < x + 28
                    && mouseY >= startY - 108 && mouseY < startY - 77) {
                SkinPack p = session.packAt(i);
                String name = p == null ? packs.get(i) : p.packName();
                drawHoveringText(List.of(name), mouseX, mouseY);
                return;
            }
        }
        // 气泡按钮：包的完整描述 + 授权（信息卡折行被截掉的部分在这里补全）
        GuiButton bubble = findButton(BTN_INFO_BUBBLE);
        if (bubble != null && mouseX >= bubble.x && mouseX < bubble.x + bubble.width
                && mouseY >= bubble.y && mouseY < bubble.y + bubble.height) {
            SkinPack pack = session.currentPack();
            List<String> tip = new ArrayList<>();
            if (pack == null) {
                tip.add(tr("gui.touhou_little_maid.skin.text.no_pack", "暂无资源包"));
            } else {
                tip.add(pack.packName());
                for (String d : pack.description()) {
                    if (d != null && !d.isBlank()) tip.add(d);
                }
                if (!pack.version().isBlank()) {
                    tip.add(formatLine("gui.touhou_little_maid.skin.text.version",
                            "版本：%s", pack.version()));
                }
                if (!pack.date().isBlank()) {
                    tip.add(formatLine("gui.touhou_little_maid.skin.text.date",
                            "日期：%s", pack.date()));
                }
                tip.add(tr("gui.touhou_little_maid.skin.tooltips.bubble", "点击展开/收起包信息"));
            }
            drawHoveringText(tip, mouseX, mouseY);
        }
    }

    private GuiButton findButton(int id) {
        for (GuiButton b : this.buttonList) {
            if (b.id == id) return b;
        }
        return null;
    }

    /**
     * 包页签的透明点击区：外观（白色立体框 + 图标）由 {@link #drawPackTabs()}
     * 统一自绘，这里只负责命中判定与 hover 状态，不画任何东西。
     *
     * <p>为什么不让 {@link TouhouImageButton} 画上游页签底图：那两块
     * {@code (116,194)/(116,224)} 实测是纯灰、没有任何图标，只画底图正是
     * 用户截图里「顶部一排空白灰方块」的来源。
     */
    private static final class TabHitButton extends GuiButton {

        TabHitButton(int id, int x, int y, int w, int h) {
            super(id, x, y, w, h, "");
        }

        @Override
        public void drawButton(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
            if (!this.visible) return;
            this.hovered = mouseX >= this.x && mouseY >= this.y
                    && mouseX < this.x + this.width && mouseY < this.y + this.height;
        }
    }

    /** 上游截图里那个白色「颜文字」气泡：点击切换信息卡，hover 显示包详情。 */
    private static final class BubbleButton extends GuiButton {

        BubbleButton(int id, int x, int y, int w, int h) {
            super(id, x, y, w, h, "");
        }

        @Override
        public void drawButton(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
            if (!this.visible) return;
            this.hovered = mouseX >= this.x && mouseY >= this.y
                    && mouseX < this.x + this.width && mouseY < this.y + this.height;
            int x0 = this.x, y0 = this.y;
            int x1 = x0 + this.width, y1 = y0 + this.height - 5;
            int frame = this.hovered ? 0xFF9FC6F5 : 0xFF3A3A3A;

            // 圆角白气泡：外框 + 内白底
            Gui.drawRect(x0 + 2, y0, x1 - 2, y1, frame);
            Gui.drawRect(x0, y0 + 2, x1, y1 - 2, frame);
            Gui.drawRect(x0 + 2, y0 + 1, x1 - 2, y1 - 1, 0xFFFFFFFF);
            Gui.drawRect(x0 + 1, y0 + 3, x1 - 1, y1 - 3, 0xFFFFFFFF);
            // 下方小尖角
            int cx = x0 + this.width / 2;
            for (int i = 0; i < 5; i++) {
                Gui.drawRect(cx - 4 + i, y1 + i, cx + 5 - i, y1 + i + 1, frame);
                Gui.drawRect(cx - 3 + i, y1 + i, cx + 4 - i, y1 + i + 1, 0xFFFFFFFF);
            }
            // 颜文字（纯 ASCII + 中文「人」，1.12.2 字体一定能显示）
            String face = "(^人^)";
            int tw = mc.fontRenderer.getStringWidth(face);
            mc.fontRenderer.drawString(face, x0 + (this.width - tw) / 2, y0 + 8,
                    0xFF222222, false);
        }
    }

    /** 供命令/调试打印当前布局，便于真机核对坐标。 */
    public String debugLayout() {
        return String.format(Locale.ROOT,
                "skin gui: middle=(%d,%d) pack=%d/%d page=%d/%d models=%d icons=%d info=%s",
                startX, startY, session.packIndex() + 1, session.packIds().size(),
                session.skinPage() + 1, session.maxSkinPage() + 1, models.size(),
                com.github.tartaricacid.touhoulittlemaid.skin.SkinPackIconStore.size(),
                infoExpanded ? "expanded" : "collapsed");
    }
}
