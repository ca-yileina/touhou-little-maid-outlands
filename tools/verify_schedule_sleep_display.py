#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""女仆日程界面「睡觉时间显示」门禁（build 156）

对齐 26.1.2 ScheduleButton#getTooltips：
  - 三时段按当前 activity 高亮（§a 当前 / §8 非当前），玩家能一眼看出「现在该睡」
  - REST 时段文案用 lang 键 activity.rest（中文=睡觉，非「休息」）
  - 时段名用 lang 键 schedule.day/night/all
  - 末尾附 tooltips...schedule.desc 说明
  - 入睡时段与 MaidSchedule26 三态关键帧一致：
      DAY 22:00-06:00 REST (tick16000)；NIGHT 06:00-14:00 REST (tick0-8000)

旧实现硬编码中文且 REST 写「休息」、三时段全灰，无法体现「睡觉时间」。
只读源码，不依赖 Minecraft。用法: python3 tools/verify_schedule_sleep_display.py
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__resolve__()[0]) if False else Path(__file__).resolve().parents[1]
BTN = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/gui/widget/MaidScheduleButton.java"
SCHED = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/playbook/MaidSchedule26.java"
ZH = ROOT / "src/main/resources/assets/touhou_little_maid/lang/zh_cn.lang"
EN = ROOT / "src/main/resources/assets/touhou_little_maid/lang/en_us.lang"

PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1; print(f"  PASS  {name}")
    else:
        FAIL += 1; print(f"  FAIL  {name}" + (f"  [{detail}]" if detail else ""))


def strip_comments(s):
    s = re.sub(r"/\*.*?\*/", "", s, flags=re.S)
    return re.sub(r"//[^\n]*", "", s)


def method_body(src, header):
    i = src.find(header)
    if i < 0: return ""
    j = src.find("{", i)
    if j < 0: return ""
    d = 0
    for k in range(j, len(src)):
        if src[k] == "{": d += 1
        elif src[k] == "}":
            d -= 1
            if d == 0: return src[j:k+1]
    return src[j:]


def main():
    src = strip_comments(BTN.read_text(encoding="utf-8"))
    tips = method_body(src, "tooltips(")
    check("tooltips 仍存在", bool(tips))

    print("A. 用 lang 键而非硬编码中文")
    check("引用 schedule.* lang 键", "gui.touhou_little_maid.schedule." in src)
    check("引用 activity.* lang 键", "gui.touhou_little_maid.activity." in src)
    check("引用 schedule.desc 说明键", "tooltips.touhou_little_maid.schedule.desc" in src)
    check("不再硬编码「休息」二字", "休息" not in src)
    check("不再硬编码「工作」二字", "工作" not in src)

    print("B. 三时段按当前 activity 高亮")
    check("有绿色高亮标记 §a", "§a" in src)
    check("有灰色标记 §8", "§8" in src)
    check("高亮依赖当前时段判断（== REST/IDLE/WORK 或 current）",
          bool(re.search(r"(current|activity|phase|REST|IDLE|WORK)", tips)))
    check("tooltips 接收当前时段参数", bool(re.search(r"tooltips\([^)]*(phase|activity|Activity|current)", src)))

    print("C. 入睡时段与三态时间轴一致")
    sched = SCHED.read_text(encoding="utf-8")
    check("DAY 入睡 tick=16000", "DAY_REST_AT = 16000" in sched)
    check("NIGHT 起床段 tick=8000", "NIGHT_IDLE_AT = 8000" in sched)
    check("周期 24000", "PERIOD_TICKS = 24000" in sched)
    # 工具提示里出现的时段端点
    check("提示含 DAY 睡觉段 22:00-06:00", "22:00" in tips and "06:00" in tips)
    check("提示含 NIGHT 睡觉段 06:00-14:00", "14:00" in tips)

    print("D. 语言键中英齐备（睡觉语义）")
    zh = ZH.read_text(encoding="utf-8")
    en = EN.read_text(encoding="utf-8")
    for lang, expect in ((zh, "睡觉"), (en, "Rest")):
        check(f"activity.rest 翻译为「{expect}」",
              bool(re.search(r"gui\.touhou_little_maid\.activity\.rest=" + re.escape(expect), lang)))

    print()
    print(f"{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
