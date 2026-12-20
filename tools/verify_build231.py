#!/usr/bin/env python3
"""build231 契约门禁：修复 build230 薄片分批引入的「身体消失」严重回归。

根因：drawQuads 中 !hasThin 分支（纯厚块 Node）误写 emitQuads(quads,false)
（=只画薄片），而纯厚块 Node 无薄片 → 整个 Node 一个 quad 都不画 →
身体/脸/裙/头发/手臂这些纯厚块 Node 全部消失，只剩含花环薄片的帽子 Node。
修复：改为 emitQuads(quads,true)（只画厚块=画全部）。

附带取证确定性开关（默认关闭，仅取证用）：
- TLM_SHOWCASE_HAT / TLM_SHOWCASE_DIST / TLM_SHOWCASE_CAMY
- TLM_NATIVE_THIN_CULL（A/B 复现破碎态）
"""
import sys

RENDER = "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockNativeRenderer.java"
AUTOSHOT = "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/AutoShot.java"

r = open(RENDER, encoding="utf-8").read()
a = open(AUTOSHOT, encoding="utf-8").read()

results = []
def ck(name, cond):
    results.append((name, bool(cond)))

# 核心回归修复：纯厚块分支必须 emitQuads(quads, true)
ck("231-1 !hasThin 分支改画厚块(true)", "if (!hasThin)" in r and "emitQuads(quads, true);" in r)
# 确认 !hasThin 分支内不再是 false（紧邻 return 之前）
seg = r.split("if (!hasThin)")[1].split("return;")[0] if "if (!hasThin)" in r else ""
ck("231-2 !hasThin 分支内无误写 false", "emitQuads(quads, false)" not in seg)
# A/B 复现开关仍在
ck("231-3 THIN_CULL A/B 开关保留", 'TLM_NATIVE_THIN_CULL' in r)
# build234：薄片批从「关 cull 双面」改为独立 cull 模式（默认 FRONT），
# 语义仍是「薄片与厚块分开绘制」（231 分批修复不回退）。断言更新为语义等价。
ck("231-4 薄片批独立绘制仍保留", "emitQuads(quads, false)" in r and "wasCullOn" in r
   and "cullFace(thinCullBack" in r)

# 取证机位开关（默认关闭）
ck("231-5 HAT 固定机位开关", "TLM_SHOWCASE_HAT" in a)
ck("231-6 强制 yaw=0 消除漂移", "float yaw = hatMode ? 0.0F" in a)
ck("231-7 单女仆居中(maidCount)", "int maidCount = hatMode ? 1 : 3" in a)
ck("231-8 相机距离可覆盖", "TLM_SHOWCASE_DIST" in a)
ck("231-9 相机高度可覆盖", "TLM_SHOWCASE_CAMY" in a)

passed = sum(1 for _, ok in results if ok)
failed = len(results) - passed
for name, ok in results:
    print(f"[{'PASS' if ok else 'FAIL'}] {name}")
print(f"\nbuild231: {passed}/{len(results)} PASS")
print("VERDICT:", "ALL PASS" if failed == 0 else f"{failed} FAILED")
sys.exit(1 if failed else 0)
