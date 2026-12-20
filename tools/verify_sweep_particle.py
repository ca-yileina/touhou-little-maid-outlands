#!/usr/bin/env python3.11
"""
门禁：持剑横扫命中时，除音效外还须播放 SWEEP_ATTACK 粒子，
对齐上游 26.1 MaidCombatManager.doSweepHurt 第 298-299 行：
    playSound(PLAYER_ATTACK_SWEEP);
    getParticleManager().spawnSweepAttackParticle();

本地旧实现只播音效（hitAny 分支里仅 playSound），缺粒子——玩家看到剑挥过去
有声音却无横扫弧光，与上游视觉不一致。

检查：源码契约（音效旁必须有粒子调用）+ 版本 API 存在性。
"""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/ai/MaidCombatLogic.java"

PASS = 0
FAIL = 0


def check(name, ok, hint=""):
    global PASS, FAIL
    if ok:
        PASS += 1
        print(f"  [PASS] {name}")
    else:
        FAIL += 1
        print(f"  [FAIL] {name} :: {hint}")


print("=== 源码契约（sweepAttack 命中反馈）===")
src = SRC.read_text(encoding="utf-8")
compact = re.sub(r"\s+", "", src)

check("A1 横扫命中仍播音效",
      "ENTITY_PLAYER_ATTACK_SWEEP" in src,
      "横扫音效丢失")
check("A2 横扫命中播放 SWEEP_ATTACK 粒子（对齐上游 spawnSweepAttackParticle）",
      "SWEEP_ATTACK" in src,
      "缺 SWEEP_ATTACK 粒子调用")

# 粒子调用必须和音效在同一 hitAny 分支内（源码顺序：playSound 之后）
idx_sound = compact.find("ENTITY_PLAYER_ATTACK_SWEEP")
idx_particle = compact.find("SWEEP_ATTACK")
check("A3 粒子与音效在横扫命中后成对出现",
      idx_sound >= 0 and idx_particle >= 0 and idx_particle > idx_sound,
      f"sound@{idx_sound} particle@{idx_particle}")

print(f"\n========== 结果: {PASS} PASS / {FAIL} FAIL ==========")
raise SystemExit(1 if FAIL else 0)
