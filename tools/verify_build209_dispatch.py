#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build209 智能渲染分派契约门禁 —— 锁定「按模型类型选引擎 + 原生兜底」不回退。

架构决策：
  * GECKO 与正常 BEDROCK 走 SauriaLib（保留 BedrockAnimation 动画 + 装备/持物/背包 +
    程序化姿态 BedrockPose）。原生引擎 Anim 接口零实现，默认全切会让女仆变雕像。
  * 仅 BEDROCK 模型在「SauriaLib 渲染失败(BROKEN_MODELS)」或「-Dtlm.nativeModels /
    TLM_NATIVE_MODELS 显式指定」时，才降级到原生引擎（几何与上游 26.1.2 逐值一致）。
  * GECKO 绝不进原生引擎。全局开关 TLM_NATIVE_RENDER 保留为 A/B 取证逃生舱。

本门禁锁定（纯源码契约，不依赖 MC/JDK，CI 秒级可跑）：
  D1  GeoRenderMaid.doRender 中按 isBedrock() 判定能否走原生
  D2  原生兜底条件 = forced(modelId) || BROKEN_MODELS.contains(modelId)
  D3  forced 读 -Dtlm.nativeModels 与 TLM_NATIVE_MODELS 两处配置
  D4  useNative 分支调用 renderNative，且 return（不落入 SauriaLib 路径）
  D5  renderNative 补 scaleOf 缩放矩阵 + MaidEmoteRenderer 气泡
  D6  renderNative 懒加载 RenderMaidNative，最外层 catch 兜底 renderFallback
  D7  GECKO 坏模型仍走 renderFallback（原生不支持）
  D8  ClientProxy 默认注册 GeoRenderMaid 作为智能分派入口
  D9  RenderMaidNative 保留 GECKO 跳过防护（双保险）
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

geo = (SRC / "client/GeoRenderMaid.java").read_text(encoding="utf-8")
proxy = (SRC / "client/ClientProxy.java").read_text(encoding="utf-8")
native = (SRC / "client/RenderMaidNative.java").read_text(encoding="utf-8")

results: list[tuple[str, bool, str]] = []


def check(name: str, ok: bool, detail: str = "") -> None:
    results.append((name, ok, detail))


# --- D1：按 isBedrock() 判定 ---
check("D1 用 def.isBedrock() 判定能否走原生", "def.isBedrock()" in geo,
      "避免误把 GECKO 送进原生引擎")

# --- D2：兜底条件组合 ---
check("D2 forced || BROKEN_MODELS 触发原生",
      "forced(modelId) || BROKEN_MODELS.contains(modelId)" in geo.replace(" ", "").replace("\t", "")
      or "forced(modelId) || BROKEN_MODELS.contains(modelId)" in geo)

# --- D3：两处配置来源 ---
check("D3 forced 读 tlm.nativeModels 系统属性", 'System.getProperty("tlm.nativeModels"' in geo)
check("D3 forced 读 TLM_NATIVE_MODELS 环境变量", 'System.getenv("TLM_NATIVE_MODELS")' in geo)

# --- D4：useNative 分支调用 renderNative 且 return ---
seg = geo[geo.find("boolean useNative"):geo.find("float s = scaleOf(maid);", geo.find("boolean useNative"))]
check("D4 useNative 分支调用 renderNative", "renderNative(maid" in seg)
check("D4 useNative 分支 return（不落入 SauriaLib）", "return;" in seg)

# --- D5：renderNative 缩放 + 气泡 ---
mock = geo[geo.find("private void renderNative"):geo.find("/** modelId 是否被显式指定")]
check("D5 renderNative 应用 scaleOf 缩放矩阵", "scaleOf(maid)" in mock and "GlStateManager.scale" in mock)
check("D5 renderNative 补画气泡", "MaidEmoteRenderer.render" in mock)
check("D5 renderNative 调 nativeRenderer.doRender", "nativeRenderer.doRender" in mock)

# --- D6：懒加载 + 最外层 catch 兜底 ---
check("D6 renderNative 懒加载 RenderMaidNative", "new RenderMaidNative(this.renderManager)" in mock)
check("D6 renderNative catch 兜底 renderFallback", "catch (Throwable" in mock and "renderFallback" in mock)

# --- D7：GECKO 坏模型走 fallback ---
seg2 = geo[geo.find("if (BROKEN_MODELS.contains(modelId))"):geo.find("float s = scaleOf(maid);", geo.find("if (BROKEN_MODELS.contains(modelId))"))]
check("D7 GECKO 坏模型走 renderFallback", "renderFallback(maid" in seg2)

# --- D8：ClientProxy 默认注册 GeoRenderMaid ---
check("D8 ClientProxy 默认注册 GeoRenderMaid 智能分派入口",
      "GeoRenderMaid::new" in proxy and "智能分派" in proxy)

# --- D9：RenderMaidNative 保留 GECKO 跳过防护 ---
check("D9 RenderMaidNative 保留 GECKO 跳过防护（双保险）",
      "d.kind() ==" in native and "GECKO" in native and "return;" in native)

PASS = sum(1 for _, o, _ in results if o)
FAIL = sum(1 for _, o, _ in results if not o)
for name, o, detail in results:
    print(f"  [{'PASS' if o else 'FAIL'}] {name}" + (f"  {detail}" if detail else ""))
print(f"\n结果: PASS={PASS} FAIL={FAIL}")
sys.exit(1 if FAIL else 0)
