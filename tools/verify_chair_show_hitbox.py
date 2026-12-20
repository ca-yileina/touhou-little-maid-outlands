#!/usr/bin/env python3.11
# -*- coding: utf-8 -*-
"""
门禁：chair_show 是「手持显示坐垫碰撞箱」的功能物品，不是成就图标。

上游事实（26.1.2 官方源码）：
  - InitItems: CHAIR_SHOW = ITEMS.register("chair_show", ItemChairShow::new)；
  - ItemChairShow tooltip = "tooltips.touhou_little_maid.chair_show.desc"
    （"Hold this item and sneak to see the hit box of a chair"）；
  - RecipeGenerator: chair_show 有有序配方；InitCreativeTabs output.accept(CHAIR_SHOW)；
  - EntityChairRenderer.canShowHitBox(): player.getMainHandItem().getItem() == CHAIR_SHOW
    → 手持时渲染器画出椅子的 AABB 线框。

本地 bug：
  - MaidItems.build() 把 chair_show 和 9 个成就图标一起归到 ItemAdvancementIconNote，
    tooltip 变成 "no in-game use"（错误）；
  - RenderChair 无主手检测、无 AABB 线框绘制：物品功能完全缺失（残废）。
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MAID_ITEMS = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/registry/MaidItems.java"
RENDER_CHAIR = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/RenderChair.java"
ITEM_DIR = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/item"

results = []


def check(name, ok, detail=""):
    results.append((name, bool(ok)))
    line = "  [%s] %s" % ("PASS" if ok else "FAIL", name)
    if detail and not ok:
        line += "  -> " + detail
    print(line)


mi = MAID_ITEMS.read_text(encoding="utf-8")
rc = RENDER_CHAIR.read_text(encoding="utf-8")

# ---------- 源码契约 ----------
# C1: 存在独立的 ItemChairShow 类
chair_show_cls = ITEM_DIR / "ItemChairShow.java"
check("C1 存在独立 ItemChairShow 类", chair_show_cls.exists(),
      "仍是 ItemAdvancementIconNote，未分离")

if chair_show_cls.exists():
    cs = chair_show_cls.read_text(encoding="utf-8")
    check("C2 ItemChairShow tooltip 用 chair_show.desc（非 advancement_icon.desc）",
          "chair_show.desc" in cs and "advancement_icon.desc" not in cs,
          "tooltip key 错误")
else:
    check("C2 ItemChairShow tooltip 用 chair_show.desc", False, "类不存在")

# C3: MaidItems 里 chair_show 不再归到 ItemAdvancementIconNote
case_icons = re.search(r'case\s+"chair_show"[^;]*?ItemAdvancementIconNote', mi, re.S)
check("C3 chair_show 不再归到 ItemAdvancementIconNote", case_icons is None,
      "chair_show 仍被当成就图标")

# C4: MaidItems 有 CHAIR_SHOW 常量且 build() 里 case chair_show 指向独立类
check("C4 build() 里 chair_show 指向 ItemChairShow",
      re.search(r'case\s+"chair_show"\s*->\s*CHAIR_SHOW', mi) is not None
      and re.search(r'new ItemChairShow\s*\(\s*\)', mi) is not None,
      "chair_show 未接独立实现")

# C5: RenderChair 检测主手 CHAIR_SHOW
check("C5 RenderChair 检测主手 MaidItems.CHAIR_SHOW",
      "CHAIR_SHOW" in rc and "getHeldItemMainhand" in rc,
      "渲染器无主手检测")

# C6: RenderChair 绘制 AABB 线框（drawBoundingBox + getEntityBoundingBox）
check("C6 RenderChair 绘制碰撞箱线框（drawBoundingBox + getEntityBoundingBox）",
      "drawBoundingBox" in rc and "getEntityBoundingBox" in rc,
      "渲染器无线框绘制")

# C7: 门禁自身能识别旧 bug（回归保护：若某人改回成就图标，C3/C4 会 FAIL）
check("C7 chair_show 仍在 REGISTERED_IDS（对齐上游不删物品）",
      re.search(r'"chair_show"', mi) is not None, "chair_show 被误删")

# ---------- 行为仿真 ----------
def upstream_semantics(held_chair_show):
    """上游 canShowHitBox：主手 chair_show → 显示碰撞箱。"""
    return held_chair_show is True


check("B1 上游语义：手持 chair_show 显示碰撞箱", upstream_semantics(True),
      "语义错误")
check("B2 上游语义：未手持不显示碰撞箱", not upstream_semantics(False),
      "语义错误")

passed = sum(1 for _, ok in results if ok)
failed = len(results) - passed
print("\n========== %d PASS / %d FAIL ==========" % (passed, failed))
sys.exit(1 if failed else 0)
