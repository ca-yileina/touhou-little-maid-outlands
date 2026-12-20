#!/usr/bin/env python3.11
# -*- coding: utf-8 -*-
"""
女仆“不转头/动画不自然”确定性 bug 的离线校验（build 134）。

根因（代码逻辑可证明，非渲染观感推断）
------------------------------------
205 个 BEDROCK 模型的脚本列表里：
    head/default.js（写 head.Y = 相对身体的转头角）
    ...
    head/music_shake.js（build 133 及之前用覆盖式 rot 写 head.Y = sin*0.035）

Ctx.rot() 是覆盖式（setRotationY(init + delta)），music_shake 排在 head/default
之后，因此每帧把刚写入的转头角整个抹掉 → 女仆永远不转头、只做 2° 机械摇头。
上游 INNER_ANIMATION 根本没有 music_shake（MaidModelInfo 默认列表里的死引用、
资源包无文件、上游静默跳过），所以上游女仆转头由 head/default 独占，不受干扰。

r22 与上游一致，保留脚本名，跳过没有实现的摇头。

校验项
------
1. head/default.js 仍用覆盖式 rot 写 head.Y（转头角必须权威写入）。
2. music_shake.js 不再修改 head.Y。
3. 静态扫描所有脚本块：head.Y 不得存在“排头/default 之后的覆盖式 rot”。
4. 205 个含 music_shake 的模型同样含 head/default（保证有权威转头角，
   不会在陈旧值上叠加）。
5. 上游 INNER_ANIMATION 无 music_shake key（佐证这是本地补充、上游静默跳过）。

用法：python3.11 tools/verify_anim_head_yaw.py [--upstream <上游根目录>]
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CLIENT = os.path.join(ROOT, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client")
INDEX = os.path.join(ROOT, "src/main/resources/assets/touhou_little_maid/maid_models.json")
ANIM = os.path.join(CLIENT, "BedrockAnimation.java")

PASS, FAIL = [], []


def check(name: str, ok: bool, detail: str = "") -> None:
    (PASS if ok else FAIL).append(name)
    print(f"[{'OK' if ok else 'FAIL'}] {name}" + (f" — {detail}" if detail else ""))


def reg_blocks(src: str):
    """返回 [(key, body)]，按 reg( 边界切块。"""
    starts = [m.start() for m in re.finditer(r'\breg\(', src)]
    starts.append(len(src))
    out = []
    for i in range(len(starts) - 1):
        b = src[starts[i]:starts[i + 1]]
        km = re.search(r'reg\("([^"]+)"', b)
        if km:
            out.append((km.group(1), b))
    return out


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--upstream", default="/workspace/tlm-26.1.2-sources/extracted")
    args = ap.parse_args()

    src = open(ANIM, encoding="utf-8").read()
    blocks = reg_blocks(src)

    head_default = next((b for k, b in blocks if k.endswith("/head/default.js")), None)
    music = next((b for k, b in blocks if k.endswith("/head/music_shake.js")), None)
    check("找到 head/default.js 脚本块", head_default is not None)
    check("找到 head/music_shake.js 脚本块", music is not None)

    # 1. head/default 必须仍用覆盖式 rot 写 head.Y（转头角权威来源）
    hd_writes_y = bool(re.search(r'c\.(?:rot|pose)\(\s*"head"\s*,\s*Ctx\.Y', head_default or ""))
    check("head/default.js 用绝对角写 head.Y（转头权威）", hd_writes_y)

    # 2. music_shake 与上游一样不产生额外旋转
    ms_add = bool(re.search(r'c\.addRot\(\s*"head"\s*,\s*Ctx\.Y', music or ""))
    ms_rot = bool(re.search(r'c\.(?:rot|pose)\(\s*"head"\s*,\s*Ctx\.Y', music or ""))
    check("music_shake.js 不注入上游没有的额外摇头", not ms_add and "c -> {});" in (music or ""))
    check("music_shake.js 不再用覆盖式 rot 写 head.Y", not ms_rot)

    # 3. 全量扫描：head.Y 的覆盖式 rot 只允许出现在 head/default.js
    bad_rot = []
    for key, b in blocks:
        if re.search(r'c\.(?:rot|pose)\(\s*"head"\s*,\s*Ctx\.Y', b):
            if not key.endswith("/head/default.js"):
                bad_rot.append(key)
    check("除 head/default 外无脚本用覆盖式 rot 写 head.Y",
          not bad_rot, f"违规: {bad_rot}")

    # 4. 模型清单：所有含 music_shake 的模型都必须同时含 head/default
    index = json.load(open(INDEX, encoding="utf-8"))
    models = index["models"]
    with_ms = [m for m in models
               if any("music_shake.js" in a for a in (m.get("animations") or []))]
    only_ms = [m.get("model_id") for m in with_ms
               if not any("head/default.js" in a for a in (m.get("animations") or []))]
    check("含 music_shake 的模型数 = 205", len(with_ms) == 205, f"{len(with_ms)} 个")
    check("所有含 music_shake 的模型都有 head/default（有权威转头角）",
          not only_ms, f"缺失: {only_ms[:5]}")

    # 5. 顺序：head/default 必须排在 music_shake 之前
    order_bad = []
    for m in with_ms:
        a = m.get("animations") or []
        hd = next((i for i, x in enumerate(a) if "head/default.js" in x), -1)
        ms = next((i for i, x in enumerate(a) if "music_shake.js" in x), -1)
        if hd < 0 or ms < 0 or hd >= ms:
            order_bad.append(m.get("model_id"))
    check("head/default 排在 music_shake 之前（覆盖 bug 不再成立）",
          not order_bad, f"违规: {order_bad[:5]}")

    # 6. 佐证：上游 INNER_ANIMATION 无 music_shake key
    up_has_ms = False
    base = os.path.join(args.upstream,
                        "com/github/tartaricacid/touhoulittlemaid/client")
    for dirpath, _, files in os.walk(base):
        for f in files:
            if f.endswith(".java"):
                t = open(os.path.join(dirpath, f), encoding="utf-8", errors="replace").read()
                if re.search(r'INNER_ANIMATION\.put\([^;]*music_shake', t):
                    up_has_ms = True
    check("上游 INNER_ANIMATION 未注册 music_shake（本地补充项）", not up_has_ms)

    print(f"\n结果: {len(PASS)} 通过 / {len(FAIL)} 失败")
    if FAIL:
        print("失败项: " + ", ".join(FAIL))
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
