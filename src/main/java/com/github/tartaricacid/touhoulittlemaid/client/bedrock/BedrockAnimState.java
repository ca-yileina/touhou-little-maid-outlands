package com.github.tartaricacid.touhoulittlemaid.client.bedrock;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * <b>Bedrock 动画的状态选动画（r32，纯决策，零 MC 依赖，可离线单测）</b>。
 *
 * <p><b>要解决的问题</b>：外部 Bedrock 女仆包的 {@code *.animation.json} 往往含多条按
 * 动作命名的动画（{@code animation.xxx.walk} / {@code .attack} / {@code .idle} …）。旧版
 * {@code BedrockAnimation.applyClips} 只在 {@code scripts}（本工程内置状态名，如
 * {@code walk/attack/idle}）里找<b>完全同名</b>的动画；Bedrock 动画名带前缀且未必同名，
 * 于是匹配不上、退回 {@code names().iterator().next()}（HashMap 无序，结果不稳定，
 * 表现为「永远待机 / 偶尔随机切一条」）。本类把「当前状态 → 该播哪条动画」变成确定的、
 * 可测的规则。
 *
 * <p>没有 {@code .animation_controllers.json} 可解析（本工程与上游均无该文件），因此不做
 * Molang controller 求值；只覆盖真实存在的「按状态在多个动画名里选一条」这一步。
 */
public final class BedrockAnimState {

    private BedrockAnimState() {}

    /**
     * 状态名 → 可接受的动画名片段（小写、token 级）。key 是 {@code scripts} 里的内置状态名，
     * value 是匹配 Bedrock 动画名时允许的关键词集合。未列出的状态按「同名 / .后缀」兜底匹配。
     */
    private static final class Group {
        final String canonical;
        final Set<String> tokens;
        Group(String canonical, String... tokens) {
            this.canonical = canonical;
            this.tokens = new LinkedHashSet<>(Arrays.asList(tokens));
            this.tokens.add(canonical);
        }
    }

    private static final List<Group> GROUPS = Arrays.asList(
            new Group("walk", "walk", "walking", "walks", "move", "moving", "run", "running", "sprint"),
            new Group("attack", "attack", "attacks", "attacking", "swing", "swipe", "slash", "shoot", "fire"),
            new Group("idle", "idle", "stand", "standing", "rest", "default", "breath"),
            new Group("sit", "sit", "sitting", "sitdown"),
            new Group("swim", "swim", "swimming", "float", "floated"),
            new Group("ride", "ride", "riding", "mount", "saddle"),
            new Group("sleep", "sleep", "sleeping", "bed")
    );

    /** 把一个内置状态名归一到 canonical（walk/walking → walk）。找不到就返回原值小写。 */
    public static String canonicalize(String state) {
        if (state == null) return null;
        String s = state.toLowerCase();
        for (Group g : GROUPS) {
            if (g.tokens.contains(s) || s.equals(g.canonical)) return g.canonical;
        }
        return s;
    }

    /** 一个动画名（按非字母数字切 token）是否命中某 canonical 状态的关键词集。 */
    private static boolean matchesState(String canonical, String animName) {
        if (animName == null || animName.isEmpty()) return false;
        // 1) 完全同名
        if (animName.equalsIgnoreCase(canonical)) return true;
        // 2) Bedrock 约定 animation.<id>.<state>
        String lower = animName.toLowerCase();
        if (lower.endsWith("." + canonical)) return true;
        // 3) token 级包含（walk/walking/run/move… 落在动画名的某个 token 上）
        Group g = groupFor(canonical);
        if (g == null) return false;
        for (String tok : splitTokens(lower)) {
            if (g.tokens.contains(tok)) return true;
        }
        return false;
    }

    private static Group groupFor(String canonical) {
        for (Group g : GROUPS) {
            if (g.canonical.equals(canonical)) return g;
        }
        return null;
    }

    /** 按非字母数字切分并转小写；用于 token 级匹配，避免 "walk" 误配 "awkward"。 */
    private static List<String> splitTokens(String name) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            if (Character.isLetterOrDigit(ch)) {
                cur.append(Character.toLowerCase(ch));
            } else if (cur.length() > 0) {
                out.add(cur.toString());
                cur.setLength(0);
            }
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    /**
     * 给定「按优先级排列的当前状态名」（{@code scripts}，越靠前越优先）与该模型可用动画名集合，
     * 返回应播放的动画名；没有命中返回 {@code null}（由调用方决定是否退化）。
     *
     * <p>确定性问题：多状态时取<b>第一个能匹配上的状态</b>；同一状态若匹配到多条动画，
     * 取<b>字典序最小</b>的一条，保证结果稳定、可离线复现（不依赖 HashMap 顺序）。
     */
    public static String pick(List<String> stateScripts, Set<String> animNames) {
        if (animNames == null || animNames.isEmpty()) return null;
        if (stateScripts != null) {
            for (String raw : stateScripts) {
                String canonical = canonicalize(raw);
                if (canonical == null) continue;
                String best = null;
                for (String n : animNames) {
                    if (matchesState(canonical, n)) {
                        if (best == null || n.compareTo(best) < 0) best = n;
                    }
                }
                if (best != null) return best;
            }
        }
        return null;
    }

    /** 退化：无状态命中时，返回字典序最小的动画名（确定性，替代旧的 names().iterator().next()）。 */
    public static String fallback(Set<String> animNames) {
        if (animNames == null || animNames.isEmpty()) return null;
        return Collections.min(animNames);
    }
}
