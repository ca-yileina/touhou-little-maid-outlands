package com.github.tartaricacid.touhoulittlemaid.playbook;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link MaidGlobalConfigSpec} 的契约（不启动 Minecraft）。
 *
 * <p>这张表一旦漂移，症状全是「改了没反应」而不是报错：
 * <ul>
 *   <li>键名与 {@code onPreInit} 的 getter 不一致 → 读的是默认值，写的是另一个键；</li>
 *   <li>越界值被 clamp 而不是拒绝 → 玩家填 5，文件里变成 1，下次打开对不上；</li>
 *   <li>布尔只认 {@code true/false} → 中文「开/关」被判为非法，GUI 点了没反应。</li>
 * </ul>
 * 这些都不会抛异常，只能靠单测钉死。
 */
class MaidGlobalConfigSpecTest {

    @Test
    void tableCoversAllHistoricalKeys() {
        // 与 TouhouLittleMaid#loadGlobalConfig 的映射分支一一对应
        // （7 个历史项 + 3 个表情气泡项 + 2 个 build244 补回的大佬版项 + r45 的 3 个模型引擎开关）。
        // 少一项 = 某个配置在 GUI 里看不到；多一项 = 写进 .cfg 却没人读。
        assertEquals(17, MaidGlobalConfigSpec.ENTRIES.size());
        Set<String> keys = new HashSet<>();
        for (var e : MaidGlobalConfigSpec.ENTRIES) {
            assertTrue(keys.add(e.key().toLowerCase()), "键名重复: " + e.key());
        }
        assertTrue(keys.containsAll(Set.of(
                "clientpackdownloadurls", "maidchangemodel", "autofetchinfo",
                "givesmartslab", "givepatchoulibook", "maidgomokuownerlimit",
                "powerfromvanillamobs", "powermobchance", "powerpermobhealth",
                "enableemoji", "emojicheckrate", "emojisymbolweight",
                "bedrockanimcontroller", "bedrockanimposition", "bedrockclipextended",
                "maidbackupintervalseconds", "maidbackupmaxcount")));
    }

    @Test
    void modelEngineSwitchesKeepTheirDefaultsAndAreClientSide() {
        // r45：控制器 / 位置轨道的默认值必须与 r43/r44 一致（仍关），
        // 关键帧扩展语义默认开（并发改动收编后的应急回退开关）。三项都是客户端渲染项。
        assertFalse(MaidGlobalConfigSpec.byKey("BedrockAnimController").defaultBool());
        assertFalse(MaidGlobalConfigSpec.byKey("BedrockAnimPosition").defaultBool());
        assertTrue(MaidGlobalConfigSpec.byKey("BedrockClipExtended").defaultBool());
        for (String key : List.of("BedrockAnimController", "BedrockAnimPosition", "BedrockClipExtended")) {
            assertEquals(MaidGlobalConfigSpec.Kind.BOOL, MaidGlobalConfigSpec.byKey(key).kind(), key);
            assertTrue(MaidGlobalConfigSpec.byKey(key).clientSide(), key + " 是客户端渲染项");
        }
    }

    @Test
    void everyEntryIsDisplayable() {
        for (var e : MaidGlobalConfigSpec.ENTRIES) {
            assertTrue(Set.of("skin", "misc", "power", "model").contains(e.category()),
                    e.key() + " 的类别不在已知四组内: " + e.category());
            assertFalse(e.label().isBlank(), e.key() + " 缺少中文短名");
            assertFalse(e.comment().isBlank(), e.key() + " 缺少注释");
            assertFalse(e.rangeText().isBlank(), e.key() + " 缺少范围描述");
        }
    }

    @Test
    void boolAcceptsEnglishAndChineseForms() {
        var e = MaidGlobalConfigSpec.byKey("MaidChangeModel");
        assertNotNull(e);
        for (String yes : List.of("true", "TRUE", "on", "yes", "1", "是", "开")) {
            assertEquals("true", MaidGlobalConfigSpec.parse(e, yes).value(), "应识别为 true: " + yes);
        }
        for (String no : List.of("false", "off", "NO", "0", "否", "关")) {
            assertEquals("false", MaidGlobalConfigSpec.parse(e, no).value(), "应识别为 false: " + no);
        }
    }

    @Test
    void boolRejectsGarbageInsteadOfSilentlyDefaulting() {
        var e = MaidGlobalConfigSpec.byKey("AutoFetchInfo");
        var r = MaidGlobalConfigSpec.parse(e, "也许");
        assertFalse(r.ok());
        assertTrue(r.message().contains("布尔"), "提示应说明需要布尔值，实际: " + r.message());
    }

    @Test
    void floatAcceptsBothBounds() {
        var e = MaidGlobalConfigSpec.byKey("PowerMobChance");
        assertTrue(MaidGlobalConfigSpec.parse(e, "0").ok(), "下界必须可填");
        assertTrue(MaidGlobalConfigSpec.parse(e, "1").ok(), "上界必须可填");
        assertEquals("0.35", MaidGlobalConfigSpec.parse(e, "0.35").value());
    }

    @Test
    void floatRejectsOutOfRangeAndNonNumeric() {
        var e = MaidGlobalConfigSpec.byKey("PowerMobChance");
        var above = MaidGlobalConfigSpec.parse(e, "1.5");
        assertFalse(above.ok(), "1.5 超出 0~1 必须拒绝，不能 clamp");
        assertTrue(above.message().contains("0") && above.message().contains("1"),
                "提示应带上范围，实际: " + above.message());

        assertFalse(MaidGlobalConfigSpec.parse(e, "-0.1").ok());
        assertFalse(MaidGlobalConfigSpec.parse(e, "abc").ok());
        assertFalse(MaidGlobalConfigSpec.parse(e, "NaN").ok(), "NaN 必须拒绝");
        assertFalse(MaidGlobalConfigSpec.parse(e, "Infinity").ok(), "无穷必须拒绝");
    }

    @Test
    void integerConfigAcceptsOnlyWholeNumbersInsideBounds() {
        var interval = MaidGlobalConfigSpec.byKey("MaidBackupIntervalSeconds");
        assertNotNull(interval);
        assertEquals(MaidGlobalConfigSpec.Kind.INT, interval.kind());
        assertEquals("5", MaidGlobalConfigSpec.parse(interval, "5").value());
        assertEquals("86400", MaidGlobalConfigSpec.parse(interval, "86400").value());
        assertFalse(MaidGlobalConfigSpec.parse(interval, "4").ok());
        assertFalse(MaidGlobalConfigSpec.parse(interval, "86401").ok());
        assertFalse(MaidGlobalConfigSpec.parse(interval, "3.0").ok());
        assertFalse(MaidGlobalConfigSpec.parse(interval, "abc").ok());

        var count = MaidGlobalConfigSpec.byKey("MaidBackupMaxCount");
        assertNotNull(count);
        assertEquals(180, interval.defaultInt());
        assertEquals(3, count.defaultInt());
        assertEquals(1, count.minInt());
        assertEquals(64, count.maxInt());
        assertFalse(interval.clientSide());
        assertFalse(count.clientSide());
    }

    @Test
    void listSplitsOnCommaSemicolonAndWhitespace() {
        assertEquals(List.of("a.zip", "b.zip"),
                MaidGlobalConfigSpec.splitList(" a.zip, b.zip "));
        assertEquals(List.of("a.zip", "b.zip"),
                MaidGlobalConfigSpec.splitList("a.zip;b.zip"));
        assertEquals(List.of("a.zip", "b.zip"),
                MaidGlobalConfigSpec.splitList("a.zip\nb.zip"));
        assertEquals(List.of(), MaidGlobalConfigSpec.splitList("   "));
        assertEquals(List.of(), MaidGlobalConfigSpec.splitList(null));
    }

    @Test
    void listRoundTripsThroughNormalizedText() {
        var e = MaidGlobalConfigSpec.byKey("ClientPackDownloadUrls");
        var r = MaidGlobalConfigSpec.parse(e, " https://a/1.zip , https://b/2.zip ");
        assertTrue(r.ok());
        assertEquals("https://a/1.zip,https://b/2.zip", r.value());
        // 空列表是合法值（默认就是空的），不能当成错误
        assertTrue(MaidGlobalConfigSpec.parse(e, "").ok());
    }

    @Test
    void trimFloatDropsTrailingZerosButKeepsDecimals() {
        assertEquals("0.35", MaidGlobalConfigSpec.trimFloat(0.35F));
        assertEquals("1", MaidGlobalConfigSpec.trimFloat(1.0F));
        assertEquals("0", MaidGlobalConfigSpec.trimFloat(0.0F));
        assertEquals("0.8", MaidGlobalConfigSpec.trimFloat(0.8F));
    }

    @Test
    void byKeyIsCaseInsensitiveAndTolerantOfSpace() {
        assertNotNull(MaidGlobalConfigSpec.byKey("powermobchance"));
        assertNotNull(MaidGlobalConfigSpec.byKey("  PowerMobChance  "));
        assertNull(MaidGlobalConfigSpec.byKey("nope"));
        assertNull(MaidGlobalConfigSpec.byKey(null));
        assertNull(MaidGlobalConfigSpec.byKey("  "));
    }

    @Test
    void keyListContainsEveryKey() {
        String all = MaidGlobalConfigSpec.keyList();
        for (var e : MaidGlobalConfigSpec.ENTRIES) {
            assertTrue(all.contains(e.key()), "keyList 缺少 " + e.key());
        }
    }
}
