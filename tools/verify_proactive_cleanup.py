#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""防回归门禁：本轮主动排查修复（实体名 lang、配方去重、失效脚本路径）。"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
LANG = ROOT / "src/main/resources/assets/touhou_little_maid/lang"
RECIPES = LANG.parent / "recipes"
JAVA_TASK = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/task/MaidTaskExecutors.java"
GUI = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/GuiMaidMain.java"

passed = failed = 0


def check(cond, name):
    global passed, failed
    if cond:
        passed += 1; print("PASS " + name)
    else:
        failed += 1; print("FAIL " + name)


def main():
    # 1) 8 个实体都有 entity.<id>.name（1.12.2 Entity.getName 查找格式）
    ids = ("maid", "broom", "chair", "danmaku", "fairy", "power_point", "sit", "throw_power_point")
    for code in ("zh_cn", "en_us"):
        text = (LANG / f"{code}.lang").read_text(encoding="utf-8")
        for eid in ids:
            check(f"entity.touhou_little_maid.{eid}.name=" in text,
                  f"{code} 实体名键 {eid}.name")

    # 2) 3 个重复配方 JSON 已移除，Java 仍注册
    for rid in ("entity_id_copy", "hakurei_gohei", "sanae_gohei"):
        check(not (RECIPES / f"{rid}.json").exists(), f"{rid} 重复 JSON 已移除")
    workbench = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/crafting/WorkbenchRecipes.java").read_text(encoding="utf-8")
    for rid in ("entity_id_copy", "hakurei_gohei", "sanae_gohei"):
        check(f'"{rid}"' in workbench, f"Java 仍注册 {rid} 配方")
    # 仅 JSON 注册的 3 个配方必须保留
    for rid in ("picnic_basket", "shrine", "snack_cabinet"):
        check((RECIPES / f"{rid}.json").exists(), f"{rid} 仅 JSON 配方保留")

    # 3) honey 任务在 GUI 标灰（以执行器为准），不会选中后站着不动
    gui = GUI.read_text(encoding="utf-8")
    check("MaidTaskExecutors.has(spec.uid())" in gui, "任务可用性以执行器为准")
    check("未移植" in gui and "不可切换" in gui, "未移植任务有明确提示")

    # 4) 生成脚本无失效硬编码路径
    for f in (ROOT / "tools").glob("gen_*.py"):
        t = f.read_text(encoding="utf-8", errors="replace")
        # 忽略注释/文档字符串里的历史描述，只看实际赋值
        real = "\n".join(l for l in t.splitlines()
                         if "=" in l and not l.strip().startswith("#")
                         and "/workspace/tlm-maid" in l)
        check(not real, f"{f.name} 无失效硬编码路径")

    print(f"\nRESULT: {passed} passed, {failed} failed")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
