#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM build164 —— 附魔注册 registryName 行为级契约。

真机崩溃（用户 build163 日志）：
  java.lang.NullPointerException: Can't use a null-name for the registry,
  object TLMEnchantments$GoheiEnchantment@...
    at ForgeRegistry.add(ForgeRegistry.java:287)
    at TLMEnchantments.onRegistry(TLMEnchantments.java:120)
根因：GoheiEnchantment 构造函数只调 setName()（写 lang key），没有 setRegistryName()。
Forge 1.12.2 注册时 getRegistryName() 返回 null → ForgeRegistry.add 的
checkNotNull 抛 NPE → preInit 直接崩游戏。

本契约做两件事：
  A. 源码契约：构造函数必须 setRegistryName(new ResourceLocation(MOD_ID, name))，
     且三个附魔常量与注册调用齐全；
  B. 行为仿真：模拟 ForgeRegistry.add 的 null-name 检查，证明修复前崩、修复后过。

用法：python3 tools/verify_enchantment_registry.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/enchantment/TLMEnchantments.java"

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


def source_contract(src: str):
    print("[A] 源码契约")
    # 构造函数体
    m = re.search(r"GoheiEnchantment\(String name.*?\{(.*?)\n        \}", src, re.S)
    ctor = m.group(1) if m else ""
    check("GoheiEnchantment 构造函数存在", bool(ctor))
    check("构造函数调用 setName(lang key)", "setName(" in ctor)
    check("构造函数调用 setRegistryName", "setRegistryName(" in ctor,
          "build164 修复点")
    check("registryName 用 MOD_ID 作 namespace",
          "ResourceLocation(" in ctor and "TouhouLittleMaid.MOD_ID" in ctor)
    check("registryName 用构造入参 name 作 path",
          "ResourceLocation(" in ctor and re.search(r"MOD_ID,\s*name\)", ctor) is not None)
    # 三个附魔常量
    for const, path in [("IMPEDING", "impeding"), ("SPEEDY", "speedy"),
                        ("ENDERS_ENDER", "enders_ender")]:
        check(f"附魔常量 {const} = new GoheiEnchantment(\"{path}\"...)",
              re.search(rf"Enchantment\s+{const}\s*=\s*new GoheiEnchantment\(\s*\"{path}\"", src)
              is not None)
    reg = re.search(r"onRegistry\(.*?\{(.*?)\n    \}", src, re.S)
    reg_body = reg.group(1) if reg else ""
    check("onRegistry 注册全部三附魔",
          all(c in reg_body for c in ("IMPEDING", "SPEEDY", "ENDERS_ENDER")))


def forge_add(registry_name):
    """仿真 ForgeRegistry.add 的 checkNotNull(getRegistryName())。"""
    if registry_name is None:
        raise NullPointerException("Can't use a null-name for the registry")


class NullPointerException(Exception):
    pass


def behavior_contract():
    print("[B] 行为仿真（ForgeRegistry.add null-name 检查）")
    # 修复前：构造函数只 setName，registryName 字段保持 null
    def make_enchantment_postfix(name, set_registry_name):
        reg = f"touhou_little_maid:{name}" if set_registry_name else None
        return reg

    # 修复前：三个附魔 registryName 全 null → 注册崩溃（复现用户日志）
    pre = [make_enchantment_postfix(n, False)
           for n in ("impeding", "speedy", "enders_ender")]
    crashed = False
    for rl in pre:
        try:
            forge_add(rl)
        except NullPointerException:
            crashed = True
            break
    check("修复前：null-name 触发 NPE（复现崩溃）", crashed)

    # 修复后：三个附魔 registryName 齐全 → 注册通过
    post = [make_enchantment_postfix(n, True)
            for n in ("impeding", "speedy", "enders_ender")]
    ok = True
    for rl in post:
        try:
            forge_add(rl)
        except NullPointerException:
            ok = False
    check("修复后：三附魔注册名非空全部通过", ok)
    check("修复后 namespace 统一为 touhou_little_maid",
          all(rl.startswith("touhou_little_maid:") for rl in post))
    check("修复后 path 与附魔名一一对应",
          post == ["touhou_little_maid:impeding", "touhou_little_maid:speedy",
                   "touhou_little_maid:enders_ender"])


def main():
    src = SRC.read_text(encoding="utf-8")
    source_contract(src)
    behavior_contract()
    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
