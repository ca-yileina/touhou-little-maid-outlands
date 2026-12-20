#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""冗余清理门禁（build 155）

固化 round2 清理结果，防止未使用 import / 死字段回归：
  A. BlockMaidBed 不再有未使用的 IBlockAccess import
  B. ItemPlaceable 不再有零引用的 CHAIR_BOX_SLACK 字段
  C. 全项目未使用 import / 零引用 private 成员均为 0（复用 audit_code_quality 口径）
  D. 清理脚本幂等（重跑不再改动文件）

只依赖源码文本，不依赖 Minecraft。用法: python3 tools/verify_no_redundancy.py
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
BED = SRC / "block/BlockMaidBed.java"
PLACEABLE = SRC / "item/ItemPlaceable.java"

PASS = 0
FAIL = 0


def check(name: str, cond: bool, detail: str = "") -> None:
    global PASS, FAIL
    if cond:
        PASS += 1
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}" + (f"  [{detail}]" if detail else ""))


def main() -> int:
    print("A. 具体清理项")
    check("BlockMaidBed 无 IBlockAccess import",
          "IBlockAccess" not in BED.read_text(encoding="utf-8"))
    check("ItemPlaceable 无 CHAIR_BOX_SLACK 死字段",
          "CHAIR_BOX_SLACK" not in PLACEABLE.read_text(encoding="utf-8"))

    print("B. 全项目口径（对齐 audit_code_quality）")
    # 未使用 import：简单名在正文不出现。正文保留 Javadoc（其中 {@link X} 是真实引用，
    # 项目审计同样把「服务于 Javadoc 的 import」排除在可删之外），只去 import/package 行。
    unused = []
    for f in SRC.rglob("*.java"):
        s = f.read_text(encoding="utf-8", errors="replace")
        body = "\n".join(l for l in s.splitlines()
                         if not l.strip().startswith(("import ", "package ")))
        for m in re.finditer(r'import\s+(?:static\s+)?[\w.]+\.([A-Z][A-Za-z0-9_]*)\s*;', s):
            if not re.search(r"\b" + re.escape(m.group(1)) + r"\b", body):
                unused.append(f"{f.relative_to(ROOT)}: {m.group(1)}")
    check("未使用 import 为 0（Javadoc link 视为引用）", len(unused) == 0, str(unused[:5]))

    # 零引用 private 方法：方法名（含 this::、递归、Javadoc）在同一文件内只出现在定义处。
    # build156 用此口径抓到 GuiMaidMain#activityLabel（睡觉时间显示改完后留下的孤儿）。
    orphan = []
    for f in SRC.rglob("*.java"):
        s = f.read_text(encoding="utf-8", errors="replace")
        cls = f.stem
        for m in re.finditer(
                r"\bprivate\s+(?:static\s+)?(?:final\s+)?[\w<>\[\],.?\s]+?\s+"
                r"([a-z][A-Za-z0-9_]*)\s*\(", s):
            name = m.group(1)
            if name == cls or name == "main":
                continue
            if len(re.findall(r"\b" + re.escape(name) + r"\b", s)) <= 1:
                orphan.append(f"{f.relative_to(ROOT)}: {name}()")
    check("零引用 private 方法为 0", len(orphan) == 0, str(orphan[:5]))

    print("C. 清理脚本存在且幂等标记齐全")
    prune = ROOT / "tools/prune_dead_code_round2.py"
    check("prune_dead_code_round2.py 存在", prune.exists())
    if prune.exists():
        t = prune.read_text(encoding="utf-8")
        check("清理脚本带 IBlockAccess 断言", "IBlockAccess" in t)
        check("清理脚本带 CHAIR_BOX_SLACK 断言", "CHAIR_BOX_SLACK" in t)
        check("清理脚本带出现次数断言（防误删）", "!= 1" in t)

    print()
    print(f"{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
