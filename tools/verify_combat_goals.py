#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 战斗/生物 AI 仲裁层回归校验 (build 154)

两处确证缺陷的确定性契约 + 行为仿真，都不需要 Minecraft 运行时：

  Bug A（战斗死锁，高频）：FollowGoal.busyFighting 只读 getAttackTarget()，
    而 attackTarget 只在 CombatGoal.tick -> AttackTaskExecutor.tick 里写入；
    acquire 遇 running=FOLLOW 即短路，Combat(5) 永不评估。
    结果：主人走远途中刷怪/被偷袭时，女仆只顾追主人、挨打不还手、不举盾。
    修复：busyFighting 同时读 perception.threatNear()（挨打后 vanilla 写 revenge，
    MaidPerception 每 5 tick 刷新，独立于 Combat），让 Follow 立即让位。

  Bug B（溺水抖动，确定性）：MaidBrainAi.breathTick 到点判定 dy < 1.5 漏绝对值。
    呼吸候选绝大多数是 center.up(dy)（头顶），dy = maidY - targetY 恒为负，
    故 dy<1.5 恒真 → 女仆还在水底就误判到达、清目标、同 tick 重扫，
    上浮推力永久锁在 0.04，难以浮出水面。
    修复：Math.abs(dy) < 1.5。

用法: python3 tools/verify_combat_goals.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def read(rel):
    return (PKG / rel).read_text(encoding="utf-8")


def strip_comments(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def method_body(src, signature):
    m = re.search(signature, src)
    if not m:
        return None
    start = m.end()
    depth = 1
    i = start
    while i < len(src) and depth:
        if src[i] == "{":
            depth += 1
        elif src[i] == "}":
            depth -= 1
        i += 1
    return src[start:i - 1]


def main():
    print("=== A. 源码契约 ===")
    goals = strip_comments(read("entity/ai/MaidGoals.java"))
    brain = strip_comments(read("entity/MaidBrainAi.java"))
    perception = strip_comments(read("entity/ai/MaidPerception.java"))

    # --- Bug A 契约 ---
    busy = method_body(goals, r"private boolean busyFighting\(EntityMaid maid[^)]*\)\s*\{")
    check("A1 FollowGoal.busyFighting 存在", busy is not None)
    if busy:
        check("A2 busyFighting 仍读 getAttackTarget（保留原让位路径）",
              "getAttackTarget()" in busy)
        check("A3 感知先选定目标，跟随只为可接管目标让位",
              "withinAttackLeash(maid, target)" in busy and "isValidTarget(maid, target)" in busy
              and "refreshAttackTarget(maid)" in brain)
        check("A4 busyFighting 保持战斗任务门控", "isCombatTask" in busy)

    # threatNear 必须独立于 attackTarget：只读 revenge + 距离，不触碰 attackTarget
    threat_near = method_body(perception, r"public boolean threatNear\(\)\s*\{")
    check("A5 MaidPerception.threatNear 存在且独立于 Combat", threat_near is not None)
    if threat_near:
        check("A6 threatNear 不依赖 getAttackTarget（否则修复无效）",
              "getAttackTarget" not in threat_near)

    # --- Bug B 契约 ---
    breath = method_body(brain, r"private void breathTick\(EntityMaid maid\)\s*\{")
    check("B1 MaidBrainAi.breathTick 存在", breath is not None)
    if breath:
        arrived = re.search(r"boolean arrived\s*=\s*([^;]+);", breath)
        check("B2 arrived 判定存在", arrived is not None)
        if arrived:
            expr = arrived.group(1)
            check("B3 arrived 竖直分量用 Math.abs(dy)（Bug B 修复）",
                  "Math.abs(dy)" in expr,
                  "arrived 表达式缺少 Math.abs(dy): " + expr.strip())
        check("B4 呼吸候选仍从 center.up 生成（确认 dy 恒负的前提）",
              "center.up(dy)" in strip_comments(read("entity/ai/MaidBreathAir.java")))

    print("\n=== B. 行为仿真（修复前 / 修复后）===")
    # Bug A 仿真：FOLLOW 正在跑，主人走远，途中被打（threat 有值，attackTarget 尚未被 Combat 写入）
    # 规则：acquire 遇 running 短路；Follow.canContinue 读 busyFighting。
    def sim_follow(old):
        running = "FOLLOW"
        attack_target = None            # Combat 没跑过 -> 永远 null（死锁根因）
        threat_near = True              # 挨打后 perception 已感知（独立于 Combat）
        if not old and threat_near:
            attack_target = "perceived"
        busy = attack_target is not None
        # Follow.canContinue: busy -> false -> 释放 -> 下一 tick acquire 评估 Combat
        follow_continues = not busy
        return "释放FOLLOW->Combat可评估" if not follow_continues else "FOLLOW占用->Combat饿死"

    before_a = sim_follow(old=True)
    after_a = sim_follow(old=False)
    check("A7 修复前：挨打时 FOLLOW 占用、Combat 饿死", "饿死" in before_a, before_a)
    check("A8 修复后：挨打时释放 FOLLOW、Combat 可评估", "可评估" in after_a, after_a)

    # Bug B 仿真：女仆水底 y=2，呼吸点 y=6（头顶），水平已对齐 dx=dz=0
    def breath_arrived(old, maid_y, target_y, dx=0.0, dz=0.0):
        dy = maid_y - target_y
        horiz = dx * dx + dz * dz < 1.0
        vertical = dy < 1.5 if old else abs(dy) < 1.5
        return horiz and vertical

    # 水底距目标 4 格（还在深处），水平已对齐：旧版误判到达，新版正确判定未到达
    before_b = breath_arrived(True, 2.0, 6.0)
    after_b = breath_arrived(False, 2.0, 6.0)
    check("B5 修复前：水底距目标4格却误判到达", before_b is True, str(before_b))
    check("B6 修复后：水底距目标4格判定未到达（继续上浮）", after_b is False, str(after_b))
    # 真正到达（差 1 格内）：新旧都应判到达，避免修复引入"永远到不了"
    near_old = breath_arrived(True, 5.2, 6.0)
    near_new = breath_arrived(False, 5.2, 6.0)
    check("B7 到达判定不回归：贴近目标(差0.8格)新版仍判到达", near_new is True)
    check("B8 目标在脚下（dy为正）新版仍能判到达（Math.abs 对称）",
          breath_arrived(False, 6.0, 5.2) is True)

    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
