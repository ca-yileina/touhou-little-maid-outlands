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
          and "return OpenDefaultBook.open(event.getTaskId());" in compat)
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
    # altar_recipe 是本手册原生模板页（templates/altar_recipe.json，走 Patchouli 原生 PageTemplate）
    builtin = {"text", "crafting", "smelting", "entity", "image", "spotlight",
               "link", "relations", "quest", "multiblock", "altar_recipe"}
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
    check("全部书页均为 1.12.2 内建类型或本手册原生 altar_recipe 模板页",
          not bad, str(bad[:5]))
    check("书页数量完整（>=250 页）", pages_total >= 250, str(pages_total))

    print("[F] 祭坛多方块手册功能（3D 预览 + 逐层搭建 + 反射注册）")
    altar_entries = {}
    for lang in ("zh_cn", "en_us"):
        altar_entries[lang] = json.loads((
                RES / "patchouli_books/memorizable_gensokyo" / lang
                / "entries/overview/multiblocks_altar.json").read_text(encoding="utf-8"))
    mb_pages = {lang: [p for p in d["pages"] if p.get("type") == "multiblock"]
                for lang, d in altar_entries.items()}
    check("中英祭坛条目各有 1 页 multiblock 交互预览",
          all(len(v) == 1 for v in mb_pages.values()))
    check("multiblock 页声明 altar id 与眼睛按钮",
          all(p.get("multiblock_id") == "touhou_little_maid:altar"
              and p.get("enable_visualize") is True
              for p in (v[0] for v in mb_pages.values())))
    check("内联 SerializedMultiblock 兜底与 1.12.2 字段名一致",
          all(set(p.get("multiblock", {})) >= {"pattern", "mapping", "symmetrical", "offset"}
              for p in (v[0] for v in mb_pages.values())))

    # 内联 pattern 必须与 MaidAltarStructure.SOUTH 的 38 格逐格一致
    south_src = read("block/MaidAltarStructure.java").split("static final Cell[] SOUTH = {")[1].split("};")[0]
    south = {(int(x), int(y), int(z)): k
             for x, y, z, k in re.findall(r"new Cell\((\d+), (\d+), (\d+), Kind\.(\w+)\)", south_src)}
    pattern = mb_pages["zh_cn"][0]["multiblock"]["pattern"]
    mapping = mb_pages["zh_cn"][0]["multiblock"]["mapping"]
    cells = {}
    anchor = None
    if len(pattern) == 6 and all(len(row) == 8 and all(len(s) == 8 for s in row) for row in pattern):
        for row, strings in enumerate(pattern):
            y = 5 - row
            for x, line in enumerate(strings):
                for z, c in enumerate(line):
                    if c == "0":
                        anchor = (x, y, z)
                    elif c in ("O", "R"):
                        cells[(x, y, z)] = "PILLAR" if c == "O" else "TORII"
    expect = {"O": "minecraft:log", "R": "minecraft:wool[color=red]", " ": "ANY", "0": "AIR"}
    check("pattern 为 6×8×8、mapping 涵盖 O/R/空格/锚点",
          len(pattern) == 6 and mapping == expect and anchor == (4, 0, 7), str(anchor))
    check("内联 pattern 的 38 格与 MaidAltarStructure.SOUTH 逐格一致",
          len(cells) == 38 and cells == south, f"{len(cells)} vs {len(south)}")
    check("中英 multiblock 模板逐字一致",
          mb_pages["zh_cn"][0]["multiblock"] == mb_pages["en_us"][0]["multiblock"])

    zh_text = "\n".join(json.dumps(p, ensure_ascii=False) for p in altar_entries["zh_cn"]["pages"])
    en_text = "\n".join(json.dumps(p, ensure_ascii=False) for p in altar_entries["en_us"]["pages"])
    for token in ["18", "20", "38", "(3,3,7)", "(4,3,0)", "(0,3,3)", "(7,3,4)",
                  "(3,2,3)", "(3,4,3)", "/tlm altar test"]:
        check("双语搭建指引含 " + token, token in zh_text and token in en_text)
    check("中英祭坛条目页面类型序列一致",
          [p["type"] for p in altar_entries["zh_cn"]["pages"]]
          == [p["type"] for p in altar_entries["en_us"]["pages"]])

    registry = strip(read("compat/patchouli/MultiblockRegistry.java"))
    check("反射注册类零 vazkii 编译依赖", "import vazkii" not in registry
          and '"vazkii.patchouli.api.PatchouliAPI"' in registry
          and 'new ResourceLocation(TouhouLittleMaid.MOD_ID, "altar")' in registry)
    check("注册用 makeMultiblock / registerMultiblock",
          '"makeMultiblock"' in registry and '"registerMultiblock"' in registry)
    check("匹配器复用 MaidAltarBuilder 的 isPillar / isTorii",
          "MaidAltarBuilder::isPillar" in registry and "MaidAltarBuilder::isTorii" in registry)
    reg_tpl = registry.split("String[][] TEMPLATE = {")[1].split("};")[0]
    reg_cells = {}
    for row, line in enumerate(re.findall(r'\{([^}]*)\}', reg_tpl)):
        strings = re.findall(r'"([^"]*)"', line)
        for x, s in enumerate(strings):
            for z, c in enumerate(s):
                if c in ("O", "R"):
                    reg_cells[(x, 5 - row, z)] = "PILLAR" if c == "O" else "TORII"
    check("反射注册模板与手册内联模板、SOUTH 布局三方一致",
          reg_cells == cells == south, f"{len(reg_cells)} cells")
    check("主类 onInit 调用 MultiblockRegistry.init()",
          "MultiblockRegistry.init();" in main and "onInit(FMLInitializationEvent" in main)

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

    print("[G] 手册链接/资源/配方覆盖与祭坛闭环")
    book_root = RES / "patchouli_books/memorizable_gensokyo"
    tex_root = RES / "textures/book"
    entries = {}
    for lang in ("zh_cn", "en_us"):
        entries[lang] = {}
        for f in (book_root / lang / "entries").rglob("*.json"):
            rel = f.relative_to(book_root / lang / "entries").with_suffix("").as_posix()
            entries[lang][rel] = json.loads(f.read_text(encoding="utf-8"))

    # $(l:entry#anchor) 全部指向真实存在的条目与页锚点（外链豁免）
    bad_links = []
    link_count = 0
    anchors = {}
    for lang, lang_entries in entries.items():
        for rel, d in lang_entries.items():
            anchors[(lang, rel)] = {p["anchor"] for p in d.get("pages", []) if "anchor" in p}
            for p in d.get("pages", []):
                for token in re.findall(r"\$\(l:([^)]+)\)", json.dumps(p, ensure_ascii=False)):
                    if token.startswith(("http://", "https://")):
                        continue
                    link_count += 1
                    target, _, anchor = token.partition("#")
                    if target not in lang_entries:
                        bad_links.append(f"{lang}:{rel}->{token}")
                    elif anchor and anchor not in anchors.get((lang, target), set()):
                        # 锚点可能在目标条目后面的页面里，等两轮循环填完再统一判
                        pass
    for lang, lang_entries in entries.items():
        for rel, d in lang_entries.items():
            for p in d.get("pages", []):
                for token in re.findall(r"\$\(l:([^)]+)\)", json.dumps(p, ensure_ascii=False)):
                    if token.startswith(("http://", "https://")):
                        continue
                    target, _, anchor = token.partition("#")
                    if anchor and target in lang_entries and anchor not in anchors[(lang, target)]:
                        bad_links.append(f"{lang}:{rel}->{token}(anchor)")
    check(f"全部 {link_count} 个手册内链与锚点有效", not bad_links, str(bad_links[:6]))

    # 图片路径真实存在
    bad_images = []
    for lang, lang_entries in entries.items():
        for rel, d in lang_entries.items():
            for p in d.get("pages", []):
                for img in p.get("images", []):
                    name = img.rsplit("/", 1)[-1]
                    if not name.endswith(".png"):
                        name += ".png"
                    if not (tex_root / name).exists():
                        bad_images.append(f"{lang}:{rel}:{img}")
    check("全部书页图片资源存在", not bad_images, str(bad_images[:6]))

    # 条目级中英一一对应、页面类型序列一致（祭坛条目已在 [F] 检查）
    mismatch = []
    for rel in entries["zh_cn"]:
        if rel not in entries["en_us"]:
            mismatch.append(rel + "(missing en)")
            continue
        a = [p["type"] for p in entries["zh_cn"][rel]["pages"]]
        b = [p["type"] for p in entries["en_us"][rel]["pages"]]
        if a != b:
            mismatch.append(f"{rel}:{len(a)} vs {len(b)}")
    check("全部条目中英页面序列一致", not mismatch, str(mismatch[:6]))

    # 配方索引覆盖 AltarRecipes.ALL 的 45 条，且不使用 1.13+ 标签写法
    recipes_src = read("crafting/AltarRecipes.java")
    recipe_ids = set(re.findall(r'new Entry\("([^"]+)",', recipes_src))
    idx = entries["zh_cn"]["overview/altar_recipes"]
    idx_en = entries["en_us"]["overview/altar_recipes"]
    spot = {p.get("anchor"): p for p in idx["pages"] if p.get("type") == "altar_recipe"}
    spot_en = {p.get("anchor"): p for p in idx_en["pages"] if p.get("type") == "altar_recipe"}
    check("配方索引覆盖全部 45 条祭坛配方（中英一致）",
          len(recipe_ids) == 45 and set(spot) == recipe_ids and set(spot_en) == recipe_ids,
          f"all={len(recipe_ids)} zh={len(spot)} en={len(spot_en)}")
    bad_ings = [aid for aid, p in spot.items() if "#c:" in json.dumps(p)]
    check("配方页材料为 1.12.2 物品/OreDictionary 名（非 1.13+ #c: 标签）", not bad_ings, str(bad_ings[:6]))
    ore_text = []
    for lang in ("zh_cn", "en_us"):
        for f in (RES / "patchouli_books/memorizable_gensokyo" / lang / "entries").rglob("*.json"):
            for pg in json.loads(f.read_text(encoding="utf-8")).get("pages", []):
                if "ore:" in str(pg.get("text", "")):
                    ore_text.append(f.name)
    check("全手册 text 字段不再把 ore: 字符串当纯文本清单展示", not ore_text, str(ore_text[:5]))
    tzh = book_root / "zh_cn/templates/altar_recipe.json"
    ten = book_root / "en_us/templates/altar_recipe.json"
    check("原生模板 templates/altar_recipe.json 中英均存在且含 3×2+1 共 7 个带框/结果 item 组件",
          tzh.is_file() and ten.is_file()
          and sum(1 for c in json.loads(tzh.read_text(encoding="utf-8"))["components"] if c.get("type") == "item") == 8)

    book_meta = json.loads((book_root / "book.json").read_text(encoding="utf-8"))
    check("book.json version >= 3（旧玩家可收到手册更新提示）",
          isinstance(book_meta.get("version"), int) and book_meta["version"] >= 3)

    # 章节跳转映射指向真实条目
    default_book = strip(read("compat/patchouli/OpenDefaultBook.java"))
    mapped = re.findall(r'Map\.entry\("[^"]+",\s*"([^"]+)"\)', default_book) + ["maid/maid_task"]
    bad_entries = [e for e in mapped if e not in entries["zh_cn"]]
    check("任务手册章节映射全部指向真实条目", not bad_entries, str(bad_entries[:6]))
    check("章节跳转用双参 openBookGUI 反射实现",
          "entry != null && params[1].isInstance(entry)" in default_book
          and "OpenDefaultBook.open(event.getTaskId())" in compat)

    # 祭坛命令与交互反馈闭环
    altar_cmd = strip(read("command/CommandMaidAltar.java"))
    events = strip(read("event/MaidAltarEvents.java"))
    builder = strip(read("block/MaidAltarBuilder.java"))
    comp = strip(read("command/TlmCompletionTable.java"))
    check("/tlm altar recipes|recipe 查配方且补全 id",
          '"recipes" -> recipes(sender, args)' in altar_cmd
          and '"recipe" -> recipe(sender, args)' in altar_cmd
          and '"recipes", "recipe"' in comp
          and '"recipe".equals(lower(args[1]))' in comp
          and "AltarRecipeHelp" in altar_cmd)
    check("建造容错扫描 4 朝向 × 38 格",
          "for (MaidAltarStructure.Cell cell : MaidAltarStructure.of(horizontal).cells())" in builder
          and "click.subtract(new BlockPos(cell.x(), cell.y(), cell.z()))" in builder)
    check("满槽重试合成 + 不匹配提示 + 客户端渲染 P 点不足消息",
          "altar.itemCount() == TileEntityMaidAltar.SLOTS" in events
          and "altar.recipe_mismatch" in events
          and "TextComponentTranslation" in events
          and "altar.not_enough_power" in events)
    check("中英语言键含新增祭坛反馈文案",
          "message.touhou_little_maid.altar.recipe_mismatch=" in lang_zh
          and "message.touhou_little_maid.altar.recipe_mismatch=" in lang_en
          and "（需要 %s，当前 %s）" in lang_zh
          and "(need %s, have %s)" in lang_en)

    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
