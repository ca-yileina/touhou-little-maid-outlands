#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r48 祭坛补完专项门禁。

覆盖本轮新增/修复（只读源码与资源，不依赖 Minecraft）：
  A. /tlm altar recipes 参数解析（页码 / 关键词 / 非法页码）
  B. Patchouli makeMultiblock 反射参数形状（Object[] 打包）
  C. 短配方反馈（canStillComplete、actual count 文案、任意已占槽重试）
  D. 周期结构校验（TE update + 延迟散架）、onBlockBreak 判 isCanceled、去 isBlockLoaded 阻断
  E. reborn_maid 只读预校验（空胶片/他人胶片拒绝且不扣 P、不清料）、REBORN_MAID 成就与 JSON
  F. 祭坛音效资源（block.altar_craft + 2 个 ogg + 注册）、取出/拆散音对齐、渲染参数、启动死配方检查
  G. 手册/配方一致性（drown_protect_bauble 鱼、羊毛色号）与配方数量分布
  H. 结构数据（4 朝向各 38 格、6 柱顶、偏移映射）

用法: python3 tools/verify_altar_r48.py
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
    print("[A] /tlm altar recipes 参数解析")
    help_src = read("crafting/AltarRecipeHelp.java")
    cmd = strip(read("command/CommandMaidAltar.java"))
    check("AltarRecipeHelp 提供 parseRecipesQuery（页码/关键词/非法页码）",
          "public record RecipesQuery(String search, int page, boolean badPage)" in help_src
          and "public static RecipesQuery parseRecipesQuery(String[] args)" in help_src
          and "Integer.parseInt" in help_src)
    check("recipes() 改用 parseRecipesQuery 且不再从 args[3] 读页码",
          "AltarRecipeHelp.parseRecipesQuery(args)" in cmd
          and "args[3]" not in cmd[cmd.find("private static void recipes("):cmd.find("private static void recipe(")])
    check("recipes() 非法页码给出用法提示",
          "q.badPage()" in cmd and "页码必须是数字" in cmd)

    print("[B] Patchouli makeMultiblock 反射")
    mreg = strip(read("compat/patchouli/MultiblockRegistry.java"))
    check("makeMultiblock 把变参打包成单个 Object[] 实参",
          "static Object[] makeMultiblockArgs(Object[][] template, Object... pairs)" in mreg
          and "return new Object[]{template, pairs};" in mreg
          and "makeMultiblockArgs(TEMPLATE, pairs)" in mreg)
    check("反射失败改为 warn 日志而非静默 debug 吞掉",
          'LOGGER.warn("[TLM/patchouli] makeMultiblock 调用失败: {}", t.toString());' in mreg)

    print("[C] 短配方反馈")
    craft = read("crafting/AltarCrafting.java")
    events = strip(read("event/MaidAltarEvents.java"))
    check("AltarCrafting 提供 canStillComplete + fitsAsSubset 回溯",
          "public static boolean canStillComplete(ItemStack[] slots)" in craft
          and "private static boolean fitsAsSubset(" in craft)
    put = events[events.find("private static void putInItem"):events.find("private static boolean tryCraft")]
    check("已占用柱顶再次右键统一尝试 tryCraft（不再只判 6 槽全满）",
          "tryCraft(world, altar, player);" in put
          and "itemCount() == TileEntityMaidAltar.SLOTS" not in put)
    check("不匹配提示改用实际件数 + 配方最大件数双参数",
          "AltarRecipeHelp.maxIngredients(AltarRecipes.ALL)" in events
          and 'String.valueOf(altar.itemCount())' in events)
    check("canStillComplete 也触发不匹配反馈",
          "|| !AltarCrafting.canStillComplete(slots)" in events)
    zh = (RES / "lang/zh_cn.lang").read_text(encoding="utf-8")
    en = (RES / "lang/en_us.lang").read_text(encoding="utf-8")
    check("recipe_mismatch 双语不再写死「6 个柱顶已放满」",
          "6 个柱顶已放满" not in zh and "All 6 pillar tops" not in en
          and "altar.recipe_mismatch=当前已放 %s 件材料" in zh
          and "altar.recipe_mismatch=Placed %s ingredient(s)" in en)

    print("[D] 结构校验与破坏容错")
    te = read("block/TileEntityMaidAltar.java")
    builder = read("block/MaidAltarBuilder.java")
    check("TE 实现 ITickable 且 20 tick 周期 validate",
          "implements net.minecraft.util.ITickable" in te
          and "public void update()" in te
          and "this.validateTimer < 20" in te
          and "MaidAltarBuilder.validate(this.world, this)" in te)
    check("失效时经 server.addScheduledTask 延迟 teardown（不边遍历边改）",
          "addScheduledTask(() -> {" in te and "pendingTeardown" in te
          and "MaidAltarBuilder.teardown(this.world, this, true)" in te)
    check("onBlockBreak 先判 event.isCanceled()",
          "public void onBlockBreak(BlockEvent.BreakEvent event)" in events
          and events.find("event.isCanceled()") < events.find("findByStructurePos(world, event.getPos())"))
    altar_at = builder[builder.find("private static TileEntityMaidAltar altarAt"):]
    altar_at_body = altar_at[:altar_at.find("// 拆除")]
    check("altarAt 不再用 isBlockLoaded 阻断跨 chunk 查找",
          "isBlockLoaded(" not in altar_at_body
          and "TileEntity te = world.getTileEntity(core);" in altar_at_body)
    check("getMaxRenderDistanceSquared 放宽到 128²",
          "public double getMaxRenderDistanceSquared()" in te and "128.0D * 128.0D" in te)

    print("[E] reborn_maid 预校验与成就")
    check("reborn_maid 合成前校验胶片数据与 owner（失败不扣 P/不清料）",
          'film == null || !com.github.tartaricacid.touhoulittlemaid.item.MaidStore.hasMaid(film)' in events
          and "MaidStore.storedOwner(film)" in events
          and "tooltips.touhou_little_maid.film.no_data.desc" in events
          and "tooltips.touhou_little_maid.smart_slab.not_your_maid" in events)
    check("预校验在 MaidPower.consume 之前",
          events.find("MaidStore.storedOwner(film)") < events.find("MaidPower.consume(player, recipe.power())"))
    check("MaidStore 提供 storedOwner 只读解析",
          "public static UUID storedOwner(ItemStack stack)" in read("item/MaidStore.java"))
    check("合成不再重复触发 BUILD_ALTAR，reborn 成功触发 REBORN_MAID",
          "MaidAchievements.trigger(player, MaidAchievements.BUILD_ALTAR)" not in events
          and "MaidAchievements.REBORN_MAID" in events)
    reborn = RES / "advancements/maid_base/reborn_maid.json"
    check("reborn_maid 成就 JSON 存在且事件/图标合法",
          reborn.is_file()
          and '"event": "reborn_maid"' in reborn.read_text(encoding="utf-8")
          and '"item": "touhou_little_maid:film"' in reborn.read_text(encoding="utf-8"))
    check("找胶片时只认 MaidStore.hasMaid，空胶片不降级成新女仆",
          "private static boolean spawnMaid(World world, BlockPos pos, AltarRecipes.Entry recipe," in events
          and 'if ("reborn_maid".equals(recipe.id()))' in events
          and "spawnResult" in events)

    print("[F] 音效 / 粒子 / 渲染 / 启动自检")
    sounds = json.loads((RES / "sounds.json").read_text(encoding="utf-8"))
    check("sounds.json 含 block.altar_craft（2 个 ogg）",
          "block.altar_craft" in sounds
          and len(sounds["block.altar_craft"].get("sounds", [])) == 2)
    check("两段祭坛合成 ogg 已随资源落地",
          (RES / "sounds/block/altar_craft_1.ogg").is_file()
          and (RES / "sounds/block/altar_craft_2.ogg").is_file())
    regs = read("registry/MaidRegistries.java")
    check("MaidRegistries 注册 ALTAR_CRAFT（RegistryEvent.Register<SoundEvent>）",
          "ALTAR_CRAFT" in regs and "RegistryEvent.Register<net.minecraft.util.SoundEvent>" in regs)
    check("合成播 altar_craft、取出用 ITEMFRAME_REMOVE_ITEM、拆散用 beacon.deactivate",
          "altarCraftSound()" in events
          and "ENTITY_ITEMFRAME_REMOVE_ITEM" in events
          and "block.beacon.deactivate" in builder)
    check("合成粒子对齐上游 5 轮高斯 CLOUD+SMOKE",
          "for (int i = 0; i < 5; i++)" in events and "nextGaussian() * 0.02D" in events
          and "CRAFT_PARTICLES" not in events)
    render = read("client/RenderMaidAltar.java")
    check("漂浮参数对齐上游 1.25 / 0.1 / time-10 度",
          "FLOAT_HEIGHT = 1.25D" in render and "FLOAT_AMPLITUDE = 0.10D" in render
          and "time / 10.0D" in render)
    mainsrc = read("TouhouLittleMaid.java")
    check("服务端启动检查 deadIngredients 并 warn",
          "AltarCrafting.deadIngredients()" in mainsrc
          and "[TLM/altar] 发现" in mainsrc)

    print("[G] 配方与手册一致性")
    recipes_src = read("crafting/AltarRecipes.java")
    entries = re.findall(r'new Entry\("([^"]+)",\s*([\d.]+)f', recipes_src)
    check("配方数 = 45", len(entries) == 45, str(len(entries)))
    ids = [e[0] for e in entries]
    powers = [float(e[1]) for e in entries]
    check("power 范围 0.1~0.5 且 45 条无重复 id",
          all(0.1 <= p <= 0.5 for p in powers) and len(set(ids)) == 45)
    # 每条配方材料件数：2/3/6 分布
    chunks = re.split(r'\n\s*new Entry\(', recipes_src)[1:]
    counts = []
    for ch in chunks:
        m = re.search(r'List\.of\((.*)', ch, re.S)
        if not m:
            counts.append(0)
            continue
        body = m.group(1)
        n = len(re.findall(r'Ing\.(?:item|ore)\(', body[:body.find('))\n') if body.find('))\n') > 0 else len(body)]))
        counts.append(n)
    dist = {c: counts.count(c) for c in set(counts)}
    check("存在 2 件与 3 件短配方（2 件 >= 8，3 件 >= 1），其余 6 件",
          dist.get(2, 0) >= 8 and dist.get(3, 0) >= 1 and dist.get(6, 0) >= 30, str(dist))
    zh_idx = json.loads((BOOK / "zh_cn/entries/overview/altar_recipes.json").read_text(encoding="utf-8"))
    en_idx = json.loads((BOOK / "en_us/entries/overview/altar_recipes.json").read_text(encoding="utf-8"))
    zh_pages = {p.get("anchor"): p for p in zh_idx["pages"] if p.get("type") == "altar_recipe"}
    en_pages = {p.get("anchor"): p for p in en_idx["pages"] if p.get("type") == "altar_recipe"}
    check("中英手册 altar_recipe 页锚点 = 45 条配方",
          set(zh_pages) == set(ids) and set(en_pages) == set(ids))
    def ing_text(p):
        return " ".join(p.get(f"item{i}", "") for i in range(6) if p.get(f"item{i}", ""))
    def ing_count(p):
        return sum(1 for i in range(6) if p.get(f"item{i}", ""))
    check("手册 drown_protect_bauble 材料格含鱼与熟鱼（不再是书）",
          "minecraft:fish" in ing_text(zh_pages["drown_protect_bauble"])
          and "minecraft:cooked_fish" in ing_text(zh_pages["drown_protect_bauble"])
          and "minecraft:book" not in ing_text(zh_pages["drown_protect_bauble"]))
    for bid, meta in (("black_maid_bed", 15), ("blue_maid_bed", 11), ("green_maid_bed", 13),
                      ("pink_maid_bed", 6), ("purple_maid_bed", 10), ("white_maid_bed", 0),
                      ("yellow_maid_bed", 4)):
        if bid in zh_pages:
            needle = f"minecraft:wool:{meta}" if meta != 0 else "minecraft:wool"
            check(f"手册 {bid} 材料格羊毛色号正确 ({needle})", needle in ing_text(zh_pages[bid]))
    check("45 条配方页 note 均为短文本（不含 ore: 原始字符串或过长说明）",
          all("ore:" not in p.get("note", "") and len(p.get("note", "")) <= 36 for p in zh_pages.values())
          and all(len(p.get("note", "")) <= 60 for p in en_pages.values()))
    check("45 条配方页材料格数量与 2~6 件配方一致（drown=6, black_bed=2）",
          ing_count(zh_pages["drown_protect_bauble"]) == 6
          and ing_count(zh_pages["black_maid_bed"]) == 2
          and all(1 <= ing_count(p) <= 6 for p in zh_pages.values()))
    check("45 条配方页标题已本地化（无英文 snake_case 原始 ID）",
          all(p.get("header") != a for a, p in zh_pages.items()
              if a not in ("spawn_box", "reborn_maid", "spawn_lightning_bolt"))
          and all("_" not in p.get("header", "") for p in zh_pages.values()))
    check("手册 multiblocks_altar 中文说明改为 2~6 件",
          "2~6 件" in (BOOK / "zh_cn/entries/overview/multiblocks_altar.json").read_text(encoding="utf-8"))
    check("手册 multiblocks_altar 英文说明改为 2~6",
          "2~6" in (BOOK / "en_us/entries/overview/multiblocks_altar.json").read_text(encoding="utf-8"))

    print("[H] 结构数据")
    struct = read("block/MaidAltarStructure.java")
    for facing in ("NORTH", "SOUTH", "EAST", "WEST"):
        block = struct.split(f"static final Cell[] {facing} = {{")[1].split("};")[0]
        cells = re.findall(r'new Cell\((\d+), (\d+), (\d+), Kind\.(\w+)\)', block)
        tops = [c for c in cells if c[1] == "2" and c[3] == "PILLAR"]
        check(f"{facing} 布局 38 格 / 6 柱顶", len(cells) == 38 and len(tops) == 6,
              f"cells={len(cells)} tops={len(tops)}")
    check("BY_FACING 偏移表 4 项齐全",
          "BY_FACING[0] = new Layout(-4, -3, 0, NORTH);" in struct
          and "BY_FACING[1] = new Layout(0, -3, -3, WEST);" in struct
          and "BY_FACING[2] = new Layout(-3, -3, -7, SOUTH);" in struct
          and "BY_FACING[3] = new Layout(-7, -3, -4, EAST);" in struct)
    check("CENTRE (3,2,3) / CORE_DY 4 常量",
          "CENTRE_DX = 3;" in struct and "CENTRE_DY = 2;" in struct
          and "CENTRE_DZ = 3;" in struct and "CORE_DY = 4;" in struct)

    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
