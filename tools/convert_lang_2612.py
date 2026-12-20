#!/usr/bin/env python3
"""把 26.1.2 官方 lang/*.json 转成 1.12.2 的 .lang 格式，并合并工程自定义键。

差异处理：
  - 1.12.2 的 .lang 是 ``key=value`` 每行一条，不支持 JSON；
  - 值里的换行在 1.12.2 无法表示，统一压成空格；
  - ``%s`` / ``%d`` / ``§x`` 颜色码两边语义一致，原样保留；
  - 官方键优先，工程里额外的键（例如后端提示）保留。

用法：python3 tools/convert_lang_2612.py [源目录] [目标目录]
"""
from __future__ import annotations

import json
import sys
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]

DEFAULT_SRC = Path("/workspace/tlm-26.1.2-sources/extracted/assets/touhou_little_maid/lang")
DEFAULT_DST = ROOT / "src/main/resources/assets/touhou_little_maid/lang"


def load_existing(path: Path) -> dict[str, str]:
    out: dict[str, str] = {}
    if not path.exists():
        return out
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line or line.lstrip().startswith("#") or "=" not in line:
            continue
        key, _, value = line.partition("=")
        out[key.strip()] = value
    return out


def load_official(path: Path) -> dict[str, str]:
    data = json.loads(path.read_text(encoding="utf-8"))
    out: dict[str, str] = {}
    for key, value in data.items():
        if not isinstance(value, str):
            continue
        out[key] = value.replace("\r", " ").replace("\n", " ")
    return out


def main() -> int:
    src = Path(sys.argv[1]) if len(sys.argv) > 1 else DEFAULT_SRC
    dst = Path(sys.argv[2]) if len(sys.argv) > 2 else DEFAULT_DST
    dst.mkdir(parents=True, exist_ok=True)

    for lang in ("zh_cn", "en_us"):
        official_file = src / f"{lang}.json"
        if not official_file.exists():
            print(f"skip {lang}: {official_file} 不存在")
            continue
        target = dst / f"{lang}.lang"
        merged = load_existing(target)
        official = load_official(official_file)
        merged.update(official)

        lines = [
            f"# 由 26.1.2 官方 lang/{lang}.json 转换，并合并工程自定义键",
            f"# 官方键 {len(official)} 条，合并后 {len(merged)} 条",
        ]
        for key in sorted(merged):
            value = merged[key]
            if "\n" in value or "\r" in value:
                value = value.replace("\r", " ").replace("\n", " ")
            lines.append(f"{key}={value}")
        target.write_text("\n".join(lines) + "\n", encoding="utf-8")
        gui_count = sum(1 for k in merged if k.startswith("gui."))
        print(f"{lang}: 官方 {len(official)} 键，合并后 {len(merged)} 键，其中 gui.* {gui_count} 条")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
