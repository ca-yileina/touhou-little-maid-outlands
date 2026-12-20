#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""NBT 存档对称性审计：写进去的键必须能读回来，读的键必须有处可写。

为什么值得单独做：1.12.2 的 NBT 是弱类型、无 schema，键名写错一个字母，
编译通过、运行不报错、只有玩家重启后发现东西没了。这类 bug 在真机里极难复现
（要「存档 → 退出 → 重进」），但在源码里是纯文本可查的。

检查三件事：
  A. 同一对 write/read 方法之间，写侧有、读侧没有的键（数据静默丢失）
  B. 读侧有、写侧没有的键（永远是默认值，等于该功能没存档）
  C. 读侧用 getXxx 取一个可能不存在的键却没 hasKey 兜底（会拿到 0 / 空串，
     把「没存过」和「存了 0」混淆）

用法: python3 tools/audit_nbt_symmetry.py [--strict]
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src" / "main" / "java"

# 写侧 / 读侧方法名（1.12.2 Forge + 1.20+ 两套都认）
WRITE_METHODS = ("writeToNBT", "writeEntityToNBT", "serializeNBT")
READ_METHODS = ("readFromNBT", "readEntityFromNBT", "deserializeNBT")

WRITE_CALL = re.compile(r"\b(?:set\w+|setTag)\s*\(\s*\"([^\"]+)\"")
READ_CALL = re.compile(r"\b((?:get|has)\w+)\s*\(\s*\"([^\"]+)\"")

# 这些 get 是「判定存在性」的，不参与「无兜底」检查
GUARD_CALLS = ("hasKey", "hasUniqueId", "hasNoTags")


def strip_comments(text: str) -> str:
    """去掉 // 与 /* */ 注释，避免注释里的示例键干扰统计。"""
    out = []
    i, n = 0, len(text)
    while i < n:
        c = text[i]
        if c == "/" and i + 1 < n and text[i + 1] == "/":
            j = text.find("\n", i)
            i = n if j < 0 else j
        elif c == "/" and i + 1 < n and text[i + 1] == "*":
            j = text.find("*/", i + 2)
            i = n if j < 0 else j + 2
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


def method_body(text: str, start: int) -> str:
    """从方法签名的 '{' 起做花括号配对，返回方法体（不含签名）。"""
    i = text.find("{", start)
    if i < 0:
        return ""
    depth, j = 0, i
    while j < len(text):
        if text[j] == "{":
            depth += 1
        elif text[j] == "}":
            depth -= 1
            if depth == 0:
                return text[i + 1:j]
        j += 1
    return text[i + 1:]


def find_methods(text: str, names) -> dict:
    """返回 {方法名: 方法体}，同名重载取第一个。"""
    found = {}
    for name in names:
        for m in re.finditer(r"\b" + name + r"\s*\([^)]*\)\s*(?:throws [\w, .]+)?\s*\{", text):
            if name not in found:
                found[name] = method_body(text, m.start())
    return found


def audit_file(path: Path):
    raw = path.read_text(encoding="utf-8", errors="replace")
    text = strip_comments(raw)
    writes = find_methods(text, WRITE_METHODS)
    reads = find_methods(text, READ_METHODS)
    if not writes or not reads:
        return None

    w_keys, r_keys = {}, {}
    for body in writes.values():
        for k in WRITE_CALL.findall(body):
            w_keys[k] = w_keys.get(k, 0) + 1
    for body in reads.values():
        for call, k in READ_CALL.findall(body):
            r_keys[k] = r_keys.get(k, 0) + 1

    # hasKey 算「读侧认识这个键」，但不算「无兜底」
    read_names = set(r_keys)
    guards = {k for body in reads.values()
              for call, k in READ_CALL.findall(body) if call.startswith("has")}

    only_write = sorted(set(w_keys) - read_names)
    only_read = sorted(set(r_keys) - set(w_keys))
    unguarded = []
    for body in reads.values():
        for call, k in READ_CALL.findall(body):
            if call.startswith("has"):
                continue
            if k in guards:
                continue
            if k in w_keys:
                continue  # 同文件写过，是自洽的
            unguarded.append((k, call))

    return {
        "path": path,
        "only_write": only_write,
        "only_read": only_read,
        "unguarded": unguarded,
        "w": w_keys,
        "r": r_keys,
    }


def main():
    strict = "--strict" in sys.argv
    fails, warns, checked = 0, 0, 0
    print("=" * 72)
    print("NBT 存档对称性审计")
    print("=" * 72)

    for path in sorted(SRC.rglob("*.java")):
        r = audit_file(path)
        if not r:
            continue
        checked += 1
        rel = path.relative_to(SRC)
        if r["only_write"]:
            fails += len(r["only_write"])
            print(f"\n[FAIL] {rel}")
            for k in r["only_write"]:
                print(f"       写入但从不读取: \"{k}\"  → 存档里有、逻辑里没有")
        if r["only_read"]:
            fails += len(r["only_read"])
            print(f"\n[FAIL] {rel}")
            for k in r["only_read"]:
                print(f"       读取但从不写入: \"{k}\"  → 永远读到默认值")
        if r["unguarded"]:
            warns += len(r["unguarded"])
            print(f"\n[WARN] {rel}")
            for k, call in r["unguarded"]:
                print(f"       {call}(\"{k}\") 前无 hasKey，缺省时按默认值处理")

    print("\n" + "=" * 72)
    print(f"扫描 {checked} 个含 NBT 方法的类：{fails} 项不对称，{warns} 项无兜底")
    if fails == 0:
        print("A/B 组通过：写读键集合闭合")
    return 1 if (fails and strict) else 0


if __name__ == "__main__":
    sys.exit(main())
