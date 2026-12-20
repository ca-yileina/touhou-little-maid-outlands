#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build206 修复契约门禁 —— 防止本轮的 5 项修复被后续改动悄悄回退。

固定检查：
  F1  换肤包热加载时，原生引擎几何缓存必须与 SauriaLib 缓存一起失效
  F2  GL 状态复原对称：color / separate-blend alpha / cullFace 枚举映射
  F4  BrainEngine 稳态零分配（复用 immutable BrainDecision）
  F5  verify_native_engine.py 无参可跑（自包含算法门禁，不再假失败）
  F5' 统一门禁运行器存在且判定规则自洽（含 SKIP/FAIL 误判回归用例）

这些都是「源码契约」检查，不依赖 MC/JDK，可在 CI 里秒级跑。
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
TOOLS = ROOT / "tools"

results: list[tuple[str, bool, str]] = []


def ck(name: str, ok: bool, detail: str = "") -> None:
    results.append((name, bool(ok), detail))


def text(path: Path) -> str:
    return path.read_text("utf-8") if path.exists() else ""


# ---- F1 缓存失效接线 ---------------------------------------------------
catalog = text(SRC / "client/MaidModelCatalog.java")
rebuild = catalog[catalog.find("private void rebuildRuntime"):]
rebuild = rebuild[:rebuild.find("\n    }")] if "private void rebuildRuntime" in catalog else ""
ck("F1 rebuildRuntime 清 MaidGeoModel 缓存", "MaidGeoModel.clearDynamicCache()" in rebuild)
ck("F1 rebuildRuntime 清 BedrockNativeStore 缓存",
   "BedrockNativeStore.clearDynamicCache()" in rebuild,
   "换包后原生引擎必须同步失效，否则拿旧几何")
ck("F1 BedrockNativeStore 有失效方法",
   "public static void clearDynamicCache()" in text(SRC / "client/bedrock/BedrockNativeStore.java"))
ck("F1 失效覆盖 CACHE 与 BROKEN",
   "CACHE.keySet().removeIf" in text(SRC / "client/bedrock/BedrockNativeStore.java")
   and "BROKEN.removeIf" in text(SRC / "client/bedrock/BedrockNativeStore.java"),
   "曾解析失败的模型也必须能被重试")

# ---- F2 GL 状态复原对称 ------------------------------------------------
rend = text(SRC / "client/MaidRenderState.java")
begin = rend[rend.find("public static void beginCutout"):rend.find("public static void endCutout")]
end = rend[rend.find("public static void endCutout"):]
ck("F2 begin 快照 GL_CURRENT_COLOR", "GL_CURRENT_COLOR" in begin and "COLOR_BUF" in begin)
ck("F2 begin 快照 separate-blend alpha 因子",
   "GL_BLEND_SRC_ALPHA" in begin and "GL_BLEND_DST_ALPHA" in begin)
ck("F2 end 复原全局 color", "GlStateManager.color(wasColorR" in end)
ck("F2 end 用 tryBlendFuncSeparate 复原四因子", "tryBlendFuncSeparate(" in end)
ck("F2 cullFace 走枚举映射（支持 FRONT_AND_BACK）",
   "cullFaceFromGl(wasCullFace)" in end and "CullFace.values()" in end)
ck("F2 color 缓冲复用（不每帧分配 DirectByteBuffer）",
   "BufferUtils.createFloatBuffer(4)" in rend and "static final FloatBuffer COLOR_BUF" in rend)
ck("F2 根因修复仍在（disableLighting + color(1,1,1,1)）",
   "disableLighting()" in begin and "GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F)" in begin,
   "build205 的全黑修复不能丢")

# ---- F4 BrainDecision 复用 ---------------------------------------------
brain = text(SRC / "ai/MaidBrainEngine.java")
ck("F4 BrainDecision 仅在状态变化时分配",
   "lastDecision.activity() != activity" in brain and "new BrainDecision(activity, panicking)" in brain)
ck("F4 保留 lastDecision() 访问器", "public BrainDecision lastDecision()" in brain)

# ---- F5 门禁工具治理 ---------------------------------------------------
engine_py = text(TOOLS / "verify_native_engine.py")
ck("F5 native_engine 无参走 self_check",
   "if len(sys.argv)<4:" in engine_py and "return self_check()" in engine_py)
ck("F5 self_check 覆盖 UV 展开与骨骼树",
   "box UV 展开精确值" in engine_py and "父子链" in engine_py)

runner = text(TOOLS / "verify_all.py")
ck("F5' 统一门禁运行器存在", "def classify(" in runner and "glob(\"verify_*.py\")" in runner)
ck("F5' 运行器排除自身（防递归）", "p.name != self_name" in runner)
ck("F5' FAIL 判定不跨行误连 PASS 数字",
   "FAIL_DECL_RE" in runner and "[ \\t]+FAIL" in runner)
ck("F5' SKIP 判定要求整脚本跳过声明",
   "stem in s" in runner and "startswith(\"SKIP\")" in runner)

# ---- 输出 ---------------------------------------------------------------
for name, ok, detail in results:
    line = ("  PASS " if ok else "  FAIL ") + name
    if detail and not ok:
        line += "  <- " + detail
    print(line)

failed = [n for n, ok, _ in results if not ok]
print(f"RESULT: {len(results)-len(failed)} PASS / {len(failed)} FAIL")
sys.exit(1 if failed else 0)
