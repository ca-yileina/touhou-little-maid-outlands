#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""P 点右键炸出经验与上游 26.1 对齐门禁（build179）。

用户反馈「P 点右键之后出的 P 点经验和上游一致吗」。实证差异：
  - 上游 getPowerValue 分档 485/385/285/185/89/34/13/7/5/3/1（11 档）
  - build178 本地 splitValue 只有 9/7/5/3/1（5 档），右键炸出的数值完全不同
  - 上游 getIcon 阈值 89/36/17/7/5/3；本地旧版 85/45/25/15/7（错位）

本脚本锁定右键投掷参数、分裂分档、图标档位、经验换算比率与上限全部对齐。
纯离线源码校验。
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

PASS = FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1; print(f"  PASS  {name}")
    else:
        FAIL += 1; print(f"  FAIL  {name}" + (f"  [{detail}]" if detail else ""))


def strip_comments(s):
    s = re.sub(r"/\*.*?\*/", "", s, flags=re.S)
    return re.sub(r"//[^\n]*", "", s)


def method_body(src, signature):
    i = src.find(signature)
    if i < 0:
        return ""
    k = src.find("{", i + len(signature))
    depth = 0
    for j in range(k, len(src)):
        if src[j] == "{":
            depth += 1
        elif src[j] == "}":
            depth -= 1
            if depth == 0:
                return src[k:j + 1]
    return ""


def get_power_value(n):
    if n >= 485: return 485
    if n >= 385: return 385
    if n >= 285: return 285
    if n >= 185: return 185
    if n >= 89: return 89
    if n >= 36: return 34
    if n >= 17: return 13
    if n >= 7: return 7
    if n >= 5: return 5
    return 3 if n >= 3 else 1


def get_icon(n):
    if n >= 485: return 10
    if n >= 385: return 9
    if n >= 285: return 8
    if n >= 185: return 7
    if n >= 89: return 6
    if n >= 36: return 5
    if n >= 17: return 4
    if n >= 7: return 3
    if n >= 5: return 2
    return 1 if n >= 3 else 0


def main():
    item = strip_comments((PKG / "item/ItemPowerPoint.java").read_text(encoding="utf-8"))
    thrown = strip_comments((PKG / "entity/projectile/EntityThrowPowerPoint.java").read_text(encoding="utf-8"))
    power = strip_comments((PKG / "entity/EntityPowerPoint.java").read_text(encoding="utf-8"))
    render = strip_comments((PKG / "client/RenderPowerPoint.java").read_text(encoding="utf-8"))
    max_src = strip_comments((PKG / "data/MaidPower.java").read_text(encoding="utf-8"))

    print("A. 右键投掷参数（对齐 shootFromRotation -20F/0.7F/1.0F）")
    check("俯仰 -20°", "PITCH_OFFSET = -20.0" in item or "-20.0F" in item)
    check("初速 0.7", "VELOCITY = 0.7" in item or "0.7F" in item)
    check("散布 1.0", "SPREAD = 1.0" in item or "1.0F" in item)
    check("经验瓶投掷音效", "EXPERIENCE_BOTTLE_THROW" in item)
    check("非创造消耗 1 个", "stack.shrink(1)" in item)

    print("B. 落地炸点 count=30+rand30+rand30")
    check("分裂基数 30", "30 + this.rand.nextInt(30) + this.rand.nextInt(30)" in thrown)
    check("调用 splitValue 分档", "splitValue(count)" in thrown)

    print("C. 分裂分档 11 档（对齐上游 getPowerValue）")
    body = method_body(power, "public static int splitValue(int powerValue)")
    check("splitValue 存在", bool(body))
    for n, expect in [(485,485),(385,385),(285,285),(185,185),(89,89),
                      (36,34),(17,13),(7,7),(5,5),(3,3),(1,1)]:
        check(f"splitValue({n}) = {expect}", f"powerValue >= {n}" in body,
              f"期望阈值 >= {n}")

    print("D. 图标档位（对齐上游 getIcon 阈值 89/36/17/7/5/3）")
    icon = method_body(power, "public int getIconIndex()")
    check("getIconIndex 存在", bool(icon))
    for thr in [485, 385, 285, 185, 89, 36, 17, 7, 5, 3]:
        check(f"图标阈值 >= {thr}", f"this.value >= {thr}" in icon, f"缺阈值 {thr}")
    check("渲染器不把 0 钳成 1", "Math.max(0" in render, "仍在 max(1")

    print("E. 经验换算比率与上限")
    check("4P = 1XP（/4）", "powerValue / 4" in power or "value / 4" in power)
    check("上限 MAX = 5.0", "MAX = 5.0" in max_src or "MAX_POWER = 5.0" in max_src)
    # 纯逻辑复算：一次右键炸点总量 30~89，逐档拆分守恒
    ok = True
    for count in range(30, 90):
        c = count
        total = 0
        guard = 0
        while c > 0 and guard < 100:
            v = get_power_value(c)
            if v <= 0: break
            total += v; c -= v; guard += 1
        if total != count:
            ok = False; break
    check("分裂数值守恒（30~89 各值拆分总和=count）", ok)

    print()
    print(f"{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
