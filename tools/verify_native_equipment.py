#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
build241 门禁：原生 Bedrock 渲染路径必须渲染装备层（手持物 + 背包）。

确证缺陷：build226 起 Bedrock 皮肤（250+/280）默认走原生引擎 RenderMaidNative，
但装备层 LayerMaidEquipment 完全绑定 GEO 的 GeoBone，只挂在 GeoRenderMaid 的
GEO 分支上。原生 renderModel() 从无装备层调用，导致绝大多数皮肤手持物/背包
全部丢失。上游 26.1 的 LayerMaidHeldItem / LayerMaidBackpack 是明确功能。

本门禁静态校验（不依赖 MC/JDK）：
  A. RenderMaidNative.renderModel 内必须调用原生装备层；
  B. 原生装备层类存在，且同时处理手持物与背包；
  C. 原生装备层不得 import GEO/SauriaLib（必须真正脱离 GEO 绑带）；
  D. BedrockNativeModel 必须暴露骨骼挂点矩阵 API（手持物定位核心）。

用法：python3 tools/verify_native_equipment.py [--src PATH]
      --src 指向改动前源码树可验证门禁区分力（旧代码 FAIL）。
"""
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src" / "main" / "java" / "com" / "github" / "tartaricacid" / "touhoulittlemaid"

if "--src" in sys.argv:
    i = sys.argv.index("--src")
    root = Path(sys.argv[i + 1])
    SRC = root / "src" / "main" / "java" / "com" / "github" / "tartaricacid" / "touhoulittlemaid"

CLIENT = SRC / "client"
NATIVE = CLIENT / "bedrock"

results = []


def check(name, ok, detail=""):
    results.append((name, ok, detail))


def read(path):
    try:
        return path.read_text(encoding="utf-8")
    except Exception:
        return ""


# ---- A. RenderMaidNative 必须调用原生装备层 ----
rmn = read(CLIENT / "RenderMaidNative.java")
layer_call = ("NativeEquipmentLayer" in rmn) or ("renderEquipment" in rmn)
check("A. RenderMaidNative 调用原生装备层", layer_call,
      "renderModel 需调用 NativeEquipmentLayer/renderEquipment")

# ---- B. 原生装备层类存在且处理手持物+背包 ----
layer_file = CLIENT / "NativeEquipmentLayer.java"
layer = read(layer_file)
check("B1. NativeEquipmentLayer 类存在", bool(layer))
check("B2. 处理手持物", "renderHeldItem" in layer or "getHeldItemMainhand" in layer,
      "需出现手持物渲染逻辑")
check("B3. 处理背包", "Backpack" in layer or "backpack" in layer,
      "需出现背包渲染逻辑")

# ---- C. 原生装备层不得依赖 GEO/SauriaLib（只看代码行，忽略 Javadoc/注释） ----
if layer:
    code_lines = []
    for ln in layer.splitlines():
        s = ln.strip()
        if s.startswith("*") or s.startswith("//") or s.startswith("/*"):
            continue
        code_lines.append(ln)
    code = "\n".join(code_lines)
    geo_import = ("import software.bernie" in code or "software.bernie." in code
                  or "GeoBone" in code or "GeoModel" in code or "IGeoRenderer" in code)
    check("C. 原生装备层不依赖 GEO", not geo_import,
          "代码行出现 software.bernie/GeoBone/GeoModel/IGeoRenderer 依赖")
else:
    check("C. 原生装备层不依赖 GEO", False, "类不存在")

# ---- D. BedrockNativeModel 暴露骨骼挂点矩阵 API ----
bnm = read(NATIVE / "BedrockNativeModel.java")
matrix_api = ("attachMatrix" in bnm) or ("boneMatrix" in bnm) or ("HandFrame" in bnm) \
             or ("snapshotMatrix" in bnm)
check("D. BedrockNativeModel 暴露挂点矩阵 API", matrix_api,
      "需出现 attachMatrix/boneMatrix 等挂点矩阵方法")

# ---- 输出 ----
passed = sum(1 for _, ok, _ in results if ok)
failed = len(results) - passed
print("=" * 64)
print("build241 原生装备层门禁")
print("=" * 64)
for name, ok, detail in results:
    tag = "PASS" if ok else "FAIL"
    line = f"[{tag:4}] {name}"
    if not ok and detail:
        line += f"  —— {detail}"
    print(line)
print("=" * 64)
print(f"结果: {passed} PASS / {failed} FAIL")
sys.exit(1 if failed else 0)
