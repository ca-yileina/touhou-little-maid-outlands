#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r36 显示修复 + 墓碑功能门禁（源码/资源锚定，非行为自证）。

A. 信标/稻草人：BlockTwoHigh 声明 CUTOUT 渲染层（透明图集不再画成黑块）
B. 书架/电脑/键盘：改用上游 26.1.2 Bedrock 3D 模型（RenderJoyDecor + 编译 quad + 256 图集）
C. 家具/床编译器：gen_v96 / gen_bedrock_furniture 遗留的旋转/偏移缺陷由
   compile_bedrock_quads.py 取代；编译产物通过「上游 Java 链逐点」数值校验
D. 御币：GUI 2D 图标 + 手持 3D 模型分派（GoheiInHandModels + *_in_hand 模型/贴图）
E. 墓碑：EntityTombstone + 渲染器 + 注册 + EntityMaid.onDeath 搬运 + 白狐卷轴扫描
"""
from __future__ import annotations

import json
import math
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "src/main/resources/assets/touhou_little_maid"
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
UP = ROOT.parent / "26.1.2"
PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + ("  — " + detail if detail else ""))


def read(p):
    p = Path(p)
    return p.read_text(encoding="utf-8") if p.is_file() else ""


def main():
    print("[A] 信标/稻草人 CUTOUT 渲染层")
    two = read(JAVA / "block/BlockTwoHigh.java")
    check("BlockTwoHigh 覆写 canRenderInLayer",
          "canRenderInLayer" in two and "BlockRenderLayer.CUTOUT" in two)

    print("[B] 书架/电脑/键盘 Bedrock 3D 模型")
    for name in ("bookshelf", "computer", "keyboard"):
        quad = RES / "models/bedrock_furniture/joy" / (name + ".json")
        tex = RES / "textures/bedrock_furniture/joy" / (name + ".png")
        check(f"{name} 编译 quad 存在且非空",
              quad.is_file() and json.loads(quad.read_text("utf-8")).get("quad_count", 0) > 0)
        check(f"{name} 图集贴图存在", tex.is_file())
        block = read(JAVA / f"block/Block{'Bookshelf' if name == 'bookshelf' else 'Computer' if name == 'computer' else 'Keyboard'}.java")
        check(f"{name} 方块改为 INVISIBLE（TESR 绘制）",
              "EnumBlockRenderType.INVISIBLE" in block)
        model = json.loads((RES / "models/block" / (name + ".json")).read_text("utf-8"))
        check(f"{name} 旧占位 block model 已清空 elements", model.get("elements") == [])
    joy = read(JAVA / "client/RenderJoyDecor.java")
    # 26.1 Direction.get2DDataValue 与 1.12.2 getHorizontalIndex 同值（南0/西1/北2/东3），
    # JoyRenderer 的 GL 角 = 180 - d*90：南180 / 西90 / 北0 / 东-90
    check("RenderJoyDecor 绘制 joy/<id> 模型并旋转朝向",
          'BedrockFurnitureModel.get("joy/" + id)' in joy
          and "case NORTH -> 0.0F;" in joy and "case SOUTH -> 180.0F;" in joy
          and "case WEST -> 90.0F;" in joy and "case EAST -> -90.0F;" in joy)
    bed = read(JAVA / "client/RenderMaidBed.java")
    check("RenderMaidBed 对非床 TileEntityJoy 转发 RenderJoyDecor",
          "JOY_DECOR" in bed and "JOY_DECOR.render" in bed)
    check("RenderMaidBed 朝向角 = -d*90（南0/西-90/北180/东90）",
          "case NORTH -> 180.0F;" in bed and "case SOUTH -> 0.0F;" in bed
          and "case WEST -> -90.0F;" in bed and "case EAST -> 90.0F;" in bed)

    print("[C] 编译器精确性（Java model 空间 + 上游 pose）")
    comp = read(ROOT / "tools/compile_bedrock_quads.py")
    check("编译器使用 bone_chain_matrix（convertPivot/convertOrigin 语义）",
          "bone_chain_matrix" in comp and "rot_zyx" in comp and "PERFACE_JSON_KEY" in comp)
    furns = json.loads((RES / "models/bedrock_furniture/snack_cabinet.json").read_text("utf-8"))
    xs = [p[0] for q in furns["quads"] for p in q["v"]]
    zs = [p[2] for q in furns["quads"] for p in q["v"]]
    check("snack_cabinet 以方块中心为轴（x/z 居中，不再整体偏 -0.5）",
          0.0 <= min(xs) < 0.1 and 0.9 < max(xs) <= 1.0
          and -0.1 < min(zs) < 0.1 and 0.9 < max(zs) < 1.1,
          f"x[{min(xs):.2f},{max(xs):.2f}] z[{min(zs):.2f},{max(zs):.2f}]")
    garage = json.loads((RES / "models/bedrock_furniture/garage_kit.json").read_text("utf-8"))
    gxs = [p[0] for q in garage["quads"] for p in q["v"]]
    gzs = [p[2] for q in garage["quads"] for p in q["v"]]
    check("garage_kit 底座居中于方块中心",
          abs((min(gxs) + max(gxs)) / 2 - 0.5) < 0.01 and abs((min(gzs) + max(gzs)) / 2 - 0.5) < 0.01)
    fgr = read(JAVA / "client/RenderBedrockFurniture.java")
    check("garage_kit 应用上游 0.5 缩放与 0.25 平移",
          'GlStateManager.translate(x + 0.25D, y, z + 0.25D)' in fgr and "scale(0.5D, 0.5D, 0.5D)" in fgr)

    print("[D] 御币 GUI 2D + 手持 3D 模型")
    for name in ("hakurei_gohei", "sanae_gohei"):
        hm = RES / "models/item" / (name + "_in_hand.json")
        ht = RES / "textures/item" / (name + "_in_hand.png")
        check(f"{name} in-hand 模型存在且有 elements",
              hm.is_file() and len(json.loads(hm.read_text("utf-8")).get("elements", [])) > 0)
        check(f"{name} in-hand 贴图存在（64×64）",
              ht.is_file() and ht.stat().st_size > 0)
        base = json.loads((RES / "models/item" / (name + ".json")).read_text("utf-8"))
        check(f"{name} GUI 模型仍为 item/handheld 2D 图标",
              base.get("parent") == "item/handheld")
    gohei = read(JAVA / "client/GoheiInHandModels.java")
    check("GoheiInHandModels 在 ModelBakeEvent 按 GUI 分派 2D / 其他 3D",
          "ModelBakeEvent" in gohei and "TransformType.GUI" in gohei
          and 'wrap(event, "hakurei_gohei", "hakurei_gohei_in_hand")' in gohei
          and 'wrap(event, "sanae_gohei", "sanae_gohei_in_hand")' in gohei)
    reg = read(JAVA / "client/ItemModelRegistrar.java")
    check("ItemModelRegistrar 注册 in-hand 变体名", "GoheiInHandModels.registerVariants()" in reg)

    print("[E] 墓碑功能")
    tomb = read(JAVA / "entity/EntityTombstone.java")
    check("EntityTombstone extends Entity 且 256 槽",
          "class EntityTombstone extends Entity" in tomb and "MAX_SLOTS = 256" in tomb)
    check("墓碑不可推/不可破坏/不移动",
          "public void move(" in tomb and "canBePushed()" in tomb
          and "attackEntityFrom(DamageSource source, float amount)" in tomb
          and "onStruckByLightning" in tomb)
    check("墓碑可取回：主人或 conversion tool + 背包预检 + 潜行强制",
          "MaidItems.OWNER_CONVERSION_TOOL" in tomb and "canFitAll(player, stacks)" in tomb
          and "player.isSneaking()" in tomb
          and "tombstone.player_inventory_full.1" in tomb
          and "tombstone.not_yours.2" in tomb)
    check("墓碑 NBT 键 OwnerId/TombstoneItems/MaidName",
          '"OwnerId"' in tomb and '"TombstoneItems"' in tomb and '"MaidName"' in tomb)
    ents = read(JAVA / "registry/MaidEntities.java")
    check("MaidEntities 注册 tombstone (id 9)，tracker 10",
          'new ResourceLocation(TouhouLittleMaid.MOD_ID, "tombstone"), 9' in ents
          and ".tracker(10, 10, false)" in ents and "FISHING_HOOK, TOMBSTONE" in ents)
    render = read(JAVA / "client/RenderTombstone.java")
    check("RenderTombstone 维度贴图 + 名字标签 1.6/1.85 + 64 格",
          "tombstone_the_nether.png" in render and "tombstone_the_end.png" in render
          and "DISPLAY_TAG_Y = 1.6D" in render and "MAID_NAME_Y = 1.85D" in render
          and "NAME_SHOW_DISTANCE = 64" in render
          and "entity.touhou_little_maid.tombstone.display" in render)
    proxy = read(JAVA / "client/ClientProxy.java")
    check("ClientProxy 注册 RenderTombstone", "RenderTombstone.FACTORY" in proxy)
    check("墓碑编译模型/5 张贴图入包",
          (RES / "models/bedrock_furniture/entity/tombstone.json").is_file()
          and all((RES / f"textures/bedrock/entity/tombstone/tombstone_{d}.png").is_file()
                  for d in ("overworld", "the_nether", "the_end", "twilight_forest", "aether")))
    for f in ("zh_cn.lang", "en_us.lang"):
        lang = read(RES / "lang" / f)
        check(f"{f} 含 tombstone 语言键",
              "entity.touhou_little_maid.tombstone.display" in lang
              and "message.touhou_little_maid.tombstone.not_yours.1" in lang
              and "fox_scroll.white_tombstone" in lang)
    maid = read(JAVA / "entity/EntityMaid.java")
    check("EntityMaid.onDeath 生成墓碑并在清空后放入胶片",
          "MaidTombstones.build(this, ownerId)" in maid
          and "tombstone.insertItem(film)" in maid
          and "MaidTombstones.sendDeathPosition" in maid)
    mt = read(JAVA / "entity/MaidTombstones.java")
    check("MaidTombstones 搬运背包/装备/饰品/背包物品 + 消失诅咒 + 坐标消息",
          "getMaidInventory()" in mt and "getMaidEquipment()" in mt
          and "getMaidBauble()" in mt and "MAID_BACKPACK_SMALL" in mt
          and "hasVanishingCurse" in mt and "showDeathMessages" in mt)
    fox = read(JAVA / "item/ItemFoxScroll.java")
    check("白狐卷轴扫描附近墓碑", "EntityTombstone" in fox and "white_tombstone" in fox)

    print("[F] r37 收尾：神龛屋顶/朝向 / 远处消失(剔除盒+距离) / 死亡坐标消息")
    # F1 神龛屋顶是「中间高、两侧低」的山形顶（Bedrock z 轴旋转取反后才成立）
    shrine = json.loads((RES / "models/block/shrine.json").read_text("utf-8"))
    roof_bad = []
    for el in shrine["elements"]:
        rot = el.get("rotation")
        if not (rot and rot.get("axis") == "z"):
            continue
        ox, oy = rot["origin"][0], rot["origin"][1]
        a = math.radians(rot["angle"])
        c, sn = math.cos(a), math.sin(a)
        corners = []
        for x in (el["from"][0], el["to"][0]):
            for y in (el["from"][1], el["to"][1]):
                dx, dy = x - ox, y - oy
                corners.append(((ox + dx * c - dy * sn) / 16.0, (oy + dx * sn + dy * c) / 16.0))
        # 屋脊端（靠中间 x≈0.5）必须高于檐口端（最外侧）
        ys = sorted(corners, key=lambda p_: abs(p_[0] - 0.5))
        if not (ys[0][1] > ys[-1][1] + 0.15):
            roof_bad.append((rot["angle"], corners))
    check("神龛屋顶两片斜坡为山形（屋脊高于檐口，非 V 形蝴蝶顶）",
          len([e for e in shrine["elements"] if e.get("rotation")]) == 2 and not roof_bad,
          str(roof_bad))
    sb = json.loads((RES / "blockstates/shrine.json").read_text("utf-8"))["variants"]
    check("shrine 方块状态朝向与上游 180-d*90 一致（north=0/east=90/south=180/west=270）",
          "y" not in sb["facing=north"] and sb["facing=east"].get("y") == 90
          and sb["facing=south"].get("y") == 180 and sb["facing=west"].get("y") == 270)
    gen = read(ROOT / "tools/gen_v90_block_fix.py")
    check("gen_v90 神龛转换已对 z 轴旋转角取反（重跑不会回退成蝴蝶顶）",
          '"angle": -rot[2]' in gen)

    # F2 远处消失：TESR 的 getMaxRenderDistanceSquared 放宽到 128 格 + 剔除盒放大
    for cls, lo, hi in (("TileEntityJoy", "- 2.5D", "+ 3.5D"),
                        ("TileEntityMaidStorage", "- 3.5D", "+ 4.5D"),
                        ("TileEntityMaidShrine", "- 0.5D", "+ 1.5D")):
        src = read(JAVA / "block" / (cls + ".java"))
        check(f"{cls} 覆写 getMaxRenderDistanceSquared=128²",
              "getMaxRenderDistanceSquared" in src and "128.0D * 128.0D" in src)
        check(f"{cls} 覆写 getRenderBoundingBox（超出 1×1×1）",
              "getRenderBoundingBox" in src and lo in src and hi in src)

    # F3 女仆死亡坐标消息：dim 用命名空间 ID + 可翻译文案
    mt2 = read(JAVA / "entity/MaidTombstones.java")
    check("MaidTombstones.dimensionId 输出 minecraft:overworld/the_nether/the_end",
          "minecraft:overworld" in mt2 and "minecraft:the_nether" in mt2
          and "minecraft:the_end" in mt2 and "dimensionId(maid)" in mt2)
    check("死亡坐标消息用翻译键 + 灰色样式而非裸调试串",
          "message.touhou_little_maid.tombstone.death_position" in mt2
          and "new TextComponentTranslation(" in mt2 and "TextFormatting.GRAY" in mt2)
    check("死亡提示含可读女仆称呼与本地化维度名（r51）",
          "maidDisplayName(maid)" in mt2 and "dimensionText(maid, dimId)" in mt2
          and "tombstone.death_maid_custom" in mt2)
    for f in ("zh_cn.lang", "en_us.lang"):
        lang = read(RES / "lang" / f)
        line = lang.split("message.touhou_little_maid.tombstone.death_position=")[1].split("\n")[0] \
            if "message.touhou_little_maid.tombstone.death_position=" in lang else ""
        check(f"{f} 含 message.touhou_little_maid.tombstone.death_position（6 个位置参数）",
              all(f"%{i}$s" in line for i in range(1, 7)))
        kw = ("墓碑", "白狐卷轴") if f == "zh_cn.lang" else ("tombstone", "White Fox Scroll")
        check(f"{f} 死亡提示含墓碑与白狐卷轴关键词",
              all(k in line for k in kw))

    print(f"\nRESULT: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
