#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 妖精移植契约校验 (build 127)

固化对齐上游 26.1.2 EntityFairy 的落地：
  A. 实体：EntityMob + AI + 弹幕 + 18发色 + 幼体 + NBT
  B. 生成蛋物品 + 注册（唯一此前未注册的 fairy_spawn_egg）
  C. 渲染 + P点必掉（IHasPowerPoint 语义，幼体双倍）
  D. 资源同步（bedrock 模型/贴图/蛋图标）

不依赖 Minecraft，只读源码与资源。用法: python3 tools/verify_fairy.py
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
RES = ROOT / "src/main/resources/assets/touhou_little_maid"
FAIRY = PKG / "entity/EntityFairy.java"
EGG = PKG / "item/ItemFairySpawnEgg.java"
ITEMS = PKG / "registry/MaidItems.java"
ENTITIES = PKG / "registry/MaidEntities.java"
CLIENT = PKG / "client/ClientProxy.java"
RENDER = PKG / "client/RenderFairy.java"
EVENTS = PKG / "event/MaidAltarEvents.java"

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


def t(path):
    return path.read_text(encoding="utf-8")


def group_entity():
    print("[A] 妖精实体")
    src = t(FAIRY)
    # build153：类声明为容纳 IAnimatable 换行，断言改为「分别包含」而非整串匹配
    check("继承 EntityMob (有 AI/寻路/IMob)",
          "class EntityFairy extends EntityMob" in src and "IRangedAttackMob" in src)
    check("实现 IAnimatable（GeoEntityRenderer 泛型要求）",
          "software.bernie.geckolib3.core.IAnimatable" in src)
    check("远程攻击三连扇形", "for (int i = -1; i <= 1; i++)" in src and "attackEntityWithRangedAttack" in src)
    # build177：弹丸改为 EntityDanmaku（无重力彩色弹），不再是箭矢
    check("弹幕用 EntityDanmaku（不是箭矢）",
          "EntityDanmaku(" in src and "new EntityTippedArrow" not in src)
    check("18 档发色", "TYPE_NAMES" in src and src.count('"') >= 30)
    check("dataManager 存发色+幼体", "DataParameter<Integer> FAIRY_TYPE" in src and "DataParameter<Boolean> BABY" in src)
    check("NBT 读写发色/幼体", 'compound.setInteger("FairyType"' in src and 'compound.setBoolean("IsBaby"' in src)
    check("5% Rick 彩蛋 + 10% 幼体", "nextInt(20) == 0" in src and "nextInt(10) == 0" in src)
    check("悬空无重力", "setNoGravity(true)" in src)
    check("攻击玩家（排除创造/旁观）+ 女仆目标",
          "EntityAINearestAttackableTarget<>(" in src
          and "this, EntityPlayer.class" in src
          and "EntityFairy::isTargetablePlayer" in src
          and "this, EntityMaid.class" in src)


def group_registry():
    print("[B] 生成蛋与注册")
    egg = t(EGG)
    items = t(ITEMS)
    ents = t(ENTITIES)
    check("生成蛋物品类生成 EntityFairy", "new EntityFairy(world)" in egg)
    check("MaidItems 注册 fairy_spawn_egg",
          'configure(new ItemFairySpawnEgg(), "fairy_spawn_egg")' in items)
    check("REGISTERED_IDS 含 fairy_spawn_egg", '"fairy_spawn_egg"' in items)
    check("build() 有 fairy_spawn_egg case", 'case "fairy_spawn_egg" -> FAIRY_SPAWN_EGG;' in items)
    check("实体注册 FAIRY", "EntityEntryBuilder.<EntityFairy>create()" in ents and "FAIRY" in ents)
    all_line = next((l for l in ents.splitlines() if "List<EntityEntry> ALL" in l), "")
    check("ALL 含 FAIRY（顺序无关，允许后续追加新实体）", "FAIRY" in all_line, all_line.strip())


def group_render_power():
    print("[C] 渲染与 P 点")
    client = t(CLIENT)
    render = t(RENDER)
    events = t(EVENTS)
    check("ClientProxy 注册妖精渲染", "RegisterEntityRenderingHandler" in client.replace(" ", "") or "registerEntityRenderingHandler" in client)
    check("RenderFairy 用精灵渲染 (零崩溃风险)", "RenderSnowball<EntityFairy>" in render)
    check("渲染用妖精蛋图标", "MaidItems.FAIRY_SPAWN_EGG" in render)
    check("妖精死亡必掉 P 点专用分支", "EntityFairy" in events and "fairyTotal" in events)
    check("幼体双倍 P 点", 'isBaby() ? 2 : 1' in events)
    check("普通怪概率掉落逻辑保留", "POWER_MOB_CHANCE" in events and "spawnPowerPoints(entity, total)" in events)


def group_resources():
    print("[D] 资源")
    check("蛋物品模型存在", (RES / "models/item/fairy_spawn_egg.json").exists())
    check("蛋图标存在", (RES / "textures/item/fairy_spawn_egg.png").exists())
    for m in ("maid_fairy", "baby_maid_fairy", "new_maid_fairy"):
        check(f"bedrock 模型 {m}.json", (RES / f"models/bedrock/entity/{m}.json").exists())
    check("发色贴图目录 maid_fairy", (RES / "textures/bedrock/entity/maid_fairy").is_dir())
    check("en_us 有妖精蛋本地化",
          "item.touhou_little_maid.fairy_spawn_egg.name" in t(RES / "lang/en_us.lang"))
    check("zh_cn 有妖精蛋本地化",
          "item.touhou_little_maid.fairy_spawn_egg.name" in t(RES / "lang/zh_cn.lang"))


def main():
    group_entity()
    group_registry()
    group_render_power()
    group_resources()
    print(f"\nVERDICT: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
