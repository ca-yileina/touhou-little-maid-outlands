#!/usr/bin/env python3
"""build234 兼容模式与 build259 双面默认值。仍检查绕序、厚块、状态恢复和背面取证。"""
import sys

MODEL = "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockNativeModel.java"
RENDER = "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockNativeRenderer.java"
AUTO = "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/AutoShot.java"

m = open(MODEL, encoding="utf-8").read()
r = open(RENDER, encoding="utf-8").read()
a = open(AUTO, encoding="utf-8").read()

results = []
def ck(name, cond):
    results.append((name, bool(cond)))

# 1) south 面绕序修正（消除自交蝴蝶结，对齐上游）
ck("234-1 south 绕序修正为 {4,5,6,7}", "{4, 5, 6, 7}, {0, 4, 7, 3}" in m)
ck("234-2 旧自交绕序已移除", "{4, 5, 7, 6}" not in m)

ck("259 薄片默认双面，显式指定 BACK 时优先", 'thinDouble = !thinCullBack' in r
   and '!"0".equals(System.getenv("TLM_NATIVE_THIN_DOUBLE"))' in r
   and "wasCullOn && !thinDouble" in r and "GlStateManager.disableCull();" in r)
ck("234-3 薄片保留 FRONT 对照模式", "GlStateManager.CullFace.FRONT" in r
   and "cullFace(thinCullBack" in r)
ck("234-4 关闭双面后可切换 BACK / FRONT", "? GlStateManager.CullFace.BACK : GlStateManager.CullFace.FRONT" in r)

# 5) A/B 回退开关保留（取证可复现）
ck("234-5 cull BACK 回退开关", 'TLM_NATIVE_THIN_CULL' in r and 'thinCullBack' in r)
ck("234-6 双面开关", 'TLM_NATIVE_THIN_DOUBLE' in r and 'thinDouble' in r)

# 7) cull 状态对称复原（不污染后续实体）
ck("234-7 cull 状态对称复原", "cullFace(cullFaceFromGl(wasCullFace))" in r
   and "GlStateManager.enableCull();" in r)

# 9) 身体消失修复不回退（build231）
ck("234-9 厚块分支不回退", "if (!hasThin)" in r and "emitQuads(quads, true);" in r)

# 11) 背面取证开关（测试代码）
ck("234-11 背面取证开关", "TLM_SHOWCASE_BACK" in a and "backMode" in a)

# 13) 纯原生链：无外部引擎依赖
ck("234-13 原生链无外部引擎", "SauriaLib" not in r and "GeckoLib" not in r)

passed = sum(1 for _, ok in results if ok)
failed = len(results) - passed
for name, ok in results:
    print(f"[{'PASS' if ok else 'FAIL'}] {name}")
print(f"\nbuild234: {passed}/{len(results)} PASS")
print("VERDICT:", "ALL PASS" if failed == 0 else f"{failed} FAILED")
sys.exit(1 if failed else 0)
