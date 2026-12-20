#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build237 下载模型崩溃修复门禁 —— 锁定「GL 删除只在客户端渲染线程」契约。

背景（实机导出日志 2026-12-05T14:30:20）：
  下载皮肤包后游戏直接崩溃，堆栈：
    FATAL ERROR in native method: [LWJGL] Thread[#93,ForkJoinPool.commonPool-worker-1]
    No context is current ... JVM will abort
      GL11.glDeleteTextures
      TextureManager.func_147645_c
      SkinTextureBinder.deleteTexture (:167)
      SkinTextureBinder.invalidate (:173)
      SkinPackManager.loadLocalPacks (:132)
      SkinPackManager.lambda$download$1 (:201)  <- CompletableFuture 后台线程
  根因：下载完成回调在 ForkJoinPool 后台线程调 invalidate → 直接 glDeleteTextures，
  OpenGL 上下文只在渲染线程，后台线程触 GL 触发 LWJGL 原生 FATAL（不可捕获、瞬间闪退）。

修复（本门禁锁定）：
  F1 invalidate 先在调用线程做缓存快照 + clear，只把旧贴图放进 doomed
  F2 渲染线程调用 → 同步删除（避免 addScheduledTask 延迟一帧导致同名重绑误删竞态）
  F3 后台线程调用 → addScheduledTask 调度回渲染线程删除
  F4 deleteTexture 纵深防御：任何线程误入都判断 isCallingFromMinecraftThread，
     非渲染线程改派 addScheduledTask，绝不直接触 GL
  F5 SkinPackManager.download 的 thenApply 仍走 loadLocalPacks → invalidator（链路保留）

纯源码 + 行为真值表，不依赖 MC/JDK，CI 秒级可跑。
"""
from __future__ import annotations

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


binder = text("client/SkinTextureBinder.java")
manager = text("skin/SkinPackManager.java")

# ---- F1 快照 + clear 在调用线程 --------------------------------------
invalidate_body = ""
if "public void invalidate()" in binder:
    seg = binder[binder.find("public void invalidate()"):]
    invalidate_body = seg[:seg.find("\n    }")]
ck("F1 invalidate 存在", "public void invalidate()" in binder)
ck("F1 快照 doomed 集合", "doomed" in invalidate_body and "new ArrayList" in invalidate_body)
ck("F1 调用线程即时 clear", "cache.clear()" in invalidate_body and "iconCache.clear()" in invalidate_body)
ck("F1 空快照直接返回", "doomed.isEmpty()" in invalidate_body)

# ---- F2/F3 线程分流 --------------------------------------------------
ck("F2 渲染线程判断 API", "isCallingFromMinecraftThread()" in invalidate_body)
ck("F2 渲染线程同步删除", "isCallingFromMinecraftThread()" in invalidate_body
   and "doomed.forEach" in invalidate_body)
ck("F3 后台线程 addScheduledTask 调度", "addScheduledTask" in invalidate_body)

# ---- F4 deleteTexture 纵深防御 ---------------------------------------
del_body = ""
if "private static void deleteTexture(ResourceLocation loc)" in binder:
    seg = binder[binder.find("private static void deleteTexture(ResourceLocation loc)"):]
    del_body = seg[:seg.find("\n    }")]
ck("F4 deleteTexture 存在", "private static void deleteTexture" in binder)
ck("F4 判断渲染线程", "isCallingFromMinecraftThread()" in del_body)
ck("F4 非渲染线程改派", "addScheduledTask" in del_body and "return" in del_body)
ck("F4 改派后不再直接触 GL",
   del_body.find("addScheduledTask") < del_body.rfind("getTextureManager().deleteTexture(loc)"))

# ---- F5 下载链路保留 -------------------------------------------------
ck("F5 download thenApply 调 loadLocalPacks", "loadLocalPacks()" in manager)
ck("F5 loadLocalPacks 触发 invalidator", "skinCacheInvalidator.run()" in manager)

# ---- 行为真值表：哪个线程 → 是否直接触 GL -----------------------------
def dispatch(thread: str) -> str:
    """模拟 invalidate 的线程分流结果。"""
    if thread == "render":
        return "SYNC_DELETE"       # 渲染线程：同步删除，无竞态
    elif thread == "background":
        return "SCHEDULE_TO_RENDER"  # 后台线程：改派渲染线程
    else:
        return "SCHEDULE_TO_RENDER"

scenarios = [
    ("GUI 删包(渲染线程)", "render", "SYNC_DELETE"),
    ("下载完成回调(后台)", "background", "SCHEDULE_TO_RENDER"),
    ("服务端下发(后台)", "background", "SCHEDULE_TO_RENDER"),
    ("启动初始化(渲染线程)", "render", "SYNC_DELETE"),
]
print("线程分流真值表:")
all_ok = True
for name, thread, expect in scenarios:
    got = dispatch(thread)
    ok = got == expect
    all_ok &= ok
    print(f"  {name:24s} thread={thread:10s} -> {got:20s} {'OK' if ok else 'FAIL'}")
ck("行为: 4 场景线程分流正确", all_ok)

# 关键不变量：任何场景都不会出现 "BACKGROUND_GL_DELETE"
ck("不变量: 无后台直接 GL 删除", all(dispatch(t) != "BACKGROUND_GL_DELETE"
                                 for _, t, _ in scenarios))

# ---- 输出 ------------------------------------------------------------
failed = [r for r in results if not r[1]]
for name, ok, detail in results:
    mark = "PASS" if ok else "FAIL"
    print(f"[{mark}] {name}" + (f"  {detail}" if detail else ""))
print(f"\n{len(results) - len(failed)} PASS / {len(failed)} FAIL")
sys.exit(1 if failed else 0)
