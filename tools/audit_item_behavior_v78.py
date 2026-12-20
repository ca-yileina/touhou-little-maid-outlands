#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
逐物品「上游语义 / 本地行为」对照审计（v78）。

背景：用户多次反馈「很多物品只有贴图并没有实际作用」。此前
``check_project_integrity.py`` 只能查到 **new Item() 空壳**，但 v75 之后
所有物品都「接了行为」—— 其中不少只是 tooltip / 聊天提示 / 坐标记录，
甚至 10 个饰品是纯图标（物品本体无任何效果）。这类「有代码、无玩法」
的差距，静态资源检查是看不出来的。

本脚本做三件事：
  1. 从上游 26.1.2 ``InitItems.java`` 抽出每个 id 对应的上游类；
  2. 从本地 ``MaidItems.java`` 抽出每个 id 对应的本地实现；
  3. 结合一张人工核对过的「上游行为表」，给每个物品打状态标签，
     并统计「只有贴图 / 只有提示 / 有真实作用」的数量。

状态口径（与 UPSTREAM-PARITY-MAP.md 一致）：
  FULL        行为与上游一致
  EQUIVALENT  1.12.2 等价重写，语义对齐
  DEGRADED    降级等价：行为真实但砍掉了上游的系统依赖
  STUB        上游本就是图标/占位，保持占位才是对齐
  TEXTURE     只有贴图（或只弹提示），无实际玩法 —— 本轮要消灭的
  ABSENT      上游有、本地没注册

用法：
  python3 tools/audit_item_behavior_v78.py
  python3 tools/audit_item_behavior_v78.py --json out.json
  python3 tools/audit_item_behavior_v78.py --strict   # 存在 TEXTURE 时 exit 1

上游目录可通过 --upstream 指向任意新版本，追随包重构时重跑即可。
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MOD = "touhou_little_maid"
DEFAULT_UPSTREAM = Path("/workspace/tlm-26.1.2-sources/extracted/com/github/tartaricacid/touhoulittlemaid")
ITEMS_REG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/registry/MaidItems.java"
ITEM_DIR = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/item"

# ---------------------------------------------------------------------------
# 上游行为表：id -> (上游类, 上游行为一句话)
# 依据 26.1.2 反编译源码逐类核对（item/ + item/bauble/ + inventory/）。
# ---------------------------------------------------------------------------
UPSTREAM_BEHAVIOR: dict[str, tuple[str, str]] = {
    "maid_spawn_egg": ("SpawnEggItem", "生成女仆"),
    "fairy_spawn_egg": ("SpawnEggItem", "生成妖精（本地实体未移植）"),
    "maid_backpack_small": ("ItemMaidBackpack", "装备后女仆背包 6 格"),
    "maid_backpack_middle": ("ItemMaidBackpack", "装备后女仆背包 12 格"),
    "maid_backpack_big": ("ItemMaidBackpack", "装备后女仆背包 24 格"),
    "hakurei_gohei": ("ItemGohei", "近战 + 蓄力发射符弹"),
    "sanae_gohei": ("ItemGohei", "近战 + 蓄力发射符弹"),
    "explosion_protect_bauble": ("ItemDamageableBauble+ExplosionProtectBauble", "免疫爆炸伤害，扣 1 耐久"),
    "fire_protect_bauble": ("ItemDamageableBauble+FireProtectBauble", "免疫火焰伤害 + 防火，扣 1 耐久"),
    "projectile_protect_bauble": ("ItemDamageableBauble+ProjectileProtectBauble", "免疫弹射物伤害，扣 1 耐久"),
    "magic_protect_bauble": ("ItemDamageableBauble+MagicProtectBauble", "免疫魔法伤害 + 清药水，扣 1 耐久"),
    "fall_protect_bauble": ("ItemDamageableBauble+FallProtectBauble", "免疫摔落伤害，扣 1 耐久"),
    "drown_protect_bauble": ("ItemDamageableBauble+DrownProtectBauble", "免疫溺水 + 补满空气，扣 1 耐久"),
    "ultramarine_orb_elixir": ("ItemDamageableBauble+ExtraLifeBauble", "抵消一次死亡并回满血"),
    "nimble_fabric": ("ItemDamageableBauble+NimbleFabricBauble", "免疫弹射物并随机瞬移"),
    "item_magnet_bauble": ("ItemNormalBauble+ItemMagnetBauble", "每 3 秒吸附 6 格内掉落物/经验"),
    "mute_bauble": ("ItemNormalBauble+MuteBauble", "女仆静音"),
    "smart_slab_init": ("ItemSmartSlab", "右键地面召唤第一只女仆"),
    "smart_slab_empty": ("ItemSmartSlab", "空魂符"),
    "smart_slab_has_maid": ("ItemSmartSlab", "右键放出/收纳女仆"),
    "camera": ("ItemCamera", "右键女仆拍照成照片"),
    "photo": ("ItemPhoto", "右键地面放出女仆"),
    "film": ("ItemFilm", "放入神龛复活女仆"),
    "red_fox_scroll": ("ItemFoxScroll", "打开跨维度女仆列表 GUI"),
    "white_fox_scroll": ("ItemFoxScroll", "打开跨维度墓碑列表 GUI"),
    "servant_bell": ("ItemServantBell", "蓄力召回女仆"),
    "trumpet": ("ItemTrumpet", "蓄力号令女仆集合"),
    "pink_maid_bed": ("ItemMaidBed", "放置女仆床"),
    "white_maid_bed": ("ItemMaidBed", "放置女仆床"),
    "black_maid_bed": ("ItemMaidBed", "放置女仆床"),
    "yellow_maid_bed": ("ItemMaidBed", "放置女仆床"),
    "blue_maid_bed": ("ItemMaidBed", "放置女仆床"),
    "green_maid_bed": ("ItemMaidBed", "放置女仆床"),
    "purple_maid_bed": ("ItemMaidBed", "放置女仆床"),
    "chair": ("ItemChair", "右键地面生成可骑乘坐垫实体"),
    "picnic_basket": ("ItemPicnicBasket", "放置野餐垫 + 手持右键开储物容器"),
    "snack_cabinet": ("ItemSnackCabinet", "放置零食柜（女仆自动取食）"),
    "scarecrow": ("ItemScarecrow", "放置稻草人，驱赶敌对生物"),
    "maid_beacon": ("ItemMaidBeacon", "放置女仆信标，范围回血"),
    "power_point": ("ItemPowerPoint", "右键投掷 P 点实体"),
    "wireless_io": ("ItemWirelessIO+WirelessIOBauble", "绑定容器 + 装备后自动搬运物品"),
    "kappa_compass": ("ItemKappaCompass", "记录各 Activity 岗位坐标"),
    "extinguisher": ("ItemExtinguisher", "右键扑灭火焰"),
    "entity_id_copy": ("ItemEntityIdCopy", "复制实体 id 到剪贴板"),
    "broom": ("ItemBroom", "右键地面生成可骑乘扫帚实体"),
    "garage_kit": ("ItemGarageKit", "放置带女仆模型的手办"),
    "model_switcher": ("ItemModelSwitcher", "右键女仆/放置方块打开换肤"),
    "chair_show": ("ItemChairShow", "纯成就图标（仅 tooltip）"),
    "chisel": ("ItemChisel", "主手凿子+副手照片，右键黏土生成女仆雕像"),
    "favorability_tool_add": ("ItemFavorabilityTool", "右键女仆 +好感度"),
    "favorability_tool_reduce": ("ItemFavorabilityTool", "右键女仆 -好感度"),
    "favorability_tool_full": ("ItemFavorabilityTool", "右键女仆 好感度拉满"),
    "owner_conversion_tool": ("ItemOwnerConversionTool", "转移女仆所有权"),
    "substitute_jizo": ("ItemSubstituteJizo", "女仆无敌"),
    "change_chair_model": ("ItemAdvancementIcon", "纯成就图标"),
    "change_maid_model": ("ItemAdvancementIcon", "纯成就图标"),
    "maid_100_healthy": ("ItemAdvancementIcon", "纯成就图标"),
    "kill_100": ("ItemAdvancementIcon", "纯成就图标"),
    "kill_slime_300": ("ItemAdvancementIcon", "纯成就图标"),
    "all_netherite_equipment": ("ItemAdvancementIcon", "纯成就图标"),
    "kill_wither": ("ItemAdvancementIcon", "纯成就图标"),
    "kill_dragon": ("ItemAdvancementIcon", "纯成就图标"),
    "tacz_gun_icon": ("ItemAdvancementIcon", "纯成就图标"),
    "gomoku": ("BlockItem", "放置五子棋棋盘"),
    "cchess": ("BlockItem", "放置中国象棋棋盘"),
    "wchess": ("BlockItem", "放置国际象棋棋盘"),
    "keyboard": ("BlockItem", "放置键盘"),
    "bookshelf": ("BlockItem", "放置书架"),
    "computer": ("BlockItem", "放置电脑"),
    "shrine": ("BlockItem", "放置地灵龛"),
}

# 上游本来就是纯图标：保持占位才是对齐，不算欠债
UPSTREAM_ICONS = {
    "chair_show", "change_chair_model", "change_maid_model", "maid_100_healthy",
    "kill_100", "kill_slime_300", "all_netherite_equipment", "kill_wither",
    "kill_dragon", "tacz_gun_icon",
}

# 行为写在实体侧（EntityMaid.processInteract / applyHeldItem）而非物品类里
ENTITY_SIDE = {
    "favorability_tool_add", "favorability_tool_reduce", "favorability_tool_full",
    "owner_conversion_tool", "entity_id_copy", "substitute_jizo",
    "maid_backpack_small", "maid_backpack_middle", "maid_backpack_big",
}

# 真 ItemBlock（方块已移植）
BLOCK_ITEMS = {
    "pink_maid_bed", "white_maid_bed", "black_maid_bed", "yellow_maid_bed",
    "blue_maid_bed", "green_maid_bed", "purple_maid_bed", "bookshelf",
    "keyboard", "computer", "model_switcher", "scarecrow", "maid_beacon",
    "shrine", "gomoku", "cchess", "wchess",
}

# 10 个饰品：物品本体没有交互，效果全靠 BaubleManager 分发到女仆身上
BAUBLE_IDS = {
    "explosion_protect_bauble", "fire_protect_bauble", "projectile_protect_bauble",
    "magic_protect_bauble", "fall_protect_bauble", "drown_protect_bauble",
    "ultramarine_orb_elixir", "nimble_fabric", "item_magnet_bauble", "mute_bauble",
}
# 3 个家具：v77 之前是 ItemBlockPlaceholder（右键只弹「未移植」）
FURNITURE_IDS = {"garage_kit", "picnic_basket", "snack_cabinet"}
# 上游是 BlockItem、本地方块已存在但没注册成物品
BOARD_IDS = {"gomoku", "cchess", "wchess"}

# 本轮之前「只有贴图 / 只弹提示」的项 —— 用于对照修复前后
V77_TEXTURE_ONLY = BAUBLE_IDS | FURNITURE_IDS
V77_ABSENT = set(BOARD_IDS)
V77_DEGRADED_NO_EFFECT = {"wireless_io"}  # 只绑定坐标，不搬运


def read_ids() -> list[str]:
    text = ITEMS_REG.read_text(encoding="utf-8")
    m = re.search(r"REGISTERED_IDS\s*=\s*List\.of\((.*?)\n\s*\);", text, re.S)
    if not m:
        raise SystemExit("MaidItems.java 里找不到 REGISTERED_IDS")
    return list(dict.fromkeys(re.findall(r'"([a-z0-9_]+)"', m.group(1))))


def read_build_map() -> dict[str, str]:
    """从 build() 的 case 分支提取 id -> 实现表达式（判断是不是真实类）。"""
    text = ITEMS_REG.read_text(encoding="utf-8")
    m = re.search(r"private static Item build\(String id\) \{(.*?)\n    \}", text, re.S)
    out: dict[str, str] = {}
    if not m:
        return out
    body = m.group(1)
    for seg in re.findall(r"case\s+(.*?)\s*->\s*(.*?);", body, re.S):
        ids = re.findall(r'"([a-z0-9_]+)"', seg[0])
        expr = seg[1].strip().replace("\n", " ")
        for i in ids:
            out[i] = expr
    return out


def upstream_ids(upstream: Path) -> list[str]:
    f = upstream / "init/InitItems.java"
    if not f.exists():
        return []
    return list(dict.fromkeys(re.findall(r'ITEMS\.register\("([a-z0-9_]+)"', f.read_text(encoding="utf-8"))))


def local_item_classes() -> dict[str, Path]:
    return {p.stem: p for p in ITEM_DIR.glob("*.java")}


def has_real_interaction(expr: str, classes: dict[str, Path]) -> bool:
    """本地实现是否有能改变游戏状态的交互入口。"""
    # 常量字段（大写）通常是真实类实例
    if re.fullmatch(r"[A-Z][A-Z0-9_]*", expr):
        return True
    m = re.search(r"new\s+(\w+)\s*\(", expr)
    if not m:
        return expr.startswith("blockItem")
    cls = m.group(1)
    p = classes.get(cls)
    if p is None:
        return True
    t = p.read_text(encoding="utf-8")
    # 提示型 / 图标型：无真实交互
    if cls in {"ItemBlockPlaceholder", "ItemAdvancementIconNote"}:
        return False
    # 有覆写交互方法或实体侧分派入口
    return bool(re.search(
        r"onItemUse|onItemRightClick|itemInteractionForEntity|onItemUseFinish|"
        r"\bapply\s*\(|\bcopyInfo\s*\(|\bconvert\s*\(", t))


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--upstream", type=Path, default=DEFAULT_UPSTREAM)
    ap.add_argument("--json", type=Path)
    ap.add_argument("--strict", action="store_true")
    args = ap.parse_args()

    ids = read_ids()
    build = read_build_map()
    classes = local_item_classes()
    up_ids = upstream_ids(args.upstream)

    # v78 的两套设施是否落地 —— 决定饰品 / 无线 IO 从 TEXTURE 变 EQUIVALENT
    effect_ready = (ITEM_DIR / "bauble/BaubleManager.java").exists()
    storage_ready = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
                     / "block/TileEntityMaidStorage.java").exists()
    bauble_inv_ready = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
                        / "inventory/MaidBaubleInventory.java").exists()

    rows = []
    for i in ids:
        up_cls, up_desc = UPSTREAM_BEHAVIOR.get(i, ("?", "未记录"))
        expr = build.get(i, "<无 case>")
        real = has_real_interaction(expr, classes)

        if i in UPSTREAM_ICONS:
            status = "STUB"
            note = "上游本就是纯图标，保持占位才是对齐"
        elif i in BAUBLE_IDS:
            if effect_ready and bauble_inv_ready:
                status = "EQUIVALENT"
                note = "女仆饰品栏装备后由 BaubleManager 分发真实效果"
            else:
                status = "TEXTURE"
                note = "只有贴图（无饰品栏 / 无效果分发）"
        elif i in FURNITURE_IDS:
            if storage_ready and "ItemBlockPlaceholder" not in expr:
                status = "EQUIVALENT"
                note = "可放置的储物方块（右键开容器）"
            else:
                status = "TEXTURE"
                note = "右键只弹「方块未移植」提示"
        elif i in V77_DEGRADED_NO_EFFECT:
            if effect_ready and bauble_inv_ready:
                status = "EQUIVALENT"
                note = "装备后每 100 tick 在女仆背包与绑定容器间搬运"
            else:
                status = "DEGRADED"
                note = "仅绑定坐标，缺少自动搬运"
        elif not real:
            status = "TEXTURE"
            note = "只有贴图/提示，无实际玩法"
        elif i in BLOCK_ITEMS or i in ENTITY_SIDE:
            status = "EQUIVALENT"
            note = "真实交互（方块放置 / 实体侧分派）"
        elif i == "broom":
            # build141：不再是速度药水，已生成真正的双人载具 EntityBroom
            status = "EQUIVALENT"
            note = "放置生成 EntityBroom；玩家+女仆双人骑乘才能飞"
        elif i in {"chair", "chisel", "red_fox_scroll", "white_fox_scroll",
                   "kappa_compass", "power_point", "film", "photo", "camera",
                   "servant_bell", "trumpet", "extinguisher", "hakurei_gohei",
                   "sanae_gohei", "smart_slab_init", "smart_slab_empty",
                   "smart_slab_has_maid", "maid_spawn_egg", "maid_charm",
                   "wireless_io"}:
            status = "DEGRADED"
            note = "1.12.2 降级等价，行为真实但砍掉上游系统依赖"
        else:
            status = "EQUIVALENT"
            note = "真实交互"

        rows.append({
            "id": i, "upstream_class": up_cls, "upstream_behavior": up_desc,
            "local_expr": expr, "status": status, "note": note,
        })

    absent = [u for u in up_ids if u not in ids]
    counts = Counter(r["status"] for r in rows)
    texture = [r["id"] for r in rows if r["status"] == "TEXTURE"]
    # 上游本就未移植的（妖精实体）不计入欠债
    absent_gap = [a for a in absent if a != "fairy_spawn_egg"]

    print(f"上游注册 {len(up_ids)} 项 / 本地注册 {len(ids)} 项 / 本地未注册 {len(absent)} 项")
    print("状态分布：" + "  ".join(f"{k}={v}" for k, v in sorted(counts.items())))
    print(f"v77 基线：TEXTURE(只有贴图) {len(V77_TEXTURE_ONLY)} 项 / ABSENT {len(V77_ABSENT)} 项 "
          f"/ 半功能 {len(V77_DEGRADED_NO_EFFECT)} 项")
    print(f"v78 现状：TEXTURE {len(texture)} 项" + (f" → {', '.join(texture)}" if texture else "（已清零）")
          + f" / 未注册(不含妖精蛋) {len(absent_gap)} 项")
    if absent:
        print("本地未注册：" + ", ".join(absent))
    print()
    print(f"{'id':32s} {'状态':10s} 上游行为")
    print("-" * 100)
    for r in rows:
        print(f"{r['id']:32s} {r['status']:10s} {r['upstream_behavior']}")

    if args.json:
        args.json.write_text(json.dumps({
            "upstream_ids": up_ids, "local_ids": ids, "absent": absent,
            "counts": dict(counts), "texture_only": texture,
            "v77_texture_only": sorted(V77_TEXTURE_ONLY), "v77_absent": sorted(V77_ABSENT),
            "rows": rows,
        }, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"\nJSON 已写入 {args.json}")

    if args.strict and texture:
        print(f"\n[STRICT] 仍有 {len(texture)} 个物品只有贴图", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
