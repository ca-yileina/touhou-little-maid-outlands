#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r27 系统性修复：非 GeckoLib(原生 BEDROCK) 模型动画回落。
第三方包 animations 全不在 REGISTRY 时回落 DEFAULT_SCRIPTS，避免整块静止(看不见动画)。"""
from pathlib import Path
import re
ROOT = Path(__file__).resolve().parents[1]
BA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/BedrockAnimation.java"
src = BA.read_text(encoding="utf-8")
PASS = FAIL = 0
def check(n, c):
    global PASS, FAIL
    print(("  PASS  " if c else "  FAIL  ") + n)
    if c: PASS += 1
    else: FAIL += 1
check("存在 list != DEFAULT_SCRIPTS 的守卫", "list != DEFAULT_SCRIPTS" in src)
check("检测任一脚本命中 REGISTRY", "REGISTRY.get(k) != null" in src or "REGISTRY.containsKey" in src)
check("无命中时回落 DEFAULT_SCRIPTS", re.search(r"if\s*\(\s*!anyKnown\s*\)[\s\S]{0,240}?list\s*=\s*DEFAULT_SCRIPTS", src) is not None)
check("回落前有 warnOnce 诊断", re.search(r"!anyKnown[\s\S]{0,200}warnOnce", src) is not None)
print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
raise SystemExit(1 if FAIL else 0)
