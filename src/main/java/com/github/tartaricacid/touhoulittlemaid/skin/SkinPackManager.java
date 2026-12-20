package com.github.tartaricacid.touhoulittlemaid.skin;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * <b>皮肤包系统门面</b> —— 把 26.1 的四个类串成一条可运行闭环：
 *
 * <pre>
 *   InfoGetManager (info.json 双线路)      → {@link #refreshInfo()}
 *   ModelDownloadGui (点击下载/更新)      → {@link #download(SkinPackInfo)}
 *   CustomPackLoader.reloadPacks()        → {@link #loadLocalPacks()}
 *   ClientPackDownloadManager (服务端下发) → {@link #applyServerUrls(List)}
 *   MaidModels / EntityMaid.setModelId     → {@link #registry()}
 * </pre>
 *
 * <p>本类零 MC 依赖，因此<b>服务端与客户端都能实例化</b>：服务端用它校验
 * {@code modelId} 是否合法、执行 {@code /tlm skin} 命令；客户端额外把
 * {@link SkinPackRegistry} 里的贴图字节注册成 {@code DynamicTexture}。
 * 这与 26.1 的 Common/Server 分层（{@code ServerCustomPackLoader} +
 * {@code CommonDefaultPack}）语义一致。
 */
public final class SkinPackManager {

    /** {@code info.json} 的加载状态，供下载页显示「获取中 / 失败 / 正常」。 */
    public enum InfoState { IDLE, LOADING, READY, FAILED }

    private final Path gameDir;
    private final SkinPackSource source;
    private final SkinPackDownloader downloader;
    private final SkinPackRegistry registry = new SkinPackRegistry();
    private volatile SkinPackCatalog catalog = SkinPackCatalog.parse("[]");
    private volatile int serverUrlsHash;
    private volatile boolean backupLineUsed;
    private volatile InfoState infoState = InfoState.IDLE;
    private volatile String infoError = "";
    private volatile long lastInfoAttemptMs;

    /**
     * 皮肤表重载后的缓存失效钩子（旧皮肤热更新修复）。
     * SkinPackManager 刻意零 MC 依赖，客户端在 init 时注入
     * {@code SkinTextureBinder.get()::invalidate}，让同 modelId 的旧皮肤包
     * 被替换后，服务端下发/命令触发的 reload 也能刷新贴图。
     */
    private static volatile Runnable skinCacheInvalidator = () -> {};

    public static void setSkinCacheInvalidator(Runnable r) {
        skinCacheInvalidator = r == null ? () -> {} : r;
    }

    public SkinPackManager(Path gameDir, SkinPackSource source) {
        this(gameDir, source, new SkinPackDownloader(source, SkinDownloadHeaders.anonymous()));
    }

    public SkinPackManager(Path gameDir, SkinPackSource source, SkinPackDownloader downloader) {
        this.gameDir = gameDir;
        this.source = source;
        this.downloader = downloader;
    }

    /** 对齐 {@code CommonDefaultPack.initCommonDefaultPack()}：启动时建目录并加载本地包。 */
    public static SkinPackManager bootstrap(Path gameDir, SkinPackSource source) {
        SkinPackManager m = new SkinPackManager(gameDir, source);
        try {
            java.nio.file.Files.createDirectories(m.configDir());
            java.nio.file.Files.createDirectories(m.cacheDir());
            java.nio.file.Files.createDirectories(m.packDir());
        } catch (java.io.IOException ignored) {
            // 目录不可写时退化为空注册表，不阻断游戏启动
        }
        // 对齐 26.1 CommonDefaultPack：默认模型包由 Common 层注册，
        // 专用服务端同样能校验 geckolib:* 的 modelId，且 reload 不会被清掉。
        SkinPack builtin = BuiltinModelPack.load();
        if (builtin != null) m.registry.setBuiltin(builtin);
        m.loadLocalPacks();
        // 离线冷启动也能看到列表：优先复用上次落盘的 info.json（上游同样先读缓存再刷新）
        m.loadCachedInfo();
        return m;
    }

    /**
     * 读取 {@code config/touhou_little_maid/info.json} 缓存。
     *
     * <p>上游 {@code InfoGetManager} 的做法是「启动即下载，失败就什么都不显示」；
     * 移植版在没有网络时也要能用，所以先吃本地缓存，再由 {@link #refreshInfo()}
     * 在后台覆盖。缓存不存在或解析失败时保持空目录。
     */
    public boolean loadCachedInfo() {
        Path file = configDir().resolve(SkinPackSource.INFO_JSON);
        if (!java.nio.file.Files.isRegularFile(file)) return false;
        try {
            String text = java.nio.file.Files.readString(file, java.nio.charset.StandardCharsets.UTF_8);
            SkinPackCatalog c = SkinPackCatalog.parse(text);
            if (c.size() == 0) return false;
            c.applyLocalCrc32(SkinPackRegistry.localCrc32(packDir()));
            catalog.updateFrom(c);
            infoState = InfoState.READY;
            return true;
        } catch (Exception e) {
            infoError = "缓存解析失败: " + e.getMessage();
            return false;
        }
    }

    public SkinPackManager bootstrapForTest(Path gameDir, SkinPackDownloader downloader) {
        SkinPackManager m = new SkinPackManager(gameDir, source, downloader);
        try {
            java.nio.file.Files.createDirectories(m.configDir());
            java.nio.file.Files.createDirectories(m.cacheDir());
            java.nio.file.Files.createDirectories(m.packDir());
        } catch (java.io.IOException ignored) {
            // 测试目录创建失败时继续，由后续断言暴露
        }
        m.loadLocalPacks();
        return m;
    }

    public Path configDir() { return gameDir.resolve(SkinPackSource.CONFIG_FOLDER); }
    public Path cacheDir() { return configDir().resolve(SkinPackSource.CACHE_FOLDER); }
    public Path packDir() { return gameDir.resolve(SkinPackSource.MODEL_PACK_FOLDER); }
    public SkinPackSource source() { return source; }
    public SkinPackRegistry registry() { return registry; }
    public SkinPackCatalog catalog() { return catalog; }

    /** 扫描 {@code tlm_custom_pack/} 并同步目录状态（对齐 {@code reloadPacks}）。 */
    public int loadLocalPacks() {
        int n = registry.reload(packDir());
        catalog.applyLocalCrc32(SkinPackRegistry.localCrc32(packDir()));
        // 皮肤表变了就让客户端贴图/几何缓存失效，避免"注册表换了、画面还是旧的"。
        skinCacheInvalidator.run();
        return n;
    }

    /** 拉取 {@code info.json}，解析并按本地 CRC32 判定每条下载状态。 */
    public CompletableFuture<SkinPackCatalog> refreshInfo() {
        infoState = InfoState.LOADING;
        infoError = "";
        lastInfoAttemptMs = System.currentTimeMillis();
        return downloader.fetchInfoJson(configDir())
                .thenApply(text -> {
                    SkinPackCatalog c = SkinPackCatalog.parse(text);
                    c.applyLocalCrc32(SkinPackRegistry.localCrc32(packDir()));
                    // 原地更新而不是换引用：已打开的下载页持有同一个 catalog
                    catalog.updateFrom(c);
                    // build238：parse 到 updateFrom 之间若有下载完成把新 ZIP 落盘，
                    // 上面用的 CRC 快照就是旧的，会把刚下载的 DOWNLOADED 覆盖回
                    // NOT_DOWNLOAD。这里用最新磁盘 CRC 再纠正一次（applyLocalCrc32
                    // 内部保留 DOWNLOADING 状态），保证"已下载"显示正确。
                    catalog.applyLocalCrc32(SkinPackRegistry.localCrc32(packDir()));
                    infoState = InfoState.READY;
                    return catalog;
                })
                .exceptionally(error -> {
                    // 对齐上游：网络失败时保留旧目录，不把游戏搞崩
                    infoState = InfoState.FAILED;
                    infoError = rootMessage(error);
                    return catalog;
                });
    }

    /**
     * 下载页按需拉取：空闲 / 上次失败（冷却 8 秒）时发起。
     *
     * <p>上游在 {@code FMLClientSetupEvent} 里无条件拉一次；移植版默认不联网，
     * 改成「打开下载页时按需拉取」，既保证界面一打开就有数据，又不影响离线启动。
     *
     * @return 本次是否真的发起了网络请求
     */
    public boolean ensureInfoLoaded() {
        InfoState s = infoState;
        if (s == InfoState.LOADING) return false;
        if (s == InfoState.READY && catalog.size() > 0) return false;
        if (s == InfoState.FAILED && System.currentTimeMillis() - lastInfoAttemptMs < 8000L) {
            return false;
        }
        refreshInfo();
        return true;
    }

    public InfoState infoState() { return infoState; }

    public String infoError() { return infoError; }

    private static String rootMessage(Throwable error) {
        Throwable t = error;
        while (t.getCause() != null && t.getCause() != t) t = t.getCause();
        String m = t.getMessage();
        return m == null || m.isBlank() ? t.getClass().getSimpleName() : m;
    }

    /** 下载并安装一个条目；成功后热加载注册表并把状态置为 DOWNLOADED。 */
    public CompletableFuture<SkinPackDownloader.Result> download(SkinPackInfo info) {
        catalog.setStatus(info, SkinPackStatus.DOWNLOADING);
        catalog.setProgress(info.fileName(), 0);
        // 对齐上游 ProgressListener：每读一块就写百分比，GUI 的橙色进度条靠它
        return downloader.download(info, cacheDir(), packDir(), (read, total) -> {
            long denom = total > 0 ? total : info.fileSize();
            if (denom > 0) {
                catalog.setProgress(info.fileName(), (int) Math.min(100, read * 100 / denom));
            }
        })
                .thenApply(result -> {
                    if (result.line() == 2) backupLineUsed = true;
                    loadLocalPacks();
                    catalog.setStatus(info, SkinPackStatus.DOWNLOADED);
                    catalog.clearProgress(info.fileName());
                    return result;
                })
                .exceptionally(error -> {
                    catalog.setStatus(info, SkinPackStatus.NOT_DOWNLOAD);
                    catalog.clearProgress(info.fileName());
                    return null;
                });
    }

    /**
     * 删除已安装的包（对齐 {@code ModelDownloadGui.deletePack}）。
     *
     * <p>上游会弹确认框、删除 zip 后 {@code CustomPackLoader.reloadPacks()}；
     * 这里做同样的事：删 {@code tlm_custom_pack/} 与缓存里的同名文件，再重扫注册表。
     * 不删除当前正被女仆使用的模型——注册表重扫后 {@code modelId} 会回落到默认模型，
     * 与上游「删了就回默认」的行为一致。
     *
     * @return 是否至少删掉了一个文件
     */
    public boolean deletePack(SkinPackInfo info) {
        if (info == null || info.fileName().isBlank()) return false;
        boolean removed = false;
        for (Path dir : List.of(packDir(), cacheDir())) {
            try {
                removed |= java.nio.file.Files.deleteIfExists(dir.resolve(info.fileName()));
            } catch (java.io.IOException ignored) {
                // 文件被占用时忽略，保持游戏不崩
            }
        }
        loadLocalPacks();
        catalog.setStatus(info, SkinPackStatus.NOT_DOWNLOAD);
        catalog.clearProgress(info.fileName());
        return removed;
    }

    /**
     * 服务端配置下发 URL 列表（对齐 {@code ClientPackDownloadManager.downloadClientPack}）：
     * 列表哈希变化才重新加载，避免每次配置事件都重复下载。
     *
     * @return 成功下载并安装的包数量
     */
    public int applyServerUrls(List<String> urls) {
        List<String> valid = urls == null ? List.of()
                : urls.stream().filter(s -> s != null && !s.isBlank()).toList();
        int hash = valid.stream().mapToInt(String::hashCode).sum();
        if (hash == serverUrlsHash) return 0;

        // 对齐上游：先清理内存中的服务端文件，再下载，最后重载
        registry.reload(packDir());
        int ok = 0;
        for (String url : valid) {
            try {
                downloader.downloadDirect(url, cacheDir(), packDir()).join();
                ok++;
            } catch (RuntimeException ignored) {
                // 对齐上游 exceptionally：单条失败只记日志，不影响其他条目
            }
        }
        loadLocalPacks();
        serverUrlsHash = hash;
        return ok;
    }

    /**
     * 合法的 modelId 才能被设置到实体上（对齐 {@code MaidModelPackage.handle} 的服务端校验）。
     *
     * <p>旧皮肤修复：旧实现只放行 {@code touhou_little_maid:} 前缀，但 234 个内置
     * 皮肤里还有 {@code geckolib:}(27)、{@code touhou_little_maid_old:}(34)、
     * {@code authors_and_credits:}(10)、{@code minecraft_15th:}(4)、
     * {@code touhou_little_maid_seihou:}(5) 共 80 个其它命名空间 —— 连默认皮肤
     * {@code geckolib:winefox} 都被拒，导致换肤"点了没反应"。
     * 现在先归一旧写法再查注册表；注册表查不到时放行格式合法的 Identifier
     * （真正的安全边界在 owner 校验，且上游 MaidModelPackage 本就不校验 id 白名单）。
     */
    public boolean isValidModelId(String modelId) {
        if (modelId == null) return false;
        String normalized = LegacySkinId.normalize(modelId);
        if (normalized == null || normalized.isBlank()) return false;
        if (registry.has(normalized)) return true;
        // 兜底：符合 Identifier 规范（namespace:path，均小写+下划线/点/数字）即放行。
        // 这样下载包尚未 bootstrap 完成、或旧存档里的合法皮肤 id 也不会被拒。
        return isWellFormedIdentifier(normalized);
    }

    /** 26.1 {@code Identifier} 的字符规范：小写字母、数字、下划线、点、连字符、斜杠。 */
    private static boolean isWellFormedIdentifier(String id) {
        int colon = id.indexOf(':');
        if (colon <= 0 || colon == id.length() - 1) return false;
        String ns = id.substring(0, colon);
        String path = id.substring(colon + 1);
        for (int i = 0; i < ns.length(); i++) {
            char c = ns.charAt(i);
            if (!(c >= 'a' && c <= 'z') && !(c >= '0' && c <= '9')
                    && c != '_' && c != '.' && c != '-') return false;
        }
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (!(c >= 'a' && c <= 'z') && !(c >= '0' && c <= '9')
                    && c != '_' && c != '.' && c != '-' && c != '/') return false;
        }
        return true;
    }

    public boolean backupLineUsed() { return backupLineUsed; }

    public Map<String, String> summary() {
        return Map.of(
                "catalog", catalog.oneLine(),
                "registry", registry.oneLine(),
                "source", source.primary().toString(),
                "packFolder", packDir().toString());
    }

    public String oneLine() {
        return catalog.oneLine() + " / " + registry.oneLine()
                + (backupLineUsed ? " / 已启用线路2" : "");
    }
}
