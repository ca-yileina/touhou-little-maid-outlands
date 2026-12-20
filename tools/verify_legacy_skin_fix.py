#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""旧皮肤问题修复防回归门禁。

固化本轮对照 26.1 上游修复的 7 个旧皮肤缺陷：
  1. LegacySkinId 归一工具存在，旧写法（tlm:、.png、大写、assets/ 前缀）能归一。
  2. MaidNbt.extractMigrated 存在且 EntityMaid.readEntityFromNBT 调用它（旧存档皮肤 id 迁移）。
  3. EntityMaid.apply 不再无条件把默认皮肤改写成 winefox（过点：不再出现旧改写注释逻辑）。
  4. SkinPackManager.isValidModelId 放行 geckolib:/all 其它命名空间，不再只认 touhou_little_maid:。
  5. MaidModelCatalog.find 运行时下载包优先于内置 defs（下载的修正版旧皮肤能覆盖内置）。
  6. SkinPackReader.readLang 同时读 .json 和 .lang（旧皮肤包中文名不退化成 slug）。
  7. Def 含 showBackpack/showCustomHead 且 LayerMaidEquipment 背包渲染有早退；
     SkinPackManager 有缓存失效钩子且 ClientProxy 注入。
"""
from __future__ import annotations

from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

passed = failed = 0


def check(name: str, cond: bool, detail: str = "") -> None:
    global passed, failed
    if cond:
        passed += 1
        print(f"  PASS  {name}")
    else:
        failed += 1
        print(f"  FAIL  {name}" + (f"  -- {detail}" if detail else ""))


def read(rel: str) -> str:
    return (SRC / rel).read_text(encoding="utf-8")


# --- 1) LegacySkinId 归一工具 ---
legacy = read("skin/LegacySkinId.java")
check("LegacySkinId.normalize 存在", "public static String normalize(String raw)" in legacy)
check("归一 tlm: 旧命名空间", '"tlm"' in legacy and '"touhou_little_maid"' in legacy)
check("归一去 .png/.json 后缀", "\\\\.(png|json)$" in legacy or "\\.(png|json)$" in legacy)
check("归一去 assets/ 前缀 & 小写", 'startsWith("assets/")' in legacy or "assets/" in legacy)
check("提供 LEGACY_NBT_KEYS 迁移键", "LEGACY_NBT_KEYS" in legacy
      and "ModelId" in legacy and "SkinId" in legacy)

# --- 2) 旧存档皮肤 ID 迁移 ---
maid_nbt = read("entity/MaidNbt.java")
check("MaidNbt.extractMigrated 存在", "extractMigrated" in maid_nbt)
check("迁移读扫根级旧键", "LEGACY_NBT_KEYS" in maid_nbt and "hasKey(key, 8)" in maid_nbt)
entity = read("entity/EntityMaid.java")
check("readEntityFromNBT 调用 extractMigrated",
      "apply(MaidNbt.extractMigrated(compound))" in entity)

# --- 3) apply 不再无条件改写默认皮肤为 winefox ---
apply_seg = entity[entity.index("public void apply(MaidNbt.MaidData data)"):]
apply_seg = apply_seg[:apply_seg.index("\n    }")]
check("apply 用 LegacySkinId.normalize 而非强制 winefox",
      "LegacySkinId.normalize(data.modelId())" in apply_seg)
check("apply 不再无条件比对 DEFAULT_MODEL_ID 改写",
      "restored.equals(" not in apply_seg or "ProfileData26.DEFAULT_MODEL_ID" not in apply_seg)
check("setModelId 也归一旧写法", "LegacySkinId.normalize(id)" in entity)

# --- 4) isValidModelId 放行所有合法命名空间 ---
mgr = read("skin/SkinPackManager.java")
check("isValidModelId 先归一", "LegacySkinId.normalize(modelId)" in mgr)
check("isValidModelId 有 Identifier 格式兜底",
      "isWellFormedIdentifier" in mgr and "registry.has(normalized)" in mgr)
check("isValidModelId 不再只认单前缀",
      'modelId.startsWith("touhou_little_maid:")' not in mgr)

# --- 5) find 下载包优先 ---
cat = read("client/MaidModelCatalog.java")
find_seg = cat[cat.index("public Def find(String modelId)"):]
find_seg = find_seg[:find_seg.index("\n    }")]
r_pos = find_seg.find("runtime.get(modelId)")
d_pos = find_seg.find("defs.get(modelId)")
check("find 里 runtime 优先于 defs", r_pos >= 0 and d_pos >= 0 and r_pos < d_pos,
      f"runtime@{r_pos} defs@{d_pos}")

# --- 6) readLang 读 json + lang ---
reader = read("skin/SkinPackReader.java")
lang_seg = reader[reader.index("private static Map<String, String> readLang"):]
lang_seg = lang_seg[:lang_seg.index("\n    }")]
check("readLang 读 .json 语言文件", 'code + ".json"' in lang_seg and "Json.parseObject" in lang_seg)
check("readLang 仍兼容 .lang", 'code + ".lang"' in lang_seg)

# --- 7) show_backpack 特例 + 缓存失效钩子 ---
check("Def 含 showBackpack/showCustomHead",
      "boolean showBackpack, boolean showCustomHead" in cat)
check("load 读取 show_backpack 字段", 'o.has("show_backpack")' in cat)
layer = read("client/LayerMaidEquipment.java")
check("背包渲染有 showBackpack 早退", "!skinDef.showBackpack()" in layer)
check("SkinPackManager 有缓存失效钩子", "skinCacheInvalidator" in mgr
      and "setSkinCacheInvalidator" in mgr)
check("loadLocalPacks 触发缓存失效",
      "skinCacheInvalidator.run()" in mgr)
check("ClientProxy 注入失效钩子", "setSkinCacheInvalidator" in read("client/ClientProxy.java"))

print(f"\nRESULT: {passed} passed, {failed} failed")
raise SystemExit(1 if failed else 0)
