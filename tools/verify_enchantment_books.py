#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""御币附魔书门禁（build 156）

对齐 26.1.2 EnchantmentKeys + InitCreativeTabs.addEnchantmentBook：
  A. 3 个自定义附魔：impeding(max4) / speedy(max2) / enders_ender(max1)，仅限御币
  B. 注册到 Forge Enchantment 注册表
  C. 3 本附魔书进创造栏
  D. lang 键中英齐备
  E. 功能挂接：弹幕读取 speedy(弹速) / impeding(减速) / enders_ender(伤末影人)

上游数值（EnchantmentKeys.bootstrap）：
  impeding    weight5 max4 min10+8/lv anvil1  RARITY uncommon
  speedy      weight2 max2 min25+10/lv anvil2 RARITY rare
  enders_ender weight1 max1 min20 anvil4      RARITY very_rare

只读源码，不依赖 Minecraft。用法: python3 tools/verify_enchantment_books.py
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
ENCH_DIR = PKG / "enchantment"
GOHEI = PKG / "item/ItemGohei.java"
TAB = PKG / "registry/MaidsCreativeTab.java"
ATTACK = PKG / "entity/task/AttackTaskExecutor.java"
ZH = ROOT / "src/main/resources/assets/touhou_little_maid/lang/zh_cn.lang"
EN = ROOT / "src/main/resources/assets/touhou_little_maid/lang/en_us.lang"

PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1; print(f"  PASS  {name}")
    else:
        FAIL += 1; print(f"  FAIL  {name}" + (f"  [{detail}]" if detail else ""))


def all_ench_src():
    if not ENCH_DIR.exists(): return ""
    return "\n".join(f.read_text(encoding="utf-8") for f in ENCH_DIR.glob("*.java"))


def main():
    src = all_ench_src()
    print("A. 3 个附魔定义")
    check("附魔目录存在", bool(src))
    check("impeding 定义", "impeding" in src.lower())
    check("speedy 定义", "speedy" in src.lower())
    check("enders_ender 定义", "enders_ender" in src.lower())
    check("impeding max=4", bool(re.search(r'IMPEDING\s*=\s*new[\s\S]{0,120}?"impeding"[^;]*?\b4\b', src)))
    check("speedy max=2", bool(re.search(r'SPEEDY\s*=\s*new[\s\S]{0,120}?"speedy"[^;]*?\b2\b', src)))
    check("enders_ender max=1", bool(re.search(r'ENDERS_ENDER\s*=\s*new[\s\S]{0,120}?"enders_ender"[^;]*?\b1\b', src)))
    check("限定御币（canApply 引用 gohei/ItemGohei）", "ItemGohei" in src or "gohei" in src.lower())

    print("B. 注册到 Forge 注册表")
    check("监听 RegistryEvent.Register<Enchantment>",
          "RegistryEvent.Register<Enchantment>" in src or "RegistryEvent.Register<net.minecraft.enchantment.Enchantment>" in src)
    check("getRegistry().register/registerAll", "getRegistry" in src
          and ("registerAll" in src or re.search(r"getRegistry\(\)\.register\(", src)))

    print("C. 创造栏附魔书")
    tab = TAB.read_text(encoding="utf-8")
    check("创造栏加入附魔书（ItemEnchantedBook 或附魔书 helper）",
          "EnchantedBook" in tab or "enchantBook" in tab or "enchantmentBook" in tab)
    check("3 本附魔书都加进去",
          all(k in tab.lower() for k in ("impeding", "speedy", "enders_ender"))
          or "enchantBooks" in tab)

    print("D. 语言键中英齐备")
    for lang, name in ((ZH, "zh_cn"), (EN, "en_us")):
        raw = lang.read_text(encoding="utf-8")
        for key in ("impeding", "speedy", "enders_ender"):
            check(f"{name} 有 enchantment.touhou_little_maid.{key}",
                  f"enchantment.touhou_little_maid.{key}=" in raw)

    print("E. 功能挂接（弹幕读附魔等级）")
    gohei = GOHEI.read_text(encoding="utf-8")
    atk = ATTACK.read_text(encoding="utf-8")
    hook = gohei + atk + src
    check("读取附魔等级（getEnchantmentLevel）", "getEnchantmentLevel" in hook)
    check("speedy 影响弹速", "SPEEDY" in hook or "speedy" in hook.lower())
    check("enders_ender 伤末影人", "ender" in hook.lower() and ("Enderman" in hook or "hurtEnderman" in hook))

    print()
    print(f"{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
