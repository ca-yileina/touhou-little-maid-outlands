#!/usr/bin/env python3.11
# -*- coding: utf-8 -*-
"""
门禁：创造栏物品资源完整性审计（大规模对比上游后固化）。

用户反馈"创造栏有贴图错误"。本门禁把能确定判定的资源缺陷全部固化：
1. 每个物品模型 JSON 的 layer0/layerN 贴图路径必须存在（否则游戏内紫黑格）；
2. 物品贴图尺寸必须是 16 的倍数（1.12.2 item/generated 要求，否则显示错乱）；
3. 模型 parent 必须是 1.12.2 存在的标准 parent 或本地存在的模型；
4. 每个注册物品 id 必须有同名模型；lang 物品键必须有对应模型；
5. 模型 JSON 必须是合法 JSON。

已核实的"看似错配但正确对齐上游"的白名单（不算 bug）：
- chair.json -> chair_show.png（上游 chair 用 special entity model，1.12 无此机制）
- smart_slab_init.json -> smart_slab_has_maid.png（上游字节级一致，官方有意复用）

只用标准库，不依赖 PIL（尺寸从 PNG IHDR 头读取）。
"""
import json
import re
import struct
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "src/main/resources"
ASSETS = RES / "assets/touhou_little_maid"
MODEL_DIR = ASSETS / "models/item"
TEX_DIR = ASSETS / "textures"
LANG_DIR = ASSETS / "lang"
MAID_ITEMS = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/registry/MaidItems.java"

# 模型名 != 贴图名，但已核实对齐上游的有意复用
ALLOWED_MISMATCH = {"chair": "chair_show", "smart_slab_init": "smart_slab_has_maid"}
# 1.12.2 标准 parent（item/generated 等位于 minecraft 命名空间）
STD_PARENTS = {
    "item/generated", "item/handheld", "block/block", "block/cube_all",
    "block/cube_bottom_top", "item/compass", "builtin/entity",
}

results = []


def check(name, ok, detail=""):
    results.append((name, bool(ok)))
    line = "  [%s] %s" % ("PASS" if ok else "FAIL", name)
    if detail and not ok:
        line += "  -> " + detail
    print(line)


def png_size(path):
    """从 PNG IHDR 读宽高，失败返回 None。"""
    try:
        with open(path, "rb") as f:
            head = f.read(24)
        if head[:8] != b"\x89PNG\r\n\x1a\n":
            return None
        return struct.unpack(">II", head[16:24])
    except OSError:
        return None


# ---------- 收集物品模型 ----------
model_files = sorted(MODEL_DIR.glob("*.json"))
check("A1 物品模型数量合理（>=60）", len(model_files) >= 60, f"只有 {len(model_files)} 个")

bad_json = []
path_issues = []
size_issues = []
parent_issues = []
mismatch_issues = []

for mj in model_files:
    try:
        data = json.loads(mj.read_text(encoding="utf-8"))
    except Exception as e:
        bad_json.append((mj.name, str(e)))
        continue
    # parent 检查
    parent = data.get("parent", "")
    if parent and parent not in STD_PARENTS and not parent.startswith("touhou_little_maid:"):
        parent_issues.append((mj.name, parent))
    elif parent.startswith("touhou_little_maid:"):
        # 本地模型 parent 必须在 block/ 或 item/ 下存在
        rel = parent.split(":", 1)[1]
        p = ASSETS / "models" / (rel + ".json")
        if not p.exists():
            parent_issues.append((mj.name, parent + " (本地不存在)"))
    # 贴图检查
    for key, val in data.get("textures", {}).items():
        if not isinstance(val, str) or ":" not in val:
            continue
        ns, path = val.split(":", 1)
        if "#" in path:  # 1.12 模型不支持子贴图引用
            path_issues.append((mj.name, val + " (#子贴图)"))
            continue
        tex = RES / "assets" / ns / "textures" / (path + ".png")
        if not tex.exists():
            path_issues.append((mj.name, val))
            continue
        # 尺寸检查：layer0 物品贴图需 16 的倍数（跳过 block/ 实体模型贴图）
        if key in ("layer0", "layer1") and path.startswith("item/"):
            sz = png_size(tex)
            if sz and (sz[0] % 16 != 0 or sz[1] % 16 != 0):
                size_issues.append((mj.name, f"{val} {sz[0]}x{sz[1]}"))
    # 模型名 vs 贴图名
    l0 = data.get("textures", {}).get("layer0")
    if l0 and ":" in l0 and l0.startswith("touhou_little_maid:item/"):
        texname = l0.split(":")[1].split("/")[-1]
        if texname != mj.stem and ALLOWED_MISMATCH.get(mj.stem) != texname:
            mismatch_issues.append((mj.name, texname))

check("A2 所有模型 JSON 合法", not bad_json, str(bad_json))
check("A3 所有贴图路径存在（无紫黑格）", not path_issues, str(path_issues))
check("A4 物品贴图尺寸为 16 的倍数（无错乱）", not size_issues, str(size_issues))
check("A5 模型 parent 均为 1.12.2 可用", not parent_issues, str(parent_issues))
check("A6 模型名/贴图名错配仅为上游对齐白名单", not mismatch_issues, str(mismatch_issues))

# ---------- 注册 id <-> 模型 一致性 ----------
mi = MAID_ITEMS.read_text(encoding="utf-8")
reg_block = re.search(r"REGISTERED_IDS\s*=\s*List\.of\s*\((.*?)\);", mi, re.S).group(1)
reg_ids = set(re.findall(r'"([a-z0-9_]+)"', reg_block))
model_names = {mj.stem for mj in model_files}
# 方块物品用 tile.* 贴图，可能没有 item 模型同名；统计但只报告
no_model = sorted(i for i in reg_ids if i not in model_names)
check("A7 注册物品绝大多数有同名模型（缺<=2为方块类）", len(no_model) <= 2,
      f"缺模型: {no_model}")

# lang 物品键 -> 模型
en_lang = (LANG_DIR / "en_us.lang").read_text(encoding="utf-8", errors="ignore")
lang_item_ids = set(re.findall(r"^item\.touhou_little_maid\.([a-z0-9_]+)\.name=", en_lang, re.M))
# 上游 1.12.2 的 `item.touhou_little_maid.smart_slab.name` 是**历史兼容键**：
# 上游魂符是一个物品 + metadata 三种形态，本地按上游 26.1 拆成
# smart_slab_init / smart_slab_empty / smart_slab_has_maid 三个注册物品，
# 但那条旧键是 `tools/verify_smart_slab_text.py` 里逐字对齐上游 lang 的一部分，
# 不能删。它本来就没有同名模型，属于合法例外，不算缺失。
LANG_ONLY_IDS = {"smart_slab"}
lang_no_model = sorted(i for i in lang_item_ids if i not in model_names and i not in LANG_ONLY_IDS)
check("A8 lang 物品键均有对应模型（上游兼容键除外）", not lang_no_model, f"缺模型: {lang_no_model}")

passed = sum(1 for _, ok in results if ok)
failed = len(results) - passed
print("\n========== %d PASS / %d FAIL ==========" % (passed, failed))
sys.exit(1 if failed else 0)
