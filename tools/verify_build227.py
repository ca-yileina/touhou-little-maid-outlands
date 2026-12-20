#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
build227 回归契约：BEDROCK 模型必须默认走原生 Bedrock 引擎。

根因：Elaina 等 207 个 SIMPLE_BEDROCK 模型被 SauriaLib/GeckoLib 渲染时，
UV/骨骼映射不匹配 → 白裙白下身、缺手缺腿。旧代码把 useNative 限定为
「显式指定或渲染失败后」，而这类渲染错误不抛异常，永远不触发黑名单。

本契约锁定：
  1. useNative 默认包含 bedrock（不再依赖 forced/BROKEN）；
  2. 保留 tlm.legacyBedrock / TLM_LEGACY_BEDROCK 作为 A/B 回退；
  3. 原生引擎 renderModel 明确跳过 GECKO（防止反向错配）；
  4. 原生引擎已接 BedrockAnimation 动画与睡姿变换。
"""
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
GEO = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/GeoRenderMaid.java"
NATIVE = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/RenderMaidNative.java"

results = []


def check(name, cond, detail=""):
    results.append((name, bool(cond), detail))


geo = GEO.read_text(encoding="utf-8") if GEO.exists() else ""
native = NATIVE.read_text(encoding="utf-8") if NATIVE.exists() else ""

# 1) Bedrock 默认走原生：useNative = bedrock && (!legacyBedrock || ...)
check("bedrock 默认 useNative",
      "boolean useNative = bedrock" in geo
      and "!legacyBedrock" in geo,
      "useNative 必须以 bedrock 为基础且默认启用")

# 2) 保留 A/B 回退开关
check("保留 legacyBedrock 回退开关",
      "tlm.legacyBedrock" in geo and "TLM_LEGACY_BEDROCK" in geo,
      "应保留 -Dtlm.legacyBedrock=1 便于 A/B")

# 3) 原生引擎跳过 GECKO
check("原生引擎跳过 GECKO 模型",
      "ModelKind.GECKO" in native and "BROKEN_GECKO" in native,
      "renderModel 必须显式跳过 GECKO 类型")

# 4) 原生引擎接动画 + 睡姿
check("原生引擎接 BedrockAnimation 动画",
      "BedrockAnimation.apply" in native,
      "renderModel 应调用 BedrockAnimation.apply")
check("原生引擎接睡姿变换",
      "MaidBedPose.apply" in native,
      "applyRotations 应调用 MaidBedPose.apply")

# 5) 原生引擎显式绑定贴图（防白裙根因之一）
check("原生引擎显式绑定贴图",
      "bindTexture(getEntityTexture(maid))" in native,
      "renderModel 必须显式 bindTexture")

passed = sum(1 for _, ok, _ in results if ok)
failed = len(results) - passed
for name, ok, detail in results:
    print(f"  [{'PASS' if ok else 'FAIL'}] {name}" + (f" | {detail}" if detail and not ok else ""))
print(f"\n总计: {passed} PASS / {failed} FAIL")
sys.exit(1 if failed else 0)
