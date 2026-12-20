#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r16 工作任务对齐回归门禁（只读源码，不依赖 Minecraft / JDK）。

固化本轮经「两侧源码逐行对照」核实的工作任务缺口（每条都附上游证据）：

  A. 农活 / 扫雪不再被 mobGriefing 规则整体锁死。
     上游 26.1 全源码对 mobGriefing 零引用；门控出自 build219 的错误前提，
     后果是关了规则的世界 / 服务器里耕作 / 割草 / 收瓜 / 甘蔗 / 可可 / 扫雪全部罢工。
     现对齐上游 MaidWorldInteractionManager.canDestroyBlock：逐格
     canEntityDestroy + LivingDestroyBlockEvent。
  B. 扫雪没铲子也清雪（上游 TaskSnow.harvest：无铲 → destroyBlock(pos, false)），
     有铲才掉雪球并扣耐久。
  C. 收割 / 播种 / 扫雪后挥主手（上游 MaidFarmPlantTask.start 每次 swing(MAIN_HAND)）。
  D. 割草补枯灌木（上游 TASK_GRASS_HARVEST 标签含 Blocks.DEAD_BUSH）。
  E. 无弹药回退的「魔法箭」不可拾取（原实现 ALLOWED = 一把没箭的弓是无限刷箭机）。
  F. 弹幕怪群大扇 32 发（上游 setFanNum(32)），旧值 16。

用法: python3 tools/verify_task_parity_r16.py
"""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
UP = ROOT.parent / "参考-上游26.1.2/src/main/java"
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


def read(rel, base=PKG):
    p = base / rel
    return strip(p.read_text(encoding="utf-8")) if p.exists() else ""


def body(text, header):
    idx = text.find(header)
    if idx < 0:
        return ""
    start = text.index("{", idx)
    depth = 0
    for i in range(start, len(text)):
        if text[i] == "{":
            depth += 1
        elif text[i] == "}":
            depth -= 1
            if depth == 0:
                return text[start:i]
    return ""


def main():
    farm = read("entity/task/FarmTaskExecutor.java")
    snow = read("entity/task/SnowTaskExecutor.java")
    access = read("entity/task/MaidBlockAccess.java")
    attack = read("entity/task/AttackTaskExecutor.java")
    bow = read("entity/task/MaidBowAttack.java")

    print("== 上游证据（参照目录仍在，防止断言失去依据）==")
    if UP.exists():
        hits = 0
        for p in UP.rglob("*.java"):
            t = p.read_text(encoding="utf-8", errors="ignore")
            hits += len(re.findall(r"mobGriefing|MobGriefing|MOB_GRIEFING", t))
        check("上游 26.1 全源码对 mobGriefing 零引用", hits == 0, f"命中 {hits} 处")
        wim = read("entity/passive/MaidWorldInteractionManager.java", UP / "com/github/tartaricacid/touhoulittlemaid")
        check("上游 canDestroyBlock = canEntityDestroy && onEntityDestroyBlock",
              "canEntityDestroy(state, maid.level, pos, maid)" in wim and "onEntityDestroyBlock(maid, pos, state)" in wim)
        plant = read("entity/ai/brain/task/MaidFarmPlantTask.java", UP / "com/github/tartaricacid/touhoulittlemaid")
        check("上游收割与播种各挥一次主手", plant.count("maid.swing(InteractionHand.MAIN_HAND)") >= 2
              and "maid.canDestroyBlock(cropPos)" in plant)
        tsnow = read("entity/task/TaskSnow.java", UP / "com/github/tartaricacid/touhoulittlemaid")
        check("上游 TaskSnow 无铲也清雪（destroyBlock(cropPos, false)）",
              "maid.destroyBlock(cropPos, false)" in tsnow
              and "has_shovel" not in tsnow and "getConditionDescription" not in tsnow)
        dan = read("entity/task/TaskDanmakuAttack.java", UP / "com/github/tartaricacid/touhoulittlemaid")
        check("上游怪群大扇为 setFanNum(32) + 2π/3", "setFanNum(32).setYawTotal(2 * Math.PI / 3)" in dan)

    print("== A. mobGriefing 整体门控已移除 ==")
    check("FarmTaskExecutor 不再读 mobGriefing", "getMobGriefingEvent" not in farm)
    check("SnowTaskExecutor 不再读 mobGriefing", "getMobGriefingEvent" not in snow)
    whole = "".join(read(p.relative_to(PKG)) for p in (PKG / "entity/task").glob("*.java"))
    check("entity/task 下已无任何 mobGriefing 引用", "getMobGriefingEvent" not in whole)
    cd = body(access, "public static boolean canDestroy(")
    check("MaidBlockAccess.canDestroy 逐格判定 canEntityDestroy + LivingDestroyBlockEvent",
          "canEntityDestroy(state, world, pos, maid)" in cd
          and "ForgeEventFactory.onEntityDestroyBlock(maid, pos, state)" in cd)
    hv = body(farm, "private boolean harvest(")
    check("收割入口先过 canDestroy，被拒绝时拉黑该格避免反复走空",
          hv.find("MaidBlockAccess.canDestroy(maid, world, pos)") >= 0
          and "approach.reject(pos, maid.ticksExisted);" in hv
          and hv.find("MaidBlockAccess.canDestroy") < hv.find("world.destroyBlock"))

    print("== B. 徒手也清雪 ==")
    check("扫雪不再因没铲子而直接返回",
          "if (!maid.equipFromBackpack(SnowTaskExecutor::isShovel)) return false;" not in snow)
    check("背包有铲仍会自动换上（便利性保留）", "maid.equipFromBackpack(SnowTaskExecutor::isShovel);" in snow)
    check("有铲 → 掉落 + 吸取 + 扣耐久；无铲 → 无掉落",
          "world.destroyBlock(this.target, shovel)" in snow
          and "boolean shovel = isShovel(maid.getHeldItemMainhand());" in snow
          and "if (shovel) {" in snow and "maid.damageMainHand(1);" in body(snow, "public boolean tick("))
    check("扫雪破坏前逐格 canDestroy",
          "MaidBlockAccess.canDestroy(maid, world, this.target)" in body(snow, "public boolean tick("))

    print("== C. 挥臂 ==")
    check("收割 / 播种成功后挥主手", "maid.swingArm(EnumHand.MAIN_HAND);" in body(farm, "public boolean tick("))
    check("清雪后挥主手", "maid.swingArm(EnumHand.MAIN_HAND);" in body(snow, "public boolean tick("))

    print("== D. 割草补枯灌木 ==")
    g = body(farm, "private static boolean isHarvestable(")
    check("grass 模式包含 Blocks.DEADBUSH", "block == Blocks.DEADBUSH" in g)
    check("grass 模式原有的草 / 花 / 双格植物判定未动",
          "Blocks.TALLGRASS" in g and "Blocks.RED_FLOWER" in g and "Blocks.YELLOW_FLOWER" in g
          and "Blocks.DOUBLE_PLANT" in g)

    print("== E. 无弹药魔法箭不可拾取 ==")
    f = body(attack, "private void fire(")
    check("无弹药且非无限附魔 → pickupStatus = DISALLOWED",
          "if (ammo.isEmpty() && !infinite) {" in f
          and "arrow.pickupStatus = EntityArrow.PickupStatus.DISALLOWED;" in f)
    check("有真实弹药 / 无限附魔的拾取规则未动（applyEnchantments: CREATIVE_ONLY / ALLOWED）",
          "EntityArrow.PickupStatus.CREATIVE_ONLY" in bow and "EntityArrow.PickupStatus.ALLOWED" in bow)
    check("弹药仍在发射成功后才消耗", f.find("maid.world.spawnEntity(arrow)") < f.find("MaidBowAttack.consume(maid, ammo, infinite)"))

    print("== F. 弹幕大扇 32 发 ==")
    fd = body(attack, "private void fireDanmaku(")
    check(">5 只同类怪 → 32 发 / 120°", "shots = 32;" in fd and "yawTotal = 2 * Math.PI / 3;" in fd)
    check("其余两档未动（自机狙 1/3 发、≤5 只 8 发 / 60°）",
          "shots = 8;" in fd and "yawTotal = Math.PI / 3;" in fd
          and "shots = multishot > 0 ? 3 : 1;" in fd and "shots = 16;" not in fd)

    print(f"\n{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    raise SystemExit(main())
