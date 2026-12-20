#!/usr/bin/env python3
"""v95 真机日志门禁 —— 防止「日志全绿但画面全坏」再次发生。

背景
====
v95 首轮真机探针 11/11 全 PASS（双格状态、破坏联动都对），但世界截图里
床全是紫黑格子 missing model。根因是 blockstate variant key 属性顺序写错：
1.12.2 的 ``StateMapperBase`` 按属性名**字母序**输出
``facing,occupied,part``，而当时写成 ``facing,part,occupied``；
``ModelBlockDefinition.getVariant`` 用字符串精确匹配，全部 variant 抛
``MissingVariantException``。探针只查了「资源文件存在」，没查「模型真能渲染」，
所以漏掉了。

本脚本对真机日志做硬门禁，任一项不过即返回非 0：
  1. 无 ``MissingVariantException`` / ``Exception loading model`` /
     ``Exception loading blockstate``；
  2. ``VERDICT failed=0``；
  3. 必须出现 baked model 健全性检查的 PASS（探针 2b 组）；
  4. 双格 / 破坏联动 / TESR / 资源 关键检查项全部 PASS；
  5. v95 返工「神龛胶片错位」三项硬门禁：布场后 0 个游离胶片、
     恰好 1 个神龛持 1 枚胶片、神龛胶片特写已渲染；
  6. 无 ``IndexOutOfBoundsException`` / 探针 step 抛异常。

用法：
  ``python3 verify_v95_runtime.py /tmp/v95-runclient2.log``  —— 对指定真机日志做硬门禁
  ``python3 verify_v95_runtime.py``                          —— 无输入时 SKIP（本脚本是
      历史 v95 探针的日志门禁，依赖一次性的真机日志；被纳入全量契约循环时不应因缺少
      外部日志而误报失败。真正的当前代码门禁由 verify_soul_slab_purple_fix 等脚本覆盖）
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

# 出现即判失败的模型加载错误（忽略大小写）
FATAL_PATTERNS = (
    r"MissingVariantException",
    r"Exception loading model",
    r"Exception loading blockstate",
    r"LoaderException",
    r"Unable to load model",
    r"IndexOutOfBoundsException",
    r"step \d+ 抛异常",
)

# 必须 PASS 的关键检查项（探针日志里 "[TLM/v95] PASS xxx"）
REQUIRED_PASS = (
    "运行期净化: alpha 与可见像素逐字节不变",
    "运行期净化: 透明区青绿杂色被邻近正常色替换",
    "v95 双格床全部资源在客户端可达",
    "14 个双格床状态 baked model 均非 missing",
    "神龛 TESR 已绑定 RenderMaidShrine",
    "3 张床均为真双格(FOOT+HEAD)",
    "破坏任一半联动清除另一半",
    "世界场景已布置(双格床 + 神龛 + 胶片)",
    # v95 返工：用户「神龛胶片位置错位」根因（持久化世界残留游离胶片）
    # 的三项硬门禁，缺一即判失败，防止再次「日志全绿但画面仍飘多枚胶片」。
    "神龛胶片位置根治: 布场后 0 个游离胶片掉落物",
    "神龛胶片位置根治: 恰好 1 个神龛持有 1 枚胶片(单次 TESR 渲染)",
    "神龛胶片特写已渲染(唯一 1 枚、居屋顶上方)",
    # v96：床渲染从 block model JSON 近似换成上游同构的 TESR Bedrock 网格
    "v96 上游 Bedrock 床网格已移植(7 色 quad 资源 + 运行时载入)",
    "v96 床 TESR 已绑定 RenderMaidBed(取代 block model 近似)",
)


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("log", type=Path, nargs="?",
                    help="v95 真机探针日志路径；省略则视为无输入的 SKIP")
    args = ap.parse_args()

    if args.log is None:
        print("SKIP verify_v95_runtime: 本脚本是历史 v95 真机探针的日志门禁，"
              "需外部日志参数；未提供输入，跳过（不计入当前代码健康度）。")
        return 0

    if not args.log.is_file():
        print(f"FAIL 日志文件不存在: {args.log}")
        return 1
    text = args.log.read_text("utf-8", errors="replace")
    lines = text.splitlines()

    failed = 0

    # 1. 致命错误扫描
    hits: list[str] = []
    for i, line in enumerate(lines, 1):
        for pat in FATAL_PATTERNS:
            if re.search(pat, line, re.IGNORECASE):
                hits.append(f"L{i}: {line.strip()[:160]}")
                break
    if hits:
        failed += 1
        print(f"FAIL 真机日志出现 {len(hits)} 条致命错误（模型加载/异常）")
        for h in hits[:8]:
            print("     " + h)
    else:
        print("PASS 真机日志无 MissingVariantException / 模型加载异常 / 崩溃")

    # 2. VERDICT
    m = re.search(r"VERDICT passed=(\d+) failed=(\d+)", text)
    if not m:
        failed += 1
        print("FAIL 未找到 VERDICT 行")
    else:
        p, f = int(m.group(1)), int(m.group(2))
        ok = f == 0 and p >= 10
        failed += 0 if ok else 1
        print(f"{'PASS' if ok else 'FAIL'} 真机探针 VERDICT passed={p} failed={f}")

    # 3/4. 关键检查项必须 PASS
    pass_lines = [l for l in lines if "[TLM/v95] PASS " in l]
    missing = [name for name in REQUIRED_PASS
               if not any(name in l for l in pass_lines)]
    if missing:
        failed += 1
        print(f"FAIL 关键检查项缺失或未 PASS: {missing}")
    else:
        print(f"PASS {len(REQUIRED_PASS)} 项关键检查全部 PASS"
              f"（含 baked model 健全性）")

    # 5. 任何 FAIL 行
    fail_lines = [l.strip() for l in lines if "[TLM/v95] FAIL " in l]
    if fail_lines:
        failed += 1
        print(f"FAIL 探针输出 {len(fail_lines)} 条 FAIL:")
        for l in fail_lines[:6]:
            print("     " + l[:160])
    else:
        print("PASS 探针无 FAIL 行")

    # 6. 五张取证截图必须都有 SHOT 记录（防止「日志全绿但截图没产出/
    #    被误删」，v95 上一轮就发生过日志 11/11、世界截图全是紫黑格子）
    shot_names = ("v95-01-main-satori", "v95-02-skin", "v95-03-config",
                  "v95-04-world-double-bed-shrine", "v95-05-shrine-film-closeup")
    missing_shots = [n for n in shot_names if f"SHOT {n}" not in text]
    if missing_shots:
        failed += 1
        print(f"FAIL 缺少 {len(missing_shots)} 张取证截图的 SHOT 日志: {missing_shots}")
    else:
        print("PASS 5 张取证截图均有 SHOT 日志（含双格床世界视角与神龛特写）")

    print(f"\nVERDICT runtime_gate failed={failed}")
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
