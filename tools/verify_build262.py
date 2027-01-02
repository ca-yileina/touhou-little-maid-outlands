#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build 262 上游语义对齐回归门禁（纯源码契约，不启动 Minecraft）。

锁定本轮对照 26.1.2 上游源码修复的可验证差异：
  A. 潜行交互：药水 / 牛奶桶 / 金苹果喂女仆 + CLEAR_MAID_EFFECTS
  B. 好感度：工具 64/1、提示音、跨级成就/饰品回收、等级回调
  C. 河童罗盘：64 格距离 / 记录维度 / 女仆实际维度校验
  D. 魔法护符：补齐 WITHER / DRAGON_BREATH / thorns
  E. 棋类好感键：坐姿统一 Gomoku，两棋胜共用 CChessWin；棋盘任务仅认 Gomoku + 家园/动态范围
  F. P 点回收溢出经验、零食柜通用储物、西瓜/南瓜藤判定、火把亮度 9 / 距离 2
  G. 喂主人：牛奶桶 / 金苹果 / 排除有害食物
  H. 两格高方块：上方可替换检查与朝向上游化
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

passed = 0
failed = 0


def check(name: str, cond: bool, detail: str = "") -> None:
    global passed, failed
    if cond:
        passed += 1
        print(f"  PASS  {name}")
    else:
        failed += 1
        print(f"  FAIL  {name}" + (f"  <- {detail}" if detail else ""))


def read(rel: str) -> str:
    return (PKG / rel).read_text(encoding="utf-8")


def method_body(src: str, header: str) -> str:
    i = src.find(header)
    if i < 0:
        return ""
    j = src.find("{", i + len(header) - 1)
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
    return ""


def main() -> int:
    maid = read("entity/EntityMaid.java")
    apply_held = method_body(maid, "private boolean applyHeldItem(")
    apply_joy = method_body(maid, "public boolean applyJoy(")
    add_fav = method_body(maid, "public void addFavorability(")
    reduce_fav = method_body(maid, "public void reduceFavorability(")
    level_change = method_body(maid, "public void onFavorabilityLevelChange(")

    print("[A] 潜行交互：药水 / 牛奶桶 / 金苹果")
    check("牛奶桶潜行清药水并发 CLEAR_MAID_EFFECTS",
          "Items.MILK_BUCKET" in apply_held and "clearActivePotions()" in apply_held
          and "CLEAR_MAID_EFFECTS" in apply_held and "Items.BUCKET" in apply_held)
    check("饮用型药水应用效果（排除喷溅/滞留）",
          "instanceof net.minecraft.item.ItemPotion" in apply_held
          and "ItemSplashPotion" in apply_held and "ItemLingeringPotion" in apply_held
          and "PotionUtils.getEffectsFromStack" in apply_held
          and "isInstant()" in apply_held and "affectEntity(" in apply_held
          and "addPotionEffect" in apply_held and "Items.GLASS_BOTTLE" in apply_held)
    check("金苹果潜行喂食并按 metadata 施加原版效果",
          "Items.GOLDEN_APPLE" in apply_held and "getMetadata() > 0" in apply_held
          and "MobEffects.REGENERATION, 400, 1" in apply_held
          and "MobEffects.RESISTANCE, 6000, 0" in apply_held
          and "MobEffects.ABSORPTION, 100, 1" not in apply_held
          and "MobEffects.ABSORPTION, 2400, 3" in apply_held
          and "MobEffects.ABSORPTION, 2400, 0" in apply_held
          and "EAT_ENCHANTED_GOLDEN_APPLE" in apply_held)
    check("药水/牛奶播放饮用音效",
          apply_held.count("ENTITY_GENERIC_DRINK") >= 2)

    print("[B] 好感度工具与跨级语义")
    tool = read("item/ItemFavorabilityTool.java")
    check("工具步长对齐上游 64 / 潜行 1",
          "STEP = 64" in tool and "SNEAK_STEP = 1" in tool
          and "player.isSneaking() ? SNEAK_STEP : STEP" in tool)
    check("工具走 addFavorability/reduceFavorability 并播放升级音",
          "addFavorability(point)" in tool and "reduceFavorability(point)" in tool
          and "addFavorability(EntityMaid.MAX_FAVORABILITY)" in tool
          and "ENTITY_PLAYER_LEVELUP" in tool)
    check("工具 tooltip 键接线", "tooltips.touhou_little_maid.favorability_tool." in tool)
    check("好感度跨级才触发成就", "FAVORABILITY_INCREASED" in add_fav
          and "FAVORABILITY_INCREASED" not in apply_joy
          and "levelBefore < levelAfter" in add_fav)
    check("applyJoy 委托 addFavorability",
          "this.addFavorability(type.point())" in apply_joy)
    check("扣减好感可降级并触发等级回调",
          "levelBefore > levelAfter" in reduce_fav and "onFavorabilityLevelChange(levelBefore, levelAfter)" in reduce_fav)
    check("降级回收超出解锁行饰品", "newLevel <= 1 ? 10 : 20" in level_change
          and "entityDropItem(stack, 0.0F)" in level_change)
    check("等级回调通知饰品", "BaubleManager.onFavorabilityLevelChange" in maid
          and "onFavorabilityLevelChange(EntityMaid maid" in read("item/bauble/BaubleManager.java")
          and "onFavorabilityLevelChange(EntityMaid maid, ItemStack bauble" in read("item/bauble/MaidBaubleEffect.java"))

    print("[C] 河童罗盘校验")
    compass = read("item/ItemKappaCompass.java")
    check("记录点间距 >64 格拒绝", "64L * 64L" in compass and "kappa_compass.far_away" in compass)
    check("方块记录校验维度一致", "kappa_compass.diff_dimension" in compass)
    check("满槽刷新记录维度", compass.count("root.setInteger(TAG_DIM, player.dimension)") >= 2)
    check("应用到女仆按 maid.dimension 校验",
          "dim != maid.dimension" in compass and "kappa_compass.maid_dimension_check" in compass)

    print("[D] 魔法护符伤害类型")
    magic = read("item/bauble/MagicProtectBauble.java")
    check("补 WITHER / DRAGON_BREATH / thorns",
          "isWitchResistantType" in magic and '"wither".equals(damageType)' in magic
          and '"dragonBreath".equals(damageType)' in magic
          and '"thorns".equals(damageType)' in magic
          and "source.isMagicDamage()" in magic)

    print("[E] 棋类好感键与棋盘任务")
    joy = read("entity/JoyType.java")
    board_game = read("block/BlockBoardGame.java")
    check("WCHESS_WIN 共用上游 CChessWin 键",
          'WCHESS_WIN("CChessWin", 4, 900_000)' in joy)
    check("CCHESS / WCHESS 坐姿共用 Gomoku 键",
          'CCHESS("Gomoku", 2, 1_200_000)' in joy and 'WCHESS("Gomoku", 2, 1_200_000)' in joy)
    check("三种棋盘 joyType 均为 Gomoku",
          board_game.count('"Gomoku")') >= 3)
    wchess = read("block/TileEntityWChess.java")
    check("国际象棋胜利调用 applyJoy(\"CChessWin\")",
          'maid.applyJoy("CChessWin")' in wchess and 'applyJoy("WChessWin")' not in wchess)
    board = read("entity/task/BoardGamesTaskExecutor.java")
    check("棋盘任务 canSitInJoy 只认 Gomoku",
          'return "Gomoku".equals(joyType);' in board)
    check("棋盘任务带家园与动态半径过滤",
          "MaidPerception.withinHome" in board and "WorkRange26.effective" in board)

    print("[F] P 点 / 零食柜 / 农活 / 火把")
    power = read("entity/EntityPowerPoint.java")
    check("P 点溢出按整颗 value 折算经验",
          "player.addExperience(powerToXp(this.value));" in power and "residual" not in power)
    check("P 点成就触发移出 value>0",
          power.find("PICKUP_POWER_POINT") > power.find("if (this.value > 0)"))
    blocks = read("block/MaidBlocks.java")
    check("零食柜不再限制食物（旧野餐篮箱子兼容保留，新野餐篮绑定 picnic_mat）",
          'new BlockMaidStorage(27, false), "snack_cabinet"' in blocks
          and 'new BlockMaidStorage(9, true), "picnic_basket"' in blocks
          and 'plain(new BlockPicnicMat(), "picnic_mat")' in blocks)
    farm = read("entity/task/FarmTaskExecutor.java")
    check("西瓜/南瓜需相邻附着藤",
          "Blocks.MELON_STEM" in farm and "Blocks.PUMPKIN_STEM" in farm
          and "sideState.getValue(BlockStem.FACING) != EnumFacing.UP" in farm)
    torch = read("entity/task/TorchTaskExecutor.java")
    check("火把亮度门槛 <9、距离 2.0",
          "LIGHT_THRESHOLD = 9" in torch and "REACH = 2.0D" in torch)

    print("[G] 喂主人优先级与有害食物排除")
    feed = read("entity/task/FeedOwnerTaskExecutor.java")
    check("牛奶桶清除药水并返还空桶",
          "Items.MILK_BUCKET" in feed and "player.clearActivePotions()" in feed
          and "Items.BUCKET" in feed)
    check("金苹果走原版进食结算", "copy.getItem().onItemUseFinish(copy, maid.world, player)" in feed)
    check("负面效果 >60 tick 优先牛奶、低血优先金苹果",
          "isBadEffect() && effect.getDuration() > 60" in feed
          and "getHealth() / player.getMaxHealth() < 0.5F" in feed)
    check("排除腐肉/蜘蛛眼/生鸡肉/毒马铃薯/河豚",
          all(token in feed for token in ("ROTTEN_FLESH", "SPIDER_EYE", "CHICKEN",
                                          "POISONOUS_POTATO", "getMetadata() == 3")))

    print("[H] 两格高方块放置")
    two = read("block/BlockTwoHigh.java")
    check("放置前要求上方可替换",
          "world.getBlockState(pos.up()).getMaterial().isReplaceable()" in two)
    check("搭放上半格检查可替换",
          "world.getBlockState(above).getMaterial().isReplaceable()" in two)
    check("朝向不再取反", "placer.getHorizontalFacing().getOpposite()" not in two
          and "placer.getHorizontalFacing()" in two)

    print(f"\n结果: PASS={passed} FAIL={failed}")
    print(f"VERDICT: {'PASS' if failed == 0 else 'FAIL'}")
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
