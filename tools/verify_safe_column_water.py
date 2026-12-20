#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r29 修复：safeColumn 遇水不再短路 return true，水/岩浆/空气一律"穿过继续下找"。
审计发现 r22"直走风险检查"漏判水下的岩浆块 —— 女仆踩在水膜上的岩浆会一路踩过去。"""
from pathlib import Path
import re
ROOT = Path(__file__).resolve().parents[1]
MM = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/ai/MaidMovement.java").read_text(encoding="utf-8")
i = MM.find("private static boolean safeColumn")
body = MM[i:i+2200] if i >= 0 else ""
PASS = FAIL = 0
def check(n, c):
    global PASS, FAIL
    print(("  PASS  " if c else "  FAIL  ") + n)
    if c: PASS += 1
    else: FAIL += 1
check("方法存在", i >= 0)
# 关键：不再有"脚下第一步是水直接 return true"的短路（旧代码特征）
check("无『step 是水就 return true』的短路",
      re.search(r"getBlockState\(step\)\.getMaterial\(\)\s*==\s*Material\.WATER\)\s*return\s+true", body) is None)
# 深度循环里 WATER/LAVA/AIR 是 continue（穿过），不再归入 return true 分支
check("循环内 WATER/LAVA/AIR 走 continue（穿过）",
      re.search(r"if\s*\(\s*m\s*==\s*Material\.WATER\s*\|\|\s*m\s*==\s*Material\.LAVA\s*\|\|\s*m\s*==\s*Material\.AIR\s*\)\s*continue", body) is not None)
# 只有 isSideSolid / isSolid 才判安全
check("solid 判据仅 sideSolid 或 isSolid",
      re.search(r"isSideSolid[\s\S]{0,80}?return\s+true", body) is not None
      and re.search(r"m\.isSolid\(\)\s*\)\s*return\s+true", body) is not None)
# 危险优先返回 false
check("isHazard 优先返回 false",
      re.search(r"if\s*\(isHazard\(floor\)\)\s*return\s+false", body) is not None)
# 深度扩到 8（原 4）
check("depth 循环上限 >= 8",
      re.search(r"depth\s*<=\s*(8|1[0-9])", body) is not None)
# 入口保留 body/上身格危险检查
check("入口保留 isHazardAt(step)/step.up() 检查",
      "isHazardAt(world, step)" in body and "isHazardAt(world, step.up())" in body)
print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
raise SystemExit(1 if FAIL else 0)
