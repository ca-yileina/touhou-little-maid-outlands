package com.github.tartaricacid.touhoulittlemaid.domain;

import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiSession;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiTab;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidScreenSpec;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidUiBackend;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPack;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackCatalog;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackInfo;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackRegistry;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * <b>女仆 GUI 交互状态机自测</b> —— 零 MC 依赖、零第三方依赖，
 * 可直接 {@code java ...MaidGuiSessionSelfTest} 运行，也可接进
 * {@code tools/verify-core.sh} 的 JDK 25 / class 69 验证。
 *
 * <p>覆盖「右键女仆 → 主 GUI → 皮肤包下载 → GUI 内换肤」全链路的
 * 导航、分页、搜索、CRC32 状态机与渲染规格产出；不需要显卡。
 */
public final class MaidGuiSessionSelfTest {

    private static int passed;
    private static int failed;

    private MaidGuiSessionSelfTest() {}

    private static void check(boolean condition, String name) {
        if (condition) { passed++; System.out.println("  PASS  " + name); }
        else { failed++; System.out.println("  FAIL  " + name); }
    }

    private static void eq(Object expected, Object actual, String name) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        if (!ok) System.out.println("        expected=" + expected + "  actual=" + actual);
        check(ok, name);
    }

    private static SkinPackRegistry testRegistry() {
        SkinPackRegistry registry = new SkinPackRegistry();
        List<SkinPack.SkinEntry> a = new ArrayList<>();
        List<SkinPack.SkinEntry> b = new ArrayList<>();
        // 包 A 30 个、包 B 30 个：单包不分页，跨包搜索 60 个应触发 2 页（11×5=55）
        for (int i = 0; i < 30; i++) {
            a.add(new SkinPack.SkinEntry(String.format("tlm:reimu_%02d", i), "灵梦" + i, new byte[0]));
            b.add(new SkinPack.SkinEntry(String.format("tlm:marisa_%02d", i), "魔理沙" + i, new byte[0]));
        }
        registry.register(new SkinPack("tlm:pack_a", "包 A", List.of("author"),
                List.of("desc"), "1.0", "2026-01-01", "CC-BY", a));
        registry.register(new SkinPack("tlm:pack_b", "包 B", List.of("author"),
                List.of("desc"), "1.0", "2026-01-01", "CC-BY", b));
        return registry;
    }

    /** 6 条下载信息：覆盖 2 页（每页 4）、三种类型、CRC32 状态、keyword 搜索。 */
    private static SkinPackCatalog testCatalog() {
        StringBuilder sb = new StringBuilder("[");
        String[] types = {"[\"maid\"]", "[\"maid\"]", "[\"chair\"]", "[\"sound\"]", "[\"maid\"]", "[\"chair\"]"};
        String[] keywords = {"reimu pack", "marisa pack", "chair red", "voice pack", "sakuya pack", "chair blue"};
        long[] checksums = {111L, 222L, 333L, 444L, 555L, 666L};
        long[] oldVersions = {0L, 777L, 0L, 0L, 0L, 0L};
        for (int i = 0; i < 6; i++) {
            if (i > 0) sb.append(',');
            sb.append("{\"file_name\":\"pack_").append(i).append(".zip\",")
              .append("\"file_size\":").append(1024L * (i + 1)).append(',')
              .append("\"checksum\":").append(checksums[i]).append(',')
              .append("\"upload_time\":1760000000000,")
              .append("\"name\":\"Pack ").append(i).append("\",")
              .append("\"version\":\"1.0\",")
              .append("\"url\":\"packs/pack_").append(i).append(".zip\",")
              .append("\"desc\":\"test\",\"license\":\"CC-BY\",")
              .append("\"website\":\"\",\"keyword\":\"").append(keywords[i]).append("\",")
              .append("\"old_version\":[")
              .append(oldVersions[i] == 0 ? "99" : oldVersions[i]).append("],")
              .append("\"author\":[\"tester\"],")
              .append("\"type\":").append(types[i]).append(',')
              .append("\"language\":{}}");
        }
        return SkinPackCatalog.parse(sb.append(']').toString());
    }

    public static void main(String[] args) {
        System.out.println("=== 女仆 GUI 交互状态机自测（零 MC 依赖） ===");
        int failures = run();
        System.out.printf("结果：%d 通过 / %d 失败%n", passed, failed);
        if (failures > 0) System.exit(1);
    }

    /** 供 {@code DomainSelfTest.runAll()} 聚合，也供 JUnit 桥接调用。 */
    public static int run() {
        passed = 0;
        failed = 0;
        testTabs();
        testBackends();
        testNavigation();
        testSkinPage();
        testDownloadPage();
        testSpec();
        System.out.println("  ---- 女仆 GUI 交互状态机: " + passed + " 通过 / " + failed + " 失败 ----");
        return failed;
    }

    public static int passed() { return passed; }

    private static void testTabs() {
        System.out.println("-- 页签常量（对齐 26.1 TabIndex + 两个纯 Screen 皮肤页）--");
        eq(MaidGuiTab.SOUND_PACK + 1, MaidGuiTab.count(), "页签总数覆盖到语音包页");
        eq(0, MaidGuiTab.MAIN, "MAIN=0");
        eq(1, MaidGuiTab.SKIN, "SKIN=1");
        eq(2, MaidGuiTab.DOWNLOAD, "DOWNLOAD=2");
        check(MaidGuiTab.isValid(MaidGuiTab.MAID_CONFIG), "tab 4 合法");
        check(MaidGuiTab.isValid(MaidGuiTab.SOUND_PACK), "v32 语音包 tab 5 合法");
        eq("语音包", MaidGuiTab.name(MaidGuiTab.SOUND_PACK), "语音包页中文名");
        check(!MaidGuiTab.isValid(-1), "tab -1 非法");
        check(!MaidGuiTab.isValid(MaidGuiTab.count()), "越界 tab 非法");
        eq(MaidGuiTab.MAIN, MaidGuiTab.sanitize(-7), "负数回落 MAIN");
        eq(MaidGuiTab.MAIN, MaidGuiTab.sanitize(999), "越界回落 MAIN");
        eq(MaidGuiTab.SKIN, MaidGuiTab.sanitize(MaidGuiTab.SKIN), "合法值原样保留");
        eq("更换皮肤", MaidGuiTab.name(MaidGuiTab.SKIN), "SKIN 中文名");
        check(MaidGuiTab.name(42).contains("未知"), "非法 tab 名称标记未知");
    }

    private static void testBackends() {
        System.out.println("-- UI 后端（openGui 之外的技术选项评估建模）--");
        eq(3, MaidUiBackend.values().length, "后端枚举 3 个");
        eq(MaidUiBackend.VANILLA_SCREEN, MaidUiBackend.defaultBackend(), "默认原生 Screen 栈");
        eq(MaidUiBackend.MODULAR_UI, MaidUiBackend.byId("modular_ui"), "按 id 取 ModularUI");
        eq(MaidUiBackend.MCEF, MaidUiBackend.byId(" MCEF "), "按 id 取 MCEF 且容忍空格/大小写");
        eq(MaidUiBackend.VANILLA_SCREEN, MaidUiBackend.byId("不存在"), "未知 id 回落默认");
        eq(MaidUiBackend.VANILLA_SCREEN, MaidUiBackend.byId(null), "null 回落默认");
        check(!MaidUiBackend.VANILLA_SCREEN.needsExternalMod(), "原生 Screen 无需外部前置");
        check(!MaidUiBackend.VANILLA_SCREEN.needsGpu(), "原生 Screen 不强依赖 GPU 才能编译自测");
        check(MaidUiBackend.VANILLA_SCREEN.headlessTestable(), "原生 Screen 可 headless 自测");
        check(MaidUiBackend.MODULAR_UI.needsExternalMod(), "ModularUI 需 MixinBooter 前置");
        check(MaidUiBackend.MODULAR_UI.supportsEntityPreview(), "ModularUI 可承载实体预览");
        check(!MaidUiBackend.MODULAR_UI.headlessTestable(), "ModularUI 为 coremod，headless 需实测");
        check(MaidUiBackend.MCEF.needsGpu(), "MCEF 强依赖 GPU / CEF 原生库");
        check(!MaidUiBackend.MCEF.supportsEntityPreview(), "MCEF 走 WebView，不承载 MC 实体预览");
        check(MaidUiBackend.MCEF.java25Status().contains("高风险"), "MCEF Java 25 状态标注高风险");
        check(MaidUiBackend.MODULAR_UI.displayName().contains("2.5.1"), "ModularUI 版本标注 2.5.1");
    }

    private static void testNavigation() {
        System.out.println("-- 页面导航（纯 Screen 栈，对齐 OpenMaidGuiPackage 回主 GUI）--");
        MaidGuiSession s = new MaidGuiSession(7, testCatalog(), testRegistry());
        eq(MaidGuiTab.MAIN, s.tab(), "会话初始停在主 GUI");
        check(s.isOpen(), "会话初始打开");
        eq(7, s.maidId(), "会话绑定女仆实体 id");

        eq(MaidGuiTab.SKIN, s.openSkin(), "主 GUI → 换肤页");
        eq(1, s.backDepth(), "返回栈压入 1 层");
        eq(MaidGuiTab.DOWNLOAD, s.openDownload(), "换肤页 → 下载页");
        eq(2, s.backDepth(), "返回栈压入 2 层");
        eq(MaidGuiTab.SKIN, s.back(), "返回按钮回到换肤页");
        eq(1, s.backDepth(), "返回后栈剩 1 层");
        eq(MaidGuiTab.MAIN, s.backToMain(), "关闭子页 → 回主 GUI");
        eq(0, s.backDepth(), "回主 GUI 清空返回栈");

        eq(MaidGuiTab.DOWNLOAD, s.openDownload(), "主 GUI 直接点下载按钮");
        eq(1, s.maxDownloadPage(), "6 条下载信息共 2 页");
        s.nextDownloadPage();
        eq(1, s.downloadPage(), "先把下载页码推到 1");
        eq(MaidGuiTab.MAIN, s.backToMain(), "下载页返回主 GUI");
        eq(MaidGuiTab.SKIN, s.openSkin(), "主 GUI 进换肤页");
        eq(MaidGuiTab.DOWNLOAD, s.openDownload(), "从换肤页点下载按钮");
        eq(0, s.downloadPage(), "切下载页重置页码（对齐 MaidDownloadButton 刷新）");
        eq(-1, s.downloadSelected(), "切下载页清空选中态");
        eq("", s.downloadKeyword(), "切下载页清空搜索词");

        eq(MaidGuiTab.MAIN, s.openTab(999), "非法 tabId 回落 MAIN 而非崩溃");
        eq(MaidGuiTab.MAIN, s.openMain(), "右键女仆始终从主 GUI 开始");
        s.exit();
        check(!s.isOpen(), "ESC 关闭会话");
        eq(-1, s.tab(), "关闭后无当前页");
        eq(0, s.backDepth(), "关闭后返回栈清空");
        eq(MaidGuiTab.MAIN, s.openMain(), "关闭后可被右键重新打开");
        check(s.isOpen(), "重开后会话恢复");
    }

    private static void testSkinPage() {
        System.out.println("-- 换肤页（11×5 网格 / 包分页 / 搜索 / 即时换肤）--");
        MaidGuiSession s = new MaidGuiSession(1, testCatalog(), testRegistry());
        s.openSkin();
        eq(2, s.packIds().size(), "本地 2 个皮肤包");
        eq("tlm:pack_a", s.packIds().get(0), "包 id 稳定排序");
        eq(30, s.allModels().size(), "默认展示包 A 的 30 个模型");
        eq(0, s.maxSkinPage(), "30 < 55，单页");
        eq("tlm:reimu_00", s.selectSkin(0), "点第 0 个模型返回 modelId");
        eq("tlm:reimu_00", s.selectedModelId(), "选中态记录 modelId");
        eq(null, s.selectSkin(999), "越界点击返回 null（不发包）");
        eq(null, s.selectSkin(-1), "负索引返回 null");

        s.selectPack(1);
        eq(1, s.packIndex(), "切到包 B");
        check(s.allModels().get(0).contains("marisa"), "包 B 展示魔理沙模型");
        eq(0, s.skinPage(), "换包重置页码");
        s.selectPack(999);
        eq(1, s.packIndex(), "包索引越界被 clamp 到最大");
        s.selectPack(-3);
        eq(0, s.packIndex(), "包索引负数被 clamp 到 0");

        // 搜索模式跨全部包：60 个 > 55，应触发 2 页
        s.setSearchMode(true);
        check(s.isSearchMode(), "进入搜索模式");
        eq(60, s.allModels().size(), "空关键词搜索跨全部 60 个模型");
        eq(1, s.maxSkinPage(), "60 个模型 → 2 页（0..1）");
        eq(55, s.skinPageModels().size(), "第 0 页 55 个");
        s.nextSkinPage();
        eq(1, s.skinPage(), "翻到第 1 页");
        eq(5, s.skinPageModels().size(), "第 1 页剩 5 个");
        s.nextSkinPage();
        eq(1, s.skinPage(), "再翻页被 clamp 在末页");
        s.prevSkinPage();
        eq(0, s.skinPage(), "上一页回到第 0 页");
        s.prevSkinPage();
        eq(0, s.skinPage(), "第 0 页再上一页被 clamp");

        s.setSearchText("REIMU_01");
        check(s.allModels().stream().anyMatch(id -> id.contains("reimu_01")), "大小写不敏感搜索命中");
        eq(1, s.allModels().size(), "精确关键词只留 1 个");
        eq(0, s.maxSkinPage(), "过滤后回到单页");
        s.setSearchMode(false);
        eq("", s.searchText(), "退出搜索模式清空关键词");
        eq(30, s.allModels().size(), "退出搜索模式回到当前包");
        eq(55, MaidGuiSession.SKIN_PER_PAGE, "网格容量 11×5=55");
        eq(4, MaidGuiSession.DOWNLOAD_PER_PAGE, "下载页每页 4 条（对齐 26.1）");
    }

    private static void testDownloadPage() {
        System.out.println("-- 下载页（分类 / keyword / 每页 4 / CRC32 状态机）--");
        MaidGuiSession s = new MaidGuiSession(3, testCatalog(), testRegistry());
        s.openDownload();
        eq(6, s.downloadEntries().size(), "全部 6 条下载信息");
        eq(1, s.maxDownloadPage(), "6 条 → 2 页（0..1）");
        eq(4, s.downloadPageEntries().size(), "第 0 页 4 条");
        s.nextDownloadPage();
        eq(1, s.downloadPage(), "翻到下载页第 1 页");
        eq(2, s.downloadPageEntries().size(), "第 1 页剩 2 条");
        s.nextDownloadPage();
        eq(1, s.downloadPage(), "末页 clamp");
        s.setDownloadPage(-5);
        eq(0, s.downloadPage(), "负页码 clamp 到 0");

        s.setCondition(MaidGuiSession.Condition.MAID);
        eq(3, s.downloadEntries().size(), "MAID 分类 3 条");
        eq(MaidGuiSession.Condition.MAID, s.condition(), "分类态记录");
        s.setCondition(MaidGuiSession.Condition.CHAIR);
        eq(2, s.downloadEntries().size(), "CHAIR 分类 2 条");
        s.setCondition(MaidGuiSession.Condition.SOUND);
        eq(1, s.downloadEntries().size(), "SOUND 分类 1 条");
        s.setCondition(null);
        eq(MaidGuiSession.Condition.ALL, s.condition(), "null 分类回落 ALL");
        eq(0, s.downloadPage(), "切分类重置页码");

        s.setDownloadKeyword("SAKUYA");
        eq(1, s.downloadEntries().size(), "keyword 大小写不敏感命中 1 条");
        s.setDownloadKeyword("不存在");
        eq(0, s.downloadEntries().size(), "无匹配关键词返回空");
        eq(0, s.maxDownloadPage(), "空结果 maxPage=0 不越界");
        s.setDownloadKeyword("");

        SkinPackInfo selected = s.selectDownload(0);
        check(selected != null, "点击本页第 0 条返回条目");
        eq("Pack 0", selected.name(), "选中条目名称");
        eq(0, s.downloadSelectedOnPage(), "本页选中索引 0");
        eq(null, s.selectDownload(99), "越界点选返回 null");

        // CRC32 状态机：111 命中 checksum → DOWNLOADED；777 命中 old_version → NEED_UPDATE
        s.refreshLocalStatus(Map.of(111L, "pack_0.zip", 777L, "old_pack_1.zip"));
        eq(SkinPackStatus.DOWNLOADED, s.statusOf(s.downloadEntries().get(0)), "CRC32 命中 checksum → 已下载");
        eq(SkinPackStatus.NEED_UPDATE, s.statusOf(s.downloadEntries().get(1)), "CRC32 命中 old_version → 需更新");
        eq(SkinPackStatus.NOT_DOWNLOAD, s.statusOf(s.downloadEntries().get(2)), "未命中 → 未下载");
        check(!s.canDownload(s.downloadEntries().get(0)), "已下载不可重复下载");
        check(s.canDownload(s.downloadEntries().get(1)), "需更新可下载");
        check(s.canDownload(s.downloadEntries().get(2)), "未下载可下载");

        s.setCondition(MaidGuiSession.Condition.UPDATE);
        eq(1, s.downloadEntries().size(), "UPDATE 页只列需更新条目");
        eq("Pack 1", s.downloadEntries().get(0).name(), "UPDATE 页命中正确条目");

        s.setCondition(MaidGuiSession.Condition.ALL);
        SkinPackInfo first = s.downloadEntries().get(0);
        s.markDownloading(first);
        eq(SkinPackStatus.DOWNLOADING, s.statusOf(first), "点击下载先置 DOWNLOADING");
        check(!s.canDownload(first), "下载中不可重复触发");
        s.refreshLocalStatus(Map.of(111L, "pack_0.zip"));
        eq(SkinPackStatus.DOWNLOADED, s.statusOf(first), "下载完成后重扫 CRC32 → 已下载");
        eq("女仆模型", MaidGuiSession.Condition.MAID.label(), "分类中文标签");
        eq("可更新", MaidGuiSession.Condition.UPDATE.label(), "UPDATE 中文标签");
    }

    private static void testSpec() {
        System.out.println("-- 渲染规格（状态层与后端解耦的契约）--");
        MaidGuiSession s = new MaidGuiSession(9, testCatalog(), testRegistry());
        MaidScreenSpec main = s.spec();
        eq(MaidGuiTab.MAIN, main.tab(), "主 GUI spec 的 tab");
        eq(4, main.buttons().size(), "主 GUI 4 个按钮（换肤/下载/任务/设置）");
        check(main.buttons().contains("更换皮肤"), "主 GUI 含换肤按钮");
        check(main.buttons().contains("皮肤包下载"), "主 GUI 含下载按钮");
        eq(9, main.maidId(), "spec 透传女仆实体 id");
        check(main.statusLine().contains("女仆 #9"), "主 GUI 状态行含实体 id");

        s.openSkin();
        MaidScreenSpec skin = s.spec();
        eq(MaidGuiTab.SKIN, skin.tab(), "换肤页 spec 的 tab");
        eq(30, skin.entryCount(), "换肤页 spec 带 30 个模型条目");
        check(skin.statusLine().contains("包 1/2"), "换肤页状态行含包分页");
        check(skin.buttons().contains("返回主界面"), "换肤页含回主 GUI 按钮");

        s.openDownload();
        MaidScreenSpec dl = s.spec();
        eq(MaidGuiTab.DOWNLOAD, dl.tab(), "下载页 spec 的 tab");
        eq(4, dl.entryCount(), "下载页 spec 带 4 条");
        eq(1, dl.maxPage(), "下载页 spec 最大页 1");
        eq(8, dl.buttons().size(), "下载页 5 分类 + 3 导航按钮");
        check(dl.entryAt(0).contains("Pack 0"), "下载页条目文本含包名");
        check(dl.entryAt(0).contains("NOT_DOWNLOAD"), "下载页条目文本含下载状态");
        check(dl.hasNextPage(), "下载页有下一页");
        eq("", dl.entryAt(999), "越界条目返回空串");

        s.openTab(MaidGuiTab.TASK_CONFIG);
        eq(0, s.spec().entryCount(), "占位页 spec 无条目");
        check(s.spec().buttons().contains("返回主界面"), "占位页仍可回主 GUI");

        // 防御性拷贝：外部修改原列表不应污染 spec
        List<String> src = new ArrayList<>(List.of("a", "b"));
        MaidScreenSpec copy = new MaidScreenSpec(1, "t", src, 0, 0, 0, List.of(), "", 1, "");
        src.add("c");
        eq(2, copy.entryCount(), "spec 对 entries 做了不可变拷贝");
        check(copy.oneLine().contains("条目=2"), "spec oneLine 摘要正确");
        check(s.oneLine().contains("返回栈"), "session oneLine 摘要含返回栈");
    }
}
