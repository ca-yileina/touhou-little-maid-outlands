#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
L3 资源转换层 · 第一件工具：26.1 语言 JSON  →  1.12.2 .lang

背景
----
Minecraft 1.13+（含 26.1）的语言文件是 `assets/<ns>/lang/zh_cn.json`，
格式 {"key": "文本"}；而 1.12.2 仍是 `assets/<ns>/lang/zh_cn.lang`，
格式为每行 `key=文本`。模型包/皮肤包的名称、GUI 文案、任务描述等大量文本
都在这些文件里，是最值得批量转换、见效最快的一块资产。

用法
----
  # 先看会转出什么，不写文件
  python3 tools/convert_lang.py \
      --src /path/to/TLM-26.1/src/main/resources/assets/touhou_little_maid/lang \
      --out /path/to/tlm-p0-starter/src/main/resources/assets/touhou_little_maid/lang \
      --dry-run

  # 确认后实际写出
  python3 tools/convert_lang.py --src ... --out ...

  # 若源 JSON 有嵌套分组，用 --flatten 展平成 dot 键
  python3 tools/convert_lang.py --src ... --out ... --flatten

注意
----
* 只处理 *.json；输出文件名取小写主名 + .lang（zh_cn.json → zh_cn.lang）。
* 值里的换行转成 \\n（.lang 是逐行格式），回车丢弃；`%s/%d/%%` 占位原样保留。
* 跳过以 `_` 开头的注释键和空值；非字符串值默认跳过，--strict 则报错。
* 值里包含 `=` 是安全的：写入时按第一个 `=` 分割，读取端同理。
* 输出 UTF-8 无 BOM、按 key 排序，方便 diff 与后续增量维护。
* 合规：搬运文本需遵守原项目许可；模型/贴图/语音另受 CC BY-NC-SA 4.0 约束。
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path


def flatten(obj: dict, prefix: str = "") -> dict[str, str]:
    """把嵌套 dict 展平成 a.b.c 形式；只保留叶子上的字符串值。"""
    out: dict[str, str] = {}
    for k, v in obj.items():
        key = f"{prefix}.{k}" if prefix else str(k)
        if isinstance(v, dict):
            out.update(flatten(v, key))
        else:
            out[key] = v
    return out


def normalize_value(value: str) -> str:
    """转成 .lang 单行可承载的文本。"""
    return value.replace("\r\n", "\n").replace("\r", "\n").replace("\n", r"\n")


def convert_one(src: Path, dst: Path, *, do_flatten: bool,
                strict: bool, dry_run: bool) -> tuple[int, int, list[str]]:
    warnings: list[str] = []
    try:
        raw = json.loads(src.read_text(encoding="utf-8-sig"))
    except (OSError, json.JSONDecodeError) as e:
        raise RuntimeError(f"{src.name}: 无法解析 JSON: {e}") from e

    if not isinstance(raw, dict):
        raise RuntimeError(f"{src.name}: 顶层不是对象（实际 {type(raw).__name__}）")

    pairs = flatten(raw) if do_flatten else dict(raw)

    lines: list[str] = []
    skipped = 0
    for key, value in sorted(pairs.items()):
        if not key or key.startswith("_"):
            skipped += 1
            continue
        if not isinstance(value, str):
            msg = f"{src.name}: 键 {key!r} 的值不是字符串（{type(value).__name__}）"
            if strict:
                raise RuntimeError(msg)
            warnings.append(msg + "，已跳过")
            skipped += 1
            continue
        if value == "":
            skipped += 1
            continue
        if "\t" in key or "=" in key:
            warnings.append(f"{src.name}: 键 {key!r} 含特殊字符，请人工复核")
        lines.append(f"{key}={normalize_value(value)}")

    if not dry_run:
        dst.parent.mkdir(parents=True, exist_ok=True)
        dst.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")

    return len(lines), skipped, warnings


def main() -> int:
    ap = argparse.ArgumentParser(description="26.1 lang JSON → 1.12.2 .lang")
    ap.add_argument("--src", required=True, type=Path, help="26.1 的 lang 目录")
    ap.add_argument("--out", required=True, type=Path, help="1.12.2 的 lang 输出目录")
    ap.add_argument("--flatten", action="store_true", help="展平嵌套 JSON 键")
    ap.add_argument("--strict", action="store_true", help="非字符串值直接报错而非跳过")
    ap.add_argument("--dry-run", action="store_true", help="只统计，不写文件")
    args = ap.parse_args()

    if not args.src.is_dir():
        print(f"[错误] --src 不是目录: {args.src}", file=sys.stderr)
        return 2

    sources = sorted(p for p in args.src.rglob("*.json") if p.is_file())
    if not sources:
        print(f"[错误] 在 {args.src} 下没找到 *.json", file=sys.stderr)
        return 2

    print(f"源目录 : {args.src}")
    print(f"输出   : {args.out}{'  (dry-run，不写文件)' if args.dry_run else ''}")
    print(f"找到 {len(sources)} 个语言文件\n")

    total = skipped_total = 0
    all_warnings: list[str] = []
    for src in sources:
        dst = args.out / (src.stem.lower() + ".lang")
        try:
            n, skipped, warns = convert_one(
                src, dst,
                do_flatten=args.flatten,
                strict=args.strict,
                dry_run=args.dry_run,
            )
        except RuntimeError as e:
            print(f"[失败] {e}", file=sys.stderr)
            return 1
        total += n
        skipped_total += skipped
        all_warnings.extend(warns)
        print(f"  {src.name:<24} → {dst.name:<20} {n:>6} 条，跳过 {skipped}")

    print(f"\n合计写出 {total} 条，跳过 {skipped_total} 条")
    if all_warnings:
        print(f"\n{len(all_warnings)} 条提示（前 10 条）：")
        for w in all_warnings[:10]:
            print("  · " + w)
    if args.dry_run:
        print("\n这是 dry-run，未写入任何文件。去掉 --dry-run 即可实际生成。")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
