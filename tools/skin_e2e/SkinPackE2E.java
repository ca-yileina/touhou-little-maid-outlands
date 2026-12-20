package com.github.tartaricacid.touhoulittlemaid.tools;

import com.github.tartaricacid.touhoulittlemaid.domain.Json;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinDownloadHeaders;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPack;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackCatalog;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackDownloader;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackInfo;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackManager;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackRegistry;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackSource;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackStatus;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackType;
import com.sun.net.httpserver.HttpServer;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;

/**
 * <b>皮肤包系统端到端真下载测试</b>（零 MC 依赖、零外网依赖）。
 *
 * <p>用 JDK 自带 {@link HttpServer} 在本机起两个 HTTP 端点：
 * <ul>
 *   <li><b>线路1</b>：全部返回 503，模拟 26.1 里的 CDN 不可达；</li>
 *   <li><b>线路2</b>：提供 {@code info.json}、模型包 ZIP、服务端直链 ZIP。</li>
 * </ul>
 *
 * <p>覆盖 26.1 的完整闭环：
 * {@code info.json 双线路 failover → DownloadInfo 解析分类 → 点击下载 →
 * CRC32 缓存 → ZIP 完整性 → 安装到 tlm_custom_pack → 热加载注册表 →
 * 按 modelId 取贴图 → 二次下载命中缓存 → 服务端配置下发直链 → 状态机判定}。
 *
 * <p>这不是「编译通过」级别的验证，而是真实发起 HTTP 请求、真实读写 ZIP 文件。
 */
public final class SkinPackE2E {

    private static int passed;
    private static int failed;

    private static void check(boolean ok, String name) { check(ok, name, null); }

    private static void check(boolean ok, String name, Object detail) {
        if (ok) { passed++; System.out.println("  PASS  " + name + (detail == null ? "" : "  " + detail)); }
        else { failed++; System.out.println("  FAIL  " + name + (detail == null ? "" : "  " + detail)); }
    }

    private static void eq(Object expect, Object actual, String name) {
        boolean ok = expect == null ? actual == null : expect.equals(actual);
        check(ok, name, ok ? "" : "expected=" + expect + " actual=" + actual);
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== 车万女仆 1.12.2 / 皮肤包系统 端到端真下载测试 ===");
        System.out.println("JDK: " + System.getProperty("java.version"));

        Path gameDir = Files.createTempDirectory("tlm-skin-e2e-");
        byte[] packZip = buildPackZip("touhou_little_maid:reimu", "touhou_little_maid:marisa");
        byte[] directZip = buildPackZip("touhou_little_maid:sakuya");
        long crc = SkinPackRegistry.crc32(packZip);

        String infoJson = infoJson(crc);
        HttpServer primary = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        HttpServer backup = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        // 线路1：任何请求都 503
        primary.createContext("/", ex -> {
            ex.sendResponseHeaders(503, -1);
            ex.close();
        });
        // 线路2：真实 CDN
        backup.createContext("/info.json", ex -> serve(ex, infoJson.getBytes(StandardCharsets.UTF_8), "application/json"));
        backup.createContext("/file/tlm_test_pack.zip", ex -> serve(ex, packZip, "application/zip"));
        backup.createContext("/file/server_direct_pack.zip", ex -> serve(ex, directZip, "application/zip"));
        primary.setExecutor(Executors.newCachedThreadPool());
        backup.setExecutor(Executors.newCachedThreadPool());
        primary.start();
        backup.start();

        int p1 = primary.getAddress().getPort();
        int p2 = backup.getAddress().getPort();
        System.out.println("线路1(故障): http://127.0.0.1:" + p1 + "/   线路2(可用): http://127.0.0.1:" + p2 + "/");

        try {
            SkinPackSource source = new SkinPackSource(
                    URI.create("http://127.0.0.1:" + p1 + "/"),
                    URI.create("http://127.0.0.1:" + p2 + "/"));
            HttpClient http = HttpClient.newBuilder()
                    .followRedirects(HttpClient.Redirect.ALWAYS)
                    .connectTimeout(Duration.ofSeconds(5)).build();
            SkinPackDownloader downloader = new SkinPackDownloader(
                    source, SkinDownloadHeaders.anonymous(), http, Executors.newCachedThreadPool());
            SkinPackManager mgr = new SkinPackManager(gameDir, source, downloader)
                    .bootstrapForTest(gameDir, downloader);

            // ---- 1. info.json 拉取（应自动从 503 的线路1 切到线路2） ----
            System.out.println("\n[1] info.json 双线路 failover");
            SkinPackCatalog catalog = mgr.refreshInfo().join();
            eq(2, catalog.size(), "解析出 2 条下载信息");
            check(catalog == mgr.catalog(), "目录已装入 manager");
            eq(1, catalog.typed(SkinPackType.MAID).size(), "MAID 分类 1 条");
            eq(1, catalog.typed(SkinPackType.SOUND).size(), "SOUND 分类 1 条");
            eq(1, catalog.typed(SkinPackType.CHAIR).size(), "CHAIR 分类 1 条（多类型条目）");
            SkinPackInfo maid = catalog.typed(SkinPackType.MAID).getFirst();
            eq("tlm_test_pack.zip", maid.fileName(), "file_name 逐字对齐");
            eq("file/tlm_test_pack.zip", maid.url(), "url 是相对路径（游戏内拼出下载链接）");
            eq(crc, maid.checksum(), "checksum = ZIP 的真实 CRC32");
            eq("reimu marisa", maid.keyword(), "keyword 已按上游 decorate() 转小写");
            eq("CC BY-NC-SA 4.0", maid.license(), "license 未丢失");
            eq("博丽灵梦", maid.language().getOrDefault("zh_cn", Map.of()).get("name"),
                    "多语言 language 嵌套解析正确");
            check(maid.formattedSize().endsWith("kB") || maid.formattedSize().endsWith("B"),
                    "formattedSize 可读", maid.formattedSize());
            check(Files.isRegularFile(mgr.configDir().resolve("info.json")),
                    "info.json 已落盘到 config/touhou_little_maid/");

            // ---- 2. 真实下载 + ZIP 校验 + 安装 + 热加载 ----
            System.out.println("\n[2] 点击下载 → 双线路 failover → CRC32/ZIP 校验 → 热加载");
            eq(SkinPackStatus.NOT_DOWNLOAD, catalog.statusOf(maid), "下载前状态 NOT_DOWNLOAD");
            var r1 = mgr.download(maid).join();
            check(r1 != null, "下载返回非空 Result");
            eq(false, r1.fromCache(), "首次为真实网络下载（非缓存）");
            eq(2, r1.line(), "因线路1 503 自动切到线路2");
            eq(crc, r1.checksum(), "下载文件 CRC32 与 info.json 一致");
            check(Files.isRegularFile(mgr.cacheDir().resolve(maid.fileName())), "缓存文件已写入 config/.../file/");
            check(Files.isRegularFile(mgr.packDir().resolve(maid.fileName())), "模型包已复制到 tlm_custom_pack/");
            check(mgr.backupLineUsed(), "manager 记录了线路2 启用");
            eq(2, mgr.registry().skinCount(), "注册表出现 2 个可切换皮肤");
            eq(1, mgr.registry().packCount(), "注册表出现 1 个皮肤包");
            var reimu = mgr.registry().find("touhou_little_maid:reimu");
            check(reimu.isPresent(), "按 modelId 查到 reimu 皮肤");
            check(reimu.isPresent() && isPng(reimu.get().texturePng()), "皮肤贴图是合法 PNG");
            eq("博丽灵梦", reimu.map(SkinPack.SkinEntry::name).orElse(null), "皮肤显示名来自 pack.json");
            eq(SkinPackStatus.DOWNLOADED, catalog.statusOf(maid), "状态机 → DOWNLOADED");
            check(mgr.isValidModelId("touhou_little_maid:reimu"), "modelId 通过服务端合法性校验");

            // ---- 3. 二次下载命中缓存（对齐 InfoGetManager 的 CRC32 分支） ----
            System.out.println("\n[3] 二次下载：CRC32 缓存命中，不再发起网络请求");
            var r2 = mgr.download(maid).join();
            eq(true, r2.fromCache(), "fromCache=true");
            eq(0, r2.line(), "缓存命中不消耗线路");
            check(r2.note().contains("CRC32"), "缓存分支说明", r2.note());

            // ---- 4. 服务端配置下发直链（对齐 ClientPackDownloadManager） ----
            System.out.println("\n[4] 服务端配置下发 URL 列表 → 客户端直链下载");
            String directUrl = "http://127.0.0.1:" + p2 + "/file/server_direct_pack.zip";
            int ok = mgr.applyServerUrls(List.of(directUrl));
            eq(1, ok, "直链下载成功 1 个包");
            eq(3, mgr.registry().skinCount(), "热加载后皮肤总数 = 3");
            eq(2, mgr.registry().packCount(), "包总数 = 2");
            check(mgr.registry().find("touhou_little_maid:sakuya").isPresent(),
                    "直链包里的 sakuya 皮肤可查");
            int again = mgr.applyServerUrls(List.of(directUrl));
            eq(0, again, "URL 列表哈希未变 → 不重复下载（对齐上游 CACHE_CONFIG_HASH）");

            // ---- 5. 状态机：oldVersion → NEED_UPDATE / 损坏包容错 ----
            System.out.println("\n[5] CRC32 状态判定与损坏包容错");
            String updateJson = """
                    [{"file_name":"old.zip","checksum":999999,"url":"file/old.zip",
                      "old_version":[%d],"type":["maid"],"keyword":"old"}]
                    """.formatted(crc);
            SkinPackCatalog c2 = SkinPackCatalog.parse(updateJson);
            c2.applyLocalCrc32(Map.of(crc, "tlm_test_pack.zip"));
            eq(SkinPackStatus.NEED_UPDATE, c2.statusOf(c2.all().getFirst()),
                    "本地 CRC32 命中 old_version → NEED_UPDATE");
            check(SkinPackStatus.canDownload(SkinPackStatus.NEED_UPDATE), "NEED_UPDATE 可下载");
            check(!SkinPackStatus.canDownload(SkinPackStatus.DOWNLOADED), "DOWNLOADED 不可重复下载");

            Files.write(mgr.packDir().resolve("broken.zip"), new byte[]{1, 2, 3});
            int skins = mgr.loadLocalPacks();
            eq(3, skins, "损坏 ZIP 被跳过，正常皮肤仍全部加载");
            eq(1, mgr.registry().lastErrorCount(), "记录了 1 个损坏包");

            // ---- 6. 契约常量与 resolve ----
            System.out.println("\n[6] 上游常量与下载链接拼接");
            eq("https://tlmdl.cfpa.team/", SkinPackSource.UPSTREAM_PRIMARY, "上游线路1 CDN 常量");
            eq("http://tlm.cfpa.team:29434/", SkinPackSource.UPSTREAM_BACKUP, "上游线路2 常量");
            eq(1024 * 1024, SkinPackSource.INFO_MAX_FILE_SIZE, "info 上限 1 MiB");
            eq(25 * 1024 * 1024, SkinPackSource.PACK_MAX_FILE_SIZE, "包上限 25 MiB");
            eq("http://127.0.0.1:" + p1 + "/file/tlm_test_pack.zip",
                    source.pack(maid.url(), false).toString(), "rootUrl.resolve(相对url) 拼出线路1 下载链接");
            eq("http://127.0.0.1:" + p2 + "/file/tlm_test_pack.zip",
                    source.pack(maid.url(), true).toString(), "切到线路2 后拼出备份下载链接");
            eq("https://cdn.example.com/a.zip",
                    source.pack("https://cdn.example.com/a.zip", false).toString(),
                    "绝对 URL 原样保留（服务端直链语义）");
            eq(8, SkinDownloadHeaders.anonymous().size(), "请求头 8 个（上游 7 + 平台标识）");
            check(SkinDownloadHeaders.anonymous().containsKey("X-Minecraft-UUID"),
                    "保留 X-Minecraft-UUID 头");

            System.out.println("\n=== 结果: " + passed + " 通过 / " + failed + " 失败 ===");
            System.out.println("游戏目录: " + gameDir);
            if (failed > 0) throw new AssertionError(failed + " 项端到端断言失败");
        } finally {
            primary.stop(0);
            backup.stop(0);
        }
    }

    private static void serve(com.sun.net.httpserver.HttpExchange ex, byte[] body, String type) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        ex.sendResponseHeaders(200, body.length);
        ex.getResponseBody().write(body);
        ex.close();
    }

    private static boolean isPng(byte[] b) {
        return b.length > 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
    }

    private static byte[] buildPackZip(String... modelIds) throws IOException {
        String manifest = """
                {
                  "pack_name": "TLM 1.12.2 Backport Test Pack",
                  "author": ["backport-e2e"],
                  "description": ["端到端测试皮肤包", "原创配色"],
                  "version": "1.0.0",
                  "date": "2026-11-07",
                  "license": "CC BY-NC-SA 4.0",
                  "model_list": [%s]
                }
                """.formatted(String.join(",", java.util.Arrays.stream(modelIds)
                .map(id -> """
                        {"model_id":"%s","name":"%s","texture":"textures/%s.png"}"""
                        .formatted(id, displayName(id), id.substring(id.indexOf(':') + 1)))
                .toList()));

        var out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            put(zip, "pack.json", manifest.getBytes(StandardCharsets.UTF_8));
            for (String id : modelIds) {
                String n = id.substring(id.indexOf(':') + 1);
                put(zip, "textures/" + n + ".png", png(colorOf(n)));
            }
        }
        return out.toByteArray();
    }

    private static void put(ZipOutputStream zip, String name, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(data);
        zip.closeEntry();
    }

    private static byte[] png(Color c) throws IOException {
        var img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 64; y++)
            for (int x = 0; x < 64; x++)
                img.setRGB(x, y, (y < 16 ? 0xFFF2C9A0 : c.getRGB()));
        var out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    private static Color colorOf(String n) {
        return switch (n) {
            case "reimu" -> new Color(0xC8324B);
            case "marisa" -> new Color(0xE8C55A);
            default -> new Color(0x5A78C8);
        };
    }

    private static String displayName(String id) {
        return switch (id.substring(id.indexOf(':') + 1)) {
            case "reimu" -> "博丽灵梦";
            case "marisa" -> "雾雨魔理沙";
            default -> "十六夜咲夜";
        };
    }

    private static String infoJson(long crc) {
        return """
                [
                  {
                    "language": {"zh_cn": {"name": "博丽灵梦", "desc": "测试模型包"},
                                 "en_us": {"name": "Reimu", "desc": "test pack"}},
                    "author": ["TartaricAcid", "backport"],
                    "file_name": "tlm_test_pack.zip",
                    "file_size": 4096,
                    "checksum": %d,
                    "upload_time": 1762500000000,
                    "name": "gui.touhou_little_maid.test_pack",
                    "version": "1.0.0",
                    "url": "file/tlm_test_pack.zip",
                    "desc": "端到端测试用模型包",
                    "license": "CC BY-NC-SA 4.0",
                    "website": "https://example.com/pack",
                    "keyword": "Reimu Marisa",
                    "old_version": [12345],
                    "type": ["maid", "chair"]
                  },
                  {
                    "file_name": "sound_pack.zip",
                    "file_size": 2048,
                    "checksum": 777,
                    "upload_time": 1762500000000,
                    "name": "test.sound",
                    "version": "1.0.0",
                    "url": "file/sound_pack.zip",
                    "keyword": "voice",
                    "type": ["sound"]
                  }
                ]
                """.formatted(crc);
    }
}
