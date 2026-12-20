#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
按 `MaidItems.REGISTERED_IDS`（单一数据源）生成 1.12.2 的<b>本地化文件</b>，
并为上游缺失的 id 生成兜底模型。

职责边界
--------
* <b>模型 / 贴图</b>：交给 `sync_upstream_item_assets.py`，从 26.1.2 分发资源直接拷贝。
  本脚本**不再覆盖**已存在的模型 json，只在上游也找不到该 id 时补一个兜底。
* <b>本地化</b>：从上游 `lang/zh_cn.json` / `en_us.json` 抽取
  `item.touhou_little_maid.<id>`，转成 1.12.2 需要的
  `item.touhou_little_maid.<id>.name`。<b>不再手写名称表</b> ——
  手抄 56 条名字必然会和上游漂移（初版就是这么错的）。

上游 key 到 1.12.2 key 的转换
----------------------------
1.21 起物品名 key 去掉了 `.name` 后缀；1.12.2 仍要求 `.name`，
否则物品在游戏里显示为 `item.touhou_little_maid.xxx.name` 原始键。
"""
from __future__ import annotations

import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/registry/MaidItems.java"
RES = ROOT / "src/main/resources/assets/touhou_little_maid"

UPSTREAM_LANG = Path("/workspace/tlm-26.1.2-sources/extracted/assets/touhou_little_maid/lang")

# 上游没有对应条目时的人工兜底。
# 三种情况：
#  1. maid_charm 是本地自创物品，上游压根没有；
#  2. smart_slab_* 三个 id 在上游共用 `item.touhou_little_maid.smart_slab`（魂符），
#     游戏内靠组件区分状态，所以这里加后缀让玩家一眼看出石板处于哪一态；
#  3. 成就图标在 1.21 只有 advancement 名，没有 item 名（本来就是隐藏物品）。
EXTRA_NAMES = {
    "zh_cn": {
        "maid_charm": "女仆护符",
        "smart_slab_init": "魂符",
        "smart_slab_empty": "魂符（空）",
        "smart_slab_has_maid": "魂符（已收容）",
        "change_chair_model": "坐垫模型图标",
        "change_maid_model": "女仆模型图标",
        "maid_100_healthy": "百分百健康图标",
        "kill_100": "赤色杀人魔图标",
        "kill_slime_300": "史莱姆杀手图标",
        "all_netherite_equipment": "全套下界合金图标",
        "kill_wither": "凋灵杀手图标",
        "kill_dragon": "屠龙勇士图标",
        "tacz_gun_icon": "枪械图标",
    },
    "en_us": {
        "maid_charm": "Maid Charm",
        "smart_slab_init": "Smart Slab",
        "smart_slab_empty": "Smart Slab (Empty)",
        "smart_slab_has_maid": "Smart Slab (Occupied)",
        "change_chair_model": "Chair Model Icon",
        "change_maid_model": "Maid Model Icon",
        "maid_100_healthy": "100% Healthy Icon",
        "kill_100": "Kill 100 Icon",
        "kill_slime_300": "Slime Slayer Icon",
        "all_netherite_equipment": "Full Netherite Icon",
        "kill_wither": "Wither Slayer Icon",
        "kill_dragon": "Dragon Slayer Icon",
        "tacz_gun_icon": "Gun Icon",
    },
}

FALLBACK_TEXTURE = "entity_placeholder"


def registered_ids() -> list[str]:
    src = JAVA.read_text(encoding="utf-8")
    m = re.search(r"REGISTERED_IDS\s*=\s*List\.of\((.*?)\);", src, re.S)
    if not m:
        raise SystemExit("MaidItems.java 里找不到 REGISTERED_IDS")
    ids = re.findall(r'"([a-z0-9_]+)"', m.group(1))
    if not ids:
        raise SystemExit("REGISTERED_IDS 解析为空")
    return ids


def upstream_names(lang_code: str) -> dict[str, str]:
    """读出上游该语言里的物品名与方块名（BlockItem 的名字走 block.*）。"""
    path = UPSTREAM_LANG / f"{lang_code}.json"
    if not path.exists():
        return {}
    data = json.loads(path.read_text(encoding="utf-8"))
    out: dict[str, str] = {}
    for prefix in ("item.touhou_little_maid.", "block.touhou_little_maid."):
        for key, value in data.items():
            if not key.startswith(prefix):
                continue
            item_id = key[len(prefix):]
            # 排除 chair.prefix / xxx.tip 这类子键
            if "." in item_id:
                continue
            # item.* 优先于 block.*（同一个 id 两个都有时，物品名更准确）
            if prefix.startswith("item") or item_id not in out:
                out[item_id] = value
    return out


def ensure_fallback_models(ids: list[str]) -> list[str]:
    """上游与本脚本都没模型时才补；已存在的文件一律不动。"""
    out_dir = RES / "models/item"
    out_dir.mkdir(parents=True, exist_ok=True)
    created = []
    for item_id in ids:
        path = out_dir / f"{item_id}.json"
        if path.exists():
            continue
        path.write_text(json.dumps({
            "parent": "item/generated",
            "textures": {"layer0": f"touhou_little_maid:item/{FALLBACK_TEXTURE}"},
        }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        created.append(item_id)
    return created


def upsert_lang(fname: str, names: dict[str, str], ids: list[str]) -> tuple[int, list[str]]:
    """
    写入/更新物品名，<b>以 Item 的真实 translationKey 为准</b>。

    1.12.2 的显示名 = `translationKey + ".name"`，而 `MaidItems.configure()`
    设的是 `item.touhou_little_maid.<id>`，所以这里必须写
    `item.touhou_little_maid.<id>.name`。早期版本写对了键却设错了 translationKey，
    游戏内全部显示原始键 —— 这条注释就是防止再犯。

    已存在的同名键会被<b>上游译名覆盖</b>（手写名与上游不一致时以上游为准），
    其余键原样保留、顺序不变。
    """
    path = RES / "lang" / fname
    path.parent.mkdir(parents=True, exist_ok=True)
    lines = path.read_text(encoding="utf-8").splitlines() if path.exists() else []

    index: dict[str, int] = {}
    for i, ln in enumerate(lines):
        if "=" in ln:
            index[ln.split("=", 1)[0]] = i

    updated, added, missing = 0, 0, []
    for item_id in ids:
        key = f"item.touhou_little_maid.{item_id}.name"
        name = names.get(item_id)
        if name is None:
            missing.append(item_id)
            continue
        line = f"{key}={name}"
        if key in index:
            if lines[index[key]] != line:
                lines[index[key]] = line
                updated += 1
        else:
            index[key] = len(lines)
            lines.append(line)
            added += 1

    path.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"  {fname}: 新增 {added} 行，更新 {updated} 行，上游无译名 {len(missing)} 个"
          + (f"（{', '.join(missing)}）" if missing else ""))


def main() -> int:
    ids = registered_ids()

    created = ensure_fallback_models(ids)
    print(f"注册清单 {len(ids)} 项")
    print(f"兜底模型：新建 {len(created)} 个" + (f"（{', '.join(created)}）" if created else ""))

    for code, fname in (("zh_cn", "zh_cn.lang"), ("en_us", "en_us.lang")):
        names = upstream_names(code)
        names.update(EXTRA_NAMES.get(code, {}))
        upsert_lang(fname, names, ids)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
