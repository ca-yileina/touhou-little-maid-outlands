#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build219 契约：backport.5 全领域精细排查（「只差几行」小改动）融合成果。

本轮用归一化逐行 diff 扫描全部 339 个同名文件，强力剔除 Java8->25 语法现代化
差异（var / switch 表达式 / 模式匹配 / record / List.of），聚焦以前扫描器
（只看相似度<0.6 的重写级差异）漏掉的「只差几行」真实修复。甄别后融合：

  1. JoyType 补 GOMOKU_WIN(+8)/CCHESS_WIN(+4)/WCHESS_WIN(+4) 三个胜利枚举。
     三个 tile entity 早已调用 applyJoy("...Win")，但枚举缺失导致 byName 返回 null，
     赢棋的额外好感与经验奖励静默失效（确定 bug）。
  2. BedrockPose：入睡时 sitting/riding 强制 !sleeping，避免睡姿与坐姿/骑姿骨骼
     同时显示（躺床时坐垫 EntitySit 让 isRiding() 为 true，会覆盖睡姿腿）。
  3. RenderMaid（非 Geo 兜底渲染器）补 applyRotations override 调用 MaidBedPose.apply，
     修模型目录缺失回落时入睡仍是站姿。
  4. CommandMaidAltar.runSelfTest：控制台 sender 用 world.getSpawnPoint() 替代 (0,0,0)，
     避免自检在错误坐标找不到平地。

诚实边界（未融合）：BuiltinModelTabs（需 split() 改 GUI 分页架构，与 PJ 现有分页冲突）、
ContainerMaidSettings（PJ GUI 继承链是 GuiMaidBase 而非 GuiContainer，架构分叉）、
WizardrySpells 高级增强（build216 已知无法证伪而回退）、MaidGlobalConfigSpec 两项配置
（PJ「配置表 7 项」是有意门禁设计，默认值已与 backport 一致）、动画整链（GeckoLib API）。
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
PASS = 0
FAIL = 0


def check(name: str, ok: bool) -> None:
    global PASS, FAIL
    if ok:
        PASS += 1
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}")


def src(rel: str) -> str:
    return (PKG / rel).read_text(encoding="utf-8")


print("=== 1. JoyType 三个胜利枚举（赢棋好感奖励）===")
joy = src("entity/JoyType.java")
# build239：上游 cooldown 是 tick（20 tick/秒），换算毫秒须 ×50。
# 旧值是 12_000/18_000ms（把 12000/18000 tick 当毫秒，快 50 倍），已修正为
# 600_000/900_000ms（=上游 12000/18000 tick × 50）。
check("GOMOKU_WIN +8 好感 / 上游12000tick=600s 冷却",
      'GOMOKU_WIN("GomokuWin", 8, 600_000)' in joy)
check("CCHESS_WIN +4 好感 / 上游18000tick=900s 冷却",
      'CCHESS_WIN("CChessWin", 4, 900_000)' in joy)
check("WCHESS_WIN +4 好感 / 沿用上游重复键 CChessWin",
      'WCHESS_WIN("CChessWin", 4, 900_000)' in joy)
check("typeName 与 tile 调用点一致（GomokuWin/CChessWin，国际象棋共用 CChessWin）",
      all('applyJoy' in src(f"block/{f}") for f in
          ("TileEntityGomoku.java", "TileEntityChineseChess.java", "TileEntityWChess.java"))
      and 'applyJoy("WChessWin")' not in src("block/TileEntityWChess.java"))

print("\n=== 2. BedrockPose 睡姿/坐姿互斥 ===")
pose = src("client/BedrockPose.java")
check("sitting 带 !sleeping 门控",
      'boolean sitting = !sleeping && (maid.isSitting()' in pose)
check("riding 带 !sleeping 门控",
      'boolean riding = !sleeping && maid.isRiding()' in pose)
check("门控值传给 applyVisibility",
      'applyVisibility(bones, maid, sleeping, sitting, riding, ageInTicks)' in pose)

print("\n=== 3. RenderMaid 兜底渲染器睡姿躺倒 ===")
render = src("client/RenderMaid.java")
check("override applyRotations",
      'protected void applyRotations(EntityMaid maid, float age, float bodyYaw, float partialTicks)' in render)
check("调用 MaidBedPose.apply",
      'if (!MaidBedPose.apply(maid, 1.0F))' in render
      and 'super.applyRotations(maid, age, bodyYaw, partialTicks)' in render)

print("\n=== 4. CommandMaidAltar 控制台自检基准点 ===")
cmd = src("command/CommandMaidAltar.java")
check("非玩家 sender 用 world.getSpawnPoint()",
      'sender instanceof EntityPlayer ? sender.getPosition() : world.getSpawnPoint()' in cmd)

print(f"\n=== 汇总：{PASS} PASS / {FAIL} FAIL ===")
sys.exit(1 if FAIL else 0)
