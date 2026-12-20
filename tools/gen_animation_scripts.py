#!/usr/bin/env python3.11
# -*- coding: utf-8 -*-
"""
v99: 从上游 26.1.2 的 maid_model.json 生成「每个模型的动画脚本列表」。

背景
----
上游 26.1.2 的 SIMPLE_BEDROCK 模型（is_gecko:false）由
`client/animation/inner/InnerAnimation.INNER_ANIMATION` 里注册的 81 个 Java
`IAnimation` 脚本驱动，加上资源包里自带的自定义 .js 脚本。
`MaidModelInfo#read` 规定：模型没有显式 `animation` 列表时，注入 15 条默认脚本。

v98 把这套机制整个丢掉了 —— 234 个内置模型里 207 个 BEDROCK 模型的
`animation` 字段全是 None，只剩一个硬编码了十余根骨骼的 `BedrockPose`。
本脚本把上游的「模型 → 脚本列表」契约原样搬进 1.12.2 侧的索引：

  * GECKO 模型：animations = []（由 SauriaLib / GeckoLib 动画文件驱动，不走脚本引擎）
  * BEDROCK 且上游显式配置了列表：原样保留（37 个模型 / 32 种脚本 key）
  * BEDROCK 且上游没有配置：注入 MaidModelInfo 的 15 条默认脚本（170 个模型）

用法
----
    python3.11 tools/gen_animation_scripts.py \
        --upstream /workspace/tlm-26.1.2-sources/extracted \
        --index    src/main/resources/assets/touhou_little_maid/maid_models.json

脚本是幂等的：重复运行只是覆盖 `animations` 字段。生成结果已固化进
`maid_models.json`，因此交付包不依赖上游源码树即可运行。
"""

from __future__ import annotations

import argparse
import glob
import json
import os
import sys
from collections import Counter

# 上游 client/resource/pojo/MaidModelInfo.java 第 170~186 行，顺序保持一致。
DEFAULT_SCRIPTS = [
    "touhou_little_maid:animation/maid/default/head/default.js",
    "touhou_little_maid:animation/maid/default/head/blink.js",
    "touhou_little_maid:animation/maid/default/head/beg.js",
    "touhou_little_maid:animation/maid/default/head/music_shake.js",
    "touhou_little_maid:animation/maid/default/leg/default.js",
    "touhou_little_maid:animation/maid/default/arm/default.js",
    "touhou_little_maid:animation/maid/default/arm/swing.js",
    "touhou_little_maid:animation/maid/default/arm/vertical.js",
    "touhou_little_maid:animation/maid/default/sit/default.js",
    "touhou_little_maid:animation/maid/default/armor/default.js",
    "touhou_little_maid:animation/maid/default/armor/reverse.js",
    "touhou_little_maid:animation/maid/default/wing/default.js",
    "touhou_little_maid:animation/maid/default/tail/default.js",
    "touhou_little_maid:animation/maid/default/sit/skirt_rotation.js",
    "touhou_little_maid:animation/base/float/default.js",
]

PACK_GLOB = (
    "assets/touhou_little_maid/tlm_custom_pack/"
    "touhou_little_maid-1.0.0/assets/*/maid_model.json"
)


def read_upstream(root: str) -> tuple[dict[str, list[str]], dict[str, str]]:
    """返回 (model_id -> 显式脚本列表, model_id -> kind 提示)。"""
    pattern = os.path.join(root, PACK_GLOB)
    files = sorted(glob.glob(pattern))
    if not files:
        raise SystemExit(f"[FATAL] 上游 maid_model.json 一个都没找到: {pattern}")

    explicit: dict[str, list[str]] = {}
    for path in files:
        with open(path, encoding="utf-8") as fh:
            doc = json.load(fh)
        for entry in doc.get("model_list", []):
            mid = entry.get("model_id")
            if not mid:
                continue
            scripts = entry.get("animation")
            if isinstance(scripts, list) and scripts:
                explicit[mid] = [str(s) for s in scripts]
    return explicit, {}


def is_gecko_animation_ref(script: str) -> bool:
    """上游 GECKO 模型的 animation 字段指向 GeckoLib 动画文件，不是 Bedrock 脚本。"""
    return script.endswith(".animation.json") or "/animation/" in script and not script.endswith(".js")


def main() -> int:
    ap = argparse.ArgumentParser(description="生成 Bedrock 模型动画脚本清单")
    ap.add_argument("--upstream", default="/workspace/tlm-26.1.2-sources/extracted")
    ap.add_argument(
        "--index",
        default=os.path.join(
            os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
            "src/main/resources/assets/touhou_little_maid/maid_models.json",
        ),
    )
    ap.add_argument("--check", action="store_true", help="只校验不写文件")
    args = ap.parse_args()

    explicit, _ = read_upstream(args.upstream)
    with open(args.index, encoding="utf-8") as fh:
        index = json.load(fh)
    models = index.get("models", [])
    if not models:
        raise SystemExit(f"[FATAL] 索引里没有 models: {args.index}")

    stats = Counter()
    key_usage: Counter[str] = Counter()
    for model in models:
        mid = model["model_id"]
        kind = model.get("kind", "BEDROCK")
        if kind == "GECKO":
            model["animations"] = []
            stats["gecko"] += 1
            continue
        scripts = explicit.get(mid)
        if scripts:
            # BEDROCK 模型理论上不会引用 GeckoLib 动画文件；万一有就过滤掉，
            # 那些条目由 SauriaLib 的动画文件处理，不属于脚本引擎。
            scripts = [s for s in scripts if not is_gecko_animation_ref(s)]
        if scripts:
            model["animations"] = scripts
            stats["bedrock_explicit"] += 1
        else:
            model["animations"] = list(DEFAULT_SCRIPTS)
            stats["bedrock_default"] += 1
        for s in model["animations"]:
            key_usage[s] += 1

    print(f"上游显式脚本模型: {len(explicit)}")
    print(f"索引模型: {len(models)}")
    print(f"  GECKO (SauriaLib 动画文件驱动): {stats['gecko']}")
    print(f"  BEDROCK 显式脚本列表:          {stats['bedrock_explicit']}")
    print(f"  BEDROCK 注入上游 15 条默认:    {stats['bedrock_default']}")
    print(f"实际使用的脚本 key: {len(key_usage)} 种 / {sum(key_usage.values())} 次引用")

    if args.check:
        # 校验模式：要求文件里已经有正确内容
        with open(args.index, encoding="utf-8") as fh:
            on_disk = json.load(fh)
        want = {m["model_id"]: m.get("animations") for m in models}
        got = {m["model_id"]: m.get("animations") for m in on_disk["models"]}
        bad = [k for k in want if want[k] != got.get(k)]
        if bad:
            print(f"[FAIL] {len(bad)} 个模型的 animations 不一致，例如 {bad[:5]}")
            return 1
        print("[OK] maid_models.json 的 animations 字段与上游一致")
        return 0

    with open(args.index, "w", encoding="utf-8") as fh:
        json.dump(index, fh, ensure_ascii=False, indent=1)
        fh.write("\n")
    print(f"[OK] 已写入 {args.index}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
