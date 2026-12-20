#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build208 皮肤大规模排查修复契约门禁 —— 防止本轮修复被后续改动悄悄回退。

本轮全量排查结论：
  * 底层 Bedrock 算法(UV/顶点/旋转/面映射)与上游 26.1.2 逐值一致 —— 未改；
  * 声明纹理尺寸 vs 实际 PNG 的 11 处"不匹配"是上游同样行为(用声明值除 UV) —— 非 bug；
  * UV 越界/负值小幅越界同样是上游同样行为 —— 非 bug；
  * per-face mirror 偏差、fallback geo 错配在真实数据不触发且修复风险>收益 —— 保守未改。

实际修复（本门禁锁定）：
  F1  GeoRenderMaid.BROKEN_MODELS 换包后必须清空（新增 clearBrokenCache）
  F2  MaidModelCatalog.rebuildRuntime 调用 clearBrokenCache
  F3  GeoCompat.bakeUvRotation 必须在 stripUnsupported 之前调用
  F4  180° 烘焙公式 (u+du,v+dv,-du,-dv) 经 SauriaLib 四角映射 == 上游 getRotatedUVs(180)

纯源码 + 数学契约，不依赖 MC/JDK，CI 秒级可跑。
"""
from __future__ import annotations

import random
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

results: list[tuple[str, bool, str]] = []


def ck(name: str, ok: bool, detail: str = "") -> None:
    results.append((name, bool(ok), detail))


def text(rel: str) -> str:
    p = SRC / rel
    return p.read_text("utf-8") if p.exists() else ""


render = text("client/GeoRenderMaid.java")
catalog = text("client/MaidModelCatalog.java")
compat = text("client/GeoCompat.java")

# ---- F1 BROKEN 缓存可清空 --------------------------------------------
ck("F1 GeoRenderMaid 定义 clearBrokenCache()", "clearBrokenCache" in render)
ck("F1 clearBrokenCache 清 BROKEN_MODELS", "BROKEN_MODELS.clear()" in render)

# ---- F2 rebuildRuntime 调用清缓存 ------------------------------------
rebuild = catalog[catalog.find("private void rebuildRuntime"):]
rebuild = rebuild[:rebuild.find("\n    }")] if "private void rebuildRuntime" in catalog else ""
ck("F2 rebuildRuntime 调用 GeoRenderMaid.clearBrokenCache()",
   "GeoRenderMaid.clearBrokenCache()" in rebuild)
ck("F2 rebuildRuntime 清 MaidGeoModel 缓存(回归)", "MaidGeoModel.clearDynamicCache()" in rebuild)
ck("F2 rebuildRuntime 清 BedrockNativeStore 缓存(回归)", "BedrockNativeStore.clearDynamicCache()" in rebuild)

# ---- F3 bakeUvRotation 顺序 ------------------------------------------
adapt = compat[compat.find("root = legacyToModern"):]
adapt = adapt[:adapt.find("return root.toString()")] if "root = legacyToModern" in compat else ""
i_bake = adapt.find("bakeUvRotation(root)")
i_strip = adapt.find("stripUnsupported(root)")
ck("F3 bakeUvRotation 在 adapt 流水线被调用", i_bake >= 0)
ck("F3 bakeUvRotation 早于 stripUnsupported", i_bake >= 0 and i_strip >= 0 and i_bake < i_strip)
ck("F3 bakeUvRotation 方法存在", "private static void bakeUvRotation" in compat)
ck("F3 180° 公式: u+du", "u + du" in compat and "-du" in compat)
ck("F3 180° 公式: v+dv / -dv", "v + dv" in compat and "-dv" in compat)
ck("F3 90/270 保守不改(移除字段)", "fo.remove(\"uv_rotation\")" in compat)

# ---- F4 数学等价上游 getRotatedUVs(180) -------------------------------
def sauria(u, v, du, dv):
    # SauriaLib 非镜像四角: v0=(u+du,v) v1=(u,v) v2=(u,v+dv) v3=(u+du,v+dv)
    return [(u + du, v), (u, v), (u, v + dv), (u + du, v + dv)]


def upstream180(u, v, du, dv):
    u1, v1, u2, v2 = u, v, u + du, v + dv
    # 上游 FaceItem.getRotatedUVs case 180: (u1,v2),(u2,v2),(u2,v1),(u1,v1)
    return [(u1, v2), (u2, v2), (u2, v1), (u1, v1)]


rnd = random.Random(208)
ok = True
for _ in range(2000):
    u, v = rnd.uniform(0, 512), rnd.uniform(0, 512)
    du, dv = rnd.uniform(-64, 64), rnd.uniform(-64, 64)
    u2, v2, du2, dv2 = u + du, v + dv, -du, -dv  # 烘焙
    baked = sauria(u2, v2, du2, dv2)              # 经 SauriaLib 映射
    want = upstream180(u, v, du, dv)              # 上游权威
    if any(abs(a[0] - b[0]) > 1e-9 or abs(a[1] - b[1]) > 1e-9
           for a, b in zip(baked, want)):
        ok = False
        break
ck("F4 180° 烘焙 == 上游 getRotatedUVs(180) (2000 随机)", ok)

PASS = sum(1 for _, o, _ in results if o)
FAIL = sum(1 for _, o, _ in results if not o)
for name, o, detail in results:
    print(f"  [{'PASS' if o else 'FAIL'}] {name}" + (f"  {detail}" if detail else ""))
print(f"\n结果: PASS={PASS} FAIL={FAIL}")
sys.exit(1 if FAIL else 0)
