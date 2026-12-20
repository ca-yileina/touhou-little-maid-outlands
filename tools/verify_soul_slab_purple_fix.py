#!/usr/bin/env python3
"""
魂符放出女仆「紫色错误」防回归契约。

紫错在 1.12.2 只有一个来源：渲染器拿到的贴图/几何 ResourceLocation 不存在或为 null。
本契约静态核对整条解析链的每一环都有硬兜底，并核对魂符三态资源与注册齐全。
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
RES = ROOT / "src/main/resources/assets"

fail = 0
def check(ok, msg):
    global fail
    print(("  PASS " if ok else "  FAIL ") + msg)
    if not ok:
        fail += 1

# 1) 目录层：findOrDefault 永不返回 null，且有 EMERGENCY_DEF 兜底
catalog = (SRC / "client/MaidModelCatalog.java").read_text(encoding="utf-8")
check("EMERGENCY_DEF" in catalog, "MaidModelCatalog 定义 EMERGENCY_DEF 硬兜底")
fod = re.search(r"public Def findOrDefault\(String modelId\) \{(.*?)\n    \}", catalog, re.S)
if fod:
    body = fod.group(1)
    check("EMERGENCY_DEF" in body, "findOrDefault 末尾返回 EMERGENCY_DEF")
    check("firstDef" in body, "findOrDefault 先尝试 firstDef")
else:
    check(False, "找到 findOrDefault 方法体")
check("public ResourceLocation safeTexture()" in catalog, "提供 safeTexture() 兜底贴图")
st = re.search(r"public ResourceLocation safeTexture\(\) \{(.*?)\n    \}", catalog, re.S)
if st:
    check("f.texture() != null" in st.group(1),
          "safeTexture 判空：firstDef 贴图为 null 时也回落到 EMERGENCY_DEF（闭环防紫错）")
else:
    check(False, "找到 safeTexture 方法体")

# 2) 模型层：三个 ResourceLocation 方法都有 FALLBACK_*，不返回裸 null
geo = (SRC / "client/MaidGeoModel.java").read_text(encoding="utf-8")
check("FALLBACK_TEX" in geo and "FALLBACK_GEO" in geo and "FALLBACK_ANIM" in geo,
      "MaidGeoModel 定义三套兜底资源")
gml = re.search(r"public ResourceLocation getModelLocation\(EntityMaid maid\) \{(.*?)\n    \}", geo, re.S)
gtl = re.search(r"public ResourceLocation getTextureLocation\(EntityMaid maid\) \{(.*?)\n    \}", geo, re.S)
gal = re.search(r"public ResourceLocation getAnimationFileLocation\(EntityMaid maid\) \{(.*?)\n    \}", geo, re.S)
check(bool(gml) and "FALLBACK_GEO" in gml.group(1), "getModelLocation 不返回 null")
check(bool(gtl) and "FALLBACK_TEX" in gtl.group(1), "getTextureLocation 不返回 null")
check(bool(gal) and "FALLBACK_ANIM" in gal.group(1), "getAnimationFileLocation 不返回 null")

# 3) 渲染层：贴图兜底 + 两条路径气泡锚点一致
render = (SRC / "client/GeoRenderMaid.java").read_text(encoding="utf-8")
rtl = re.search(r"public ResourceLocation getTextureLocation\(EntityMaid maid\) \{(.*?)\n    \}", render, re.S)
check(bool(rtl) and "safeTexture" in rtl.group(1), "GeoRenderMaid 贴图兜底到 safeTexture")
check("return anchorY(maid, topPx)" in render and "anchorY(maid, model.topPx())" in render
      and "anchorY(maid, 32.0F)" in render,
      "主路径与回退路径共用 anchorY，各取实际绘制模型高度")

# 4) 资源层：魂符三态模型 + 贴图齐全，三条 JSON 的 layer0 都指向存在的 PNG
slab_models = RES / "touhou_little_maid/models/item"
slab_tex = RES / "touhou_little_maid/textures/item"
for state in ("empty", "init", "has_maid"):
    j = slab_models / f"smart_slab_{state}.json"
    check(j.exists(), f"smart_slab_{state}.json 存在")
    if j.exists():
        data = json.loads(j.read_text(encoding="utf-8"))
        layer0 = data.get("textures", {}).get("layer0", "")
        rel = layer0.split(":", 1)[-1]           # item/smart_slab_empty
        name = rel.split("/")[-1]                # smart_slab_empty
        check((RES / "touhou_little_maid" / f"textures/{rel}.png").exists(),
              f"smart_slab_{state} 的 layer0 贴图 {name}.png 存在")

# 5) 默认模型资源真实存在（兜底指向 winefox）
check((RES / "geckolib/geo/winefox.json").exists(), "兜底 geo winefox.json 存在")
check((RES / "geckolib/textures/entity/winefox.png").exists(), "兜底贴图 winefox.png 存在")
check((RES / "geckolib/animations/winefox.json").exists(), "兜底动画 winefox.json 存在")

# 6) 注册层：三个魂符 id 都在 REGISTERED_IDS
items = (SRC / "registry/MaidItems.java").read_text(encoding="utf-8")
for state in ("init", "empty", "has_maid"):
    check(f'"smart_slab_{state}"' in items, f"smart_slab_{state} 在注册表")

print(f"\nRESULT: {'PASS' if fail == 0 else f'FAIL ({fail})'}")
sys.exit(1 if fail else 0)
