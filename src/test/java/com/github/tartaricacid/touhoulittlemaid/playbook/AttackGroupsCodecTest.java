package com.github.tartaricacid.touhoulittlemaid.playbook;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** r45：攻击目标配置的表 ⇄ 字符串编码（数据槽同步用）。 */
class AttackGroupsCodecTest {

    private static MonsterType26 t(String name) { return MonsterType26.valueOf(name); }

    @Test
    void emptyTableEncodesToEmptyStringAndBack() {
        assertEquals("", AttackGroupsCodec.encode(Map.of()));
        assertEquals("", AttackGroupsCodec.encode(null));
        assertTrue(AttackGroupsCodec.decode("").isEmpty());
        assertTrue(AttackGroupsCodec.decode(null).isEmpty());
    }

    @Test
    void roundTripKeepsEveryEntryAndSortsById() {
        Map<String, MonsterType26> in = new LinkedHashMap<>();
        in.put("zombie", t("HOSTILE"));
        in.put("minecraft:creeper", t("FRIENDLY"));
        in.put("touhou_little_maid:fairy", t("NEUTRAL"));
        String text = AttackGroupsCodec.encode(in);
        assertEquals("minecraft:creeper=FRIENDLY,touhou_little_maid:fairy=NEUTRAL,zombie=HOSTILE", text);
        Map<String, MonsterType26> out = AttackGroupsCodec.decode(text);
        assertEquals(in, out);
    }

    @Test
    void decodeIsLenientAndNeverThrows() {
        Map<String, MonsterType26> out = AttackGroupsCodec.decode("zombie=HOSTILE,,=HOSTILE,creeper=,spider=banana,skeleton = NEUTRAL ,zombie=FRIENDLY");
        // 坏片段各自丢弃；重复 id 以靠后者为准；档位名大小写与空白都宽容
        assertEquals(2, out.size());
        assertEquals(t("FRIENDLY"), out.get("zombie"));
        assertEquals(t("NEUTRAL"), out.get("skeleton"));
        assertDoesNotThrow(() -> AttackGroupsCodec.decode(",,,,,"));
        assertDoesNotThrow(() -> AttackGroupsCodec.decode("=,a=,=a,a==a"));
    }

    @Test
    void decodeCapsEntriesAtTheLimit() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < AttackGroupsCodec.MAX_ENTRIES + 20; i++) {
            if (i > 0) sb.append(',');
            sb.append("mob").append(i).append("=HOSTILE");
        }
        assertEquals(AttackGroupsCodec.MAX_ENTRIES,
                AttackGroupsCodec.decode(sb.toString()).size());
    }

    @Test
    void inputIsLowerCasedTrimmedAndRejectedWhenNotAnId() {
        assertEquals("minecraft:zombie", AttackGroupsCodec.normalizeEntityId("  Minecraft:Zombie "));
        assertEquals("touhou_little_maid:fairy", AttackGroupsCodec.normalizeEntityId("touhou_little_maid:fairy"));
        assertNull(AttackGroupsCodec.normalizeEntityId(""));
        assertNull(AttackGroupsCodec.normalizeEntityId("   "));
        assertNull(AttackGroupsCodec.normalizeEntityId(null));
        assertNull(AttackGroupsCodec.normalizeEntityId("zombie creeper"));
        assertNull(AttackGroupsCodec.normalizeEntityId("zombie;creeper"));
        assertNull(AttackGroupsCodec.normalizeEntityId("x".repeat(129)));
    }
}
