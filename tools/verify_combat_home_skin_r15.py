#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build r15 上游对齐与竞态修复回归门禁（只读源码，不依赖 Minecraft）。

固化本轮三个实证修复：
  A. 近战触及基值对齐上游女仆 ENTITY_INTERACTION_RANGE 属性 = 2（旧误写 3.0），
     且近战判定用严格 `<`（对齐 MaidCombatManager.isWithinMeleeAttackRange）。
  B. 家园边界严格 `<`（对齐上游 EntityMaid.java:647 distSqr < radius²）。
  C. SkinTextureBinder.invalidate() 延迟删除竞态：后台线程调度到次帧的 GL 删除
     必须先过滤掉这一帧内被同名重绑的贴图，避免误删新纹理导致模型灰白/缺件。

用法: python3 tools/verify_combat_home_skin_r15.py
"""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
UP = ROOT.parent / "参考-上游26.1.2"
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
    # ---------- A. 近战触及对齐上游 ----------
    combat = strip((PKG / "entity/ai/MaidCombatLogic.java").read_text(encoding="utf-8"))

    m = re.search(r"MELEE_REACH\s*=\s*([0-9.]+)D", combat)
    check("MELEE_REACH 基值 = 2.0（对齐上游女仆属性，非原版 3.0）",
          m is not None and m.group(1).startswith("2.0"),
          f"实际={m.group(1) if m else '未找到'}")

    # meleeReach = MELEE_REACH + 好感加成
    mr = re.search(r"static double meleeReach\(EntityMaid maid\)\s*\{(.*?)\n\s*?\}", combat, flags=re.S)
    check("meleeReach 使用 MELEE_REACH + 好感 attackDistancePlus",
          mr is not None and "MELEE_REACH" in mr.group(1) and "attackDistancePlus" in mr.group(1))

    # 骑乘近战参与判定 passengerCanEngage 用严格 < （对齐 isWithinMeleeAttackRange）
    check("passengerCanEngage 近战复用 meleeInStrikeRange（宽体触及，不再裸 meleeReach）",
          "meleeInStrikeRange(maid, target)" in combat
          and "getDistance(target) <= meleeReach(maid)" not in combat)

    # 好感加成表与上游一致
    tiers = strip((PKG / "playbook/FavorabilityTiers26.java").read_text(encoding="utf-8"))
    plus_vals = re.findall(r"new Tier\(\s*\d+,\s*\d+,\s*\d+,\s*\d+,\s*(\d+),", tiers)
    pts_vals = re.findall(r"new Tier\(\s*\d+,\s*(\d+),", tiers)
    check("好感 attackDistancePlus 表 = [0,1,3,5]（与上游 LEVEL_*_ATTACK_DISTANCE_PLUS 一致）",
          plus_vals == ["0", "1", "3", "5"], f"实际={plus_vals}")
    check("好感 points 阈值 = [0,64,192,384]（与上游 LEVEL_*_POINT 一致）",
          pts_vals == ["0", "64", "192", "384"], f"实际={pts_vals}")

    # 上游证据仍在（防参照目录被换掉后悄悄失配）
    if UP.exists():
        init_attr = (UP / "src/main/java/com/github/tartaricacid/touhoulittlemaid/init/InitAttribute.java")
        mgr = (UP / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/passive/MaidCombatManager.java")
        ia = init_attr.read_text(encoding="utf-8", errors="ignore") if init_attr.exists() else ""
        mgs = mgr.read_text(encoding="utf-8", errors="ignore") if mgr.exists() else ""
        check("上游参照 ENTITY_INTERACTION_RANGE 仍设为 2",
              re.search(r"ENTITY_INTERACTION_RANGE,\s*2\)", ia) is not None)
        check("上游参照 isWithinMeleeAttackRange 用 distanceTo < attackDistance",
              re.search(r"distanceTo\(target\)\s*<\s*attackDistance", mgs) is not None)

    # ---------- B. 家园边界严格 < ----------
    perc = strip((PKG / "entity/ai/MaidPerception.java").read_text(encoding="utf-8"))
    check("MaidPerception 家园包含判定用 `< r * r`（对齐上游 < radius²，不再 <=）",
          "distanceSq(pos) < r * r" in perc and "distanceSq(pos) <= r * r" not in perc)

    # ---------- C. SkinTextureBinder 延迟删除竞态 ----------
    binder = (PKG / "client/SkinTextureBinder.java").read_text(encoding="utf-8")
    inv = binder[binder.find("public void invalidate()"):]
    inv = inv[:inv.find("\n    }") + 5]
    check("invalidate 渲染线程同步删除路径保留（doomed.forEach）",
          "doomed.forEach(SkinTextureBinder::deleteTexture)" in inv)
    check("invalidate 后台调度删除前取当前缓存快照 stillBound",
          "stillBound" in inv and "cache.values()" in inv and "iconCache.values()" in inv)
    check("invalidate 调度删除按 !stillBound.contains 过滤同名重绑",
          "!stillBound.contains(loc)" in inv)
    check("invalidate 后台分支不再无脑删除 doomed",
          "addScheduledTask(() -> doomed.forEach" not in inv)

    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    raise SystemExit(main())
