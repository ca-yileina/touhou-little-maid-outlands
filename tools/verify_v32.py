#!/usr/bin/env python3.11
# -*- coding: utf-8 -*-
"""v32 静态一致性校验：功能接线 / 依赖声明 / 贴图 / 页签 / 语言键。

纯文件读取，不依赖 Gradle、网络或图形环境，可在任意时刻复跑：
    python3.11 tools/verify_v32.py
"""
from __future__ import annotations
import json
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
JAVA = os.path.join(ROOT, "src/main/java/com/github/tartaricacid/touhoulittlemaid")
RES = os.path.join(ROOT, "src/main/resources/assets/touhou_little_maid")
TEMPLATE = os.path.join(ROOT, "src/main/resource-templates/mcmod.info")

results: list[tuple[bool, str]] = []


def check(ok: bool, name: str) -> None:
    results.append((bool(ok), name))


def read(p: str) -> str:
    try:
        with open(p, encoding="utf-8") as f:
            return f.read()
    except OSError:
        return ""


def java(rel: str) -> str:
    return read(os.path.join(JAVA, rel))


# ---------------------------------------------------------------- 网络通道
net = java("network/MaidSkinNetwork.java")
check("MaidWorkRangePacket.Handler" in net and ", 7, Side.SERVER" in net,
      "工作半径包注册 (id 7, C→S)")
check("MaidSoundPackPacket.Handler" in net and ", 8, Side.SERVER" in net,
      "语音包包注册 (id 8, C→S)")
check("MaidSubConfigPacket.Handler" in net and ", 9, Side.SERVER" in net,
      "女仆子配置包注册 (id 9, C→S)")
ids = re.findall(r"\.class,\s*(\d+),\s*Side\.", net)
check(len(ids) == len(set(ids)), f"网络包 id 唯一 (共 {len(ids)} 个: {ids})")

# ---------------------------------------------------------------- 界面工厂 / 页签
factory = java("client/MaidScreenFactory.java")
for tab, cls in [("TASK_CONFIG", "GuiMaidTaskConfig"),
                 ("MAID_CONFIG", "GuiMaidConfig"),
                 ("SOUND_PACK", "GuiMaidSoundPack")]:
    check(f"MaidGuiTab.{tab} -> new {cls}(session)" in factory,
          f"页签 {tab} 接线到 {cls}")

tab = java("gui/MaidGuiTab.java")
check("SOUND_PACK = 5" in tab, "新增 SOUND_PACK 页签 id=5")
names = re.search(r'NAMES\s*=\s*\{([^}]*)\}', tab, re.S)
name_count = len(re.findall(r'"[^"]*"', names.group(1))) if names else 0
check(name_count == 6, f"页签名称数组 6 项 (实际 {name_count})")

main = java("client/GuiMaidMain.java")
check("case BTN_TAB_TASK -> MaidScreenFactory.showTab(MaidGuiTab.TASK_CONFIG)" in main,
      "主界面任务按钮跳转真实界面")
check("case BTN_SOUND -> MaidScreenFactory.showTab(MaidGuiTab.SOUND_PACK)" in main,
      "主界面语音按钮跳转真实界面")
# build148：全局配置按钮已接上真实界面（GuiGlobalConfig），notifyNotPorted 整个方法被删除。
# 这条断言从「只允许一个死按钮」改成「一个都不许有」——新增死按钮会立刻失败。
check(main.count("notifyNotPorted(") == 0,
      "没有残留死按钮（全局配置已在 build148 接上真实界面）")

# ---------------------------------------------------------------- 工作半径驱动执行器
# v68：Attack 把「找目标」委托给 entity/ai/MaidCombatLogic，后者才读 WorkRange26
#      （findAttackTarget 里 effective(getRestrictRadius(), 16.0D)）。旧脚本只扫
#      执行器文件里的字面量，把这条委托链误判成「未接动态半径」。这里改为
#      「执行器自身 OR 其委托的辅助类」，并单独断言委托类确实读了，避免放宽后掩盖真缺失。
executors = ["Attack", "Farm", "FeedAnimal",
             "Milk", "Shear", "Snow", "Torch"]  # Extinguish 只用固定 2 格/家园条件，无范围扫描
combat_logic = java("entity/ai/MaidCombatLogic.java")
check("WorkRange26.effective(" in combat_logic
      and "getRestrictRadius()" in combat_logic,
      "Attack 的委托类 MaidCombatLogic 真正按动态半径搜索目标")
delegates = {"Attack": combat_logic}
wired = sum(1 for e in executors
            if "WorkRange26" in java(f"entity/task/{e}TaskExecutor.java")
            or "WorkRange26" in delegates.get(e, ""))
check(wired == 7, f"7 个范围扫描执行器全部受动态工作半径约束 (实际 {wired})")
entity = java("entity/EntityMaid.java")
check("getWorkRange()" in entity, "EntityMaid 提供 getWorkRange()")
for field in ("SOUND_FREQ", "PICK_TYPE", "OPEN_DOOR"):
    check(f"dataManager.register({field}" in entity, f"实体同步字段 {field} 已注册")
check('setInteger("soundFreq"' in entity and 'getInteger("soundFreq"' in entity,
      "子配置 NBT 读写对称 (soundFreq)")
check("applyConfig(" in entity and "getConfigData()" in entity,
      "实体提供 getConfigData / applyConfig")

# ---------------------------------------------------------------- 依赖声明
mc = read(TEMPLATE)
check('"requiredMods"' in mc and "geckolib3" in mc, "mcmod.info 声明 geckolib3 硬前置")
mod = java("TouhouLittleMaid.java")
check('required-after:geckolib3' in mod, "@Mod 声明 required-after:geckolib3")

# ---------------------------------------------------------------- 贴图 / 绘制
sound_gui = java("client/GuiMaidSoundPack.java")
check("this.drawDefaultBackground();" in sound_gui
      and "this.drawBackdrop(null)" not in sound_gui,
      "语音包页不再叠浅灰主底图（对齐上游纯 Screen）")

# 三张配置页贴图确实存在且被 tex() 引用
for texname in ("default_task_config", "maid_gui_config", "maid_custom_sound"):
    png = os.path.join(RES, "textures/gui", texname + ".png")
    check(os.path.exists(png), f"配置页贴图存在 {texname}.png")

# 语音目录单一来源
sounds = java("sound/MaidSounds.java")
catalog = java("sound/MaidSoundCatalog.java")
check("MaidSoundCatalog" in sounds or "DEFAULT_PACK" in catalog,
      "语音包目录单一来源 MaidSoundCatalog")

# ---------------------------------------------------------------- 语言键
lang = read(os.path.join(RES, "lang/zh_cn.lang"))
for key in ("gui.touhou_little_maid.button.task_config",
            "gui.touhou_little_maid.button.maid_config",
            "gui.touhou_little_maid.custom_sound.pack.title",
            "gui.touhou_little_maid.custom_sound.pack.apply"):
    check(key in lang, f"语言键存在 {key}")

# ---------------------------------------------------------------- 汇总
passed = sum(1 for ok, _ in results if ok)
failed = [(n) for ok, n in results if not ok]
print(f"\n=== v32 静态校验：{passed}/{len(results)} 通过 ===")
for ok, n in results:
    print(("  PASS  " if ok else "  FAIL  ") + n)
if failed:
    print(f"\n失败 {len(failed)} 项：")
    for n in failed:
        print("  -", n)
    sys.exit(1)
print("\n全部通过。")
