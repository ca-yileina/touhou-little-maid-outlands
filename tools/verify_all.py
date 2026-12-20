#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""统一门禁运行器（build206 后端优化）。

项目里累积了 130+ 个 ``verify_*.py``，此前没有统一入口：要么手工
``for f in tools/verify*.py``，要么只跑自己记得住的那几个，回归很容易漏。
本运行器自动发现、逐个执行、按结果分类并给出失败明细。

用法：
    python3 tools/verify_all.py                 # 跑全部
    python3 tools/verify_all.py --only native   # 只跑文件名含 native 的
    python3 tools/verify_all.py --strict        # SKIP 也算失败（发布前用）
    python3 tools/verify_all.py --timeout 60    # 单个脚本超时秒数（默认 45）

判定规则：
    - 退出码 != 0            -> FAIL（脚本自身已用退出码表达结论）
    - 输出里含 "SKIP" 且 rc=0 -> SKIP
    - 其余 rc=0              -> PASS
    额外扫描输出中形如 ``N FAIL`` 且 N>0 的行，防止脚本忘了设置退出码。

约定：需要外部参数 / 历史一次性探针的脚本应自行打印 SKIP 并返回 0
（见 verify_v95_runtime.py、verify_prune_equivalence.py），而不是静默假失败。
"""
from __future__ import annotations

import argparse
import re
import subprocess
import sys
from pathlib import Path

TOOLS = Path(__file__).resolve().parent
# FAIL=2 / FAIL: 2 / failed=2 —— 明确「失败计数」写法。
# 注意不能用泛化的 `(\d+)\s+FAIL`：这些脚本常输出「PASS=61 FAIL=0」或换行
# 「64 PASS / 0 FAIL」，`\s+` 会把上一行/前半句的 PASS 数字错连成失败数。
FAIL_DECL_RE = re.compile(r"\bFAIL(?:ED|URE)?[=:]\s*(\d+)", re.IGNORECASE)
# 独立成词的「3 FAIL」计数写法：数字前不能是 '=' 或数字（排除 PASS=61），
# 数字后只允许空格/tab（禁止跨行），避免把下一行的 FAIL 连进来。
FAIL_NUM_RE = re.compile(r"(?<![=\d])(\d+)[ \t]+FAIL(?:S|ED)?\b", re.IGNORECASE)


def classify(rc: int, output: str, script_name: str = "") -> str:
    if rc != 0:
        return "FAIL"
    for m in FAIL_DECL_RE.finditer(output):
        if int(m.group(1)) > 0:
            return "FAIL"
    for m in FAIL_NUM_RE.finditer(output):
        if int(m.group(1)) > 0:
            return "FAIL"
    # 整脚本跳过的规范写法：`SKIP <脚本名>: 原因...`。
    # 单个子检查跳过（如 "SKIP 字节码证据..."）不算整脚本 SKIP —— 那种脚本
    # 仍会给出 "N PASS / 0 FAIL" 的有效结论，应判 PASS。
    stem = script_name[:-3] if script_name.endswith(".py") else script_name
    for line in output.splitlines():
        s = line.strip()
        if s.upper().startswith("SKIP") and stem and stem in s:
            return "SKIP"
    return "PASS"


def main() -> int:
    ap = argparse.ArgumentParser(description="TLM 统一门禁运行器")
    ap.add_argument("--only", default="", help="只跑文件名包含该子串的脚本")
    ap.add_argument("--strict", action="store_true", help="SKIP 视为失败")
    ap.add_argument("--timeout", type=int, default=45, help="单脚本超时秒数")
    args = ap.parse_args()

    # 排除运行器自身，否则会递归调用自己
    self_name = Path(__file__).name
    scripts = sorted(p for p in TOOLS.glob("verify_*.py")
                     if p.name != self_name and args.only in p.name)
    if not scripts:
        print("没有匹配的 verify_*.py")
        return 1

    results = []
    for p in scripts:
        try:
            cp = subprocess.run(
                [sys.executable, str(p)],
                cwd=str(TOOLS.parent),
                capture_output=True, text=True, timeout=args.timeout,
            )
            out = (cp.stdout or "") + (cp.stderr or "")
            status = classify(cp.returncode, out, p.name)
            tail = [ln.strip() for ln in out.strip().splitlines() if ln.strip()]
            results.append((p.name, status, tail[-1][:100] if tail else "(无输出)", out))
        except subprocess.TimeoutExpired:
            results.append((p.name, "TIMEOUT", f"超过 {args.timeout}s 未结束", ""))

    width = max(len(n) for n, _, _, _ in results)
    print("=" * (width + 46))
    print(f"  TLM 统一门禁：共 {len(results)} 个脚本")
    print("=" * (width + 46))
    for name, status, tail, _ in results:
        print(f"  [{status:7s}] {name:<{width}s}  {tail}")

    counts = {k: sum(1 for _, s, _, _ in results if s == k)
              for k in ("PASS", "FAIL", "SKIP", "TIMEOUT")}
    print("-" * (width + 46))
    print(f"  汇总：PASS={counts['PASS']}  FAIL={counts['FAIL']}  "
          f"SKIP={counts['SKIP']}  TIMEOUT={counts['TIMEOUT']}")

    bad = [(n, o) for n, s, _, o in results if s in ("FAIL", "TIMEOUT")]
    if bad:
        print("\n===== 失败明细 =====")
        for name, out in bad:
            print(f"\n--- {name} ---")
            lines = [ln for ln in out.strip().splitlines() if ln.strip()]
            print("\n".join(lines[-25:]))

    if bad:
        return 1
    if args.strict and counts["SKIP"]:
        print("\n--strict：存在 SKIP，视为不通过")
        return 1
    print("\nVERDICT: ALL PASS" if not counts["SKIP"] else "\nVERDICT: PASS（含 SKIP）")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
