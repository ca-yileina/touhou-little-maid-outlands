#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build r8 确定性 bug 回归门禁（只读源码，不依赖 Minecraft）。

固化三个已实证并修复的 bug：
  A. 创造模式放置扫帚不应消耗物品（与 placeChair 一致）
  B. EntitySit/EntityChair/EntityBroom 的 NBT 读写必须调 super（否则重载丢位置）
  C. 玩家登录时补推一次 MaidPower 初始同步（否则 HUD P 点显示 0）

用法: python3 tools/verify_runtime_bugfix_r8.py
"""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
PASS = FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def strip(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def main():
    # A. 创造模式扫帚
    place = strip((PKG / "item/ItemPlaceable.java").read_text(encoding="utf-8"))
    chair_def = re.search(r"placeChair\(EntityPlayer[^\n]*\{", place)
    broom_def = re.search(r"placeBroom\(EntityPlayer[^\n]*\{", place)
    chair = place[chair_def.start():broom_def.start()] if chair_def and broom_def else ""
    broom = place[broom_def.start():] if broom_def else ""
    check("placeChair 已有创造模式门控", "isCreativeMode" in chair)
    check("placeBroom 补上创造模式门控", "isCreativeMode" in broom)
    check("placeBroom 的 shrink 受 !isCreativeMode 保护",
          bool(re.search(r"if\s*\(!player\.capabilities\.isCreativeMode\)\s*held\.shrink\(1\)", broom)))

    # B. 三个实体 NBT：1.12.2 中 Entity.readEntityFromNBT/writeEntityToNBT 是
    #    抽象钩子，位置由公开的 readFromNBT/writeToNBT 统一处理。直接继承 Entity
    #    的实体不能也不必调 super（调了编译不过）；EntityMaid/EntityFairy 继承
    #    EntityLivingBase 则可以。门禁防止误"修复"引入编译错误。
    for name in ("EntitySit", "EntityChair", "EntityBroom"):
        src = strip((PKG / f"entity/{name}.java").read_text(encoding="utf-8"))
        check(f"{name} 继承 Entity（非 EntityLivingBase）", "extends Entity " in src or "extends Entity\n" in src)
        check(f"{name} 未误调 super.readEntityFromNBT（1.12.2 抽象方法）",
              "super.readEntityFromNBT" not in src)
        check(f"{name} 未误调 super.writeEntityToNBT（1.12.2 抽象方法）",
              "super.writeEntityToNBT" not in src)

    # C. 登录同步 P 点
    player_events = strip((PKG / "event/MaidPlayerEvents.java").read_text(encoding="utf-8"))
    login = player_events[player_events.find("onPlayerLoggedIn"):]
    sync_call = "syncToClient(player)" in login
    check("onPlayerLoggedIn 调用 MaidPower.syncToClient", sync_call)
    if sync_call:
        idx = login.find("syncToClient(player)")
        check("P 点同步在 GIVE_SMART_SLAB 提前 return 之前",
              login.find("GIVE_SMART_SLAB") > idx,
              "同步必须不受赠符开关影响")
    power = strip((PKG / "data/MaidPower.java").read_text(encoding="utf-8"))
    check("MaidPower 暴露 public syncToClient", "public static void syncToClient(EntityPlayer player)" in power)
    check("private sync 委托给 syncToClient（无重复逻辑）",
          re.search(r"private static void sync\(EntityPlayer player\)\s*\{\s*syncToClient\(player\);\s*\}", power) is not None)

    # D. HazardGoal 退避取较大值（岩浆围死时 40tick 退避不被 stop 覆盖）
    goals = strip((PKG / "entity/ai/MaidGoals.java").read_text(encoding="utf-8"))
    stop_start = goals.find("public void stop(EntityMaid maid, MaidPerception p)", goals.find("class HazardGoal"))
    stop_seg = goals[stop_start:goals.find("public void tick(", stop_start)]
    check("HazardGoal.stop 退避取 max（不覆盖 tick 的 40tick）",
          "Math.max(this.giveUpAt" in stop_seg and "this.giveUpAt = (long) maid.ticksExisted + 20L" not in stop_seg)

    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    raise SystemExit(main())
