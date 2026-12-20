#!/usr/bin/env python3.11
"""v31 静态一致性校验：语音包目录 vs sounds.json vs Java 常量。

用法：python3.11 tools/verify_v31.py

为什么要这个脚本：26.1 的语音包列表是运行时从 tlm_custom_pack 扫描出来的，
而 1.12.2 的 sounds.json 是静态表。MaidSoundCatalog 把「哪个包有哪些事件」
以常量形式落地后，改资源忘了改表就会出现「GUI 里能点、点了没声音」。
本脚本把三处事实对齐，作为 gradle build 之外的轻量数据校验。
"""
from __future__ import annotations

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CATALOG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/sound/MaidSoundCatalog.java"
SOUNDS = ROOT / "src/main/resources/assets/touhou_little_maid/sounds.json"
MAID_SOUNDS = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/sound/MaidSounds.java"
NETWORK = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/network/MaidSkinNetwork.java"

passed = 0
failed = 0


def check(ok: bool, name: str, detail: str = "") -> None:
    global passed, failed
    if ok:
        passed += 1
        print(f"  PASS  {name}")
    else:
        failed += 1
        print(f"  FAIL  {name}" + (f"  -> {detail}" if detail else ""))


def java_consts(text: str) -> dict[str, str]:
    # DEFAULT_PACK 等非事件常量也是 String，这里只取 maid.* 事件键
    return {k: v for k, v in re.findall(
        r'public static final String (\w+) = "([^"]+)";', text)
        if v.startswith("maid.")}


def names_in(body: str) -> list[str]:
    return re.findall(r"\b(MODE_\w+|AI_\w+|ENV_\w+)\b", body)


def main() -> int:
    if not CATALOG.is_file() or not SOUNDS.is_file():
        print("缺少 MaidSoundCatalog.java 或 sounds.json")
        return 2

    src = CATALOG.read_text(encoding="utf-8")
    consts = java_consts(src)
    sounds = json.loads(SOUNDS.read_text(encoding="utf-8"))

    print("== 1. 事件键常量 ==")
    check(len(consts) == 30, f"catalog 定义 30 个事件键 (实际 {len(consts)})")
    check(len(set(consts.values())) == len(consts), "事件键值互不重复")
    check(all(v.startswith("maid.") for v in consts.values()), "全部事件键以 maid. 开头")

    print("== 2. ALL_EVENTS 与 sounds.json 静音占位 ==")
    all_body = src.split("ALL_EVENTS = List.of(")[1].split(");")[0]
    all_events = [consts[n] for n in names_in(all_body)]
    check(len(all_events) == 30, f"ALL_EVENTS 共 30 项 (实际 {len(all_events)})")
    missing_placeholder = [k for k in all_events if k not in sounds]
    check(not missing_placeholder, "30 个基础键在 sounds.json 里都有静音占位",
          f"缺失 {missing_placeholder}")

    print("== 3. COVERAGE 与 sounds.json 逐包对齐 ==")
    cov_body = src.split("COVERAGE = Map.of(")[1].split(");")[0]
    coverage: dict[str, list[str]] = {}
    for pack, body in re.findall(r'"([a-z0-9_.-]+)",\s*List\.of\((.*?)\)', cov_body, re.S):
        coverage[pack] = [consts[n] for n in names_in(body)]

    pack_list = re.findall(r'"([a-z0-9_.-]+)"', src.split("PACKS = List.of(")[1].split(");")[0])
    check(set(pack_list) == set(coverage), "PACKS 与 COVERAGE 的包集合一致",
          f"PACKS={pack_list} COVERAGE={list(coverage)}")

    for pack, keys in coverage.items():
        actual = {k[: -(len(pack) + 1)] for k in sounds if k.endswith("." + pack)}
        declared = set(keys)
        check(actual == declared,
              f"{pack}: 目录声明 {len(declared)} 项 == sounds.json 实际 {len(actual)} 项",
              f"多声明={sorted(declared - actual)} 漏声明={sorted(actual - declared)}")
        check(len(keys) == len(set(keys)), f"{pack}: 目录内事件不重复")
        unknown = [k for k in keys if k not in sounds]
        check(not unknown, f"{pack}: 每个事件都有 <事件>.<包> 组合键", f"异常 {unknown}")

    print("== 4. SAMPLE_EVENTS 序号稳定 ==")
    sample_body = src.split("SAMPLE_EVENTS = List.of(")[1].split(");")[0]
    sample = [consts[n] for n in names_in(sample_body)]
    check(len(sample) == 15, f"试听表仍为 15 项 (实际 {len(sample)})，/tlm sound play 序号不变")
    check(all(k in sounds for k in sample), "试听表每项都在 sounds.json 里")

    print("== 5. MaidSounds 已委托目录，无重复硬编码 ==")
    ms = MAID_SOUNDS.read_text(encoding="utf-8")
    hardcoded = re.findall(r'public static final String \w+ = "(maid\.[^"]+)";', ms)
    check(not hardcoded, "MaidSounds 不再硬编码事件键", f"残留 {hardcoded}")
    check(ms.count("MaidSoundCatalog.") >= 30, "MaidSounds 的常量全部引用 catalog")

    print("== 6. 网络包 id 无冲突 ==")
    net = NETWORK.read_text(encoding="utf-8")
    ids = [int(x) for x in re.findall(r"\.class,\s*(\d+),\s*Side\.", net)]
    check(len(ids) == len(set(ids)), f"已注册 {len(ids)} 个包，id 无重复", f"ids={ids}")

    print(f"\n结果：{passed} 项通过，{failed} 项失败")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
