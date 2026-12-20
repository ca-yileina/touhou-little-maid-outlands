#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""手册（Patchouli《记忆中的幻想乡》）联动回归门禁。

对齐上游 26.1.2 与 Forge 版的手册功能：
  A. 主界面右侧第 0 位为「任务手册」按钮，点击打开手册；缺 Patchouli 时弹下载提示页
  B. OpenPatchouliBookEvent + PatchouliCompat + OpenDefaultBook（零硬依赖反射）
  C. 首次进入世界缺 Patchouli 聊天提示（带可点击下载链接）
  D. 手册获取：首次登录赠书 + 创造栏条目 + Forge 1.12.2 工作台配方
  E. 书页只使用 Patchouli 1.12.2 内建页面类型（可正常显示祭坛配方/多方块）
只读源码/资源，不依赖 Minecraft。用法: python3 tools/verify_manual_port.py
"""
from __future__ import annotations

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
RES = ROOT / "src/main/resources/assets/touhou_little_maid"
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


def read(rel):
    return (PKG / rel).read_text(encoding="utf-8")


def strip(s):
    s = re.sub(r"/\*.*?\*/", "", s, flags=re.S)
    return re.sub(r"//[^\n]*", "", s)


def main():
    gui = strip(read("client/GuiMaidMain.java"))
    compat = strip(read("compat/patchouli/PatchouliCompat.java"))
    default_book = strip(read("compat/patchouli/OpenDefaultBook.java"))
    event = strip(read("api/event/client/OpenPatchouliBookEvent.java"))
    warning_raw = read("client/gui/PatchouliWarningScreen.java")
    warning = strip(warning_raw)
    notice = strip(read("client/event/PlayerLoggedInNotice.java"))
    proxy = strip(read("client/ClientProxy.java"))
    gift = strip(read("compat/patchouli/GuideBookGift.java"))
    tab = strip(read("registry/MaidsCreativeTab.java"))
    main = strip(read("TouhouLittleMaid.java"))

    print("[A] 主界面任务手册按钮")
    check("侧边第 0 位改为 BTN_SIDE_TASK_BOOK", "BTN_SIDE_TASK_BOOK = 27" in gui)
    check("旧的背包侧边按钮占位已移除", "BTN_SIDE_BACKPACK" not in gui and "openBackpack" not in gui)
    side = gui[gui.find("private void addSideTabsButton()"):]
    side = side[:side.find("\n    }", side.find("new MaidSideTabButton(BTN_SIDE_CONFIG")) + 6]
    check("任务手册按钮索引 0、坐标 leftPos+251/topPos+37",
          "new MaidSideTabButton(BTN_SIDE_TASK_BOOK" in side
          and "leftPos + 251, topPos + 37, 0, false" in side)
    check("任务手册 tooltip 使用上游语言键",
          'gui.touhou_little_maid.button.task_book' in gui
          and 'gui.touhou_little_maid.button.task_book.desc' in gui)
    check("点击任务手册已安装走 PatchouliCompat，未安装走 PatchouliWarningScreen",
          "case BTN_SIDE_TASK_BOOK -> this.openTaskBook();" in gui
          and "PatchouliCompat.isLoaded()" in gui
          and "new com.github.tartaricacid.touhoulittlemaid.client.gui" in gui
          and "PatchouliWarningScreen(this)" in gui
          and "PatchouliCompat\n                .openTaskBook" in gui.replace("\r", ""))

    print("[B] Patchouli 事件与零硬依赖打开链路")
    check("OpenPatchouliBookEvent 可取消并暴露 maid/taskId/task",
          "class OpenPatchouliBookEvent" in event
          and "@Cancelable" in event
          and "getMaid()" in event and "getTaskId()" in event and "MaidTaskIds.Spec getTask()" in event)
    check("PatchouliCompat 发布事件，取消则交给附属处理",
          "MinecraftForge.EVENT_BUS.post(event)" in compat
          and "if (event.isCanceled()) return true;" in compat
          and "return OpenDefaultBook.open();" in compat)
    check("PatchouliCompat 零硬依赖，无 vazkii import",
          "Loader.isModLoaded(MOD_ID)" in compat
          and "import vazkii" not in compat)
    check("OpenDefaultBook 反射打开 memorizable_gensokyo，无 compile import vazkii",
          "vazkii.patchouli.api.PatchouliAPI" in default_book
          and "openBookGUI" in default_book
          and "memorizable_gensokyo" in default_book
          and "import vazkii" not in default_book)

    print("[C] 缺 Patchouli 提示页与首次登录提示")
    check("PatchouliWarningScreen 提供下载/返回按钮",
          "patchouli_warning.download" in warning
          and "patchouli_warning.back" in warning
          and "PatchouliWarningScreen" in warning
          and "this.mc.displayGuiScreen(this.parent)" in warning)
    check("PatchouliWarningScreen 提示文案与 URL",
          "patchouli_warning.tips" in warning
          and "https://www.curseforge.com/minecraft/mc-mods/patchouli" in warning_raw)
    check("PlayerLoggedInNotice 首次进入提示并有可点击下载链接",
          "missing_patchouli.title" in notice
          and "missing_patchouli.click_here" in notice
          and "ClickEvent.Action.OPEN_URL" in notice
          and "HoverEvent.Action.SHOW_TEXT" in notice
          and "private static boolean notFirst;" in notice)
    check("ClientProxy 注册 PlayerLoggedInNotice",
          "new com.github.tartaricacid.touhoulittlemaid.client.event.PlayerLoggedInNotice()" in proxy)

    print("[D] 手册获取渠道")
    check("GuideBookGift 抽取 createGuideBook 且保留防重复赠书",
          "createGuideBook()" in gift
          and "BOOK_ID = \"touhou_little_maid:memorizable_gensokyo\"" in gift
          and "PERSISTED_NBT_TAG" in gift
          and "Item.getByNameOrId(\"patchouli:guide_book\")" in gift
          and "Loader.isModLoaded(\"patchouli\")" in gift)
    check("主类仍注册 GuideBookGift", "GuideBookGift.register()" in main)
    check("创造栏在已装 Patchouli 时加入手册",
          "Loader.isModLoaded(\"patchouli\")" in tab
          and "GuideBookGift.createGuideBook()" in tab)
    recipe = json.loads((RES / "recipes/memorizable_gensokyo.json").read_text(encoding="utf-8"))
    result = recipe.get("result", {})
    check("配方为 Forge 1.12.2 可解析格式（result.item + nbt 对象）",
          recipe.get("type") == "minecraft:crafting_shapeless"
          and result.get("item") == "patchouli:guide_book"
          and result.get("type") != "minecraft:item_nbt"
          and result.get("nbt", {}).get("patchouli:book") == "touhou_little_maid:memorizable_gensokyo")
    check("配方含 mod_loaded 条件与白/红染料+书材料",
          any(c.get("type") == "forge:mod_loaded" and c.get("modid") == "patchouli"
              for c in recipe.get("conditions", []))
          and any(i.get("ore") == "dyeWhite" for i in recipe.get("ingredients", []))
          and any(i.get("ore") == "dyeRed" for i in recipe.get("ingredients", []))
          and any(i.get("item") == "minecraft:book" for i in recipe.get("ingredients", [])))

    print("[E] 手册书页兼容 Patchouli 1.12.2 内建页面")
    builtin = {"text", "crafting", "smelting", "entity", "image", "spotlight",
               "link", "relations", "quest"}
    bad = []
    pages_total = 0
    files = 0
    for lang in ("zh_cn", "en_us"):
        for f in (RES / "patchouli_books/memorizable_gensokyo" / lang / "entries").rglob("*.json"):
            d = json.loads(f.read_text(encoding="utf-8"))
            files += 1
            for p in d.get("pages", []):
                pages_total += 1
                if p.get("type") not in builtin:
                    bad.append(f"{f.name}:{p.get('type')}")
    check("中英文条目齐全（>=100 文件）", files >= 100, str(files))
    check("全部书页均为 1.12.2 内建类型（无 altar_recipe/内联 multiblock 等）",
          not bad, str(bad[:5]))
    check("书页数量完整（>=250 页）", pages_total >= 250, str(pages_total))

    lang_zh = (RES / "lang/zh_cn.lang").read_text(encoding="utf-8")
    lang_en = (RES / "lang/en_us.lang").read_text(encoding="utf-8")
    keys = ["gui.touhou_little_maid.button.task_book",
            "gui.touhou_little_maid.button.task_book.desc",
            "gui.touhou_little_maid.patchouli_warning.tips",
            "gui.touhou_little_maid.patchouli_warning.download",
            "gui.touhou_little_maid.patchouli_warning.back",
            "message.touhou_little_maid.missing_patchouli.title",
            "message.touhou_little_maid.missing_patchouli.click_here",
            "message.touhou_little_maid.missing_patchouli.url"]
    missing = [k for k in keys if k + "=" not in lang_zh or k + "=" not in lang_en]
    check("中英语言键齐全", not missing, str(missing))

    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
