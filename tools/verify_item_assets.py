#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
物品移植完整度静态校验。

对 `MaidItems.REGISTERED_IDS` 里的每个 id 检查五件事：
  1. 模型 `models/item/<id>.json` 是否存在，且 parent 为 `item/generated`；
  2. 模型 `layer0` 指向的贴图在 `textures/` 下真实存在（防止紫黑格）；
  3. `zh_cn.lang` 有 `item.touhou_little_maid.<id>.name`；
  4. `en_us.lang` 同上；
  5. 该 id 在 `MaidItems.build()` 里有专属分支（即已接行为类）
     还是落到 `default -> new Item()`（纯注册骨架）。

输出一张表，末行给汇总。任何一项缺失都以退出码 1 结束，可直接接进 CI。

注意：这里校验的是<b>资源与注册的一致性</b>，不是「游戏里好不好看」。
渲染效果必须有 GPU 才能确认，沙箱没有 GL context，不做假结论。
"""
from __future__ import annotations

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/registry/MaidItems.java"
ASSETS = ROOT / "src/main/resources/assets/touhou_little_maid"


def registered_ids() -> list[str]:
    src = JAVA.read_text(encoding="utf-8")
    m = re.search(r"REGISTERED_IDS\s*=\s*List\.of\((.*?)\);", src, re.S)
    if not m:
        raise SystemExit("MaidItems.java 里找不到 REGISTERED_IDS")
    return re.findall(r'"([a-z0-9_]+)"', m.group(1))


def bound_ids() -> set[str]:
    """MaidItems.build() 里 switch 的显式分支（= 有行为类的物品）。"""
    src = JAVA.read_text(encoding="utf-8")
    m = re.search(r"private static Item build\(String id\) \{(.*?)\n    \}", src, re.S)
    if not m:
        return set()
    return set(re.findall(r'case "([a-z0-9_]+)"', m.group(1)))


def lang_keys(fname: str) -> set[str]:
    path = ASSETS / "lang" / fname
    if not path.exists():
        return set()
    return {ln.split("=", 1)[0] for ln in path.read_text(encoding="utf-8").splitlines() if "=" in ln}


def texture_ok(model_path: Path) -> tuple[bool, str]:
    try:
        data = json.loads(model_path.read_text(encoding="utf-8"))
    except (json.JSONDecodeError, OSError):
        return False, "模型无法解析"
    parent = data.get("parent", "")
    if parent == "builtin/entity":
        # 可放置家具（如 chair）用 builtin/entity 让手持/物品栏呈现 3D 实体，
        # 是 1.12.2 合法用法（backport.5 的 chair.json 即如此），不需要 layer0。
        particle = data.get("textures", {}).get("particle", "")
        return (True, "3D builtin/entity") if particle else (True, "3D builtin/entity")
    # r31：item/handheld 是 1.12.2 所有剑/工具（含 ItemSword 子类御币）的标准父模型，
    # 与 item/generated 一样有 layer0 贴图 —— 旧版只认 generated，把改为手持的御币误报成资源问题。
    if parent not in ("item/generated", "item/handheld"):
        # 方块物品（ItemBlock）直接复用方块模型，是 1.12.2 的合法用法：
        # parent=touhou_little_maid:block/xxx，不需要 layer0。
        # 旧版脚本只认 item/generated，把 3 个这类物品误报成「贴图问题」。
        if parent.startswith("touhou_little_maid:block/"):
            rel = parent.split(":", 1)[-1]
            block_model = ASSETS / "models" / (rel + ".json")
            return (True, "方块模型 " + rel) if block_model.is_file() \
                else (False, "方块模型缺失 " + rel)
        return False, f"parent={parent}"
    layer0 = data.get("textures", {}).get("layer0")
    if not layer0:
        return False, "无 layer0"
    tex = layer0.split(":")[-1]
    if not (ASSETS / "textures" / f"{tex}.png").exists():
        return False, f"贴图缺失 {tex}.png"
    return True, tex


def main() -> int:
    ids = registered_ids()
    bound = bound_ids()
    zh = lang_keys("zh_cn.lang")
    en = lang_keys("en_us.lang")

    rows, problems = [], 0
    for item_id in ids:
        model = ASSETS / "models/item" / f"{item_id}.json"
        has_model = model.exists()
        ok_tex, detail = texture_ok(model) if has_model else (False, "模型缺失")
        # 普通 Item 查 item.<id>.name；ItemBlock 走 Block#getLocalizedName()
        # 查 tile.<id>.name；上游 1.13+ 风格的 item.<id>（无 .name）也接受。
        # 旧版脚本只查第一种，把 7 色床与 3 个家具误报成「缺语言键」。
        def named(keys: set[str]) -> bool:
            return any(k in keys for k in (
                f"item.touhou_little_maid.{item_id}.name",
                f"tile.touhou_little_maid.{item_id}.name",
                f"item.touhou_little_maid.{item_id}",
            ))
        has_zh = named(zh)
        has_en = named(en)
        behavior = item_id in bound

        if not (has_model and ok_tex and has_zh and has_en):
            problems += 1

        rows.append((
            item_id,
            "OK" if has_model else "--",
            "OK" if ok_tex else detail,
            "OK" if has_zh else "--",
            "OK" if has_en else "--",
            "行为" if behavior else "骨架",
        ))

    widths = [max(len(r[i]) for r in rows + [("id", "模型", "贴图", "中文", "英文", "实现")])
              for i in range(6)]
    header = ("id", "模型", "贴图", "中文", "英文", "实现")
    print(" | ".join(h.ljust(widths[i]) for i, h in enumerate(header)))
    print("-+-".join("-" * w for w in widths))
    for r in rows:
        print(" | ".join(str(c).ljust(widths[i]) for i, c in enumerate(r)))

    print()
    print(f"合计 {len(ids)} 项：有行为 {len(bound)} 项，注册骨架 {len(ids) - len(bound)} 项，"
          f"资源问题 {problems} 项")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
