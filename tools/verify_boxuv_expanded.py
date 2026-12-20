#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Box UV 展开门禁：内置几何里**不允许**残留任何 Box UV cube。

## 为什么这条必须设成门禁

SauriaLib（GeckoLib 3 的 1.12.2 分叉）的 Box UV 展开与上游
`simplebedrockmodel.BedrockCubeBox` **不一致**：

    west  -> (u+dz, v+dz)      # 上游是 (u,    v+dz)
    east  -> (u,    v+dz)      # 上游是 (u+dz+dx, v+dz)
    south -> (u+dz+dx, v+dz)   # 上游少偏移一个 dz

三个侧面的起点全错 → 模型的左右侧面与背面取到错误贴图区域。
表现出来不是紫黑、不是崩溃，而是「贴图轻微错位/串味」，肉眼要对比才知道。

修法是构建期把它们展开成 per-face（SauriaLib 的 per-face 分支是正确的），
运行时下载包由 `GeoCompat.expandBoxUv` 做同样的事。**两边必须同构**。

本门禁同时守住三件事：
  A. 任何内置 geo 里都不许有 `"uv": [u, v]` 形态的 cube（阻断）；
  B. 展开后的每个 cube 必须恰好 6 个面，且面名合法（阻断）；
  C. UV 越界（**仅提示，不阻断**）。

第 C 项为什么只提示
------------------
把内置 63 个文件全量展开后，有 23 个 cube 的 UV 本来就在贴图边界外
（例如 `wine_fox_taisho` 的 `uv=[111,28], size≈[6.5,0.8,5.1]`，Box UV 总宽
`111 + 2*(5+6) = 133 > 128`）。这是**上游作者的原始数据**，通常是用贴图边缘
像素做纯色填充的手法，改了反而破坏美术意图。

已验证：这 23 个 cube 在展开前后属于同一批，**展开没有引入任何新的越界**
（判定式必须用 Box UV 总宽 `u + 2*(dz+dx)`，少算一个 dx 会把正常 cube 误报）。
因此 C 项只统计，退出码由 A/B 决定。

## 历史

v97 写了 `convert_boxuv_to_perface.py`，但只扫 `touhou_little_maid/models/entity`
一个目录、且不递归 `bone.children`。于是 64 个模型（含**默认模型 winefox** 的
408 个 cube）一直没被展开，共 6000 个 cube 走错分支。v116 修脚本并全量重跑。

v153：`models/bedrock/` 整棵树又被漏掉 —— 妖精三模型 199 个 cube（本轮接入
渲染前才发现）与 build151 刚接入的 small 背包 2 个 cube 都还是 Box UV。
**同一个坑踩了三次，说明「按目录白名单扫」这个方法本身就是错的**。本脚本
v153 起改为：`assets/**/*.json` 全递归 + 内容预筛，凡声明了 geometry 的一律
纳入。不再有白名单可漏。

用法：python3 tools/verify_boxuv_expanded.py [--strict]
"""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets"
INDEX = ASSETS / "touhou_little_maid" / "maid_models.json"

FACES = {"north", "east", "south", "west", "up", "down"}

problems = []
warnings = []
checks = 0


def check(cond, msg):
    global checks
    checks += 1
    if not cond:
        problems.append(msg)
    return cond


def walk_cubes(bones, out):
    """递归收集 cube —— 必须含 children，旧脚本就漏在这里。"""
    if not isinstance(bones, list):
        return
    for b in bones:
        if not isinstance(b, dict):
            continue
        for c in b.get("cubes") or []:
            if isinstance(c, dict):
                out.append(c)
        walk_cubes(b.get("children"), out)


def geo_docs():
    """产出 (相对路径, doc)：只挑真正的几何文件。

    v153：**全 assets 递归**，不维护目录白名单。历史上白名单漏了两次
    （`models/entity` → `geckolib/geo` → `models/bedrock`），每次都要等
    真机看出贴图错位才发现。这里改为「先读文本预筛 geometry 标记，再解析」，
    既不会漏，也不会为几千个方块/物品模型付 json 解析成本。
    """
    for p in sorted(ASSETS.glob("**/*.json")):
        try:
            raw = p.read_text(encoding="utf-8")
        except Exception:
            continue
        # 预筛必须同时认两种写法：新版 minecraft:geometry、旧版根级 geometry.xxx
        if "minecraft:geometry" not in raw and '"geometry.' not in raw:
            continue
        try:
            doc = json.loads(raw)
        except Exception:
            continue
        if not isinstance(doc, dict):
            continue
        if "minecraft:geometry" in doc or any(k.startswith("geometry.") for k in doc):
            yield p.relative_to(ASSETS), doc


def as_size(value):
    """上游模型里存在 \"128\" 这种字符串尺寸；按数值读取，避免校验器崩溃。"""
    if isinstance(value, bool) or value is None:
        return None
    try:
        return float(value)
    except (TypeError, ValueError):
        return None


def texture_size(doc):
    geos = doc.get("minecraft:geometry")
    if isinstance(geos, list) and geos:
        desc = geos[0].get("description") or {}
        return as_size(desc.get("texture_width")), as_size(desc.get("texture_height"))
    for k, v in doc.items():
        if k.startswith("geometry.") and isinstance(v, dict):
            return as_size(v.get("texturewidth")), as_size(v.get("textureheight"))
    return None, None


def main():
    total_cubes = total_box = total_files = 0
    from maid_geometry import NATIVE_PATHS, compatibility_view
    for rel, doc in geo_docs():
        if ASSETS / rel in NATIVE_PATHS:
            doc = compatibility_view(doc, bedrock=True)
        total_files += 1
        tw, th = texture_size(doc)
        geos = doc.get("minecraft:geometry")
        cubes = []
        if isinstance(geos, list):
            for g in geos:
                if isinstance(g, dict):
                    walk_cubes(g.get("bones"), cubes)
        else:
            for k, v in doc.items():
                if k.startswith("geometry.") and isinstance(v, dict):
                    walk_cubes(v.get("bones"), cubes)

        for i, cube in enumerate(cubes):
            total_cubes += 1
            uv = cube.get("uv")
            if isinstance(uv, list):
                total_box += 1
                problems.append(f"[A] {rel} cube#{i} 仍是 Box UV {uv}")
                continue
            if not isinstance(uv, dict):
                problems.append(f"[A] {rel} cube#{i} uv 类型异常: {type(uv).__name__}")
                continue
            # B: 恰好 6 面且面名合法
            names = set(uv.keys())
            check(names == FACES, f"[B] {rel} cube#{i} 面集合异常: {sorted(names)}")
            # C: UV 在贴图范围内
            for fname, f in uv.items():
                if not isinstance(f, dict):
                    problems.append(f"[C] {rel} cube#{i}.{fname} 面不是对象")
                    continue
                u, v = f.get("uv", [None, None])[:2]
                w, h = f.get("uv_size", [None, None])[:2]
                if None in (u, v, w, h):
                    problems.append(f"[C] {rel} cube#{i}.{fname} uv/uv_size 缺字段")
                    continue
                # 负尺寸表示镜像：按 min/max 判断边界
                u1, u2 = min(u, u + w), max(u, u + w)
                v1, v2 = min(v, v + h), max(v, v + h)
                if tw and (u1 < -0.5 or u2 > tw + 0.5):
                    warnings.append(f"[C] {rel} cube#{i}.{fname} u 越界 [{u1},{u2}] vs {tw}")
                if th and (v1 < -0.5 or v2 > th + 0.5):
                    warnings.append(f"[C] {rel} cube#{i}.{fname} v 越界 [{v1},{v2}] vs {th}")

    print(f"扫描 {total_files} 个几何文件（assets/**/*.json 全递归），{total_cubes} 个 cube")
    print(f"Box UV 残留: {total_box}")
    if warnings:
        # 已知的上游数据特性：只报数量与前几条，不阻断
        print(f"UV 越界提示 {len(warnings)} 条（上游原始数据，非展开引入；前 3 条）：")
        for s in warnings[:3]:
            print("  " + s)
    if problems:
        print(f"\n阻断问题 {len(problems)} 条（前 25 条）：")
        for s in problems[:25]:
            print("  " + s)
        if len(problems) > 25:
            print(f"  ... 另有 {len(problems) - 25} 条")
        return 1
    print(f"阻断项检查 {checks} 条断言，全部通过")
    return 0


if __name__ == "__main__":
    sys.exit(main())
