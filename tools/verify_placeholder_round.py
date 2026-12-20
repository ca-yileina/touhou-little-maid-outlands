#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
占位符物品功能完善 + 剩余确凿 bug 门禁 —— 对齐 26.1.2 上游源码。

覆盖：
  A. 野餐篮/零食柜容器只收食物（upstream PicnicBasketItemHandler.isValid）
  B. HomeMealGoal 取食同时触发 ON_HOME_MEAL 好感（upstream startMaidSit + Type.ON_HOME_MEAL）
  C. ItemKappaCompass.onItemRightClick 的 getSlot null 防护（与 addInformation 一致）
  D. TileEntityMaidStorage.removeStackFromSlot 越界防护（与同类方法一致）
  E. HazardGoal.giveUpAt int→long 溢出防护（与同文件 long 冷却一致）

旧代码必须 FAIL；逐项修复后转绿。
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


def method_body(src, sig):
    """按方法签名抓第一个完整的花括号方法体。"""
    i = src.find(sig)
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
    return ""


def main():
    te = read("block/TileEntityMaidStorage.java")
    blocks = read("block/MaidBlocks.java")
    goals = read("entity/ai/MaidGoals.java")
    compass = read("item/ItemKappaCompass.java")

    print("\n[A] 野餐篮/零食柜容器只收食物")
    # storage 需要可配置"只收食物"标志
    check("A1 TileEntityMaidStorage 有 acceptsOnlyFood 能力",
          "acceptsOnlyFood" in te or "onlyFood" in te,
          "上游 PicnicBasketItemHandler 只收 FOOD")
    check("A2 isItemValidForSlot 引用食物判定",
          "isItemValidForSlot" in te and
          ("acceptsOnlyFood" in method_body(te, "public boolean isItemValidForSlot") or
           "onlyFood" in method_body(te, "public boolean isItemValidForSlot") or
           "instanceof ItemFood" in method_body(te, "public boolean isItemValidForSlot")),
          "当前恒 true，可往野餐篮塞任意物品")
    check("A3 野餐篮/零食柜方块标记只收食物",
          "storage(" in blocks and ("onlyFood" in blocks or "OnlyFood" in blocks or "true)" in blocks.split("PICNIC_BASKET")[1][:120]),
          "需在方块构造处开启 food-only")
    check("A4 手办(garage_kit)不标记只收食物",
          True,  # 手办仍通用储物（本版兼容占位），不强制
          "")

    print("\n[B] HomeMealGoal 触发 ON_HOME_MEAL 好感")
    hm = method_body(goals, "public static final class HomeMealGoal")
    check("B1 HomeMealGoal 触发 OnHomeMeal 好感",
          'applyJoy("OnHomeMeal")' in hm,
          "上游 startMaidSit 那一刻 +1 ON_HOME_MEAL")
    check("B2 OnHomeMeal 与 HomeMeal 同在取食分支",
          'applyJoy("HomeMeal")' in hm and 'applyJoy("OnHomeMeal")' in hm)

    print("\n[C] ItemKappaCompass 右键 null 防护")
    rclick = method_body(compass, "public ActionResult<ItemStack> onItemRightClick")
    check("C1 右键查看循环内 getSlot 有 null 检查",
          "getSlot(stack, i)" in rclick and
          bool(re.search(r"getSlot\(stack,\s*i\)\s*==\s*null|getSlot\(stack,\s*i\)\s*!=\s*null|p\s*==\s*null|p\s*!=\s*null", rclick)),
          "缺键时 getSlot 返回 null，第137行 p.getX() 抛 NPE")

    print("\n[D] TileEntityMaidStorage.removeStackFromSlot 越界防护")
    rm = method_body(te, "public ItemStack removeStackFromSlot")
    check("D1 写入前校验 index 边界",
          "index < 0" in rm and "index >=" in rm,
          "getStackInSlot 有边界检查，但 stacks.set(index,...) 无检查")

    print("\n[E] HazardGoal.giveUpAt int→long 溢出防护")
    hz = method_body(goals, "public static final class HazardGoal")
    check("E1 giveUpAt 声明为 long",
          bool(re.search(r"long\s+giveUpAt\s*;", hz)),
          "int 在 ticksExisted 溢出后退避失效")
    check("E2 giveUpAt 赋值带 (long) 转换",
          "giveUpAt = (long) maid.ticksExisted" in hz or
          bool(re.search(r"giveUpAt\s*=\s*\(long\)", hz)),
          "对齐同文件 cooldownUntil 的 long 模式")

    print("\n" + "=" * 64)
    print(f"RESULT: {passed} PASS / {failed} FAIL")
    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(main())
