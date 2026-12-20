package com.github.tartaricacid.touhoulittlemaid.gui;

import com.github.tartaricacid.touhoulittlemaid.skin.SkinPack;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackCatalog;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackInfo;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackRegistry;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackStatus;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * <b>女仆 GUI 交互状态机（零 MC 依赖）</b> —— 把 26.1 三个界面里的
 * 页面导航、分类/搜索/分页、选中态、CRC32 下载状态判定全部抽成纯 Java，
 * 以便在<b>无显卡、无 Minecraft 环境</b>下自测整条「右键女仆 → 主 GUI →
 * 下载皮肤 → GUI 内换肤」链路。任何 {@link MaidUiBackend} 都只消费
 * {@link MaidScreenSpec}，本类不产生任何 {@code net.minecraft} 引用。
 *
 * <p>逐项对齐 26.1（2.0.0+mc26.1.2 官方 sources）：
 * <ul>
 *   <li>{@code MaidMiscManager.mobInteract → openMaidGui(player)}：
 *       右键女仆打开主 GUI → {@link #openMain()}</li>
 *   <li>{@code AbstractMaidContainerGui.addStateButton / addDownloadButton}：
 *       主 GUI 上的「换肤」「下载」按钮 → {@link #openSkin()} / {@link #openDownload()}</li>
 *   <li>{@code MaidDownloadButton.onPress}：切到 {@code ModelDownloadGui} 并重置列表 →
 *       {@link #openDownload()}</li>
 *   <li>{@code MaidModelGui.onClickCloseButton} /
 *       {@code ModelDownloadGui.addBaseButtons} 关闭按钮：发
 *       {@code OpenMaidGuiPackage(maid.getId())} 回主 GUI → {@link #backToMain()}</li>
 *   <li>{@code ModelDownloadGui.Condition}：ALL/MAID/CHAIR/SOUND/UPDATE →
 *       {@link Condition}；{@code initShowInfos()} 的分类 + keyword 过滤 →
 *       {@link #downloadEntries()}；每页 4 条 → {@link #DOWNLOAD_PER_PAGE}</li>
 *   <li>{@code ModelDownloadGui.checkDownloadInfo()}：本地 ZIP 的 CRC32 命中
 *       {@code checksum} → DOWNLOADED，命中 {@code oldVersion} → NEED_UPDATE →
 *       {@link #refreshLocalStatus(Map)}</li>
 *   <li>{@code AbstractModelGui}：11 列 × 5 行网格、包分页 tab、搜索模式、
 *       点击即时 {@code MaidModelPackage} → {@link #SKIN_COLUMNS} /
 *       {@link #SKIN_VISIBLE_ROWS} / {@link #selectSkin(int)}</li>
 * </ul>
 */
public final class MaidGuiSession {

    /** 26.1 {@code ModelDownloadGui} 固定每页 4 条（{@code currentPage * 4 + 4}）。 */
    public static final int DOWNLOAD_PER_PAGE = 4;
    /** 26.1 {@code AbstractModelGui} 每行 11 个模型。 */
    public static final int SKIN_COLUMNS = 11;
    /** 26.1 {@code AbstractModelGui} 可见 5 行（{@code getDisplayRowSize}）。 */
    public static final int SKIN_VISIBLE_ROWS = 5;
    public static final int SKIN_PER_PAGE = SKIN_COLUMNS * SKIN_VISIBLE_ROWS;

    /** 对齐 26.1 {@code ModelDownloadGui.Condition} 的五个筛选页签。 */
    public enum Condition {
        ALL(null),
        MAID(SkinPackType.MAID),
        CHAIR(SkinPackType.CHAIR),
        SOUND(SkinPackType.SOUND),
        /** 26.1 的 UPDATE 不是按类型，而是筛出 status == NEED_UPDATE。 */
        UPDATE(null);

        private final SkinPackType type;

        Condition(SkinPackType type) { this.type = type; }

        public SkinPackType type() { return type; }

        public static Condition sanitize(Condition c) { return c == null ? ALL : c; }

        public String label() {
            return switch (this) {
                case ALL -> "全部";
                case MAID -> "女仆模型";
                case CHAIR -> "椅子模型";
                case SOUND -> "语音包";
                case UPDATE -> "可更新";
            };
        }
    }

    private final int maidId;
    private final SkinPackCatalog catalog;
    private final SkinPackRegistry registry;
    private final Deque<Integer> backStack = new ArrayDeque<>();
    private int tab = MaidGuiTab.MAIN;
    private boolean open = true;

    // ---- 换肤页状态（26.1 AbstractModelGui） ----
    private int skinPage;
    private int packIndex;
    private boolean searchMode;
    private String searchText = "";
    /** modelId → 本地化显示名；默认原样返回（无头调用方按 id 搜索）。 */
    private java.util.function.Function<String, String> modelDisplayName = id -> id;
    private String selectedModelId = "";

    // ---- 下载页状态（26.1 ModelDownloadGui） ----
    private Condition condition = Condition.ALL;
    private int downloadPage;
    private int downloadSelected = -1;
    private String downloadKeyword = "";

    public MaidGuiSession(int maidId, SkinPackCatalog catalog, SkinPackRegistry registry) {
        this.maidId = maidId;
        this.catalog = catalog;
        this.registry = registry;
    }

    // ==================================================================
    // 页面导航：纯客户端 Screen 栈，不使用 openGui / IGuiHandler / Container
    // ==================================================================

    /** 右键女仆 → 主 GUI（对齐 26.1 {@code openMaidGui}）。 */
    public int openMain() {
        backStack.clear();
        tab = MaidGuiTab.MAIN;
        open = true;
        return tab;
    }

    public int openTab(int tabId) {
        int target = MaidGuiTab.sanitize(tabId);
        if (target != tab) backStack.push(tab);
        tab = target;
        open = true;
        return tab;
    }

    public int openSkin() { return openTab(MaidGuiTab.SKIN); }

    /**
     * 对齐 26.1 {@code MaidDownloadButton}：切到下载页时把
     * {@code InfoGetManager.STATUE} 置为 {@code NOT_UPDATE} 并刷新列表，
     * 这里等价为重置页码/选中态/搜索词。
     */
    public int openDownload() {
        downloadPage = 0;
        downloadSelected = -1;
        downloadKeyword = "";
        return openTab(MaidGuiTab.DOWNLOAD);
    }

    /** 关闭换肤页 / 下载页 → 发 {@code OpenMaidGuiPackage} 回主 GUI。 */
    public int backToMain() {
        backStack.clear();
        tab = MaidGuiTab.MAIN;
        open = true;
        return tab;
    }

    /** 「返回」按钮：栈内上一页；栈空则回主 GUI。 */
    public int back() {
        if (backStack.isEmpty()) return backToMain();
        tab = backStack.pop();
        open = true;
        return tab;
    }

    /** ESC / 断开：完全关闭 GUI。 */
    public void exit() {
        open = false;
        tab = -1;
        backStack.clear();
    }

    public boolean isOpen() { return open; }
    public int tab() { return tab; }
    public int maidId() { return maidId; }
    public int backDepth() { return backStack.size(); }

    // ==================================================================
    // 换肤页：包分页 / 搜索 / 11×5 网格 / 点击即时换肤
    // ==================================================================

    /** 所有包 id（稳定排序，供包分页 tab 使用）。 */
    public List<String> packIds() {
        if (registry == null) return List.of();
        List<String> ids = new ArrayList<>(registry.packIds());
        Collections.sort(ids);
        return List.copyOf(ids);
    }

    public int maxPackIndex() { return Math.max(0, packIds().size() - 1); }

    public int packIndex() { return packIndex; }

    /**
     * 当前选中包的元数据（v91 换肤页信息卡用）：包名 / 作者 / 版本 / 日期 / 描述。
     * 与 modelsOfPack 同一取值规则，registry 为空或越界时返回 {@code null}，
     * 由界面侧退化成占位文本，绝不抛异常。零 MC 依赖，可在自测里直接调用。
     */
    public SkinPack currentPack() { return packAt(packIndex); }

    /** 按包分页下标取元数据；搜索模式下没有「当前包」语义，返回 {@code null}。 */
    public SkinPack packAt(int index) {
        if (registry == null || searchMode) return null;
        List<String> ids = packIds();
        if (ids.isEmpty()) return null;
        return registry.packs().get(ids.get(clamp(index, 0, ids.size() - 1)));
    }

    public void selectPack(int index) {
        packIndex = clamp(index, 0, maxPackIndex());
        skinPage = 0;
    }

    public boolean isSearchMode() { return searchMode; }

    public void setSearchMode(boolean mode) {
        this.searchMode = mode;
        if (!mode) searchText = "";
        skinPage = 0;
    }

    public String searchText() { return searchText; }

    /** 对齐 26.1 {@code onSearchTextChanged}：转小写 trim，过滤后回到第 0 页。 */
    public void setSearchText(String text) {
        this.searchText = text == null ? "" : text;
        this.skinPage = 0;
    }

    /** 客户端注入本地化模型名解析器，使换肤搜索能匹配显示名（build219）。 */
    public void setModelDisplayName(java.util.function.Function<String, String> resolver) {
        this.modelDisplayName = resolver == null ? id -> id : resolver;
    }

    /** 当前可展示的模型 id 列表：搜索模式跨全部包，否则只看当前包。 */
    public List<String> allModels() {
        List<String> ids = new ArrayList<>();
        if (searchMode) {
            ids.addAll(sortedModelIds());
            String kw = searchText.toLowerCase(Locale.ROOT).trim();
            if (!kw.isBlank()) {
                // build219：搜索同时匹配 modelId 与本地化显示名（对齐大佬版）。
                // 旧实现只查 id，玩家输中文名（如「灵梦」）恒得空结果，只能记英文 id。
                ids.removeIf(id -> !id.toLowerCase(Locale.ROOT).contains(kw)
                        && !modelDisplayName.apply(id).toLowerCase(Locale.ROOT).contains(kw));
            }
        } else {
            ids.addAll(modelsOfPack(packIndex));
        }
        return List.copyOf(ids);
    }

    private List<String> sortedModelIds() {
        if (registry == null) return new ArrayList<>();
        List<String> ids = new ArrayList<>(registry.modelIds());
        Collections.sort(ids);
        return ids;
    }

    private List<String> modelsOfPack(int index) {
        if (registry == null) return List.of();
        List<String> packIds = packIds();
        if (packIds.isEmpty()) return sortedModelIds();
        int i = clamp(index, 0, packIds.size() - 1);
        var pack = registry.packs().get(packIds.get(i));
        if (pack == null) return sortedModelIds();
        List<String> ids = new ArrayList<>();
        for (var entry : pack.models()) ids.add(entry.modelId());
        Collections.sort(ids);
        return ids;
    }

    /** 当前页的 11×5 网格模型 id。 */
    public List<String> skinPageModels() {
        List<String> all = allModels();
        // build219：注册表变小时（皮肤包热重载/卸载）把页码夹回有效范围。
        // 旧代码直接用 skinPage*SKIN_PER_PAGE，翻到第 2 页后包变小就整页空白、
        // 滚动条还停在非 0。对齐大佬版的 clamp 语义。
        skinPage = Math.max(0, Math.min(skinPage, maxSkinPage()));
        int from = skinPage * SKIN_PER_PAGE;
        return from >= all.size() ? List.of()
                : List.copyOf(all.subList(from, Math.min(all.size(), from + SKIN_PER_PAGE)));
    }

    public int maxSkinPage() {
        return Math.max(0, (allModels().size() - 1) / SKIN_PER_PAGE);
    }

    public int skinPage() { return skinPage; }

    public void setSkinPage(int page) { skinPage = clamp(page, 0, maxSkinPage()); }

    public void nextSkinPage() { setSkinPage(skinPage + 1); }

    public void prevSkinPage() { setSkinPage(skinPage - 1); }

    /**
     * 对齐 26.1 {@code notifyModelChange}：点击模型即时切换，
     * 返回 modelId 供客户端发 {@code MaidSkinPacket / MaidModelPackage}。
     * 越界返回 {@code null}（不发包）。
     */
    public String selectSkin(int indexOnPage) {
        List<String> page = skinPageModels();
        if (indexOnPage < 0 || indexOnPage >= page.size()) return null;
        selectedModelId = page.get(indexOnPage);
        return selectedModelId;
    }

    public String selectedModelId() { return selectedModelId; }

    // ==================================================================
    // 下载页：分类 / keyword / 每页 4 条 / CRC32 状态机
    // ==================================================================

    public Condition condition() { return condition; }

    public void setCondition(Condition c) {
        condition = Condition.sanitize(c);
        downloadPage = 0;
        downloadSelected = -1;
    }

    public String downloadKeyword() { return downloadKeyword; }

    /** 对齐 26.1 {@code initShowInfos()} 的 {@code info.getKeyword().contains(search)}。 */
    public void setDownloadKeyword(String keyword) {
        downloadKeyword = keyword == null ? "" : keyword;
        downloadPage = 0;
        downloadSelected = -1;
    }

    /** 分类 + keyword 过滤后的完整条目（不含分页）。 */
    public List<SkinPackInfo> downloadEntries() {
        if (catalog == null) return List.of();
        int perPage = Math.max(1, catalog.size());
        List<SkinPackInfo> list = new ArrayList<>(
                catalog.page(condition.type(), downloadKeyword, 0, perPage));
        if (condition == Condition.UPDATE) {
            list.removeIf(info -> catalog.statusOf(info) != SkinPackStatus.NEED_UPDATE);
        }
        return List.copyOf(list);
    }

    /** 当前页 4 条。 */
    public List<SkinPackInfo> downloadPageEntries() {
        List<SkinPackInfo> all = downloadEntries();
        int from = downloadPage * DOWNLOAD_PER_PAGE;
        return from >= all.size() ? List.of()
                : List.copyOf(all.subList(from, Math.min(all.size(), from + DOWNLOAD_PER_PAGE)));
    }

    public int maxDownloadPage() {
        return Math.max(0, (downloadEntries().size() - 1) / DOWNLOAD_PER_PAGE);
    }

    public int downloadPage() { return downloadPage; }

    public void setDownloadPage(int page) {
        downloadPage = clamp(page, 0, maxDownloadPage());
    }

    public void nextDownloadPage() { setDownloadPage(downloadPage + 1); }

    public void prevDownloadPage() { setDownloadPage(downloadPage - 1); }

    /** 返回本页被点中的条目（供下载线程取 url/checksum），越界返回 {@code null}。 */
    public SkinPackInfo selectDownload(int indexOnPage) {
        List<SkinPackInfo> page = downloadPageEntries();
        if (indexOnPage < 0 || indexOnPage >= page.size()) return null;
        downloadSelected = downloadPage * DOWNLOAD_PER_PAGE + indexOnPage;
        return page.get(indexOnPage);
    }

    public int downloadSelected() { return downloadSelected; }

    public int downloadSelectedOnPage() {
        int base = downloadPage * DOWNLOAD_PER_PAGE;
        int idx = downloadSelected - base;
        return idx >= 0 && idx < DOWNLOAD_PER_PAGE ? idx : -1;
    }

    /** 26.1 {@code ModelDownloadGui} 点击后先把状态置 DOWNLOADING。 */
    public void markDownloading(SkinPackInfo info) {
        if (catalog != null && info != null) {
            catalog.setStatus(info, SkinPackStatus.DOWNLOADING);
        }
    }

    /** 下载完成写盘后重扫本地 ZIP 的 CRC32，刷新 DOWNLOADED / NEED_UPDATE。 */
    public void refreshLocalStatus(Map<Long, String> crc32ToFile) {
        if (catalog != null) {
            catalog.applyLocalCrc32(crc32ToFile == null ? Map.of() : crc32ToFile);
        }
    }

    public SkinPackStatus statusOf(SkinPackInfo info) {
        return catalog == null || info == null
                ? SkinPackStatus.NOT_DOWNLOAD : catalog.statusOf(info);
    }

    public boolean canDownload(SkinPackInfo info) {
        return info != null && SkinPackStatus.canDownload(statusOf(info));
    }

    // ==================================================================
    // 渲染规格：任何后端消费同一份 spec
    // ==================================================================

    public MaidScreenSpec spec() {
        return switch (tab) {
            case MaidGuiTab.SKIN -> new MaidScreenSpec(
                    tab, "更换皮肤", skinPageModels(), -1,
                    skinPage, maxSkinPage(),
                    List.of("搜索", "上一页", "下一页", "返回主界面"),
                    skinStatusLine(), maidId, selectedModelId);

            case MaidGuiTab.DOWNLOAD -> {
                List<String> rows = new ArrayList<>();
                for (SkinPackInfo info : downloadPageEntries()) {
                    rows.add(info.name() + " | " + info.formattedSize()
                            + " | " + statusOf(info).name());
                }
                yield new MaidScreenSpec(
                        tab, "皮肤包下载", rows, downloadSelectedOnPage(),
                        downloadPage, maxDownloadPage(),
                        List.of("全部", "女仆模型", "椅子模型", "语音包", "可更新",
                                "上一页", "下一页", "返回主界面"),
                        downloadStatusLine(), maidId, selectedModelId);
            }

            case MaidGuiTab.TASK_CONFIG, MaidGuiTab.MAID_CONFIG, MaidGuiTab.SOUND_PACK ->
                    new MaidScreenSpec(
                            tab, MaidGuiTab.name(tab), List.of(), -1, 0, 0,
                            List.of("返回主界面"), mainStatusLine(), maidId, selectedModelId);

            default -> new MaidScreenSpec(
                    MaidGuiTab.MAIN, "女仆主界面", List.of(), -1, 0, 0,
                    List.of("更换皮肤", "皮肤包下载", "任务设置", "女仆设置"),
                    mainStatusLine(), maidId, selectedModelId);
        };
    }

    private String mainStatusLine() {
        return "女仆 #" + maidId + " | 当前皮肤 " + (selectedModelId.isBlank() ? "默认" : selectedModelId)
                + " | " + (catalog == null ? "无下载目录" : catalog.oneLine());
    }

    private String skinStatusLine() {
        String pack = packIds().isEmpty() ? "无本地包" : packIds().get(clamp(packIndex, 0, packIds().size() - 1));
        return "包 " + (packIndex + 1) + "/" + (maxPackIndex() + 1) + " [" + pack + "]"
                + (searchMode ? " | 搜索: " + searchText : "")
                + " | 模型 " + allModels().size() + " 个";
    }

    private String downloadStatusLine() {
        return condition.label() + " | " + downloadEntries().size() + " 条"
                + (downloadKeyword.isBlank() ? "" : " | 关键词: " + downloadKeyword)
                + " | " + (catalog == null ? "无目录" : catalog.oneLine());
    }

    public String oneLine() {
        return "女仆 #" + maidId + " | " + (open ? MaidGuiTab.name(tab) : "已关闭")
                + " | 返回栈 " + backDepth() + " 层 | " + spec().oneLine();
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
