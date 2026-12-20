#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""语言覆盖回归门禁。

``audit_lang_coverage.py`` 本来是手工审计脚本，不在 ``verify_*`` 发现范围内。
这里做一层薄封装，让 ``verify_all.py`` 与 CI 都能把它当作普通门禁执行：
键缺失 / 中英集合不一致 / 重复键 / 玩家提示硬编码中文，任一存在即失败。
"""
import subprocess
import sys
from pathlib import Path

AUDIT = Path(__file__).resolve().parent / "audit_lang_coverage.py"


def main() -> int:
    return subprocess.run([sys.executable, str(AUDIT), "--strict"]).returncode


if __name__ == "__main__":
    sys.exit(main())
