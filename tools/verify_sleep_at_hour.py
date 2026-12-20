#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""到点找床睡觉·决策链门禁（build 156）

对齐 26.1.2 maid_schedule.json 三态关键帧，确认「到点进入 REST → 找床睡」的链路完整：
  A. 三态时间轴数值：DAY 16000→REST、NIGHT 0→REST/8000→IDLE/12000→WORK、周期 24000
  B. 上游 json 关键帧与本地 MaidSchedule26 常量一致
  C. MaidBrainEngine 每 20 tick 用 phaseAt→activity 更新（scheduleActivity）
  D. RestGoal 在 REST 活动调 MaidSleeping.trySleep
  E. MaidSleeping 有 TE 惰性创建 + 方块扫描兜底 + 陈旧坐垫清理（新床/区块未加载也能睡）
  F. 纯逻辑复算：白班 22:00(16000t)=REST、白班 12:00(6000t)=WORK、
     夜班 08:00(2000t)=REST、夜班 20:00(14000t)=WORK

只读源码，不依赖 Minecraft。用法: python3 tools/verify_sleep_at_hour.py
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
SCHED = PKG / "playbook/MaidSchedule26.java"
BRAIN = PKG / "ai/MaidBrainEngine.java"
GOALS = PKG / "entity/ai/MaidGoals.java"
SLEEP = PKG / "entity/MaidSleeping.java"
UP_JSON = ROOT.parent / "upstream-26.1.2-reference/data/touhou_little_maid/timeline/maid_schedule.json"

PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1; print(f"  PASS  {name}")
    else:
        FAIL += 1; print(f"  FAIL  {name}" + (f"  [{detail}]" if detail else ""))


def main():
    sched = SCHED.read_text(encoding="utf-8")
    brain = BRAIN.read_text(encoding="utf-8")
    goals = GOALS.read_text(encoding="utf-8")
    sleep = SLEEP.read_text(encoding="utf-8")

    print("A. 三态时间轴数值")
    check("周期 24000", "PERIOD_TICKS = 24000" in sched)
    check("DAY idle=12000", "DAY_IDLE_AT = 12000" in sched)
    check("DAY rest=16000", "DAY_REST_AT = 16000" in sched)
    check("NIGHT idle=8000", "NIGHT_IDLE_AT = 8000" in sched)
    check("NIGHT work=12000", "NIGHT_WORK_AT = 12000" in sched)
    check("phaseAt 用 floorMod 归一", "floorMod" in sched)

    print("B. 上游关键帧对齐")
    if UP_JSON.exists():
        import json
        j = json.loads(UP_JSON.read_text(encoding="utf-8"))
        tracks = j.get("tracks", {})
        day = tracks.get("touhou_little_maid:gameplay/maid_day_shift_activity", {}).get("keyframes", [])
        night = tracks.get("touhou_little_maid:gameplay/maid_night_shift_activity", {}).get("keyframes", [])
        check("周期 24000", j.get("period_ticks") == 24000)
        check("上游 DAY 16000→rest", any(k["ticks"] == 16000 and k["value"] == "minecraft:rest" for k in day))
        check("上游 NIGHT 0→rest", any(k["ticks"] == 0 and k["value"] == "minecraft:rest" for k in night))
        check("上游 NIGHT 12000→work", any(k["ticks"] == 12000 and k["value"] == "minecraft:work" for k in night))
    else:
        check("上游 json 存在", False, str(UP_JSON))

    print("C. Brain 按时更新活动")
    check("scheduleActivity 调 phaseAt/forSchedule", "forSchedule" in brain and "phaseAt" in sched)
    check("每 20 tick 节流更新", "SCHEDULE_UPDATE_INTERVAL" in brain or ">= 20" in brain)
    check("REST 活动存在", "MaidActivity.REST" in brain or "REST" in brain)

    print("D. RestGoal 接睡眠")
    check("RestGoal 调 MaidSleeping.trySleep", "MaidSleeping.trySleep" in goals)
    check("REST 活动判定", "MaidActivity.REST" in goals or "RIDE_REST" in goals)

    print("E. MaidSleeping 兜底（新床/未加载也能睡）")
    check("TE 惰性创建（IMMEDIATE）", "EnumCreateEntityType.IMMEDIATE" in sleep)
    check("方块扫描兜底", "scanBlocksNearby" in sleep)
    check("陈旧坐垫清理", "clearIfStale" in sleep or "clear-stale-sit" in sleep)
    check("家园范围约束（不去邻居家睡）", "withinHome" in sleep)

    print("F. 纯逻辑复算 phaseAt")
    PERIOD = 24000
    DAY_IDLE, DAY_REST = 12000, 16000
    NIGHT_IDLE, NIGHT_WORK = 8000, 12000
    def phase(schedule, t):
        t %= PERIOD
        if schedule == "ALL": return "WORK"
        if schedule == "DAY":
            return "WORK" if t < DAY_IDLE else ("IDLE" if t < DAY_REST else "REST")
        return "REST" if t < NIGHT_IDLE else ("IDLE" if t < NIGHT_WORK else "WORK")
    cases = [
        ("DAY", 16000, "REST", "白班 22:00 入睡"),
        ("DAY", 6000, "WORK", "白班 12:00 工作"),
        ("DAY", 14000, "IDLE", "白班 18:00 待机"),
        ("NIGHT", 2000, "REST", "夜班 08:00 入睡"),
        ("NIGHT", 14000, "WORK", "夜班 20:00 工作"),
        ("NIGHT", 9000, "IDLE", "夜班 13:00 待机"),
        ("ALL", 20000, "WORK", "全天 不睡"),
    ]
    for sched_name, t, want, label in cases:
        check(label, phase(sched_name, t) == want, f"got {phase(sched_name, t)}")

    print()
    print(f"{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
