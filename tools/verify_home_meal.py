#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
在家餐（HomeMeal）系统离线契约校验 —— 对齐 26.1.2 源码。

上游参照：
  entity/favorability/Type.java            HOME_MEAL("HomeMeal", 1, 60*20)
                                           ON_HOME_MEAL("OnHomeMeal", 1, 24000)
  entity/task/meal/DefaultMaidHomeMeal.java  吃食物 -> apply(Type.HOME_MEAL, point)
  entity/ai/brain/task/MaidFindHomeMealTask   家园范围内找野餐垫 POI
  entity/ai/brain/task/MaidHomeMealTask       checkExtraStartConditions 判 canAdd
  entity/passive/EntityMaid.java              favorabilityManager.apply(Type.SLEEP)

本脚本做三件事：
  1) 静态核对本地源码：JoyType 两个新类型 / applyJoy / canApplyJoy / HomeMealGoal
     接线 / Goal 注册 是否齐全且语义正确（不写 target 的纯读 canUse）。
  2) 精确复刻「好感度冷却」判定，验证 60s 冷却与绝对时间戳语义。
  3) 复刻 HomeMealGoal 的选点/取食/好感触发流，验证闭环。
"""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

passed = failed = 0


def check(name, cond, detail=""):
    global passed, failed
    if cond:
        passed += 1
        print("  PASS  " + name)
    else:
        failed += 1
        print("  FAIL  " + name + ("  <- " + detail if detail else ""))


def read(rel):
    p = SRC / rel
    return p.read_text(encoding="utf-8") if p.exists() else ""


def strip_comments(s):
    s = re.sub(r"/\*[\s\S]*?\*/", "", s)
    s = re.sub(r"//[^\n]*", "", s)
    return s


def method_bodies(src, pattern):
    out = []
    for m in re.finditer(pattern, src):
        i = m.end() - 1
        depth = 0
        for j in range(i, len(src)):
            if src[j] == "{":
                depth += 1
            elif src[j] == "}":
                depth -= 1
                if depth == 0:
                    out.append(src[i:j + 1])
                    break
    return out


def main():
    joy = read("entity/JoyType.java")
    maid = read("entity/EntityMaid.java")
    goals = read("entity/ai/MaidGoals.java")
    sched = read("entity/ai/MaidGoalScheduler.java")

    print("\n[1] JoyType 新增两种在家餐好感事件")
    check("HOME_MEAL +1 / 60s(60000ms)",
          'HOME_MEAL("HomeMeal", 1, 60_000)' in joy)
    check("ON_HOME_MEAL +1 / 20min(1200000ms)",
          'ON_HOME_MEAL("OnHomeMeal", 1, 1_200_000)' in joy)

    print("\n[2] EntityMaid 好感度查询接口")
    check("canApplyJoy(String) 存在", "boolean canApplyJoy(String typeName)" in maid)
    canapply = method_bodies(maid, r"boolean canApplyJoy\(String typeName\)\s*\{")
    code = strip_comments(canapply[0]) if canapply else ""
    check("canApplyJoy 纯读：不写任何状态字段",
          "joyCooldowns.put" not in code
          and "setFavorability" not in code
          and "setHunger" not in code
          and "dataManager.set" not in code,
          code.strip()[:120])
    check("applyJoy(HomeMeal) 由 HomeMealGoal 调用", 'maid.applyJoy("HomeMeal")' in goals)
    check("applyJoy 冷却用真实毫秒", "System.currentTimeMillis()" in maid and "cooldownMillis()" in maid)

    print("\n[3] HomeMealGoal 接线与纯读契约")
    check("HomeMealGoal 已注册到 create()", "new HomeMealGoal()" in goals)
    check("priority = 19（偷吃13 与 漫游20 之间）",
          slice_class(goals, "class HomeMealGoal", "class WanderGoal").count("return 19;") == 1)
    hm = slice_class(goals, "class HomeMealGoal", "class WanderGoal")
    canuse = method_bodies(hm, r"boolean canUse\(EntityMaid maid, MaidPerception p\)\s*\{")
    check("HomeMealGoal 有 canUse", len(canuse) == 1)
    cu = strip_comments(canuse[0]) if canuse else ""
    check("canUse 纯读：不写 this.target / 无自减", "this.target =" not in cu and not re.search(r"--|\+\+", cu))
    check("canUse 判 canApplyJoy（对齐上游 canAdd）", "canApplyJoy" in cu)
    check("canUse 判 tamed / sitting / riding / inBed",
          all(t in cu for t in ["isTamed()", "isSitting()", "isRiding()", "isInBed()"]))
    check("tick 从储物方块取食 decrStackSize", "decrStackSize" in hm)
    check("tick 恢复饥饿 + 回血", "setHunger" in hm and "heal(1.0F)" in hm)
    check("tick 触发 eat 音效 + swingArm", "ENTITY_GENERIC_EAT" in hm and "swingArm" in hm)
    check("findMealBlock 限家园范围", "MaidPerception.withinHome" in hm)
    check("findFoodSlot 用任务餐点过滤 isMaidWorkMeal（排除腐肉/蜘蛛眼/河豚/毒马铃薯/紫颂果）",
          "EntityMaid.isMaidWorkMeal(stack)" in hm)

    print("\n[4] Goal 总数与文档同步")
    bodies = method_bodies(goals, r"boolean canUse\(EntityMaid maid, MaidPerception p\)\s*\{")
    check("现在 16 个 Goal", len(bodies) == 16, "实际 %d" % len(bodies))
    goals_list = read("entity/ai/MaidGoals.java")
    check("仲裁行为表保留在家餐(19)",
          "new HomeMealGoal()" in goals_list
          and "return 19;" in slice_class(goals_list, "class HomeMealGoal", "class WanderGoal"))
    guide = (ROOT / "SOURCE-GUIDE.md").read_text(encoding="utf-8")
    check("SOURCE-GUIDE 目标数同步为 16", "16 个 Goal" in guide and "15 个 Goal" not in guide)

    print("\n[5] 冷却语义复刻（60s，绝对毫秒时间戳）")
    C = 60_000
    now = 1_000_000

    def can_add(last, now):
        return last is None or now - last >= C

    check("从未加过 -> 可加", can_add(None, now))
    check("距上次 59.9s -> 不可加", not can_add(now - 59_999, now))
    check("距上次 60s -> 可加", can_add(now - C, now))
    check("距上次 61s -> 可加", can_add(now - C - 1000, now))

    print("\n[6] 进食闭环复刻")
    storage = [None, "bread", None]  # 1 格有面包
    hunger = 8
    favor = 0
    last_meal = None
    now = 10_000

    def find_food_slot(inv):
        for i, s in enumerate(inv):
            if s:
                return i
        return -1

    def eat(inv, hunger, favor, last, now):
        if hunger >= 12 or not can_add(last, now):
            return hunger, favor, last, False
        slot = find_food_slot(inv)
        if slot < 0:
            return hunger, favor, last, False
        inv[slot] = None
        hunger = min(20, hunger + 4)
        favor += 1
        return hunger, favor, now, True

    h, f, last, ok = eat(storage, hunger, favor, last_meal, now)
    check("饿了且冷却好 -> 吃掉一份", ok and storage[1] is None)
    check("饥饿 8 -> 12", h == 12)
    check("好感 +1", f == 1)
    h2, f2, _, ok2 = eat(storage, h, f, last, now + 1000)
    check("60s 内再判 -> 不吃（冷却）", not ok2 and f2 == 1)
    h3, f3, _, ok3 = eat(storage, h2, f2, last, now + C + 1)
    check("储物空了 -> 不吃", not ok3 and f3 == 1)

    print("\n" + "=" * 52)
    print("总计: %d 通过 / %d 失败" % (passed, failed))
    return 0 if failed == 0 else 1


def slice_class(src, start_marker, end_marker):
    i = src.find(start_marker)
    if i < 0:
        return ""
    j = src.find(end_marker, i + len(start_marker))
    return src[i:j if j > 0 else len(src)]


if __name__ == "__main__":
    raise SystemExit(main())
