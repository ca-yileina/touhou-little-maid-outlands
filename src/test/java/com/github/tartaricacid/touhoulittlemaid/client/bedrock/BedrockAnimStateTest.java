package com.github.tartaricacid.touhoulittlemaid.client.bedrock;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** r32 Bedrock 状态选动画的纯决策契约：多动画时按当前状态选对那条，且结果确定。 */
class BedrockAnimStateTest {

    private static Set<String> names(String... n) {
        return new LinkedHashSet<>(Arrays.asList(n));
    }

    @Test void picksWalkWhenWalkingState() {
        List<String> scripts = Arrays.asList("walk", "idle");
        Set<String> anims = names("animation.maid.idle", "animation.maid.walk", "animation.maid.attack");
        assertEquals("animation.maid.walk", BedrockAnimState.pick(scripts, anims));
    }

    @Test void prefersHigherStateInOrder() {
        // scripts 越靠前越优先：攻击时应选 attack 而非 walk
        List<String> scripts = Arrays.asList("attack", "walk", "idle");
        Set<String> anims = names("walk", "attack", "idle");
        assertEquals("attack", BedrockAnimState.pick(scripts, anims));
    }

    @Test void tokenBoundaryNotSubstring() {
        // "awkward" 不该被当成 "walk"；含 "walk"/"run"/"move" token 才算
        assertNull(BedrockAnimState.pick(Arrays.asList("walk"), names("animation.maid.awkward")));
        assertNotNull(BedrockAnimState.pick(Arrays.asList("walk"), names("animation.maid.running_a")));
    }

    @Test void synonymWalkRunMoveAreSameState() {
        Set<String> anims = names("animation.x.move");
        assertNotNull(BedrockAnimState.pick(Arrays.asList("walk"), anims), "move token 落在 walk 组");
        Set<String> run = names("animation.x.sprint");
        assertNotNull(BedrockAnimState.pick(Arrays.asList("walk"), run), "sprint token 落在 walk 组");
        // 词级匹配不会被无关词命中（position 不算 sit，movement 不算 move）
        assertNull(BedrockAnimState.pick(Arrays.asList("sit"), names("animation.x.position")));
        assertNull(BedrockAnimState.pick(Arrays.asList("move_not_a_state"), names("animation.x.movement")));
    }

    @Test void attackSynonyms() {
        for (String a : new String[]{"animation.p.attack", "swing", "slash", "animation.p.shoot"}) {
            assertNotNull(BedrockAnimState.pick(Arrays.asList("attack"), names(a)), a);
        }
    }

    @Test void fallbackIsDeterministic() {
        // 多条且都不匹配状态时，退化取字典序最小（不依赖输入顺序 / HashMap 顺序）
        Set<String> one = names("zzz", "aaa", "mmm");
        assertEquals("aaa", BedrockAnimState.fallback(one));
        Set<String> reordered = names("mmm", "aaa", "zzz");
        assertEquals(BedrockAnimState.fallback(one), BedrockAnimState.fallback(reordered));
    }

    @Test void pickReturnsNullWhenNoMatch() {
        assertNull(BedrockAnimState.pick(Arrays.asList("fly"), names("animation.a.walk")));
    }

    @Test void emptyAndNullSafety() {
        assertNull(BedrockAnimState.pick(null, names("x")));
        assertNull(BedrockAnimState.pick(Arrays.asList("idle"), null));
        assertNull(BedrockAnimState.fallback(null));
        assertNull(BedrockAnimState.fallback(names()));
    }

    @Test void sameStateMultipleAnimsPicksLeastLexical() {
        Set<String> anims = names("animation.b.walk", "animation.a.walk");
        assertEquals("animation.a.walk", BedrockAnimState.pick(Arrays.asList("walk"), anims));
    }

    @Test void canonicalizeNormalizesMotionWords() {
        assertEquals("walk", BedrockAnimState.canonicalize("Walking"));
        assertEquals("attack", BedrockAnimState.canonicalize("attacking"));
        assertEquals("idle", BedrockAnimState.canonicalize("stand"));
        assertEquals("sit", BedrockAnimState.canonicalize("sitting"));
    }

    @Test void r47ScriptPathsResolveToStatesSoPickIsNotDead() {
        // 运行时 scripts 是 Java 资源路径；旧版整串 canonicalize 永不命中 → pick 恒空
        List<String> scripts = List.of(
                "touhou_little_maid:animation/maid/default/head/default.js",
                "touhou_little_maid:animation/maid/default/arm/swing.js",
                "touhou_little_maid:animation/maid/default/leg/default.js");
        Set<String> anims = names("animation.maid.idle", "animation.maid.walk", "animation.maid.attack");
        // swing.js → attack 组，且排在 default.js 之前命中
        assertEquals("animation.maid.attack", BedrockAnimState.pick(scripts, anims));
        assertEquals("attack", BedrockAnimState.canonicalizeScript(
                "touhou_little_maid:animation/maid/default/arm/swing.js"));
        assertEquals("walk", BedrockAnimState.canonicalizeScript(
                "touhou_little_maid:animation/maid/base/walk/leg.js"));
        assertNull(BedrockAnimState.canonicalizeScript(
                "touhou_little_maid:animation/maid/default/head/blink.js"));
        assertEquals(List.of("attack", "walk"), BedrockAnimState.statesFromScripts(List.of(
                "touhou_little_maid:animation/maid/default/arm/swing.js",
                "touhou_little_maid:animation/maid/base/walk/leg.js",
                "touhou_little_maid:animation/maid/default/arm/swing.js")));
    }
}
