#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""祭坛手册与玩法闭环专项门禁（r45 后增量）。

覆盖本轮新增的：
  A. 38 格任意点击容错 + 满槽重试合成 + 客户端 P 点/不匹配反馈
  B. /tlm altar recipes|recipe 配方查询 + Tab 补全 + 纯数据层与 JUnit
  C. 手册配方索引（45 条）/ 章节跳转 / book version / 玩家上手指南

只读源码与资源，不依赖 Minecraft。用法: python3 tools/verify_altar_manual_closed_loop.py
"""
from __future__ import annotations

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
RES = ROOT / "src/main/resources/assets/touhou_little_maid"
BOOK = RES / "patchouli_books/memorizable_gensokyo"
PASS = FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def read(rel):
    return (PKG / rel).read_text(encoding="utf-8")


def strip(s):
    return re.sub(r"//[^\n]*", "", re.sub(r"/\*.*?\*/", "", s, flags=re.S))


def main():
    print("[A] 建造与合成反馈")
    builder = strip(read("block/MaidAltarBuilder.java"))
    check("tryBuild 快路径 + 4×38 容错扫描",
          "buildOne(world, click, facing.getHorizontalIndex(), player)" in builder
          and "for (MaidAltarStructure.Cell cell : MaidAltarStructure.of(horizontal).cells())" in builder
          and "click.subtract(new BlockPos(cell.x(), cell.y(), cell.z()))" in builder
          and "buildAt(world, click, origin, horizontal, player)" in builder)
    events = strip(read("event/MaidAltarEvents.java"))
    check("满槽右键柱顶可重试合成",
          "altar.itemCount() == TileEntityMaidAltar.SLOTS" in events
          and "tryCraft(world, altar, player);" in events)
    check("无匹配配方与 P 点不足均给出客户端渲染提示",
          "altar.recipe_mismatch" in events
          and "TextComponentTranslation" in events
          and "not_enough_power" in events
          and "MaidPower.get(player)" in events
          and "I18n.translateToLocal" not in events)
    zh = (RES / "lang/zh_cn.lang").read_text(encoding="utf-8")
    en = (RES / "lang/en_us.lang").read_text(encoding="utf-8")
    keys = ["message.touhou_little_maid.altar.not_enough_power",
            "message.touhou_little_maid.altar.recipe_mismatch"]
    def keys_of(text):
        return {l.split("=", 1)[0] for l in text.splitlines() if "=" in l and not l.lstrip().startswith("#")}
    check("中英语言键齐全且键集一致",
          all(k + "=" in zh and k + "=" in en for k in keys)
          and keys_of(zh) == keys_of(en))

    print("[B] 配方查询命令与补全")
    cmd = strip(read("command/CommandMaidAltar.java"))
    table = strip(read("command/TlmCompletionTable.java"))
    skin = strip(read("command/CommandMaidSkin.java"))
    helper = read("crafting/AltarRecipeHelp.java")
    check("纯数据层 AltarRecipeHelp 零 MC 依赖且有 JUnit",
          "import net.minecraft" not in helper
          and (ROOT / "src/test/java/com/github/tartaricacid/touhoulittlemaid/crafting/AltarRecipeHelpTest.java").is_file())
    check("/tlm altar recipes|recipe 分发与配方 id 补全",
          '"recipes" -> recipes(sender, args)' in cmd
          and '"recipe" -> recipe(sender, args)' in cmd
          and "public static List<String> recipeIds()" in cmd
          and '"recipes", "recipe"' in table
          and '"recipe".equals(lower(args[1]))' in table
          and "src.recipeIds()" in table
          and "return CommandMaidAltar.recipeIds();" in skin)
    check("配方详情用 1.12.2 物品显示名而非 1.21 标签",
          "getDisplayName()" in cmd and "ing.fallbacks()" in cmd
          and "stripFormatting" in helper)
    check("/tlm power 非数字报错而非静默改写",
          "private static Float parseFloat" in cmd
          and "if (v == null)" in cmd
          and "/tlm power set <数字>" in cmd)

    print("[C] 手册闭环与章节跳转")
    default_book = strip(read("compat/patchouli/OpenDefaultBook.java"))
    compat = strip(read("compat/patchouli/PatchouliCompat.java"))
    check("章节跳转映射指向真实条目且双参 openBookGUI 反射",
          "TASK_ENTRIES" in default_book
          and "entry != null && params[1].isInstance(entry)" in default_book
          and "OpenDefaultBook.open(event.getTaskId())" in compat)
    reg = strip(read("compat/patchouli/MultiblockRegistry.java"))
    check("MultiblockRegistry API 解析有 get/instance 兜底",
          "OpenDefaultBook.resolveApi(apiClass)" in reg
          and 'apiClass.getField("instance")' in reg)
    meta = json.loads((BOOK / "book.json").read_text(encoding="utf-8"))
    check("book.json version >= 3", meta.get("version", 0) >= 3)
    check("原生模板 templates/altar_recipe.json 双语存在且组件类型合法",
          (BOOK / "zh_cn/templates/altar_recipe.json").is_file()
          and (BOOK / "en_us/templates/altar_recipe.json").is_file()
          and all(c.get("type") in {"header", "item", "text"} for c in
                  json.loads((BOOK / "zh_cn/templates/altar_recipe.json").read_text(encoding="utf-8"))["components"]))
    for lang in ("zh_cn", "en_us"):
        d = json.loads((BOOK / lang / "entries/overview/altar_recipes.json").read_text(encoding="utf-8"))
        anchors = [p.get("anchor") for p in d["pages"] if p.get("type") == "altar_recipe"]
        check(f"{lang} 配方索引 45 条 altar_recipe 模板页且无重复锚点",
              len(anchors) == 45 and len(set(anchors)) == 45)
    guide = (ROOT / "上手指南.txt").read_text(encoding="utf-8")
    check("上手指南含祭坛搭建与配方查询命令",
          "多方块祭坛" in guide and "/tlm altar recipes" in guide
          and "/tlm altar recipe" in guide and "O+(3,3,7)" in guide)

    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
