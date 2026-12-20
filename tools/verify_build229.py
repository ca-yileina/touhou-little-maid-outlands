#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build229 契约门禁：锁定真机加固（polygonOffset/frontFace/depthFunc/诊断）与既有 build227/228 成果。"""
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parent.parent
R = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client"
NR = R / "bedrock/BedrockNativeRenderer.java"
GM = R / "GeoRenderMaid.java"
RN = R / "RenderMaidNative.java"

checks = []
def ck(name, cond, detail=""):
    checks.append((name, bool(cond), detail))

nr = NR.read_text(encoding="utf-8") if NR.exists() else ""
nr += (R / "MaidRenderState.java").read_text(encoding="utf-8")
gm = GM.read_text(encoding="utf-8") if GM.exists() else ""
rn = RN.read_text(encoding="utf-8") if RN.exists() else ""

# build229 新增加固
ck("229-1 polygonOffset 快照", "wasPolyOffset = GL11.glIsEnabled" in nr)
ck("229-2 启用 polygonOffset", "GlStateManager.enablePolygonOffset()" in nr)
ck("229-3 doPolygonOffset 参数化(build230默认关闭)", "GlStateManager.doPolygonOffset(factor, units)" in nr or "GlStateManager.doPolygonOffset(-1.0F, -1.0F)" in nr)
ck("229-4 显式 frontFace CCW", "GL11.glFrontFace(GL11.GL_CCW)" in nr)
ck("229-5 显式 depthFunc LEQUAL", "GL11.glDepthFunc(GL11.GL_LEQUAL)" in nr)
ck("229-6 对称恢复 frontFace", "GL11.glFrontFace(wasFrontFace)" in nr)
ck("229-7 对称恢复 depthFunc", "GL11.glDepthFunc(wasDepthFunc)" in nr)
ck("229-8 对称恢复 polygonOffset", "GlStateManager.disablePolygonOffset()" in nr)
ck("229-9 诊断开关", "TLM_NATIVE_DIAG" in nr)
ck("229-10 诊断dump modelview", "GL_MODELVIEW_MATRIX" in nr)

# 继承 build228 成果
ck("228-1 cull BACK 默认启用", "GlStateManager.cullFace(GlStateManager.CullFace.BACK)" in nr and "TLM_NATIVE_CULL" in nr)
ck("228-2 纹理 NEAREST", "GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST" in nr)
ck("228-3 纹理过滤恢复", "glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, wasMinFilter)" in nr)
ck("228-4 关闭光照", "GlStateManager.disableLighting()" in nr)

# 继承 build227 分派
ck("227-1 Bedrock默认原生分派", "boolean useNative = bedrock" in gm and "BROKEN_MODELS.contains(modelId)" in gm)
ck("227-2 legacy回退存在", "tlm.legacyBedrock" in gm)
# build253：useNative 表达式重排（首因子 bedrock + 新增 forceNativeBedrock()），
# 但「GECKO 永不走原生」的语义不变；断言按新表达式更新，语义等价。
ck("227-3 GECKO走SauriaLib", "!legacyBedrock" in gm and "forced(modelId)" in gm and "boolean useNative = bedrock" in gm)
ck("227-4 动画保留", "BedrockAnimation.apply(m, maid, framePartial, scripts, frame)" in rn)

passed = sum(1 for _, ok, _ in checks if ok)
failed = [(n, d) for n, ok, d in checks if not ok]
for n, ok, d in checks:
    print(f"[{'PASS' if ok else 'FAIL'}] {n}" + (f"  {d}" if d and not ok else ""))
print(f"\nbuild229: {passed}/{len(checks)} PASS")
if failed:
    sys.exit(1)
print("VERDICT: ALL PASS")
