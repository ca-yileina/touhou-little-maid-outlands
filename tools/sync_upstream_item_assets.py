#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
从上游 26.1.2 分发 jar 解包资源同步<b>物品模型与贴图</b>。

背景
----
早期版本（v12~v19）所有物品共用一张程序生成的占位图 `items/maid_charm.png`，
理由是「不碰上游 CC BY-NC-SA 素材」。结果是 24 个物品在游戏里长得一模一样，
等于没有移植物品外观。本项目本身就是 TLM 的 1.12.2 移植（同许可、保留署名），
继续共用占位图没有意义。

本脚本做的事
------------
  1. 对 `MaidItems.REGISTERED_IDS` 里的每个 id，从上游 assets 找同名
     `models/item/<id>.json`；只接受 `parent: item/generated` 的 2D 模型
     （`*_in_hand` / `chair` / `garage_kit` 等 3D / 手持变体跳过）。
  2. 把对应 `textures/item/<id>.png` 与 `.png.mcmeta`（动画帧）一并拷到本地
     `textures/item/`。上游模型里的 `layer0` 写的就是 `item/<id>`，路径无需改写。
  3. 兜底：上游没有该 id 的模型时，生成 `layer0 = item/<id>` 的模型；
     若连贴图也没有，指向 `item/entity_placeholder`（上游自带的占位图），
     并在输出里列出来，避免静默产生紫黑格。

为什么不再用 items/ 复数目录
---------------------------
1.12.2 原版用 `textures/items/`（复数），1.21 起改成 `textures/item/`（单数）。
上游模型 json 里写死的是 `item/<id>`，直接沿用单数目录可以<b>零改写拷贝</b>，
少一层字符串替换就少一处出错可能。
"""
from __future__ import annotations

import json
import re
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/registry/MaidItems.java"
RES = ROOT / "src/main/resources/assets/touhou_little_maid"

UPSTREAM = Path("/workspace/tlm-26.1.2-sources/extracted/assets/touhou_little_maid")
UP_MODELS = UPSTREAM / "models/item"
UP_TEXTURES = UPSTREAM / "textures/item"

OUT_MODELS = RES / "models/item"
OUT_TEXTURES = RES / "textures/item"

FALLBACK_TEXTURE = "entity_placeholder"

# 上游用 builtin/entity（3D 实体渲染）的物品，1.12.2 无法还原 3D，
# 但要避免多个物品共用同一张占位图。这里改用上游自带的语义相关 2D 图标。
ITEM_ICON_OVERRIDES = {
    "chair": "chair_show",  # 上游 16x16 椅子图标
}


def registered_ids() -> list[str]:
    src = JAVA.read_text(encoding="utf-8")
    m = re.search(r"REGISTERED_IDS\s*=\s*List\.of\((.*?)\);", src, re.S)
    if not m:
        raise SystemExit("MaidItems.java 里找不到 REGISTERED_IDS")
    ids = re.findall(r'"([a-z0-9_]+)"', m.group(1))
    if not ids:
        raise SystemExit("REGISTERED_IDS 解析为空")
    return ids


def is_flat_model(path: Path) -> bool:
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except json.JSONDecodeError:
        return False
    return data.get("parent") == "item/generated" and "textures" in data


def layer0_name(path: Path) -> str | None:
    """从 model json 的 layer0 里取贴图文件名（去掉 namespace 与目录）。"""
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except json.JSONDecodeError:
        return None
    layer0 = data.get("textures", {}).get("layer0")
    if not isinstance(layer0, str) or not layer0:
        return None
    return layer0.rsplit("/", 1)[-1]


def main() -> int:
    ids = registered_ids()
    OUT_MODELS.mkdir(parents=True, exist_ok=True)
    OUT_TEXTURES.mkdir(parents=True, exist_ok=True)

    copied_models = 0
    generated_models = 0
    copied_textures = 0
    no_texture: list[str] = []
    no_model: list[str] = []

    for item_id in ids:
        up_model = UP_MODELS / f"{item_id}.json"
        out_model = OUT_MODELS / f"{item_id}.json"

        if up_model.exists() and is_flat_model(up_model):
            shutil.copyfile(up_model, out_model)
            copied_models += 1
            # 贴图名不一定等于物品 id：smart_slab_init 就复用 has_maid 的图，
            # 所以从 model 的 layer0 里取真实文件名，而不是硬拼 id。
            tex_name = layer0_name(up_model) or item_id
        else:
            no_model.append(item_id)
            tex_name = item_id

        tex_name = ITEM_ICON_OVERRIDES.get(item_id, tex_name)

        # 贴图（+ 动画 mcmeta）：优先上游，其次本地旧目录 textures/items/（复数是 1.12.2 惯例）
        up_png = UP_TEXTURES / f"{tex_name}.png"
        local_legacy = RES / "textures/items" / f"{tex_name}.png"
        if up_png.exists():
            shutil.copyfile(up_png, OUT_TEXTURES / f"{tex_name}.png")
            copied_textures += 1
            mcmeta = UP_TEXTURES / f"{tex_name}.png.mcmeta"
            if mcmeta.exists():
                shutil.copyfile(mcmeta, OUT_TEXTURES / f"{tex_name}.png.mcmeta")
        elif local_legacy.exists():
            # 本地自创物品（maid_charm）没有上游对应图，沿用原有 texture
            shutil.copyfile(local_legacy, OUT_TEXTURES / f"{tex_name}.png")
            copied_textures += 1
        elif (OUT_TEXTURES / f"{tex_name}.png").exists():
            # 本地已有同名贴图（1.13+ 单数目录），直接沿用，不要误判成缺失
            copied_textures += 1
        else:
            no_texture.append(item_id)
            tex_name = FALLBACK_TEXTURE

        # 上游没有可用模型 → 按同一格式补一个，layer0 指向实际存在的贴图
        if not (up_model.exists() and is_flat_model(up_model)):
            out_model.write_text(
                json.dumps({
                    "parent": "item/generated",
                    "textures": {"layer0": f"touhou_little_maid:item/{tex_name}"},
                }, ensure_ascii=False, indent=2) + "\n",
                encoding="utf-8",
            )
            generated_models += 1

    # 兜底占位图本身也要在本地存在
    fb = UP_TEXTURES / f"{FALLBACK_TEXTURE}.png"
    if fb.exists() and not (OUT_TEXTURES / f"{FALLBACK_TEXTURE}.png").exists():
        shutil.copyfile(fb, OUT_TEXTURES / f"{FALLBACK_TEXTURE}.png")

    print(f"注册清单 {len(ids)} 项")
    print(f"  模型：上游直拷 {copied_models} 个，生成兜底 {generated_models} 个")
    print(f"  贴图：拷贝 {copied_textures} 张（含 .mcmeta 动画）")
    if no_model:
        print(f"  上游无 2D 模型（已生成兜底）：{', '.join(no_model)}")
    if no_texture:
        print(f"  上游无贴图（指向 {FALLBACK_TEXTURE}）：{', '.join(no_texture)}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
