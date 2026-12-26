package com.github.tartaricacid.touhoulittlemaid.playbook;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** r45：操作提示映射——只收录已实现的交互，且两份语言文件都不缺键。 */
class MaidTipsSpecTest {

    private static final Path LANG_DIR =
            Paths.get("src", "main", "resources", "assets", "touhou_little_maid", "lang");

    private static Set<String> keys(String file) throws IOException {
        assertTrue(Files.isRegularFile(LANG_DIR.resolve(file)), "缺少语言文件 " + file);
        Set<String> keys = new java.util.HashSet<>();
        for (String line : Files.readAllLines(LANG_DIR.resolve(file), StandardCharsets.UTF_8)) {
            int eq = line.indexOf('=');
            if (eq > 0 && !line.startsWith("#")) keys.add(line.substring(0, eq).trim());
        }
        return keys;
    }

    @Test
    void ownedMaidShowsOwnedTipsAndHidesConversionTool() {
        assertEquals("overlay.touhou_little_maid.saddle.tips",
                MaidTipsSpec.tipKey(true, "minecraft:saddle"));
        assertEquals("overlay.touhou_little_maid.backpack.tips",
                MaidTipsSpec.tipKey(true, "touhou_little_maid:maid_backpack_big"));
        // 自己的女仆：转让工具对她无效（EntityMaid.processInteract 只在非自己女仆时消费）
        assertNull(MaidTipsSpec.tipKey(true, "touhou_little_maid:owner_conversion_tool"));
    }

    @Test
    void someoneElsesMaidOnlyOffersConversionTool() {
        assertEquals("overlay.touhou_little_maid.ntr_item.tips",
                MaidTipsSpec.tipKey(false, "touhou_little_maid:owner_conversion_tool"));
        // 不是自己的女仆：喂食 / 背包 / 罗盘都不会被消费，不提示
        assertNull(MaidTipsSpec.tipKey(false, "minecraft:golden_apple"));
        assertNull(MaidTipsSpec.tipKey(false, "touhou_little_maid:kappa_compass"));
    }

    @Test
    void unknownOrSuppressedItemsHaveNoTip() {
        assertNull(MaidTipsSpec.tipKey(true, "minecraft:diamond"));
        assertNull(MaidTipsSpec.tipKey(true, null));
        assertNull(MaidTipsSpec.tipKey(true, ""));
        // 未实现的上游交互不得出现在映射里：剪刀拆背包、调试棒
        assertFalse(MaidTipsSpec.allItemKeys().contains("minecraft:shears"));
        assertFalse(MaidTipsSpec.allItemKeys().contains("minecraft:debug_stick"));
        assertFalse(MaidTipsSpec.allTipKeys().contains("overlay.touhou_little_maid.remove_backpack.tips"));
        assertFalse(MaidTipsSpec.allTipKeys().contains("overlay.touhou_little_maid.debug_stick.tips"));
    }

    @Test
    void everyTipKeyExistsInBothLanguageFiles() throws IOException {
        Set<String> zh = keys("zh_cn.lang");
        Set<String> en = keys("en_us.lang");
        for (String key : MaidTipsSpec.allTipKeys()) {
            assertTrue(zh.contains(key), "zh_cn 缺少 " + key);
            assertTrue(en.contains(key), "en_us 缺少 " + key);
        }
    }

    @Test
    void mappedVanillaIdsAreTheRealRegistryNames() {
        // 1.12.2 里药水的注册名是 potionitem，不是 potion；写错键会让提示永远不出现
        List<String> vanilla = MaidTipsSpec.allItemKeys().stream()
                .filter(k -> k.startsWith("minecraft:")).sorted().toList();
        assertEquals(List.of("minecraft:glass_bottle", "minecraft:golden_apple", "minecraft:lead",
                "minecraft:milk_bucket", "minecraft:name_tag", "minecraft:potionitem", "minecraft:saddle"), vanilla);
    }
}
