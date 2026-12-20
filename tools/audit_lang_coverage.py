#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""语言键覆盖审计。

三类问题都会在游戏里直接显示成生硬的 key 文本（比如
`message.touhou_little_maid.altar.built`），但编译期完全看不出来：

  A. 代码里用字面量取用的键，lang 里没有
  B. en_us 与 zh_cn 键集合不一致（某语言缺条目 → 切语言就露 key）
  C. 同一个键在两个文件里重复定义（后一条覆盖前一条，容易漏改）
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src" / "main" / "java"
LANG = ROOT / "src" / "main" / "resources" / "assets" / "touhou_little_maid" / "lang"

# 代码里取用翻译键的形态
KEY_CALL = re.compile(
    r'(?:I18n\s*\.\s*translateToLocal(?:Format|OrNull)?|'
    r'TextComponentTranslation|TextComponentKeybind|'
    r'translateToLocal(?:Format)?|getTranslationKey)\s*\(\s*"([^"]+)"')
TEXT_COMPONENT_STRING = re.compile(
    r'new\s+(?:net\.minecraft\.util\.text\.)?TextComponentString\s*\(')
CJK_TEXT = re.compile(r'[\u3400-\u9fff]')
# 直接写进玩家消息调用（含项目里常见的 send(player, ...) 辅助方法）的中文。
PLAYER_MESSAGE_CALL = re.compile(
    r'(?:\.sendMessage|\.sendStatusMessage|'
    r'\bsend\s*\(\s*(?:player|serverPlayer)|\bmessage\s*\(\s*player)\b[^\n;]*"[^"\n]*[\u3400-\u9fff]')


def strip_comments(text: str) -> str:
    out, i, n = [], 0, len(text)
    while i < n:
        c = text[i]
        if c == "/" and i + 1 < n and text[i + 1] == "/":
            j = text.find("\n", i)
            end = n if j < 0 else j
            out.extend(" " for _ in text[i:end])
            i = end
        elif c == "/" and i + 1 < n and text[i + 1] == "*":
            j = text.find("*/", i + 2)
            end = n if j < 0 else j + 2
            out.extend("\n" if ch == "\n" else " " for ch in text[i:end])
            i = end
        elif c == '"':
            out.append(c)
            i += 1
            while i < n:
                out.append(text[i])
                if text[i] == "\\":
                    i += 1
                    if i < n:
                        out.append(text[i])
                    i += 1
                    continue
                if text[i] == '"':
                    i += 1
                    break
                i += 1
        else:
            out.append(c)
            i += 1
    return "".join(out)


def find_raw_cjk_components(text: str):
    cleaned = strip_comments(text)
    for match in TEXT_COMPONENT_STRING.finditer(cleaned):
        index = match.end()
        depth = 1
        in_string = False
        escaped = False
        while index < len(cleaned) and depth:
            char = cleaned[index]
            if in_string:
                if escaped:
                    escaped = False
                elif char == "\\":
                    escaped = True
                elif char == '"':
                    in_string = False
            elif char == '"':
                in_string = True
            elif char == "(":
                depth += 1
            elif char == ")":
                depth -= 1
            index += 1
        argument = cleaned[match.end():index - 1]
        if CJK_TEXT.search(argument):
            yield cleaned.count("\n", 0, match.start()) + 1


def load_lang(path: Path):
    entries, dups = {}, []
    for raw in path.read_text(encoding="utf-8", errors="replace").splitlines():
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        if "=" not in line:
            continue
        k = line.split("=", 1)[0].strip()
        if not k:
            continue
        if k in entries:
            dups.append(k)
        entries[k] = line.split("=", 1)[1]
    return entries, dups


def key_present(key: str, entries: dict) -> bool:
    """键以 '.' 结尾表示代码里是 `前缀 + 动态后缀`，只要同前缀下有完整键即可。"""
    if key.endswith("."):
        return any(k.startswith(key) for k in entries)
    return key in entries


def main():
    strict = "--strict" in sys.argv
    fails = 0

    zh, zh_dup = load_lang(LANG / "zh_cn.lang")
    en, en_dup = load_lang(LANG / "en_us.lang")

    print("=" * 72)
    print("语言键覆盖审计")
    print("=" * 72)
    print(f"zh_cn {len(zh)} 条 / en_us {len(en)} 条")

    # B. 两语言键集合差异
    only_zh = sorted(set(zh) - set(en))
    only_en = sorted(set(en) - set(zh))
    if only_zh:
        fails += len(only_zh)
        print(f"\n[FAIL] 只有 zh_cn 有（英文客户端会露 key）：{len(only_zh)} 条")
        for k in only_zh[:15]:
            print(f"       {k}")
    if only_en:
        fails += len(only_en)
        print(f"\n[FAIL] 只有 en_us 有（中文客户端会露 key）：{len(only_en)} 条")
        for k in only_en[:15]:
            print(f"       {k}")

    # C. 重复定义
    for name, dups in (("zh_cn", zh_dup), ("en_us", en_dup)):
        if dups:
            fails += len(dups)
            print(f"\n[FAIL] {name}.lang 重复定义 {len(dups)} 条（后者覆盖前者）")
            for k in sorted(set(dups))[:15]:
                print(f"       {k}")

    # A. 代码用到的字面量键
    used = {}
    for p in SRC.rglob("*.java"):
        t = strip_comments(p.read_text(encoding="utf-8", errors="replace"))
        for k in KEY_CALL.findall(t):
            if "." in k and not k.startswith("#"):
                used.setdefault(k, p.relative_to(SRC))

    missing = {k: v for k, v in used.items() if not key_present(k, zh)}
    if missing:
        fails += len(missing)
        print(f"\n[FAIL] 代码取用但 zh_cn.lang 没有：{len(missing)} 条")
        for k, src in sorted(missing.items())[:25]:
            print(f"       {k}   ({src})")

    # D. 玩家文本组件 / 消息调用中的硬编码中文
    raw_cjk = set()
    for p in SRC.rglob("*.java"):
        text = p.read_text(encoding="utf-8", errors="replace")
        lines = set(find_raw_cjk_components(text))
        cleaned = strip_comments(text)
        for m in PLAYER_MESSAGE_CALL.finditer(cleaned):
            lines.add(cleaned.count("\n", 0, m.start()) + 1)
        for line in lines:
            raw_cjk.add((p.relative_to(SRC), line))
    if raw_cjk:
        fails += len(raw_cjk)
        print(f"\n[FAIL] 玩家提示含硬编码中文：{len(raw_cjk)} 处")
        for src, line in sorted(raw_cjk)[:50]:
            print(f"       {src}:{line}")

    print()
    print(f"代码字面量键 {len(used)} 个；硬编码中文文本 {len(raw_cjk)} 处；问题合计 {fails} 项")
    return 1 if (fails and strict) else 0


if __name__ == "__main__":
    sys.exit(main())
