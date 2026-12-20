package com.github.tartaricacid.touhoulittlemaid.domain;

import com.github.tartaricacid.touhoulittlemaid.skin.SkinDownloadHeaders;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPack;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackCatalog;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackInfo;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackReader;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackRegistry;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackSource;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackStatus;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * <b>26.1 皮肤包下载系统自测</b>（零 MC 依赖、零网络、零磁盘）。
 *
 * <p>覆盖：{@code DownloadInfo} 全字段解析、{@code TypeEnum/DownloadStatus}、
 * CDN 双线路与大小上限契约、请求头、{@code info.json} 分类/搜索/分页/CRC32 状态机、
 * 模型包 {@code pack.json} 解析、运行时皮肤注册表与 CRC32。
 * 真实 HTTP 下载 / ZIP 落盘由 {@code tools/skinpack_e2e.sh} 端到端覆盖。
 */
public final class SkinPackSelfTest {

    private static int passed;
    private static int failed;

    private SkinPackSelfTest() {}

    private static void check(boolean ok, String name) {
        if (ok) { passed++; System.out.println("  PASS  " + name); }
        else { failed++; System.out.println("  FAIL  " + name); }
    }

    private static void eq(Object expect, Object actual, String name) {
        boolean ok = expect == null ? actual == null : expect.equals(actual);
        if (!ok) System.out.println("        expected=" + expect + "  actual=" + actual);
        check(ok, name);
    }

    public static int run() {
        passed = 0;
        failed = 0;

        // ---- 类型 / 状态机（对齐 TypeEnum / DownloadStatus） ----
        eq("maid", SkinPackType.MAID.serializedName(), "MAID 序列化名小写");
        eq("chair", SkinPackType.CHAIR.serializedName(), "CHAIR 序列化名小写");
        eq("sound", SkinPackType.SOUND.serializedName(), "SOUND 序列化名小写");
        eq(SkinPackType.SOUND, SkinPackType.fromSerialized("sound"), "fromSerialized 反解");
        eq(SkinPackType.MAID, SkinPackType.fromSerialized("unknown"), "未知类型回落 MAID");
        eq(SkinPackType.MAID, SkinPackType.byIndex(99), "越界索引回落 MAID");
        eq(3, SkinPackType.values().length, "3 种资源包类型");
        check(SkinPackStatus.canDownload(SkinPackStatus.NOT_DOWNLOAD), "NOT_DOWNLOAD 可下载");
        check(SkinPackStatus.canDownload(SkinPackStatus.NEED_UPDATE), "NEED_UPDATE 可下载");
        check(!SkinPackStatus.canDownload(SkinPackStatus.DOWNLOADED), "DOWNLOADED 不可下载");
        check(!SkinPackStatus.canDownload(SkinPackStatus.DOWNLOADING), "DOWNLOADING 不可下载");
        eq(4, SkinPackStatus.values().length, "状态机 4 态");

        // ---- DownloadInfo 全字段逐字解析 ----
        String infoJson = """
                [
                  {"language":{"zh_cn":{"name":"灵梦","desc":"说明"},"en_us":{"name":"Reimu"}},
                   "author":["A","B"],"file_name":"pack.zip","file_size":1048576,
                   "checksum":3735928559,"upload_time":1762500000000,
                   "name":"gui.pack","version":"2.1.0","url":"file/pack.zip",
                   "desc":"描述","license":"CC BY-NC-SA 4.0","website":"https://e.com",
                   "keyword":"Reimu Maid","old_version":[111,222],
                   "type":["maid","chair"]},
                  {"file_name":"s.zip","checksum":7,"url":"file/s.zip","type":["sound"]}
                ]
                """;
        SkinPackCatalog catalog = SkinPackCatalog.parse(infoJson);
        eq(2, catalog.size(), "info.json 解析出 2 条");
        SkinPackInfo i0 = catalog.all().getFirst();
        eq("pack.zip", i0.fileName(), "file_name 字段");
        eq(1048576L, i0.fileSize(), "file_size 字段");
        eq(3735928559L, i0.checksum(), "checksum 字段（超 int 范围仍精确）");
        eq(1762500000000L, i0.uploadTime(), "upload_time 毫秒时间戳精确");
        eq("gui.pack", i0.name(), "name 字段");
        eq("2.1.0", i0.version(), "version 字段");
        eq("file/pack.zip", i0.url(), "url 为相对路径（游戏内拼链接）");
        eq("描述", i0.desc(), "desc 字段");
        eq("CC BY-NC-SA 4.0", i0.license(), "license 字段保留");
        eq("https://e.com", i0.website(), "website 字段");
        eq("reimu maid", i0.keyword(), "keyword 按 decorate() 转小写");
        eq(List.of(111L, 222L), i0.oldVersion(), "old_version 解析为 long 列表");
        eq(List.of("A", "B"), i0.author(), "author 列表");
        eq(List.of("maid", "chair"), i0.type(), "type 列表");
        eq(2, i0.typeCount(), "typeCount");
        check(i0.hasType(SkinPackType.MAID), "hasType(MAID)");
        check(i0.hasType(SkinPackType.CHAIR), "hasType(CHAIR)");
        check(!i0.hasType(SkinPackType.SOUND), "hasType(SOUND)=false");
        eq("灵梦", i0.language().get("zh_cn").get("name"), "language 嵌套 zh_cn");
        eq("Reimu", i0.language().get("en_us").get("name"), "language 嵌套 en_us");
        eq("1 MB", i0.formattedSize(), "formattedSize 可读化");
        check(i0.formattedDate().matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}"),
                "formattedDate 格式与上游 DATE_FORMAT 一致");
        eq("All Right Reserved", catalog.all().get(1).license(), "license 缺省值对齐上游");
        eq("", catalog.all().get(1).website(), "website 缺省为空串");
        eq(List.of(), catalog.all().get(1).author(), "author 缺省为空列表");

        // ---- 分类 / 搜索 / 分页 / CRC32 状态机 ----
        eq(1, catalog.typed(SkinPackType.MAID).size(), "MAID 分类");
        eq(1, catalog.typed(SkinPackType.SOUND).size(), "SOUND 分类");
        eq(1, catalog.typed(SkinPackType.CHAIR).size(), "CHAIR 分类（多类型条目）");
        eq(1, catalog.page(SkinPackType.MAID, "reimu", 0, 4).size(), "keyword 搜索命中");
        eq(0, catalog.page(SkinPackType.MAID, "nope", 0, 4).size(), "keyword 搜索不命中");
        eq(2, catalog.page(null, "", 0, 4).size(), "ALL 第一页 2 条");
        eq(0, catalog.page(null, "", 1, 4).size(), "ALL 第二页为空");
        eq(SkinPackStatus.NOT_DOWNLOAD, catalog.statusOf(i0), "初始状态 NOT_DOWNLOAD");
        catalog.applyLocalCrc32(Map.of(3735928559L, "pack.zip"));
        eq(SkinPackStatus.DOWNLOADED, catalog.statusOf(i0), "CRC32 命中 checksum → DOWNLOADED");
        catalog.applyLocalCrc32(Map.of(222L, "old.zip"));
        eq(SkinPackStatus.NEED_UPDATE, catalog.statusOf(i0), "CRC32 命中 old_version → NEED_UPDATE");
        catalog.setStatus(i0, SkinPackStatus.DOWNLOADING);
        catalog.applyLocalCrc32(Map.of(999L, "x.zip"));
        eq(SkinPackStatus.DOWNLOADING, catalog.statusOf(i0), "DOWNLOADING 状态不被扫描重置");
        eq(1, catalog.statusCounts().get(SkinPackStatus.DOWNLOADING), "statusCounts 统计");

        // ---- CDN 双线路 / 大小上限 / 请求头 ----
        eq("https://tlmdl.cfpa.team/", SkinPackSource.UPSTREAM_PRIMARY, "上游线路1 CDN");
        eq("http://tlm.cfpa.team:29434/", SkinPackSource.UPSTREAM_BACKUP, "上游线路2 备份");
        eq("info.json", SkinPackSource.INFO_JSON, "info.json 文件名");
        eq(1024 * 1024, SkinPackSource.INFO_MAX_FILE_SIZE, "info 上限 1 MiB");
        eq(25 * 1024 * 1024, SkinPackSource.PACK_MAX_FILE_SIZE, "包上限 25 MiB");
        eq("config/touhou_little_maid", SkinPackSource.CONFIG_FOLDER, "配置目录");
        eq("file", SkinPackSource.CACHE_FOLDER, "下载缓存目录");
        eq("tlm_custom_pack", SkinPackSource.MODEL_PACK_FOLDER, "模型包目录");
        SkinPackSource src = SkinPackSource.upstream();
        eq("https://tlmdl.cfpa.team/info.json", src.infoJson(false).toString(), "线路1 info.json URL");
        eq("http://tlm.cfpa.team:29434/info.json", src.infoJson(true).toString(), "线路2 info.json URL");
        eq("https://tlmdl.cfpa.team/file/a.zip", src.pack("file/a.zip", false).toString(),
                "rootUrl.resolve 拼出线路1 下载链接");
        eq("http://tlm.cfpa.team:29434/file/a.zip", src.pack("file/a.zip", true).toString(),
                "rootUrl.resolve 拼出线路2 下载链接");
        eq("https://cdn.x.com/a.zip", src.pack("https://cdn.x.com/a.zip", false).toString(),
                "绝对 URL 原样保留");
        boolean threw = false;
        try { src.pack("", false); } catch (IllegalArgumentException e) { threw = true; }
        check(threw, "空 url 抛异常");
        Map<String, String> h = SkinDownloadHeaders.anonymous();
        eq(8, h.size(), "请求头 8 个（上游 7 + X-TLM-Platform）");
        for (String k : List.of("X-Minecraft-Username", "X-Minecraft-UUID", "X-Minecraft-Version",
                "X-Minecraft-Version-ID", "X-Forge-Version", "X-TLM-Version", "User-Agent")) {
            check(h.containsKey(k), "保留上游请求头 " + k);
        }
        check(h.get("X-TLM-Platform").contains("1.12.2"), "平台标识标明 1.12.2 回移植");
        eq("Minecraft Java/1.12.2", h.get("User-Agent"), "User-Agent 对齐上游格式");

        // ---- 模型包 pack.json 解析（对齐 CustomModelPack + MaidModelInfo） ----
        byte[] png = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3};
        String manifest = """
                {"pack_name":"测试皮肤包","author":["me"],"description":["说明1","说明2"],
                 "version":"1.0.0","date":"2026-11-07","license":"CC BY-NC-SA 4.0",
                 "model_list":[
                   {"model_id":"touhou_little_maid:reimu","name":"博丽灵梦","texture":"textures/reimu.png"},
                   {"model_id":"touhou_little_maid:marisa","name":"魔理沙","texture":"textures/marisa.png"}]}
                """;
        var entries = new LinkedHashMap<String, byte[]>();
        entries.put("pack.json", manifest.getBytes(StandardCharsets.UTF_8));
        entries.put("textures/reimu.png", png);
        entries.put("textures/marisa.png", png);
        try {
            SkinPack pack = SkinPackReader.parse(entries, "test_pack");
            eq("test_pack", pack.packId(), "packId 由文件名/目录名装饰");
            eq("测试皮肤包", pack.packName(), "pack_name 解析");
            eq(List.of("me"), pack.author(), "author 解析");
            eq(2, pack.description().size(), "description 解析");
            eq("1.0.0", pack.version(), "version 解析");
            eq("CC BY-NC-SA 4.0", pack.license(), "license 解析（合规不丢）");
            eq(2, pack.skinCount(), "2 个可切换皮肤");
            eq("touhou_little_maid:reimu", pack.models().getFirst().modelId(), "model_id 解析");
            eq("博丽灵梦", pack.models().getFirst().name(), "皮肤显示名解析");
            check(java.util.Arrays.equals(png, pack.models().getFirst().texturePng()), "贴图字节按内容返回");
            eq("2", pack.summary().get("skins"), "summary 皮肤数");
            // record 的 byte[] 按内容比较
            eq(new SkinPack.SkinEntry("a", "n", png), new SkinPack.SkinEntry("a", "n", png.clone()),
                    "SkinEntry equals 按 byte[] 内容");
        } catch (IOException e) {
            check(false, "pack.json 解析不应抛异常: " + e);
        }

        // 坏包校验
        int rejected = 0;
        try { SkinPackReader.parse(Map.of("pack.json", "{}".getBytes()), "empty"); }
        catch (IOException e) { rejected++; }
        try {
            var bad = new LinkedHashMap<String, byte[]>(entries);
            bad.put("textures/reimu.png", new byte[]{1, 2});
            SkinPackReader.parse(bad, "bad_png");
        } catch (IOException e) { rejected++; }
        try {
            var bad = new LinkedHashMap<String, byte[]>(entries);
            bad.put("pack.json", """
                    {"pack_name":"x","model_list":[{"model_id":"BAD ID","texture":"textures/reimu.png"}]}
                    """.getBytes(StandardCharsets.UTF_8));
            SkinPackReader.parse(bad, "bad_id");
        } catch (IOException e) { rejected++; }
        eq(3, rejected, "空 model_list / 非 PNG / 非法 model_id 全部被拒绝");

        // ---- 运行时注册表 / CRC32 ----
        SkinPackRegistry reg = new SkinPackRegistry();
        eq(0, reg.skinCount(), "初始注册表为空");
        check(!reg.has("touhou_little_maid:reimu"), "未注册时 has=false");
        reg.register(new SkinPack("p1", "P1", List.of(), List.of(), "1", "", "",
                List.of(new SkinPack.SkinEntry("touhou_little_maid:reimu", "灵梦", png))));
        eq(1, reg.skinCount(), "注册后 1 个皮肤");
        eq(1, reg.packCount(), "注册后 1 个包");
        check(reg.has("touhou_little_maid:reimu"), "注册后按 modelId 可查");
        eq(List.of("touhou_little_maid:reimu"), reg.modelIds(), "modelIds 有序输出");
        eq("p1", reg.find("touhou_little_maid:reimu").map(e -> reg.packs().get("p1").packId()).orElse(null),
                "包索引可回查");
        reg.register(new SkinPack("p2", "P2", List.of(), List.of(), "1", "", "",
                List.of(new SkinPack.SkinEntry("touhou_little_maid:marisa", "魔理沙", png))));
        eq(2, reg.skinCount(), "多包皮肤累加");
        eq("touhou_little_maid-1.0.0", SkinPackRegistry.DEFAULT_PACK, "默认包常量对齐上游");
        long crc = SkinPackRegistry.crc32("123456789".getBytes(StandardCharsets.UTF_8));
        eq(0xCBF43926L, crc, "CRC32(\"123456789\") = 0xCBF43926（标准校验值）");
        eq(0, new SkinPackRegistry().lastErrorCount(), "初始无损坏包");

        System.out.println("  ---- 皮肤包系统: " + passed + " 通过 / " + failed + " 失败 ----");
        return failed;
    }

    public static int passed() { return passed; }
}
