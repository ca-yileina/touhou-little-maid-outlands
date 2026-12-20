#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""漫游卡死门禁（build171）

复现的 bug 链（旧代码必 FAIL）：
  WanderGoal.chooseSpot 用 findSafeSpot 选点，只校验「能站」，不校验「走得过去」。
  选中隔墙/隔台阶的不可达点时，moveTo 的 tryMoveToXYZ 失败 → 退化直走兜底
  （只设 MoveHelper，没有 A* 路径，noPath()==true）。
  下一 tick canContinue() 要求 !noPath() → false → 立刻 stop，
  排队 100~300 tick（5~15 秒）冷却，且 stop 不清残留 MOVE_TO。
  玩家看到：女仆顶着墙腿在摆、零位移、十几秒原地不动。

事实源：上游 26.1 LandRandomPos.getPosAway（选点即验证可达）+
  MaidMoveControl 的自救语义。

对齐契约：
  A. chooseSpot 选点后用可达性过滤（canReach），不可达不设导航
  B. canContinue 不因 noPath() 立刻放弃直走兜底（认移动意图）
  C. 有 wander 超时兜底，防止永久顶墙
  D. stop 清残留直走兜底（stopDirectMove）

只读源码，不依赖 Minecraft。用法: python3 tools/verify_wander_stuck.py
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
GOALS = PKG / "entity/ai/MaidGoals.java"
MOVE = PKG / "entity/ai/MaidMovement.java"

PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}" + (f"  [{detail}]" if detail else ""))


def slice_between(src, start_marker, end_marker):
    a = src.find(start_marker)
    if a < 0:
        return ""
    b = src.find(end_marker, a + len(start_marker))
    return src[a:b if b > 0 else len(src)]


def method_body(src, signature):
    idx = src.find(signature)
    if idx < 0:
        return ""
    open_i = src.find("{", idx)
    if open_i < 0:
        return ""
    depth = 0
    for i in range(open_i, len(src)):
        if src[i] == "{":
            depth += 1
        elif src[i] == "}":
            depth -= 1
            if depth == 0:
                return src[open_i:i + 1]
    return ""


def strip_comments(s):
    return re.sub(r"/\*[\s\S]*?\*/|//[^\n]*", "", s)


def main():
    goals = GOALS.read_text(encoding="utf-8")
    wander = slice_between(goals, "class WanderGoal", "class LookGoal")
    w_clean = strip_comments(wander)
    move = MOVE.read_text(encoding="utf-8")

    print("A. 选点可达性过滤（旧代码只 findSafeSpot，不 canReach）")
    choose = method_body(wander, "private void chooseSpot")
    choose_clean = strip_comments(choose)
    check("chooseSpot 用 canReach 验证落点可达",
          "canReach" in choose_clean,
          "选中不可达点 → tryMoveTo 失败 → 退化直走 → noPath 恒 true")

    print("B. canContinue 认直走兜底/超时，不因 noPath 立刻放弃（旧代码恒 !noPath()）")
    cont = method_body(wander, "boolean canContinue")
    cont_clean = strip_comments(cont)
    # 修复后：noPath 必须与 MoveHelper.isUpdating() 做「或」组合（认直走兜底），
    # 不能是「return ...!noPath()...」这种让直走兜底立刻失效的单独判据。
    only_no_path = bool(re.search(r"return\s+[^;]*noPath\s*\(\s*\)[^;|]*;", cont_clean))
    recognizes_direct = "isUpdating" in cont_clean
    check("canContinue 认直走兜底（noPath 需配合 isUpdating，非单独判据）",
          not only_no_path and recognizes_direct,
          "直走兜底无 A* 路径，noPath()==true → canContinue 立刻 false → stop+长冷却")
    check("canContinue 有超时兜底字段",
          bool(re.search(r"wanderTimeout|WANDER_TIMEOUT|stuckTicks|arriveTimeout|deadline", wander)))

    print("C. 超时/卡住兜底常量存在")
    check("有漫游超时常量",
          bool(re.search(r"WANDER_(TIMEOUT|REPATH|STUCK)", wander)))

    print("D. stop 清残留直走兜底（旧代码 stop 只排冷却）")
    stop = method_body(wander, "public void stop")
    stop_clean = strip_comments(stop)
    check("stop 调 stopDirectMove 清 MoveHelper",
          "stopDirectMove" in stop_clean,
          "残留 MOVE_TO 顶墙，腿摆零位移")

    print()
    print(f"{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
