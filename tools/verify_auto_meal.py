#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
背包食物自动进食 + 回血（HEAL_MEAL / WORK_MEAL）离线契约校验 —— 对齐 26.1.2 源码。

上游参照：
  entity/ai/brain/task/MaidHealSelfTask.java     缺血>=2 高频 task，翻主手/副手/背包吃食物回血
  entity/task/meal/DefaultMaidHealSelfMeal.java  FOOD 组件判定 + 回血
  entity/ai/brain/task/MaidWorkMealTask.java     工作中吃背包食物

v120 修复的三个真实 bug：
  1) 回血进食原留在 HealGoal(优先级4) 里，会被 FollowGoal(3) 抢占饿死 -> 收归后台 tick
  2) 原进食绑在 tickBiology(400tick) 且要 hunger<8，极难触发 -> 独立 50tick 高频
  3) 背包食物 shrink 后没回写槽位/markDirty，客户端不同步 -> 补 setInventorySlotContents

build236 真机修复：
  4) tickAutoMeal 旧代码 isSitting()||isRiding()||isInBed() 全部跳过进食，导致坐下
     （如下棋/休息）的女仆永远吃不到背包食物 -> 饥饿归零 -> STARVE 掉血。上游
     MaidWorkMealTask 只排除 isSleeping()。改为仅 isInBed() 跳过，对齐上游。

build239 用户拍板：上游 hunger 是死数据、女仆永不因饥饿掉血。彻底移除 v75
  自建的「饥饿归零 -> STARVE 掉血」惩罚闭环，饥饿仅作为进食驱动。

本脚本静态核对本地源码的结构契约，确保这些修复不被后续改动回退。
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


def method_body(src, signature):
    """取某个方法签名的花括号平衡方法体。"""
    m = re.search(re.escape(signature) + r"\s*\{", src)
    if not m:
        return ""
    i = m.end() - 1
    depth = 0
    out = []
    for j in range(i, len(src)):
        out.append(src[j])
        if src[j] == "{":
            depth += 1
        elif src[j] == "}":
            depth -= 1
            if depth == 0:
                break
    return "".join(out)


def main():
    maid = strip_comments(read("entity/EntityMaid.java"))
    goals = read("entity/ai/MaidGoals.java")
    print("== 1) 后台进食 tick 独立于 Goal 仲裁 ==")
    check("定义 tickAutoMeal() 方法", "void tickAutoMeal()" in maid)
    tick = method_body(maid, "private void tickAutoMeal()")
    check("tickAutoMeal 检查 MEAL_CHECK_INTERVAL 间隔", "MEAL_CHECK_INTERVAL" in tick)
    check("tickAutoMeal 缺血优先（>=2.0F）", re.search(r"getHealth\(\)\s*>=\s*2\.0F", tick) is not None)
    check("tickAutoMeal 调 eatHealFood（治疗餐）", "eatHealFood()" in tick)
    check("tickAutoMeal 调 eatFromBackpack（工作餐）", "eatFromBackpack()" in tick)
    # build236 真机修复：对齐上游 MaidWorkMealTask.checkExtraStartConditions —— 上游只排除
    # isSleeping()（=我们的 isInBed），不排除坐着/骑乘。旧门禁把 isSitting() 当契约，
    # 导致坐下（如下棋）的女仆永远吃不到背包食物 → 饥饿归零 → STARVE 掉血。
    # 新契约：只跳过睡觉，坐着/骑乘照常进食。
    check("tickAutoMeal 仅睡觉时跳过（对齐上游，坐下/骑乘照常进食）",
          "isInBed()" in tick and "isSitting()" not in tick and "isRiding()" not in tick)
    check("tickAutoMeal 统一节流 lastMealTick", "lastMealTick" in tick)
    check("tickAutoMeal 不依赖 running Goal（无 scheduler/running 引用）",
          "scheduler" not in tick and ".running" not in tick)

    print("== 2) onLivingUpdate 每 tick 驱动（不被 Goal 短路）==")
    upd = method_body(maid, "public void onLivingUpdate()")
    # onLivingUpdate 里对 tickAutoMeal 的调用必须存在
    check("onLivingUpdate 调用 tickAutoMeal()", "tickAutoMeal()" in upd,
          "若缺失则后台进食根本不跑")

    print("== 3) MEAL_CHECK_INTERVAL = 50（对齐上游 MAX_DELAY_TIME）==")
    check("定义 MEAL_CHECK_INTERVAL = 50", re.search(r"MEAL_CHECK_INTERVAL\s*=\s*50", maid) is not None)

    print("== 4) HealGoal 退化为表现层，不再独占回血 ==")
    heal_goal = goals
    # HealGoal 仍在列表里（保留 14 Goal 契约）
    check("HealGoal 仍在 Goal 注册列表", "new HealGoal()" in heal_goal)

    print("== 5) 统一节流防止多入口重复消耗 ==")
    eat_bp = method_body(maid, "public boolean eatFromBackpack()")
    eat_heal = method_body(maid, "public boolean eatHealFood()")
    check("eatFromBackpack 检查 lastMealTick 冷却", "lastMealTick" in eat_bp)
    check("eatHealFood 检查 lastMealTick 冷却", "lastMealTick" in eat_heal)
    check("eatFromBackpack 成功后更新 lastMealTick",
          re.search(r"lastMealTick\s*=\s*this\.ticksExisted", eat_bp) is not None)
    check("eatHealFood 三处取物都更新 lastMealTick",
          eat_heal.count("lastMealTick = this.ticksExisted") >= 3)

    print("== 6) 背包消耗后回写槽位 + markDirty（客户端同步）==")
    check("eatFromBackpack setInventorySlotContents 回写", "setInventorySlotContents" in eat_bp)
    check("eatFromBackpack 处理空堆 EMPTY", "ItemStack.EMPTY" in eat_bp)
    check("eatHealFood 背包分支 setInventorySlotContents 回写", "setInventorySlotContents" in eat_heal)
    check("eatHealFood 背包分支 maidInventory.markDirty", "maidInventory.markDirty()" in eat_heal)

    print("== 7) 取物顺序对齐上游（主手→副手→背包）==")
    check("先取主手", eat_heal.index("getHeldItemMainhand") < eat_heal.index("getHeldItemOffhand"))
    check("副手先于背包循环", eat_heal.index("getHeldItemOffhand") < eat_heal.index("maidInventory.getSizeInventory"))

    print("== 8) build239：饥饿不再造成掉血（对齐上游 26.1）==")
    bio = method_body(maid, "private void tickBiology()")
    check("tickBiology 保留饥饿消耗驱动", "setHunger(hunger - 1)" in bio)
    check("tickBiology 保留吃饱回血", "this.heal(1.0F)" in bio)
    check("tickBiology 无 STARVE 攻击实体（饥饿不扣血）",
          "STARVE" not in bio and "attackEntityFrom" not in bio,
          "上游女仆永不因饥饿掉血，STARVE 分支必须移除")
    # 全文件级：除方法重写签名/死亡处理外，不应有任何 DamageSource.STARVE 调用
    check("EntityMaid 全类无 DamageSource.STARVE 调用",
          "DamageSource.STARVE" not in maid)

    print()
    print("=" * 50)
    print("RESULT: %d PASS / %d FAIL" % (passed, failed))
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
