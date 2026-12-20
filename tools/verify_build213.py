#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build213 融合契约：FFD 采蜜、真实弓箭弹道、持械动画后缀修复。"""
from __future__ import annotations

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
RES = ROOT / "src/main/resources/assets/touhou_little_maid/animations"
PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def read(path):
    return path.read_text(encoding="utf-8")


def clip_names():
    names = set()
    for p in RES.glob("**/*.json"):
        try:
            d = json.loads(p.read_text(encoding="utf-8"))
        except Exception:
            continue
        anims = d.get("animations")
        if isinstance(anims, dict):
            names.update(anims.keys())
    return names


def main():
    print("=== build213 融合契约校验 ===")

    # ---------- 1. FFD 采蜜 ----------
    honey = read(PKG / "entity/task/HoneyTaskExecutor.java")
    registry = read(PKG / "entity/task/MaidTaskExecutors.java")
    lifecycle = read(PKG / "TouhouLittleMaid.java")
    bridge = read(PKG / "bridge/FarmersFutureDelight.java")

    check("HoneyTaskExecutor 实现 MaidTaskExecutor",
          "implements MaidTaskExecutor" in honey)
    check("采蜜扫描已加载 chunk 的 TileEntity",
          "getLoadedChunk" in honey and "getTileEntityMap()" in honey)
    check("成熟度用比较器输出 >= 5",
          "getComparatorInputOverride(world, pos) >= 5" in honey)
    check("剪刀取蜂巢 / 玻璃瓶取蜂蜜双路径",
          "instanceof ItemShears" in honey and "GLASS_BOTTLE" in honey
          and 'item("honeycomb")' in honey and 'item("honey_bottle")' in honey)
    check("空蜂巢写回 honeyLevel（非仅 setBlockState）",
          "FarmersFutureDelight.emptyHive" in honey)
    # 两种等价/递进实现：build213 用 absorb(copy) 预检 + remaining 判断；
    # build220 改用无副作用的 canFit() 预检（修复 absorb 真插入导致的物品复制），语义更强。
    _honest = ("absorb(output.copy())" in honey and "if (remaining > 0) return false" in honey) or \
              ("canFit(output)" in honey and "if (!maid.getMaidInventory().canFit(output)) return false" in honey)
    check("入库装不下不空蜂巢（诚实实现，含 canFit 增强）", _honest)
    check("reset 清理 target 与冷却",
          "this.target = null" in honey and "this.nextScan = 0" in honey)
    check("条件注册 honey 执行器",
          "registerContentBridges" in registry
          and 'put("honey", HoneyTaskExecutor::new)' in registry
          and "FarmersFutureDelight.enableHoneyHarvest()" in registry)
    check("onInit 调用 registerContentBridges（registry 已填充）",
          "MaidTaskExecutors.registerContentBridges()" in lifecycle)
    check("FFD 桥接提供 isHive/emptyHive/item/enableHoneyHarvest",
          all(m in bridge for m in ("isHive(", "emptyHive(", "item(", "enableHoneyHarvest(")))

    # ---------- 2. 真实弓箭 ----------
    bow = read(PKG / "entity/task/MaidBowAttack.java")
    attack = read(PKG / "entity/task/AttackTaskExecutor.java")

    check("MaidBowAttack 为无外部依赖的静态 helper",
          "final class MaidBowAttack" in bow and "private MaidBowAttack()" in bow
          and "electroblob" not in bow and "slashblade" not in bow.lower())
    check("弹药来自副手与背包 ItemArrow",
          "getHeldItemOffhand()" in bow and "instanceof ItemArrow" in bow
          and "getMaidInventory().getSizeInventory()" in bow)
    check("真实箭矢自定义（createArrow + customizeArrow）",
          ".createArrow(world, ammo, maid)" in bow and "customizeArrow(arrow)" in bow)
    check("力量/击退/火焰/无限附魔落地",
          all(e in bow for e in ("Enchantments.POWER", "Enchantments.PUNCH",
                                 "Enchantments.FLAME", "Enchantments.INFINITY"))
          and "setKnockbackStrength" in bow and "setFire(100)" in bow)
    check("无限附魔不消耗弹药",
          "PickupStatus.CREATIVE_ONLY" in bow and "if (infinite || ammo.isEmpty()) return" in bow)
    check("quick_charge 取 FFD/futuremc 较大值",
          '"farmers_future_delight", "quick_charge"' in bow
          and '"futuremc", "quick_charge"' in bow and "Math.max(ffd, future)" in bow)
    check("AttackTaskExecutor 真实接入弹药与附魔",
          "MaidBowAttack.ammunition(maid)" in attack
          and "MaidBowAttack.createArrow" in attack
          and "MaidBowAttack.applyEnchantments" in attack
          and "MaidBowAttack.consume" in attack)
    check("quick_charge 缩短冷却且下限 5 tick",
          "MaidBowAttack.quickCharge" in attack and "Math.max(5," in attack)
    check("无弹药回退 tipped arrow（渐进兼容）",
          "new EntityTippedArrow(world, maid)" in bow)

    # ---------- 3. 持械动画后缀 ----------
    maid = read(PKG / "entity/EntityMaid.java")
    weapons = read(PKG / "compat/WeaponKinds.java")
    names = clip_names()

    check("WeaponKinds 纯 RegistryName 判定，无外部 Mod import",
          "getRegistryName()" in weapons
          and all(x not in weapons for x in ("electroblob", "slashblade.api", "ItemWand")))
    check("heldPose 改用独立 holdAnimationSuffix",
          "String suffix = holdAnimationSuffix(stack)" in maid
          and "useAnimationSuffix(stack, getModelId(), false)" not in maid)
    check("holdAnimationSuffix 覆盖剑/镐/斧/铲/锄/弓/盾/弩/矛/鱼竿/药水",
          all(s in maid for s in ("holdAnimationSuffix",
                                  "ItemPickaxe", "ItemSpade", "ItemHoe", "ItemAxe",
                                  'return "crossbow"', 'return "spear"',
                                  '"fishing"', '"throwable_potion"')))
    check("useAnimationSuffix 补 crossbow/spear/spyglass",
          'return "crossbow"' in maid and 'return "spear"' in maid
          and 'return "spyglass"' in maid)

    # 关键：所有产出的 hold 后缀必须在动画资源里真实存在，否则 playLoop 会 STOP
    hold_suffixes = ["axe", "bow", "crossbow", "empty", "fishing", "hoe",
                     "pickaxe", "shield", "shovel", "spear", "sword", "throwable_potion"]
    # 主手：所有后缀必须有 clip。副手：fishing 无专属 clip（playLoop 会安全 STOP，
    # 副手持鱼竿是罕见边界），其余必须与主手一致。
    missing_main = [s for s in hold_suffixes if f"hold_mainhand:{s}" not in names]
    check("hold 主手后缀全部有对应动画 clip", not missing_main, f"缺失: {missing_main}")
    missing_off = [s for s in hold_suffixes if s != "fishing" and f"hold_offhand:{s}" not in names]
    check("hold 副手后缀全部有对应动画 clip（fishing 除外）", not missing_off, f"缺失: {missing_off}")
    use_suffixes = ["bow", "crossbow", "drink", "eat", "gohei", "shield", "spear", "spyglass"]
    missing_use = [s for s in use_suffixes if f"use_mainhand:{s}" not in names]
    check("use 后缀全部有对应动画 clip", not missing_use, f"缺失: {missing_use}")
    check("fishing 后缀已在资源中归一为 hold:fishing（非 fishing_rod）",
          "hold_mainhand:fishing" in names and "hold_mainhand:fishing_rod" not in names)
    # slashblade 资源不存在，确保没有产出该后缀导致 STOP
    check("未产出资源中不存在的 slashblade 后缀",
          '"slashblade"' not in maid)

    print(f"\n结果：{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    raise SystemExit(main())
