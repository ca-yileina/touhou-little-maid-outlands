#!/usr/bin/env python3
"""把 TouhouLittleMaid-26.1 的玩法源码拉成本地参考副本。

背景：26.1 仓库约 110 MB（绝大部分是模型/贴图/音频资源），
github.com 直连在本环境不通，raw.githubusercontent.com 也不通，
但 cdn.jsdelivr.net 的 GitHub 镜像可用且不受 REST API 限流。

用法：
    python3 tools/fetch_261_reference.py [输出目录]

输入是 git-trees API 的 recursive JSON（含每个 blob 的 path/size），
输出保留原始目录结构，只取 src/main/java 下的 .java 文件。
"""
from __future__ import annotations

import json
import sys
import time
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path

import requests

TREE_JSON = Path("/tmp/tlm261_tree.json")
BASE_URL = ("https://cdn.jsdelivr.net/gh/TouhouLittleMaid/"
            "TouhouLittleMaid-26.1@master/")
PREFIX = "src/main/java/"
WORKERS = 16
RETRIES = 3


def fetch(rel_path: str, out_dir: Path) -> tuple[str, bool, str]:
    dst = out_dir / rel_path
    if dst.exists() and dst.stat().st_size > 0:
        return rel_path, True, "cached"
    url = BASE_URL + rel_path
    last = ""
    for attempt in range(RETRIES):
        try:
            r = requests.get(url, timeout=25)
            if r.status_code == 200 and r.content:
                dst.parent.mkdir(parents=True, exist_ok=True)
                dst.write_bytes(r.content)
                return rel_path, True, f"{len(r.content)}B"
            last = f"HTTP {r.status_code}"
        except Exception as e:  # 网络抖动，重试
            last = type(e).__name__
        time.sleep(0.6 * (attempt + 1))
    return rel_path, False, last


def main() -> int:
    out_dir = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(
        "/workspace/tlm-26.1-reference")
    out_dir.mkdir(parents=True, exist_ok=True)
    tree = json.loads(TREE_JSON.read_text())["tree"]
    paths = [x["path"] for x in tree
             if x.get("type") == "blob"
             and x["path"].startswith(PREFIX)
             and x["path"].endswith(".java")]
    print(f"待拉取 Java 文件: {len(paths)}", flush=True)
    ok = fail = 0
    failures: list[str] = []
    t0 = time.time()
    with ThreadPoolExecutor(max_workers=WORKERS) as pool:
        futs = {pool.submit(fetch, p, out_dir): p for p in paths}
        for i, fut in enumerate(as_completed(futs), 1):
            _, good, msg = fut.result()
            if good:
                ok += 1
            else:
                fail += 1
                failures.append(f"{futs[fut]} -> {msg}")
            if i % 200 == 0:
                print(f"  进度 {i}/{len(paths)} ok={ok} fail={fail} "
                      f"{time.time() - t0:.0f}s", flush=True)
    print(f"完成: ok={ok} fail={fail} 用时 {time.time() - t0:.0f}s", flush=True)
    if failures:
        (out_dir / "_fetch_failures.txt").write_text("\n".join(failures))
        for line in failures[:20]:
            print("  FAIL", line, flush=True)
    (out_dir / "_source_manifest.json").write_text(json.dumps({
        "repository": "TouhouLittleMaid/TouhouLittleMaid-26.1",
        "channel": "cdn.jsdelivr.net",
        "java_files_expected": len(paths),
        "java_files_ok": ok,
        "generated_by": "tools/fetch_261_reference.py",
    }, indent=2))
    return 1 if fail else 0


if __name__ == "__main__":
    raise SystemExit(main())
