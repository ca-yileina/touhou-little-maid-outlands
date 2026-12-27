#!/usr/bin/env python3.11
"""
门禁：Mod 中文名称必须与上游官方译名"车万女仆"一致，不得出现孤立的
"东方小女仆"。

上游权威证据（sources.jar 内 assets/touhou_little_maid/lang/zh_cn.json）：
    "item_group.touhou_little_maid.main": "车万女仆丨主体"
    "item_group.touhou_little_maid.chair": "车万女仆丨坐垫"
    "item_group.touhou_little_maid.garage_kit": "车万女仆丨手办"
本地此前把创造栏标签 itemGroup.touhou_little_maid 写成"东方小女仆"，
与全项目其余 8 处"车万女仆"及上游不一致，属孤立译名。

注意："小女仆"（entity.touhou_little_maid.maid 生物名）与"小女仆 Peco"
（另一声音包角色名）是正确的角色称呼，不在禁止之列；只禁"东方小女仆"。

检查：源码/资源契约 + 名称一致性。
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
LANG = ROOT / "src/main/resources/assets/touhou_little_maid/lang/zh_cn.lang"
SOUND = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/sound/MaidSoundCatalog.java"

PASS = 0
FAIL = 0


def check(name, ok, hint=""):
    global PASS, FAIL
    if ok:
        PASS += 1
        print(f"  [PASS] {name}")
    else:
        FAIL += 1
        print(f"  [FAIL] {name} :: {hint}")


print("=== Mod 名称一致性 ===")
lang = LANG.read_text(encoding="utf-8")
sound = SOUND.read_text(encoding="utf-8")

# 扫描全部资源与源码中的"东方小女仆"
hits = []
for p in list((ROOT / "src/main/resources").rglob("*.lang")) + \
         list((ROOT / "src/main/resources").rglob("*.json")) + \
         list((ROOT / "src/main/java").rglob("*.java")):
    try:
        txt = p.read_text(encoding="utf-8")
    except UnicodeDecodeError:
        continue
    for i, line in enumerate(txt.splitlines(), 1):
        if "东方小女仆" in line:
            hits.append(f"{p.relative_to(ROOT)}:{i}: {line.strip()[:80]}")

check("A1 全项目无孤立译名'东方小女仆'", not hits,
      "残留: " + " | ".join(hits[:5]))

check("A2 创造栏主标签统一为'车万女仆'",
      any(l.strip().startswith("itemGroup.touhou_little_maid=")
          and "车万女仆" in l for l in lang.splitlines()),
      "itemGroup.touhou_little_maid 未指向车万女仆")

check("A3 创造栏扩展标签统一为'车万女仆'",
      any(l.strip().startswith("itemGroup.touhou_little_maid_extra=")
          and "车万女仆" in l for l in lang.splitlines()),
      "itemGroup.touhou_little_maid_extra 未指向车万女仆")

check("A4 上游对齐的三个 item_group 名仍在（车万女仆丨主体/坐垫/手办）",
      all(any("车万女仆" in l for l in lang.splitlines() if l.strip().startswith(k))
          for k in ("item_group.touhou_little_maid.main=",
                    "item_group.touhou_little_maid.chair=",
                    "item_group.touhou_little_maid.garage_kit=")),
      "上游对齐的 item_group 名缺失")

# '小女仆'作为生物名/角色名应当保留（防止过度替换）
check("A5 保留生物名'小女仆'（entity.maid）",
      any(l.strip().startswith("entity.touhou_little_maid.maid=")
          and "小女仆" in l for l in lang.splitlines()),
      "生物名被误改")

# 方块显示名：1.12.2 的 tile.X.name 是 ItemBlock 手持/物品栏名，玩家实际看到的就是它。
# 上游权威（sources.jar assets/.../lang/zh_cn.json 的 block.* 值）：
#   garage_kit=手办 / keyboard=电子琴 / shrine=神龛
# 本地此前 tile.* 写成"手办展示台/键盘/地灵龛（神龛）"，与 block.* 及上游不一致，
# 同一方块在两个界面显示不同名。现在统一为上游权威值。
print("=== 方块显示名与上游对齐 ===")
AUTHORITATIVE = {
    "tile.touhou_little_maid.garage_kit.name=": "手办",
    "tile.touhou_little_maid.keyboard.name=": "电子琴",
    "tile.touhou_little_maid.shrine.name=": "神龛",
}
for key, expected in AUTHORITATIVE.items():
    line = next((l for l in lang.splitlines() if l.strip().startswith(key)), None)
    check(f"B 显示名 {key.rstrip('=').split('.')[-2]} = {expected}",
          line is not None and line.split('=', 1)[1].strip() == expected,
          f"实际: {line.strip() if line else '缺失'}")

# 通用一致性：任何 block.X 与 tile.X.name 都是同一方块的名，值应相同（排除 tip 等后缀）
print("=== block.X 与 tile.X.name 一致性 ===")
kv = {}
for l in lang.splitlines():
    l = l.strip()
    if '=' in l and not l.startswith('#'):
        k, v = l.split('=', 1)
        kv[k] = v
inconsistent = []
for k, v in kv.items():
    if k.startswith('block.touhou_little_maid.') and '.tip' not in k and '.prefix' not in k:
        suffix = k[len('block.touhou_little_maid.'):]
        tk = f'tile.touhou_little_maid.{suffix}.name'
        if tk in kv and kv[tk] != v:
            inconsistent.append(f"{suffix}: block={v!r} tile={kv[tk]!r}")
check("C 无方块双键译名冲突", not inconsistent, " | ".join(inconsistent[:5]))

# r51：物品显示名完整性 —— 1.12.2 的 Item#getItemStackDisplayName 会先 I18n.translateToLocal(translationKey)
# 再拼 ".name"；若存在与 translationKey 同名的裸键（如 item.X=<文字>），第一次翻译就得到文字，
# 再拼 ".name" 便查不到而显示成 "女仆妖精刷怪蛋.name"。ItemBlock 走 Block#getLocalizedName，
# 使用 tile.<id>.name，与 item.* 键无关。
import re as _re
items_src = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/registry/MaidItems.java").read_text(encoding="utf-8")
m_ids = _re.search(r"REGISTERED_IDS\s*=\s*List\.of\((.*?)\);", items_src, _re.S)
ids = _re.findall(r'"([a-z_0-9]+)"', m_ids.group(1)) if m_ids else []
blocks_src = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/block/MaidBlocks.java").read_text(encoding="utf-8")
block_ids = set(_re.findall(r'"([a-z_0-9]+)"', blocks_src))
block_ids |= {f"{color}_maid_bed" for color in ("pink", "white", "black", "yellow", "blue", "green", "purple")}
bad_bare, bad_name = [], []
for rid in ids:
    if rid in block_ids:
        k = f"tile.touhou_little_maid.{rid}.name"
        if k not in kv or not kv[k].strip() or kv[k].endswith(".name"):
            bad_name.append(k + "=" + kv.get(k, "<missing>"))
        continue
    bare = f"item.touhou_little_maid.{rid}"
    k = bare + ".name"
    if bare in kv:
        bad_bare.append(bare + "=" + kv[bare])
    if k not in kv or not kv[k].strip() or kv[k].endswith(".name") or kv[k].startswith(("item.", "tile.")):
        bad_name.append(k + "=" + kv.get(k, "<missing>"))
check("D1 非方块物品不得存在裸 item.<id> 键（会拼出 xxx.name）", not bad_bare, " | ".join(bad_bare[:5]))
check("D2 全部注册物品的 .name 键存在且非原始键", not bad_name, " | ".join(bad_name[:5]))

print(f"\n========== 结果: {PASS} PASS / {FAIL} FAIL ==========")
raise SystemExit(1 if FAIL else 0)
