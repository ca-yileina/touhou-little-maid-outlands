package com.github.tartaricacid.touhoulittlemaid.command;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** r45：/tlm Tab 补全——光标在第几个参数就给哪一组候选。 */
class TlmCompletionTableTest {

    private static final List<String> WORDS = TlmCompletionTable.allStaticWords();

    /** 记录被问到的来源，顺便断言「没轮到的来源不该被调用」（避免白白遍历注册表）。 */
    private static final class Fake implements TlmCompletionTable.Sources {
        final List<String> asked = new ArrayList<>();

        private List<String> one(String tag) { asked.add(tag); return List.of(tag); }

        @Override public List<String> itemPaths() { return one("item"); }
        @Override public List<String> modelIds() { return one("model"); }
        @Override public List<String> soundPacks() { return one("pack"); }
        @Override public List<String> soundEvents() { return one("event"); }
        @Override public List<String> configKeys() { return one("key"); }
        @Override public List<String> configValues(String key) { asked.add("value:" + key); return List.of("true", "false"); }
        @Override public List<String> entityIds() { return one("entity"); }
        @Override public List<String> configuredEntityIds() { return one("configured"); }
        @Override public List<String> recipeIds() { return one("recipe"); }
    }

    private static List<String> c(String... args) {
        return TlmCompletionTable.candidates(args, new Fake());
    }

    @Test
    void firstWordOffersEveryTopLevelSubcommand() {
        List<String> root = c("");
        assertEquals(TlmCompletionTable.ROOT, root);
        // 与 CommandMaidSkin 的 usage 文本逐一对得上
        assertEquals(List.of("altar", "attack", "backup", "config", "give", "power", "sit", "skin", "sound"),
                root);
    }

    @Test
    void secondWordFollowsEachSubcommandsOwnMenu() {
        assertEquals(TlmCompletionTable.ALTAR, c("altar", ""));
        assertEquals(TlmCompletionTable.POWER, c("power", ""));
        assertEquals(TlmCompletionTable.SIT, c("sit", ""));
        assertEquals(TlmCompletionTable.SKIN, c("skin", ""));
        assertEquals(TlmCompletionTable.SOUND, c("sound", ""));
        assertEquals(TlmCompletionTable.ATTACK, c("attack", ""));
        assertEquals(TlmCompletionTable.CONFIG, c("config", ""));
        assertEquals(TlmCompletionTable.BACKUP, c("backup", ""));
        assertTrue(TlmCompletionTable.candidates(new String[]{"backup", "get", ""}, new Fake()).isEmpty());
        // 大小写不敏感：命令分发用的也是 equalsIgnoreCase
        assertEquals(TlmCompletionTable.CONFIG, c("CONFIG", ""));
    }

    @Test
    void runtimeSourcesAreUsedOnlyWhereTheyApply() {
        Fake f = new Fake();
        assertEquals(List.of("item"), TlmCompletionTable.candidates(new String[]{"give", ""}, f));
        assertEquals(List.of("model"), TlmCompletionTable.candidates(new String[]{"skin", "set", ""}, f));
        assertEquals(List.of("pack"), TlmCompletionTable.candidates(new String[]{"sound", "set", ""}, f));
        assertEquals(List.of("event"), TlmCompletionTable.candidates(new String[]{"sound", "play", ""}, f));
        assertEquals(List.of("entity"), TlmCompletionTable.candidates(new String[]{"attack", "set", ""}, f));
        assertEquals(List.of("configured"), TlmCompletionTable.candidates(new String[]{"attack", "clear", ""}, f));
        assertEquals(List.of("key"), TlmCompletionTable.candidates(new String[]{"config", "get", ""}, f));
        assertEquals(List.of("key"), TlmCompletionTable.candidates(new String[]{"config", "set", ""}, f));
        assertEquals(List.of("true", "false"), TlmCompletionTable.candidates(new String[]{"config", "set", "AutoFetchInfo", ""}, f));
        assertEquals(List.of("friendly", "neutral", "hostile"), TlmCompletionTable.candidates(new String[]{"attack", "set", "zombie", ""}, f));
        assertEquals(List.of("recipe"), TlmCompletionTable.candidates(new String[]{"altar", "recipe", ""}, f));
        assertEquals(List.of("item", "model", "pack", "event", "entity", "configured", "key", "key", "value:AutoFetchInfo", "recipe"), f.asked);
    }

    @Test
    void nothingToCompletePastTheLastMeaningfulArgument() {
        assertTrue(c().isEmpty());
        assertTrue(c("altar", "test", "").isEmpty());
        assertTrue(c("power", "set", "").isEmpty());
        assertTrue(c("power", "add", "5", "").isEmpty());
        assertTrue(c("skin", "list", "").isEmpty());
        assertTrue(c("skin", "download", "").isEmpty());
        assertTrue(c("attack", "list", "").isEmpty());
        assertTrue(c("attack", "entity", "").isEmpty());
        assertTrue(c("attack", "clear", "zombie", "").isEmpty());
        assertTrue(c("config", "list", "").isEmpty());
        assertTrue(c("config", "reload", "").isEmpty());
        // 第四个参数交给来源按配置项类型决定（假来源对任何键都给布尔候选）
        assertEquals(List.of("true", "false"), c("config", "set", "PowerMobChance", ""));
        assertTrue(c("nosuch", "").isEmpty());
        assertTrue(TlmCompletionTable.candidates(null, new Fake()).isEmpty());
        assertTrue(TlmCompletionTable.candidates(new String[]{"give", ""}, null).isEmpty());
    }

    @Test
    void staticWordsAreUniquePerListLowercaseAndContainNoWhitespace() {
        // 不同子命令之间允许重名（skin/sound/attack 都有 list 与 set），同一组内不能重复
        for (List<String> group : List.of(TlmCompletionTable.ROOT, TlmCompletionTable.ALTAR,
                TlmCompletionTable.POWER, TlmCompletionTable.SIT, TlmCompletionTable.SKIN,
                TlmCompletionTable.SOUND, TlmCompletionTable.ATTACK, TlmCompletionTable.ATTACK_TYPES,
                TlmCompletionTable.CONFIG, TlmCompletionTable.BACKUP)) {
            assertEquals(group.size(), group.stream().distinct().count(), "组内有重复: " + group);
        }
        for (String w : WORDS) {
            assertEquals(w.toLowerCase(java.util.Locale.ROOT), w);
            assertFalse(w.isBlank(), "候选不能是空白: [" + w + "]");
        }
    }
}
