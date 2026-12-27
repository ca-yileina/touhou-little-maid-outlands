#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r52 门禁：祭坛破坏粒子委托原方块、创造栏单本手册、分区对齐上游。"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
RES = ROOT / "src/main/resources/assets/touhou_little_maid"
passed = failed = 0


def check(name, cond, why=""):
    global passed, failed
    if cond:
        passed += 1
        print(f"  [PASS] {name}")
    else:
        failed += 1
        print(f"  [FAIL] {name}" + (f"  —— {why}" if why else ""))


# == A. 祭坛破坏粒子 ==
print("[A] 祭坛破坏/挖掘粒子委托原方块")
ba = (PKG / "block/BlockMaidAltar.java").read_text(encoding="utf-8")
check("A1 addDestroyEffects 覆写并按原方块生成破坏粒子",
      "public boolean addDestroyEffects" in ba
      and "originalStateFor(world, pos)" in ba
      and "manager.addBlockDestroyEffects(pos, orig)" in ba)
check("A2 addHitEffects 覆写（挖掘中粒子也正确）",
      "public boolean addHitEffects" in ba
      and "orig.getBlock().addHitEffects" in ba)
check("A3 originalStateFor 走 findByStructurePos + originalStateAt",
      "MaidAltarBuilder.findByStructurePos" in ba and "originalStateAt" in ba)

# == B. 创造栏只有一本手册 ==
print("\n[B] 手册去重（Patchouli 不再自动往杂项塞第二本）")
book = json.loads((RES / "patchouli_books/memorizable_gensokyo/book.json").read_text(encoding="utf-8"))
check("B1 book.json 设 dont_generate_book=true",
      book.get("dont_generate_book") is True,
      f"got {book.get('dont_generate_book')!r}")
check("B2 creative_tab 仍指本模组主页签（唯一入口在创造栏）",
      book.get("creative_tab") == "touhou_little_maid",
      f"got {book.get('creative_tab')!r}")
tab = (PKG / "registry/MaidsCreativeTab.java").read_text(encoding="utf-8")
check("B3 主栏仅在装有 Patchouli 时手动加一本 GuideBookGift",
      "Loader.isModLoaded(\"patchouli\")" in tab
      and tab.count("GuideBookGift.createGuideBook()") == 1)

# == C. 分区对齐上游 ==
print("\n[C] 创造页签分区（45 格上限 / 上游对齐）")
items = (PKG / "registry/MaidItems.java").read_text(encoding="utf-8")
check("C1 新增坐垫页签 MaidsCreativeTabChair",
      (PKG / "registry/MaidsCreativeTabChair.java").is_file()
      and "MaidsCreativeTabChair.INSTANCE" in items)
check("C2 chair 走坐垫页签，entity_id_copy/owner_conversion_tool 走扩展页签",
      '"chair".equals(id)' in items
      and "entity_id_copy" in items and "owner_conversion_tool" in items)
check("C3 扩展页签承接溢出坐垫变体",
      "CHAIR_PAGE_CAPACITY" in items or "CHAIR_PAGE_CAPACITY"
      in (PKG / "registry/MaidsCreativeTabExtra.java").read_text(encoding="utf-8"))
cap = (PKG / "item/ItemPlaceable.java").read_text(encoding="utf-8")
check("C4 ItemPlaceable 坐垫页签限 45 变体（CHAIR_PAGE_CAPACITY）",
      "CHAIR_PAGE_CAPACITY = 45" in cap
      and "Math.min(CHAIR_PAGE_CAPACITY, all.length)" in cap)

# == D. 页签名对齐上游 ==
print("\n[D] 页签显示名对齐上游（主体 / 坐垫 / 手办）")
zh = (RES / "lang/zh_cn.lang").read_text(encoding="utf-8")
en = (RES / "lang/en_us.lang").read_text(encoding="utf-8")
check("D1 zh 主栏 = 车万女仆丨主体",
      any(l.startswith("itemGroup.touhou_little_maid=")
          and l.endswith("车万女仆丨主体") for l in zh.splitlines()))
check("D2 zh 新增 itemGroup.touhou_little_maid_chair=车万女仆丨坐垫",
      any(l.startswith("itemGroup.touhou_little_maid_chair=")
          and "车万女仆" in l for l in zh.splitlines()))
check("D3 en 主栏 = Touhou Little Maid: Main",
      any(l.startswith("itemGroup.touhou_little_maid=")
          and "Touhou Little Maid: Main" in l for l in en.splitlines()))
check("D4 en 新增 Chair 页签名",
      any(l.startswith("itemGroup.touhou_little_maid_chair=")
          and "Chair" in l for l in en.splitlines()))

# == E. 主栏物品数（去重 + 拆出 chair/tail 后）<= 45 ==
print("\n[E] 主栏 ≤ 45 格（含手册 + 4 附魔书）")
cfg = set(re.findall(r'configure\([^\n]*?"([a-z0-9_]+)"\)', items))
adv = set(re.findall(r'"([a-z0-9_]+)"',
          items[items.index("ADVANCEMENT_ICON_IDS"):items.index("ADVANCEMENT_ICON_IDS") + 700]))
main = {i for i in cfg
        if not (i.endswith("_bauble") or i in ("ultramarine_orb_elixir", "nimble_fabric",
              "entity_id_copy", "owner_conversion_tool", "chair"))
        and i not in adv and i != "smart_slab_has_maid"}
total = len(main) + 4 + 1  # +4 附魔书 +1 手册
check("E1 主栏物品 + 附魔书 + 手册 ≤ 45", total <= 45,
      f"total={total} (items={len(main)})")

print(f"\n结果: {passed} PASS / {failed} FAIL")
sys.exit(1 if failed else 0)
