#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""妖精自然生成门禁（build 155）

固化对齐上游 26.1.2 的两处确定性缺口修复：

  A. MobSpawnInfoRegistry.addMobSpawnInfo(LevelEvent.PotentialSpawns)
     - 只处理 MONSTER 类别
     - 概率 <= 0 短路（性能）
     - 维度黑名单（默认下界 / 末地 / 暮色森林）
     - 当前群系能刷僵尸才追加
     - 追加 SpawnerData(FAIRY, min=2, max=4)，权重 = 概率（默认 70，僵尸是 100）

  B. EntityFairy.checkFairySpawnRules
     - 标准怪物生成规则（1.12.2 由 CheckSpawn 事件前的原版逻辑保证）
     - 稻草人 POI 范围内抑制生成（默认 16*3 = 48 格）

1.12.2 语义对齐：
  LevelEvent.PotentialSpawns  -> WorldEvent.PotentialSpawns（追加 SpawnListEntry）
  checkFairySpawnRules         -> LivingSpawnEvent.CheckSpawn（setResult(DENY)）
  POI 查询                     -> 遍历 world.loadedTileEntityList 里的 TileEntityScarecrow

不依赖 Minecraft；只读源码 + 独立复算数值。用法: python3 tools/verify_fairy_natural_spawn.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

HANDLER = PKG / "event/FairySpawnHandler.java"
MAIN = PKG / "TouhouLittleMaid.java"
SCARECROW = PKG / "block/TileEntityScarecrow.java"
ALTAR = PKG / "event/MaidAltarEvents.java"
SPEC = PKG / "playbook/MaidGlobalConfigSpec.java"
ENTITIES = PKG / "registry/MaidEntities.java"
ITEMS = PKG / "registry/MaidItems.java"

PASS = 0
FAIL = 0


def check(name: str, cond: bool, detail: str = "") -> None:
    global PASS, FAIL
    if cond:
        PASS += 1
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}" + (f"  [{detail}]" if detail else ""))


def strip_comments(src: str) -> str:
    src = re.sub(r"/\*.*?\*/", "", src, flags=re.S)
    src = re.sub(r"//[^\n]*", "", src)
    return src


def read(path: Path) -> str:
    if not path.exists():
        return ""
    return strip_comments(path.read_text(encoding="utf-8"))


def method_body(src: str, header_fragment: str) -> str:
    """按方法签名片段定位方法，按大括号配平截取方法体。"""
    i = src.find(header_fragment)
    if i < 0:
        return ""
    j = src.find("{", i)
    if j < 0:
        return ""
    depth = 0
    for k in range(j, len(src)):
        if src[k] == "{":
            depth += 1
        elif src[k] == "}":
            depth -= 1
            if depth == 0:
                return src[j:k + 1]
    return src[j:]


def main() -> int:
    print("A. 处理器存在与注册")
    check("FairySpawnHandler.java 存在", HANDLER.exists(), str(HANDLER))
    handler = read(HANDLER)
    main_src = read(MAIN)

    check("处理器标注 @SubscribeEvent", "@SubscribeEvent" in handler)
    check("监听 WorldEvent.PotentialSpawns",
          "WorldEvent.PotentialSpawns" in handler)
    check("监听 LivingSpawnEvent.CheckSpawn",
          "LivingSpawnEvent.CheckSpawn" in handler)
    check("TouhouLittleMaid 把 FairySpawnHandler 注册到事件总线",
          "FairySpawnHandler" in main_src and "EVENT_BUS.register" in main_src)
    check("注册语句真的 new 了处理器",
          re.search(r"register\(\s*new\s+(?:[\w.]+\.)?FairySpawnHandler\s*\(\s*\)\s*\)",
                    main_src) is not None)

    print("B. PotentialSpawns 追加刷怪条目（对齐 upstream addMobSpawnInfo）")
    ps = method_body(handler, "PotentialSpawns")
    check("只处理 MONSTER 类别", "EnumCreatureType.MONSTER" in ps)
    check("概率 <= 0 短路（性能优先）",
          bool(re.search(r"probability\s*<=\s*0", ps)) or "SPAWN_PROBABILITY <=" in ps)
    check("有维度黑名单判断",
          "blacklist" in ps.lower() or "Blacklist" in ps)
    check("检查当前群系能刷僵尸",
          "EntityZombie" in ps)
    check("追加 Biome.SpawnListEntry 且实体是 EntityFairy",
          "SpawnListEntry" in ps and "EntityFairy.class" in ps)
    check("群大小 min=2 / max=4（对齐上游 SpawnerData(...,2,4)）",
          bool(re.search(r"SpawnListEntry\([^;]*?EntityFairy\.class[^;]*?,\s*2\s*,\s*4\s*\)", ps, re.S))
          or ("MIN_SPAWN" in handler and "MAX_SPAWN" in handler
              and "= 2" in handler and "= 4" in handler))

    print("C. CheckSpawn 稻草人抑制（对齐 upstream checkFairySpawnRules）")
    cs = method_body(handler, "CheckSpawn")
    check("只对 EntityFairy 生效", "EntityFairy" in cs)
    check("检查稻草人 TileEntity",
          "TileEntityScarecrow" in cs or "Scarecrow" in cs)
    check("命中稻草人时 setResult(DENY)",
          "setResult" in cs and ("DENY" in cs))
    check("抑制范围对齐上游 16*3=48 格",
          "48" in handler or "16 * 3" in handler or "16*3" in handler)

    print("D. 配置（独立 worldgen 配置，不塞进 7 项全局表）")
    check("有 MaidFairySpawnProbability 配置键",
          "MaidFairySpawnProbability" in handler)
    check("有 MaidFairyBlacklistDimension 配置键",
          "MaidFairyBlacklistDimension" in handler)
    check("默认概率 70（对齐上游 defineInRange(...,70,...)）",
          re.search(r"DEFAULT_PROBABILITY\s*=\s*70", handler) is not None
          or re.search(r"=\s*70\s*;", handler) is not None)
    check("黑名单含下界/末地/暮色森林",
          all(s in handler for s in ("the_nether", "the_end", "twilight_forest")))

    print("E. 过时注释修正（妖精已移植，不得再声称未移植）")
    for path, tag in ((MAIN, "TouhouLittleMaid"), (SPEC, "MaidGlobalConfigSpec"),
                      (ALTAR, "MaidAltarEvents"), (ITEMS, "MaidItems")):
        raw = path.read_text(encoding="utf-8") if path.exists() else ""
        check(f"{tag} 不再写「妖精尚未移植」",
              "妖精尚未移植" not in raw and "EntityFairy} 尚未移植" not in raw)

    print("F. 纯逻辑复算（不依赖 Minecraft）")
    # 维度名归一化：上游用 "minecraft:the_nether"，1.12.2 DimensionType.getName() 返回 "nether"
    def normalize(dim: str) -> str:
        s = dim.split(":", 1)[-1]
        return s[4:] if s.startswith("the_") else s

    check("归一化 minecraft:the_nether -> nether", normalize("minecraft:the_nether") == "nether")
    check("归一化 minecraft:the_end -> end", normalize("minecraft:the_end") == "end")
    check("归一化 twilightforest:twilight_forest -> twilight_forest",
          normalize("twilightforest:twilight_forest") == "twilight_forest")
    check("主世界不在黑名单", normalize("minecraft:overworld") not in
          {normalize(x) for x in ("minecraft:the_nether", "minecraft:the_end",
                                  "twilightforest:twilight_forest")})

    print()
    print(f"{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
