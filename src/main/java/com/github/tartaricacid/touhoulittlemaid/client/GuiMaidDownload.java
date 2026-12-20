package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.client.gui.GuiSprite;
import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.FlatColorButton;
import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.PackInfoButton;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiSession;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiTab;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackInfo;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackManager;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackRegistry;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.GuiYesNo;
import net.minecraft.client.gui.GuiYesNoCallback;
import net.minecraft.client.renderer.GlStateManager;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * <b>皮肤包下载页</b> —— 按 26.1 {@code ModelDownloadGui} 的 420×240 布局复刻。
 *
 * <pre>
 *   面板原点   x=(width-420)/2, y=(height-240)/2
 *   分类按钮   5 个, (x+54*i, y+3, 52×20)
 *   关闭       (x+400, y+2, 20×20)，图标 UV (32,16,16,16)
 *   列表项     4 条, (x, y+26+i*48, 268×46)
 *   打开链接   (x+272, y+50, 20×20)，图标 UV (16,16)
 *   下载       (x+294, y+50, 102×20)
 *   删除       (x+398, y+50, 20×20)，图标 UV (0,16)
 *   搜索框     (x+273, y+78, 144×16)
 *   热门搜索   (x+274, y+102) + (x+274, y+115) 宽 146 自动换行
 *   翻页       (x, y+218, 40×20) / (x+228, y+218, 40×20)
 *   打开文件夹 (x+270, y+218, 150×20)
 *   右面板     (x+270, y+26)-(x+420, y+216), 0xFF232221
 * </pre>
 *
 * <p>数据链路（v36 补齐）：打开本页 → {@link SkinPackManager#ensureInfoLoaded()}
 * 按需拉 {@code info.json}（双线路 + 本地缓存兜底）→ 目录原地刷新 →
 * 列表出现条目。此前这条链只在 {@code /tlm skin refresh} 命令里触发，
 * 所以界面永远是空的 —— 这就是「模型下载功能好像没做」的真实原因。
 */
public final class GuiMaidDownload extends GuiMaidBase implements GuiYesNoCallback {

    private static final int BTN_FIRST_ENTRY = 100;
    private static final int BTN_FIRST_CONDITION = 20;
    private static final int BTN_CLOSE = 30;
    private static final int BTN_PREV_PAGE = 31;
    private static final int BTN_NEXT_PAGE = 32;
    private static final int BTN_OPEN_FOLDER = 33;
    private static final int BTN_DOWNLOAD = 34;
    private static final int BTN_OPEN_LINK = 35;
    private static final int BTN_DELETE = 36;
    private static final int BTN_RETRY = 37;

    private static final int COLOR_TEXT = 0xFFF3EFE0;

    private int x;
    private int y;
    private List<SkinPackInfo> entries = List.of();
    private SkinPackManager.InfoState lastState;
    private int lastCatalogSize = -1;

    public GuiMaidDownload(MaidGuiSession session) { super(session); }

    @Override
    public void initGui() {
        // 原点必须用「适配后的逻辑宽高」算：小窗口下 width 会从 320 放大到 451，
        // 否则 (320-420)/2=-50，整块面板被裁到屏幕左外侧。
        prepareUi();
        this.x = (this.width - 420) / 2;
        this.y = (this.height - 240) / 2;
        // 打开页面就按需拉目录：上游在客户端 setup 阶段无条件拉一次，
        // 移植版改为「进页面时拉」，离线启动不受影响，进页面又有数据。
        if (TouhouLittleMaid.SKINS != null) {
            TouhouLittleMaid.SKINS.ensureInfoLoaded();
            this.lastState = TouhouLittleMaid.SKINS.infoState();
            this.lastCatalogSize = TouhouLittleMaid.SKINS.catalog().size();
        }
        this.refreshEntries();
        super.initGui();
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        SkinPackManager skins = TouhouLittleMaid.SKINS;
        if (skins == null) return;
        // 目录从「拉取中」变成「就绪/失败」、或条目数变了 → 重建列表按钮
        SkinPackManager.InfoState state = skins.infoState();
        int size = skins.catalog().size();
        if (state != this.lastState || size != this.lastCatalogSize) {
            this.lastState = state;
            this.lastCatalogSize = size;
            this.refreshEntries();
            MaidScreenFactory.refresh();
        }
    }

    private void refreshEntries() { this.entries = session.downloadPageEntries(); }

    @Override
    protected void initSearchField() {
        this.searchField = new GuiTextField(0, this.fontRenderer,
                x + 273, y + 78, 144, 16);
        this.searchField.setMaxStringLength(48);
        this.searchField.setText(session.downloadKeyword());
    }

    @Override
    protected void buildButtons() {
        MaidGuiSession.Condition[] conditions = MaidGuiSession.Condition.values();
        for (int i = 0; i < conditions.length; i++) {
            String key = "gui.touhou_little_maid.resources_download."
                    + conditions[i].name().toLowerCase(Locale.ROOT);
            FlatColorButton button = new FlatColorButton(BTN_FIRST_CONDITION + i,
                    x + 54 * i, y + 3, 52, 20, tr(key, conditions[i].label()));
            boolean active = session.condition() == conditions[i];
            button.setSelected(active);
            button.enabled = !active;
            this.buttonList.add(button);
        }

        // 面板逻辑宽 420：x+400+32 会探到 x+432，右侧被裁掉 12px。
        // 收进面板内，缩放后整块 UI 才完整落在屏幕上。
        this.buttonList.add(new IconButton(BTN_CLOSE, x + 386, y + 2, 32, 16));

        this.buttonList.add(new FlatColorButton(BTN_OPEN_FOLDER, x + 270, y + 218, 150, 20,
                tr("gui.touhou_little_maid.resources_download.open_folder", "打开资源包文件夹")));

        FlatColorButton prev = new FlatColorButton(BTN_PREV_PAGE, x, y + 218, 40, 20, "<");
        prev.enabled = session.downloadPage() > 0;
        this.buttonList.add(prev);
        FlatColorButton next = new FlatColorButton(BTN_NEXT_PAGE, x + 228, y + 218, 40, 20, ">");
        next.enabled = session.downloadPage() < session.maxDownloadPage();
        this.buttonList.add(next);

        for (int i = 0; i < entries.size(); i++) {
            SkinPackInfo info = entries.get(i);
            PackInfoButton button = new PackInfoButton(BTN_FIRST_ENTRY + i,
                    x, y + 26 + i * 48, info, session.statusOf(info),
                    info.displayName(langCode()), info.displayDesc(langCode()),
                    () -> progressOf(info));
            button.setSelected(session.downloadSelectedOnPage() == i);
            this.buttonList.add(button);
        }

        int selected = session.downloadSelectedOnPage();
        if (selected >= 0 && selected < entries.size()) {
            SkinPackInfo info = entries.get(selected);
            this.buttonList.add(new IconButton(BTN_OPEN_LINK, x + 272, y + 50, 16, 16));
            FlatColorButton download = new FlatColorButton(BTN_DOWNLOAD, x + 294, y + 50, 102, 20,
                    downloadLabel(session.statusOf(info)));
            download.enabled = session.canDownload(info);
            this.buttonList.add(download);
            IconButton delete = new IconButton(BTN_DELETE, x + 398, y + 50, 0, 16);
            delete.enabled = session.statusOf(info) == SkinPackStatus.DOWNLOADED
                    || session.statusOf(info) == SkinPackStatus.NEED_UPDATE;
            this.buttonList.add(delete);
        }

        // 目录为空且已失败 → 给一个重试入口（上游靠重启游戏，这里没必要）
        SkinPackManager skins = TouhouLittleMaid.SKINS;
        if (entries.isEmpty() && skins != null && skins.infoState() == SkinPackManager.InfoState.FAILED) {
            this.buttonList.add(new FlatColorButton(BTN_RETRY, x + 74, y + 132, 120, 20,
                    tr("gui.touhou_little_maid.resources_download.retry", "重试")));
        }
    }

    private int progressOf(SkinPackInfo info) {
        SkinPackManager skins = TouhouLittleMaid.SKINS;
        return skins == null ? -1 : skins.catalog().progressOf(info.fileName());
    }

    private String downloadLabel(SkinPackStatus status) {
        return switch (status) {
            case DOWNLOADED -> tr("gui.touhou_little_maid.resources_download.downloaded", "已下载");
            case DOWNLOADING -> tr("gui.touhou_little_maid.resources_download.downloading", "下载中");
            case NEED_UPDATE -> tr("gui.touhou_little_maid.resources_download.need_update", "需要更新");
            default -> tr("gui.touhou_little_maid.resources_download.not_download", "未下载");
        };
    }

    @Override
    protected void onButton(GuiButton button) throws IOException {
        if (button.id >= BTN_FIRST_CONDITION && button.id < BTN_FIRST_CONDITION + 5) {
            session.setCondition(MaidGuiSession.Condition.values()[
                    button.id - BTN_FIRST_CONDITION]);
            refreshEntries();
            MaidScreenFactory.refresh();
            return;
        }
        if (button.id >= BTN_FIRST_ENTRY) {
            session.selectDownload(button.id - BTN_FIRST_ENTRY);
            MaidScreenFactory.refresh();
            return;
        }
        switch (button.id) {
            case BTN_CLOSE -> MaidScreenFactory.backToMain();
            case BTN_PREV_PAGE -> { session.prevDownloadPage(); MaidScreenFactory.refresh(); }
            case BTN_NEXT_PAGE -> { session.nextDownloadPage(); MaidScreenFactory.refresh(); }
            case BTN_OPEN_FOLDER -> openPackFolder();
            case BTN_DOWNLOAD -> startDownload();
            case BTN_OPEN_LINK -> openWebsite();
            case BTN_DELETE -> confirmDelete();
            case BTN_RETRY -> {
                if (TouhouLittleMaid.SKINS != null) {
                    TouhouLittleMaid.SKINS.refreshInfo();
                    MaidScreenFactory.refresh();
                }
            }
            default -> { }
        }
    }

    @Override
    protected void onSearchChanged(String text) {
        session.setDownloadKeyword(text);
        refreshEntries();
        MaidScreenFactory.refresh();
    }

    @Override
    protected void drawContent(int mouseX, int mouseY, float partialTicks) {
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        Gui.drawRect(0, 0, this.width, this.height, 0xE2000000);
        Gui.drawRect(x + 270, y + 26, x + 420, y + 72, 0xFF232221);
        Gui.drawRect(x + 270, y + 74, x + 420, y + 216, 0xFF232221);
        GlStateManager.disableBlend();

        // 热门搜索（上游 renderSearchBox 的两行固定文案，宽度 146 自动换行）
        this.fontRenderer.drawString(
                tr("gui.touhou_little_maid.resources_download.hot_search", "热门搜索："),
                x + 274, y + 102, 0xFFFFFFFF);
        drawWrapped(tr("gui.touhou_little_maid.resources_download.hot_search_key", ""),
                x + 274, y + 115, 146, 0xFFAAAAAA);

        // 选中条目的包名，居中于右侧面板
        int selected = session.downloadSelectedOnPage();
        if (selected >= 0 && selected < entries.size()) {
            SkinPackInfo info = entries.get(selected);
            String name = this.fontRenderer.trimStringToWidth(
                    info.displayName(langCode()), 140);
            this.fontRenderer.drawString(name,
                    x + 345 - this.fontRenderer.getStringWidth(name) / 2, y + 34, 0xFFFFFFFF);
        }

        String page = (session.downloadPage() + 1) + "/" + (session.maxDownloadPage() + 1);
        this.fontRenderer.drawString(page,
                x + 134 - this.fontRenderer.getStringWidth(page) / 2, y + 223, COLOR_TEXT);

        drawEmptyState();
    }

    /** 搜索框点击穿透提示：上游 {@code textField.setHint} 的等价物（斜体灰字）。 */
    private void drawPlaceholder() {
        if (this.searchField == null) return;
        if (!this.searchField.getText().isEmpty() || this.searchField.isFocused()) return;
        String hint = tr("gui.touhou_little_maid.resources_download.search", "搜索……");
        this.fontRenderer.drawString("\u00a7o" + hint, x + 277, y + 83, 0xFF777777);
    }

    /** 无数据状态：拉取中 / 无匹配 / 失败（上游是红色网络错误提示）。 */
    private void drawEmptyState() {
        if (!entries.isEmpty()) return;
        SkinPackManager skins = TouhouLittleMaid.SKINS;
        SkinPackManager.InfoState state = skins == null
                ? SkinPackManager.InfoState.FAILED : skins.infoState();

        if (state == SkinPackManager.InfoState.LOADING
                || state == SkinPackManager.InfoState.IDLE) {
            String text = tr("gui.touhou_little_maid.resources_download.loading", "正在获取下载列表……");
            this.fontRenderer.drawString(text,
                    x + 134 - this.fontRenderer.getStringWidth(text) / 2, y + 110, 0xFFAAAAAA);
            return;
        }

        // 目录本身有内容、只是当前筛选/搜索没有结果 → 说清楚，别误报成网络故障
        String keyword = session.downloadKeyword();
        boolean hasCatalog = skins != null && skins.catalog().size() > 0;
        if (state == SkinPackManager.InfoState.READY && hasCatalog) {
            String note = tr("gui.touhou_little_maid.resources_download.no_match", "没有匹配的资源包");
            this.fontRenderer.drawString(note,
                    x + 134 - this.fontRenderer.getStringWidth(note) / 2, y + 110, 0xFFAAAAAA);
            return;
        }

        // 失败：红色居中，按 200px 换行，与上游 renderNoDataTips 一致
        String fail = tr("gui.touhou_little_maid.resources_download.fail", "网络好像出了问题……");
        List<String> lines = wrap(fail, 200);
        int ty = y + 100;
        for (String line : lines) {
            this.fontRenderer.drawString(line,
                    x + 134 - this.fontRenderer.getStringWidth(line) / 2, ty, 0xFFFF5555);
            ty += 12;
        }
        String note = keyword == null || keyword.isBlank()
                ? tr("gui.touhou_little_maid.resources_download.fail.tip",
                "检查网络后点「重试」；离线时可把资源包 ZIP 放进 tlm_custom_pack/")
                : tr("gui.touhou_little_maid.resources_download.no_match", "没有匹配的资源包");
        ty += 4;
        for (String line : wrap(note, 240)) {
            this.fontRenderer.drawString(line,
                    x + 134 - this.fontRenderer.getStringWidth(line) / 2, ty, 0xFF888888);
            ty += 12;
        }
    }

    @Override
    protected void drawOverlay(int mouseX, int mouseY, float partialTicks) {
        // 输入框画完再盖 placeholder（上游 renderSearchBox 同样的顺序）
        drawPlaceholder();
        // 图标按钮画在底之后、按钮之中；这里补 hover tooltip，顺序与上游一致
        int selected = session.downloadSelectedOnPage();
        if (selected >= 0 && selected < entries.size()) {
            if (inside(mouseX, mouseY, x + 272, y + 50, 20, 20)) {
                tooltip(mouseX, mouseY, tr("gui.touhou_little_maid.resources_download.open_link",
                        "打开作者的主页网站"));
            } else if (inside(mouseX, mouseY, x + 398, y + 50, 20, 20)) {
                tooltip(mouseX, mouseY, tr("gui.touhou_little_maid.resources_download.delete",
                        "删除资源包"));
            }
        }
        for (GuiButton b : this.buttonList) {
            if (b instanceof PackInfoButton pack && pack.isHovered()) {
                List<String> lines = new ArrayList<>();
                String desc = pack.info().displayDesc(langCode());
                if (!desc.isBlank()) lines.addAll(wrap(desc, 180));
                lines.add("\u00a75\u00a7o" + fmt("gui.touhou_little_maid.resources_download.license",
                        "协议：%s", pack.info().license()));
                tooltipLines(mouseX, mouseY, lines);
                break;
            }
        }
    }

    private static boolean inside(int mx, int my, int rx, int ry, int rw, int rh) {
        return mx >= rx && my >= ry && mx < rx + rw && my < ry + rh;
    }

    private void tooltip(int mx, int my, String text) { tooltipLines(mx, my, List.of(text)); }

    private void tooltipLines(int mx, int my, List<String> lines) {
        if (lines.isEmpty()) return;
        int w = 0;
        for (String line : lines) w = Math.max(w, this.fontRenderer.getStringWidth(line));
        int bx = mx + 8;
        int by = my - 6;
        Gui.drawRect(bx - 3, by - 3, bx + w + 3, by + lines.size() * 10 + 3, 0xF0100010);
        Gui.drawRect(bx - 2, by - 2, bx + w + 2, by + lines.size() * 10 + 2, 0xFF5000FF);
        Gui.drawRect(bx - 1, by - 1, bx + w + 1, by + lines.size() * 10 + 1, 0xF0100010);
        for (int i = 0; i < lines.size(); i++) {
            this.fontRenderer.drawString(lines.get(i), bx, by + i * 10, 0xFFFFFFFF);
        }
    }

    private void drawWrapped(String text, int px, int py, int width, int color) {
        int ty = py;
        for (String line : wrap(text, width)) {
            this.fontRenderer.drawString(line, px, ty, color);
            ty += 10;
        }
    }

    /** 按像素宽度折行（中文按字符宽度逐个累加，等价上游 {@code textWithWordWrap}）。 */
    private List<String> wrap(String text, int width) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isBlank()) return out;
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n') {
                out.add(line.toString());
                line.setLength(0);
                continue;
            }
            if (this.fontRenderer.getStringWidth(line.toString() + c) > width) {
                out.add(line.toString());
                line.setLength(0);
            }
            line.append(c);
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    // ---------------------------------------------------------------- 动作

    private void startDownload() {
        if (TouhouLittleMaid.SKINS == null) return;
        int selected = session.downloadSelectedOnPage();
        if (selected < 0 || selected >= entries.size()) return;
        SkinPackInfo info = entries.get(selected);
        if (!session.canDownload(info)) return;
        session.markDownloading(info);
        MaidScreenFactory.refresh();
        TouhouLittleMaid.SKINS.download(info).whenComplete((result, error) ->
                Minecraft.getMinecraft().addScheduledTask(() -> {
                    session.refreshLocalStatus(
                            SkinPackRegistry.localCrc32(TouhouLittleMaid.SKINS.packDir()));
                    SkinTextureBinder.get().invalidate();
                    // 对齐上游 needReload：新包要重扫才会出现在换肤页
                    this.lastState = null;
                    MaidScreenFactory.refresh();
                }));
    }

    private void openWebsite() {
        int selected = session.downloadSelectedOnPage();
        if (selected < 0 || selected >= entries.size()) return;
        String url = entries.get(selected).website();
        if (url == null || url.isBlank()) return;
        try {
            java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
        } catch (Exception ignored) {
            // 无桌面环境 / 非法链接时静默，不打断游戏
        }
    }

    private void confirmDelete() {
        int selected = session.downloadSelectedOnPage();
        if (selected < 0 || selected >= entries.size()) return;
        SkinPackInfo info = entries.get(selected);
        Minecraft.getMinecraft().displayGuiScreen(new GuiYesNo(this,
                tr("gui.touhou_little_maid.resources_download.delete.confirm",
                        "你确定要删除此文件吗？"),
                info.displayName(langCode()), 0));
    }

    /** {@link GuiYesNo} 回调：确认后删除并回到本页。 */
    @Override
    public void confirmClicked(boolean result, int id) {
        if (result && TouhouLittleMaid.SKINS != null) {
            int selected = session.downloadSelectedOnPage();
            if (selected >= 0 && selected < entries.size()) {
                TouhouLittleMaid.SKINS.deletePack(entries.get(selected));
                SkinTextureBinder.get().invalidate();
            }
        }
        Minecraft.getMinecraft().displayGuiScreen(this);
    }

    private void openPackFolder() {
        if (TouhouLittleMaid.SKINS == null) return;
        try {
            java.awt.Desktop.getDesktop().open(TouhouLittleMaid.SKINS.packDir().toFile());
        } catch (Exception ignored) {
            // 无桌面环境时静默失败，不打断游戏
        }
    }

    /** 带参数的翻译：1.12.2 的 {@code I18n.format(key)} 遇到 {@code %s} 会报 "Format error"。 */
    private String fmt(String key, String fallback, Object... args) {
        try {
            if (net.minecraft.client.resources.I18n.hasKey(key)) {
                return net.minecraft.client.resources.I18n.format(key, args);
            }
        } catch (Exception ignored) {
            // 占位符不匹配时退回内置文案
        }
        return args.length == 0 ? fallback : String.format(fallback, args);
    }

    private static String langCode() {
        String code = Minecraft.getMinecraft().gameSettings.language;
        return code == null || code.isBlank() ? "zh_cn" : code;
    }

    /** 图标按钮：只画 {@code download_background.png} 的一块 16×16 图元，不画底色。 */
    private static final class IconButton extends GuiButton {
        private final int u;
        private final int v;

        IconButton(int id, int x, int y, int u, int v) {
            super(id, x, y, 20, 20, "");
            this.u = u;
            this.v = v;
        }

        @Override
        public void drawButton(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
            if (!this.visible) return;
            this.hovered = mouseX >= this.x && mouseY >= this.y
                    && mouseX < this.x + this.width && mouseY < this.y + this.height;
            GuiSprite.blit(GuiSprite.DOWNLOAD_BACKGROUND, this.x + 2, this.y + 2,
                    this.u, this.v, 16, 16);
        }
    }

    /** 供命令/调试打印当前布局，便于真机核对坐标。 */
    public String debugLayout() {
        return String.format(Locale.ROOT,
                "download gui: origin=(%d,%d) page=%d/%d entries=%d selected=%d state=%s",
                x, y, session.downloadPage() + 1, session.maxDownloadPage() + 1,
                entries.size(), session.downloadSelectedOnPage(),
                TouhouLittleMaid.SKINS == null ? "n/a" : TouhouLittleMaid.SKINS.infoState());
    }

    /** 便于外部判断当前是否停在下载页（命令/调试用）。 */
    public boolean isDownloadTab() { return session.tab() == MaidGuiTab.DOWNLOAD; }
}
