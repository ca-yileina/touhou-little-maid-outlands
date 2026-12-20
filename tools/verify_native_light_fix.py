#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
契约校验：原生 Bedrock 渲染器的 GL 光照修复（build205）。

根因：RenderLiving 默认开启 GL_LIGHTING，而原生引擎的 quad 用
POSITION_TEX_COLOR（无法线）。固定管线下光照贡献趋近 0，顶点色再红也被
乘成全黑 —— 这是 Elaina「纯红二分诊断仍全黑」的真正原因，与 UV 无关。

修复契约（任一缺失即 fail）：
  1. beginCutout() 必须 disableLighting()
  2. beginCutout() 必须 color(1,1,1,1)
  3. beginCutout() 必须快照入口 GL 状态（wasLighting/wasAlphaFunc/...），
     endCutout() 必须对称复原，避免污染同帧后续实体渲染
  4. 调用点必须用 try/finally 包裹 render()，保证异常时也复原
  5. 对照：已验证的 RenderMaidBed 同样 disableLighting + color(1,1,1,1)
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RENDERER = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/MaidRenderState.java"
CALLER = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/RenderMaidNative.java"
BED = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/RenderMaidBed.java"

fails = []

def need(cond, msg):
    if not cond:
        fails.append(msg)

r = RENDERER.read_text(encoding="utf-8") if RENDERER.exists() else ""
c = CALLER.read_text(encoding="utf-8") if CALLER.exists() else ""
b = BED.read_text(encoding="utf-8") if BED.exists() else ""

# 1+2：disableLighting 与 color(1,1,1,1)
need("disableLighting()" in r, "BedrockNativeRenderer 缺少 disableLighting()（全黑根因）")
need(re.search(r"color\(\s*1\.0F\s*,\s*1\.0F\s*,\s*1\.0F\s*,\s*1\.0F\s*\)", r) is not None,
     "BedrockNativeRenderer 缺少 color(1,1,1,1) 重置")

# 3：GL 状态快照 + 对称复原
for field in ["wasLighting", "wasAlpha", "wasAlphaFunc", "wasBlend", "wasCull", "wasDepthMask"]:
    need(field in r, f"缺少 GL 状态快照字段 {field}")
need("beginCutout()" in r and "endCutout()" in r, "缺少 beginCutout/endCutout 配对")
# endCutout 必须按快照复原
need(re.search(r"if\s*\(wasLighting\)\s*\{\s*GlStateManager\.enableLighting\(\)", r) is not None,
     "endCutout() 未按 wasLighting 复原 GL_LIGHTING")
need("alphaFunc(wasAlphaFunc, wasAlphaRef)" in r, "endCutout() 未复原 alphaFunc")

# 4：调用点 try/finally
need("beginCutout()" in c and "endCutout()" in c, "RenderMaidNative 缺少 begin/endCutout 调用")
need("finally" in c, "RenderMaidNative 缺少 try/finally，异常时会污染 GL 状态")
# 顺序：render 在 begin 之后、end 在 finally 内
# build210：render 的第二个参数从 null 换成了动画回调 lambda，这里按位置断言，
# 比整段正则更稳（lambda 里带括号会打断 .*? 匹配）。
i_begin = c.find("beginCutout();")
i_render = c.find("render(model,")
i_finally = c.find("finally", i_render) if i_render > 0 else -1
i_end = c.find("endCutout();", i_finally) if i_finally > 0 else -1
need(0 <= i_begin < i_render < i_finally < i_end,
     "RenderMaidNative 的 begin/render/finally-end 顺序不正确")

# 5：床渲染器对照仍在（证明修复模式来源正确）
need("disableLighting()" in b, "对照基准 RenderMaidBed 丢失 disableLighting()（修复依据失效）")

if fails:
    print("[FAIL] build205 原生引擎光照修复契约未满足：")
    for f in fails:
        print("  -", f)
    sys.exit(1)
print("[OK] build205 原生引擎光照修复契约全部满足")
print("  - disableLighting + color(1,1,1,1) 已就位（全黑根因已修）")
print("  - GL 状态快照/对称复原 + try/finally 已就位（无同帧污染）")
print("  - 与 RenderMaidBed 验证过的模式一致")
