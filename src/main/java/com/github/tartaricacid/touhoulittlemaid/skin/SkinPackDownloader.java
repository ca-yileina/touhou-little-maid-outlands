package com.github.tartaricacid.touhoulittlemaid.skin;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;

/**
 * <b>皮肤包下载器</b> —— 对齐 26.1 {@code util/HttpUtil.downloadTo} +
 * {@code InfoGetManager.downloadInfoJson/downloadPack} +
 * {@code ClientPackDownloadManager.download}。
 *
 * <p><b>平台重写点</b>：上游用 {@code HttpURLConnection} + Guava
 * {@code ListeningExecutorService}；1.12.2 版走 <b>现代 Java 的
 * {@link HttpClient}</b>（本项目本来就是 native 现代 Java，无需 jabel），
 * 用 {@code CompletableFuture.supplyAsync} 提供同样的异步语义。
 * 这正是「现代 Java 重构」能真正获益的地方，而不是语法糖。
 *
 * <p>被完整保留的上游语义：
 * <ul>
 *   <li>双线路 failover：线路1 异常自动切线路2（{@code exceptionallyCompose}）；</li>
 *   <li>大小上限：info 1 MiB / 包 25 MiB，流式读取时逐块检查（不是下载完才判）；</li>
 *   <li>自定义请求头（{@link SkinDownloadHeaders}）；</li>
 *   <li>缓存命中：本地文件 CRC32 == {@code info.checksum()} 就跳过下载直接安装；</li>
 *   <li>ZIP 完整性校验（对齐 {@code ZipFileCheck.isZipFile}）；</li>
 *   <li>先写缓存目录、再复制到模型包目录（对齐 {@code reloadPack}）；</li>
 *   <li>服务端直链下发（{@code ClientPackDownloadUrls}）走 {@link #downloadDirect}。</li>
 * </ul>
 */
public final class SkinPackDownloader {

    public record Result(
            String fileName,
            long checksum,
            long bytes,
            boolean fromCache,
            int line,
            Path cachedFile,
            Path installedFile,
            SkinPackStatus status,
            String note) {}

    private final SkinPackSource source;
    private final Map<String, String> headers;
    private final HttpClient http;
    private final Executor executor;

    public SkinPackDownloader(SkinPackSource source, Map<String, String> headers) {
        this(source, headers, HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.ALWAYS)
                .connectTimeout(Duration.ofSeconds(15))
                .build(), ForkJoinPool.commonPool());
    }

    /** 可注入 HttpClient / Executor，供本地端到端测试与沙箱离线验证。 */
    public SkinPackDownloader(SkinPackSource source, Map<String, String> headers,
                              HttpClient http, Executor executor) {
        this.source = source;
        this.headers = Map.copyOf(headers);
        this.http = http;
        this.executor = executor;
    }

    /**
     * 拉取 {@code info.json}（对齐 {@code downloadInfoJson}）：
     * 线路1 失败自动切线路2，成功后写入 {@code configDir/info.json} 并返回文本。
     */
    public CompletableFuture<String> fetchInfoJson(Path configDir) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                Files.createDirectories(configDir);
                byte[] bytes = getWithFailover(source.infoJson(false), source.infoJson(true),
                        source.infoMaxSize());
                Path file = configDir.resolve(SkinPackSource.INFO_JSON);
                Files.write(file, bytes);
                return new String(bytes, StandardCharsets.UTF_8);
            } catch (Exception e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        }, executor);
    }

    /**
     * 下载一个 {@link SkinPackInfo} 条目（对齐 {@code InfoGetManager.downloadPack}）。
     * 缓存命中直接安装，不产生网络请求。
     */
    public CompletableFuture<Result> download(SkinPackInfo info, Path cacheDir, Path packDir) {
        return download(info, cacheDir, packDir, null);
    }

    /**
     * 带进度回调的下载。
     *
     * <p>对齐上游 {@code HttpUtil.downloadTo(..., ProgressListener, ...)}：
     * 上游靠 {@code ProgressListener.progressStagePercentage(int)} 把百分比写回
     * {@code DownloadInfo.downloadProgress}，GUI 再画橙色进度条。这里用
     * {@code BiConsumer<已读字节, 总字节>} 保持同样的数据流，由调用方换算成百分比。
     *
     * @param progress 可为 {@code null}；总字节未知时第二参为 -1
     */
    public CompletableFuture<Result> download(SkinPackInfo info, Path cacheDir, Path packDir,
                                             java.util.function.BiConsumer<Long, Long> progress) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                // build222：file_name 来自远程 info.json，先收敛成安全 basename 再 resolve，
                // 防 ../../ 越界写。缓存/安装/Result 统一用同一名字，避免名录不一致。
                String fileName = safeFileName(info.fileName());
                Files.createDirectories(cacheDir);
                Files.createDirectories(packDir);
                Path cached = cacheDir.resolve(fileName);
                Path installed = packDir.resolve(fileName);

                // 对齐上游：缓存存在且 CRC32 匹配则直接复制加载
                if (Files.isRegularFile(cached)) {
                    byte[] local = Files.readAllBytes(cached);
                    if (SkinPackRegistry.crc32(local) == info.checksum()) {
                        Files.copy(cached, installed, StandardCopyOption.REPLACE_EXISTING);
                        return new Result(fileName, info.checksum(), local.length,
                                true, 0, cached, installed, SkinPackStatus.DOWNLOADED,
                                "cache hit (CRC32 匹配，跳过下载)");
                    }
                }

                var fetched = getWithFailoverResult(
                        source.pack(info.url(), false), source.pack(info.url(), true),
                        source.packMaxSize(), progress);
                byte[] data = fetched.bytes();
                atomicWrite(cached, data);
                verifyZipOrThrow(cached);
                Files.copy(cached, installed, StandardCopyOption.REPLACE_EXISTING);
                long crc = SkinPackRegistry.crc32(data);
                return new Result(fileName, crc, data.length, false, fetched.line(),
                        cached, installed, SkinPackStatus.DOWNLOADED,
                        "双线路下载完成，ZIP 校验通过");
            } catch (Exception e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        }, executor);
    }

    /**
     * 服务端配置下发的直链下载（对齐 {@code ClientPackDownloadManager.download}）：
     * URL 就是完整链接，文件名取 URL path 尾段，只做 ZIP 完整性校验。
     */
    public CompletableFuture<Result> downloadDirect(String urlText, Path cacheDir, Path packDir) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                if (urlText == null || urlText.isBlank())
                    throw new IllegalArgumentException("空的直链 URL");
                URI uri = URI.create(urlText);
                String path = uri.getPath();
                // build219：opaque URI（mailto:/data:/urn: 等）的 getPath() 返回 null，
                // 旧代码直接 path.substring 会 NPE（被包成 CompletionException 致直链下载失败）。
                // 对齐大佬版：null 视为空串，回落到 hash 文件名。
                String rawName = path == null ? "" : path.substring(path.lastIndexOf('/') + 1);
                // 质量门禁 P1（SpotBugs RV_ABSOLUTE_VALUE_OF_HASHCODE）：
                // Math.abs(Integer.MIN_VALUE) 仍是负数，文件名会出现负号；
                // 用无符号十进制稳定表达，避免极小概率的非法文件名。
                if (rawName.isBlank()) rawName = "server_pack_"
                        + Integer.toUnsignedString(urlText.hashCode()) + ".zip";
                // build222：URL 末段可能是 ".."（path=/a/.. → substring 得 ".."），
                // resolve("..") 会指向父目录。统一走 safeFileName 收敛。
                String fileName = safeFileName(rawName);

                Files.createDirectories(cacheDir);
                Files.createDirectories(packDir);
                Path cached = cacheDir.resolve(fileName);
                Path installed = packDir.resolve(fileName);

                byte[] data = get(uri, source.packMaxSize());
                atomicWrite(cached, data);
                verifyZipOrThrow(cached);
                Files.copy(cached, installed, StandardCopyOption.REPLACE_EXISTING);
                long crc = SkinPackRegistry.crc32(data);
                return new Result(fileName, crc, data.length, false, 1, cached, installed,
                        SkinPackStatus.DOWNLOADED, "服务端下发直链下载完成");
            } catch (Exception e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        }, executor);
    }

    // ---------------------------------------------------------------- 内部

    /**
     * build222：把外部来源的文件名收敛成安全的单层 basename，防路径遍历。
     *
     * <p>{@code download(info)} 的 file_name 来自远程 info.json、{@code downloadDirect}
     * 的 fileName 来自服务端下发 URL——两者都可控。直接 {@code dir.resolve(name)} 时
     * 若 name 含 {@code ../} 或绝对路径会越出 cacheDir/packDir 写文件。这里统一：
     * 去掉路径分隔符只取最后一段，拒绝 {@code .}/{@code ..}/空串，异常时抛错由调用方
     * 记失败（不静默改成另一个名字，避免缓存与安装名录不一致）。
     */
    private static String safeFileName(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("皮肤包文件名为空");
        }
        // 同时防 Unix '/' 与 Windows '\\' 分隔符（URL/JSON 里都可能出现）
        int slash = Math.max(raw.lastIndexOf('/'), raw.lastIndexOf('\\'));
        String name = slash >= 0 ? raw.substring(slash + 1) : raw;
        if (name.isBlank() || name.equals(".") || name.equals("..")) {
            throw new IllegalArgumentException("非法皮肤包文件名: " + raw);
        }
        return name;
    }

    private record Fetched(byte[] bytes, int line) {}

    private byte[] getWithFailover(URI primary, URI backup, int maxSize) throws Exception {
        return getWithFailover(primary, backup, maxSize, null);
    }

    private byte[] getWithFailover(URI primary, URI backup, int maxSize,
                                   java.util.function.BiConsumer<Long, Long> progress) throws Exception {
        try {
            return get(primary, maxSize, progress);
        } catch (Exception first) {
            // 对齐 InfoGetManager：线路1 不可达 → 记录并自动切线路2
            try {
                return get(backup, maxSize, progress);
            } catch (Exception second) {
                // 质量门禁 P2：保留两条线路的根因堆栈，否则线上只剩 message，无法定位
                // 是 DNS/超时/证书还是 404。primary 作 cause，backup 挂 suppressed。
                IOException combined = new IOException("两条线路均不可达: " + first.getMessage()
                        + " / " + second.getMessage(), first);
                combined.addSuppressed(second);
                throw combined;
            }
        }
    }

    private Fetched getWithFailoverResult(URI primary, URI backup, int maxSize,
                                          java.util.function.BiConsumer<Long, Long> progress) throws Exception {
        try {
            return new Fetched(get(primary, maxSize, progress), 1);
        } catch (Exception first) {
            return new Fetched(get(backup, maxSize, progress), 2);
        }
    }

    /** 流式 GET + 逐块大小上限 + 请求头；对齐 HttpUtil.downloadTo 的核心逻辑。 */
    private byte[] get(URI uri, int maxSize) throws Exception {
        return get(uri, maxSize, null);
    }

    /**
     * 流式 GET + 逐块大小上限 + 请求头 + 进度回调。
     * 对齐 {@code HttpUtil.downloadTo} 的 {@code ProgressListener} 语义：
     * 每读一块就回调一次，GUI 因此能画出真实进度，而不是假动画。
     */
    private byte[] get(URI uri, int maxSize, java.util.function.BiConsumer<Long, Long> progress) throws Exception {
        var builder = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(60)).GET();
        headers.forEach(builder::header);
        HttpResponse<InputStream> resp = http.send(builder.build(),
                HttpResponse.BodyHandlers.ofInputStream());
        // build238：响应流必须在所有路径关闭。此前只有成功读取分支的 try-with-resources
        // 才关流，而非 2xx（社区包下架返回 404/500 极常见）与 Content-Length 超限两处
        // throw 发生在 try 之前，流从未 close —— JDK HttpClient 的 ofInputStream() 依赖
        // 调用方 close 归还连接，否则 socket/fd 单调泄漏，反复下载失败可耗尽 fd 导致
        // 后续所有下载/网络崩溃。上游 HttpUtil 用 finally closeQuietly 覆盖全路径，这里对齐。
        try (InputStream in = resp.body()) {
            int code = resp.statusCode();
            if (code / 100 != 2) throw new IOException("HTTP " + code + " @ " + uri);

            long declared = resp.headers().firstValueAsLong("Content-Length").orElse(-1L);
            if (declared > maxSize)
                throw new IOException("文件超过上限: " + declared + " > " + maxSize);

            if (progress != null) progress.accept(0L, declared);
            try (var out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                long total = 0;
                int n;
                while ((n = in.read(buf)) >= 0) {
                    total += n;
                    if (total > maxSize)
                        throw new IOException("流式下载超过上限: " + total + " > " + maxSize);
                    out.write(buf, 0, n);
                    if (progress != null) progress.accept(total, declared);
                }
                return out.toByteArray();
            }
        }
    }

    private static void atomicWrite(Path target, byte[] data) throws IOException {
        Path part = target.resolveSibling(target.getFileName() + ".part");
        Files.write(part, data);
        try {
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException e) {
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void verifyZipOrThrow(Path file) throws IOException {
        if (!SkinPackReader.isZipFile(file)) {
            Files.deleteIfExists(file);
            throw new IOException("下载文件不是完整 ZIP，已丢弃: " + file.getFileName());
        }
    }
}
