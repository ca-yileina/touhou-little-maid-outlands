#!/usr/bin/env python3
"""
从上游 26.1.2 的 advancement JSON 生成 1.12.2 格式的成就 JSON。

转换规则（NeoForge 26.1 → Forge 1.12.2）：
- 目录 data/touhou_little_maid/advancement/ → assets/touhou_little_maid/advancements/
- icon: {"id": "mod:item"} → {"item": "mod:item"}
- 所有 trigger 统一为 touhou_little_maid:maid_event + conditions.event
  （非 maid_event 的合成/击杀/拾取成就映射到独立 event 名，由 MaidAchievements 埋点）
- 去掉 1.12.2 不认识的字段：sends_telemetry_event、display.background
- requirements 保留（1.12.2 语法一致）
- rewards.experience 保留；rewards.loot（隐藏奖励）对应的成就跳过
- title/description 的 translate key 保留（lang 已移植）
"""
import json
import os
import glob
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = "/workspace/tlm-26.1.2-sources/extracted/data/touhou_little_maid/advancement"
DST = str(ROOT / "src/main/resources/assets/touhou_little_maid/advancements")

# 非 maid_event 成就 → 自定义 event 名（对应 MaidAchievements 常量）
NON_MAID_EVENT = {
    "base/craft_gohei": "craft_gohei",
    "base/craft_chair": "craft_chair",
    "base/kill_maid_fairy": "kill_maid_fairy",
    "maid_base/pickup_garage_kit": "pickup_garage_kit",
}

# 隐藏奖励成就（Patchouli 手册/开局魂符）——本项目不用原版 advancement 发奖励，跳过
SKIP = {"give_smart_slab", "grant_patchouli_book"}


def convert_event(rel, data):
    """返回该成就对应的 event 名。优先读 maid_event 的 conditions.event。"""
    if rel in NON_MAID_EVENT:
        return NON_MAID_EVENT[rel]
    for criterion in data.get("criteria", {}).values():
        cond = criterion.get("conditions", {})
        if "event" in cond:
            return cond["event"]
    # 兜底：文件名
    return os.path.basename(rel)


def convert(rel, data):
    event = convert_event(rel, data)
    out = {}
    # parent：保留上游的父子链，让 4 个分支各成一棵树（无 parent 者即为 root）
    parent = data.get("parent")
    if parent:
        out["parent"] = parent
    out["criteria"] = {
        "maid_event": {
            "trigger": "touhou_little_maid:maid_event",
            "conditions": {"event": event},
        }
    }
    # display
    disp = data.get("display", {})
    if disp:
        new_disp = {}
        if "title" in disp:
            new_disp["title"] = disp["title"]
        if "description" in disp:
            new_disp["description"] = disp["description"]
        icon = disp.get("icon", {})
        item_id = icon.get("id") or icon.get("item")
        if item_id:
            new_disp["icon"] = {"item": item_id}
        if "frame" in disp:
            new_disp["frame"] = disp["frame"]
        if new_disp:
            out["display"] = new_disp
    # requirements：统一成单条件 maid_event
    out["requirements"] = [["maid_event"]]
    # rewards：只保留 experience
    rewards = data.get("rewards", {})
    if "experience" in rewards:
        out["rewards"] = {"experience": rewards["experience"]}
    return out


def main():
    os.makedirs(DST, exist_ok=True)
    count = 0
    for f in sorted(glob.glob(SRC + "/**/*.json", recursive=True)):
        if "/recipes/" in f:
            continue
        rel = os.path.relpath(f, SRC).replace(".json", "")
        if rel in SKIP:
            continue
        data = json.load(open(f, encoding="utf-8"))
        out = convert(rel, data)
        dest = os.path.join(DST, rel + ".json")
        os.makedirs(os.path.dirname(dest), exist_ok=True)
        with open(dest, "w", encoding="utf-8") as fp:
            json.dump(out, fp, ensure_ascii=False, indent=2)
            fp.write("\n")
        count += 1
        print(f"  {rel:45} event={out['criteria']['maid_event']['conditions']['event']}")
    print(f"\n生成 {count} 个成就 JSON → {DST}")


if __name__ == "__main__":
    main()
