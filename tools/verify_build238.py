#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build238 大规模排查修复门禁 —— 锁定 4 项真问题修复契约。

本轮从 4 个维度（线程安全/崩溃边界/上游一致性/资源泄漏）大规模排查，
从用户"下载模型后崩溃"导出日志出发，找出并修复：
  F1 SkinPackDownloader.get(): 非2xx/超限路径响应流未 close → fd 泄漏（移植回归）
  F2 SkinPackInfo.formattedSize(): UNITS 数组越界 → 下载页每帧崩
  F3 GeoRenderFairy.BROKEN: entityId 键 + 无界增长 → 误判 + 内存泄漏
  F4 SkinPackCatalog.updateFrom clear 空窗 + refreshInfo CRC 时序 → 状态错乱

纯源码契约，不依赖 MC/JDK，CI 秒级可跑。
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


downloader = text("skin/SkinPackDownloader.java")
info = text("skin/SkinPackInfo.java")
fairy = text("client/GeoRenderFairy.java")
catalog = text("skin/SkinPackCatalog.java")
manager = text("skin/SkinPackManager.java")

# ---- F1 响应流全路径关闭 ---------------------------------------------
get_body = ""
seg = downloader[downloader.find("private byte[] get(URI uri, int maxSize, java.util.function.BiConsumer"):]
get_body = seg[:seg.find("\n    }")]
ck("F1 get 用 try-with-resources 包裹 resp.body", "try (InputStream in = resp.body())" in get_body)
# 关键：状态码/Content-Length 检查必须在 try 内部（resp.body 已被 try 接管）
pos_try = get_body.find("try (InputStream in = resp.body())")
pos_code = get_body.find("code / 100 != 2")
pos_declared = get_body.find("declared > maxSize")
ck("F1 状态码检查在 try 内（关闭前）", pos_try >= 0 and pos_code > pos_try)
ck("F1 超限检查在 try 内（关闭前）", pos_declared > pos_try)
ck("F1 保留流式上限检查", "total > maxSize" in get_body)

# ---- F2 formattedSize 钳制 --------------------------------------------
fmt_body = ""
seg = info[info.find("public String formattedSize()"):]
fmt_body = seg[:seg.find("\n    }")]
ck("F2 formattedSize 存在", "public String formattedSize()" in info)
ck("F2 digitGroups 上钳到 UNITS.length-1", "UNITS.length - 1" in fmt_body)
ck("F2 digitGroups 下钳到 0", "Math.max(0" in fmt_body)

# ---- F3 Fairy BROKEN 用 UUID + 上限 ----------------------------------
ck("F3 BROKEN 键改为 UUID", "Set<UUID> BROKEN" in fairy)
ck("F3 用 getUniqueID", "getUniqueID()" in fairy)
ck("F3 设上限常量", "BROKEN_LIMIT" in fairy)
ck("F3 超限清空", "BROKEN.size() >= BROKEN_LIMIT" in fairy and "BROKEN.clear()" in fairy)
ck("F3 不再用 entityId 作键", "BROKEN.contains(fairy.getEntityId())" not in fairy)

# ---- F4 catalog 无空窗 + CRC 纠正 ------------------------------------
upd_body = ""
seg = catalog[catalog.find("public void updateFrom"):]
upd_body = seg[:seg.find("\n    }")]
# 去掉行注释再判断，避免注释里提到 clear 造成误报
upd_code = "\n".join(line.split("//")[0] for line in upd_body.splitlines())
ck("F4 updateFrom 去掉 clear 空窗", "statuses.clear()" not in upd_code)
ck("F4 逐条覆盖 fresh 状态", "fresh.statuses.forEach(statuses::put)" in upd_body)
ck("F4 恢复 DOWNLOADING 状态", "downloading.forEach(statuses::put)" in upd_body)
ck("F4 清孤儿 key", "removeIf" in upd_body)
# refreshInfo 二次 CRC 纠正
ck("F4 refreshInfo 二次 CRC 纠正", manager.count("applyLocalCrc32") >= 2)

# ---- 输出 ------------------------------------------------------------
failed = [r for r in results if not r[1]]
for name, ok, detail in results:
    mark = "PASS" if ok else "FAIL"
    print(f"[{mark}] {name}" + (f"  {detail}" if detail else ""))
print(f"\n{len(results) - len(failed)} PASS / {len(failed)} FAIL")
sys.exit(1 if failed else 0)
