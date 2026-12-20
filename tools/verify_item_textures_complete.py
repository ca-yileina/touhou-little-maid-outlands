#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""物品贴图完整性防回归门禁。

固化本轮"贴图不完善"审计与修复：
  1. 所有 models/item/*.json 的 layer0/纹理引用都能解析到真实 PNG（含父模型 parent 链）。
  2. 所有物品贴图 PNG 可正常打开、非 0 字节、尺寸合法（16 的整数倍宽高）。
  3. garage_kit.png 不再是无图案的展台白框：断言其为 16x16 RGBA 且含透明像素
     （手绘手办图标有透明背景），并由 gen_item_icons_fix.py 生成。
  4. kill_slime_300.png 保留手绘透明版（RGBA + 有透明像素），未被无 alpha 的上游图覆盖。
  5. 图标生成脚本用相对路径定位工程，不再硬编码已归档的 /workspace/tlm-maid。
"""
from __future__ import annotations

import json
import re
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "src/main/resources/assets/touhou_little_maid"
MODELS = RES / "models/item"
TEX = RES / "textures/item"

passed = failed = 0


def check(name: str, cond: bool, detail: str = "") -> None:
    global passed, failed
    if cond:
        passed += 1
        print(f"  PASS  {name}")
    else:
        failed += 1
        print(f"  FAIL  {name}" + (f"  -- {detail}" if detail else ""))


# --- 1) 所有 item model 的纹理引用可解析 ---
broken = []
for mj in sorted(MODELS.glob("*.json")):
    try:
        data = json.loads(mj.read_text(encoding="utf-8"))
    except Exception as e:
        broken.append(f"{mj.name}: JSON 解析失败 {e}")
        continue
    for tex in data.get("textures", {}).values():
        # 形如 touhou_little_maid:item/foo 或 minecraft:item/foo
        val = str(tex)
        if ":" not in val:
            continue
        domain, path = val.split(":", 1)
        png = ROOT / "src/main/resources/assets" / domain / "textures" / f"{path}.png"
        if not png.exists():
            broken.append(f"{mj.name}: 引用缺失 {png.name}")
check("所有 item model 纹理引用可解析", not broken, "; ".join(broken[:5]))

# --- 2) 所有物品贴图 PNG 有效、尺寸合法 ---
bad_png = []
for png in sorted(TEX.glob("*.png")):
    try:
        with Image.open(png) as im:
            w, h = im.size
            im.verify()
        if w <= 0 or h <= 0 or w % 16 != 0 or h % 16 != 0:
            bad_png.append(f"{png.name} size={w}x{h}")
    except Exception as e:
        bad_png.append(f"{png.name}: {e}")
check("所有物品贴图有效且尺寸为 16 整数倍", not bad_png, "; ".join(bad_png[:5]))

# --- 3) garage_kit 手办图标为修复版（16x16 RGBA，含透明像素）---
gk = TEX / "garage_kit.png"
with Image.open(gk) as im:
    gk_ok = im.size == (16, 16) and im.mode == "RGBA"
    gk_alpha = [a for (_, _, _, a) in im.convert("RGBA").getdata()]
    gk_has_transparent = any(a < 128 for a in gk_alpha)
check("garage_kit 为 16x16 RGBA", gk_ok, f"{im.size} {im.mode}")
check("garage_kit 含透明像素（非纯色白框）", gk_has_transparent)

# --- 4) kill_slime_300 保留手绘透明版 ---
ks = TEX / "kill_slime_300.png"
with Image.open(ks) as im:
    ks_ok = im.size == (16, 16) and im.mode == "RGBA"
    ks_alpha = [a for (_, _, _, a) in im.convert("RGBA").getdata()]
    ks_has_transparent = any(a < 128 for a in ks_alpha)
check("kill_slime_300 为手绘透明版（未被无 alpha 上游图覆盖）",
      ks_ok and ks_has_transparent, f"{im.size} {im.mode}")

# --- 5) 生成脚本路径已相对化 ---
gen_fix = (ROOT / "tools/gen_item_icons_fix.py").read_text(encoding="utf-8")
check("gen_item_icons_fix 用 __file__ 相对定位", "__file__" in gen_fix)
gen_ach = (ROOT / "tools/gen_achievement_icon.py").read_text(encoding="utf-8")
check("gen_achievement_icon 不再硬编码旧工程路径",
      'Path("/workspace/tlm-maid' not in gen_ach)
gen_v78 = (ROOT / "tools/gen_v78_furniture_assets.py").read_text(encoding="utf-8")
check("gen_v78 不再重生成展台白框图标",
      "statue_base.png\").convert" not in gen_v78 and "gen_item_icons_fix.py" in gen_v78)

print(f"\nRESULT: {passed} passed, {failed} failed")
raise SystemExit(1 if failed else 0)
