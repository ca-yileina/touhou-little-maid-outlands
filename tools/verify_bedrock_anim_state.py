#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r32 Bedrock 状态选动画门禁（源码锚定）。

旧 applyClips「只精确同名否则 names().iterator().next()」对外部 Bedrock 包
(animation.<id>.<state> 命名) 匹配不上、且依赖 HashMap 顺序 → 永远待机 / 乱切。
现改为纯决策类 BedrockAnimState.pick/fallback，词级 token 匹配 + 确定性退化。
"""
import os, re, sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PKG = os.path.join(ROOT, "src", "main", "java", "com", "github", "tartaricacid", "touhoulittlemaid")

PASS = FAIL = 0


def read(*rel):
    with open(os.path.join(PKG, *rel), encoding="utf-8") as f:
        return f.read()


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1; print(f"  PASS  {name}")
    else:
        FAIL += 1; print(f"  FAIL  {name}  {detail}")


def main():
    st = read("client", "bedrock", "BedrockAnimState.java")
    anim = read("client", "BedrockAnimation.java")

    print("[1] 纯决策类（零 MC 依赖）")
    check("BedrockAnimState 不 import net.minecraft",
          "net.minecraft" not in st)
    check("提供 pick / fallback / canonicalize 三个公共静态方法",
          all(x in st for x in (
              "public static String pick(List<String> stateScripts, Set<String> animNames)",
              "public static String fallback(Set<String> animNames)",
              "public static String canonicalize(String state)")))
    check("退化用 Collections.min（确定字典序，非 HashMap 顺序）",
          "Collections.min(animNames)" in st)
    check("pick 同状态多命中取字典序最小（best==null||n.compareTo(best)<0）",
          re.search(r"n\.compareTo\(best\)\s*<\s*0", st) is not None)

    print("[2] 词级匹配（防 position 误配 sit）")
    check("存在 token 切分（按非字母数字）",
          "isLetterOrDigit" in st and "splitTokens" in st)
    check("同名 / .<state> 后缀 / token 命中三种判据",
          "equalsIgnoreCase(canonical)" in st and "endsWith(\".\" + canonical)" in st
          and "g.tokens.contains(tok)" in st)
    check("walk/attack/idle/sit/swim/ride/sleep 状态组已定义",
          all(f'new Group("{s}"' in st for s in ("walk", "attack", "idle", "sit", "swim", "ride", "sleep")))

    print("[3] applyClips 已接入新选择器")
    check("applyClips 调用 BedrockAnimState.pick",
          "BedrockAnimState.pick(scripts, clip.names())" in anim)
    check("applyClips 退化调用 BedrockAnimState.fallback",
          "BedrockAnimState.fallback(clip.names())" in anim)
    check("旧的 names().iterator().next() 式退化已移除（不再 for 取首条）",
          "for (String n : clip.names()) { name = n; break; }" not in anim)
    check("旧的精确同名匹配已移除（不再 for scripts 取 clip.clip(s)）",
          "if (clip.clip(s) != null) { name = s; break; }" not in anim)

    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
