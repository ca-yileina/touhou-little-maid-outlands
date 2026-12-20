#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r17 大规模完善回归门禁（只读源码，不依赖 Minecraft）。

固化本轮四条有上游证据的修复：
  A. 寻路层补查脚下格危险方块（岩浆块/仙人掌顶），镜像上游 y-1 DAMAGING 传播。
  B. 弹幕分档扫描半径对齐上游 DANMAKU_RANGE=64（旧写死 16 与注释矛盾）。
  C. 弹幕 enemyCount<=1 且 multishot>0 的自机狙档用满散布 (1-t)，其余档 /5。
  D. garage_kit 拾取成就补埋点（对齐上游 thrown_item_picked_up_by_player）。
  E. 近战触及基值注释同步（2.0 + 好感加成）。

用法: python3 tools/verify_r17_audit_fixes.py
"""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
PASS = FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def strip(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def main():
    # A. 寻路脚下格危险方块
    node = strip((PKG / "entity/ai/navigation/MaidWalkNodeProcessor.java").read_text(encoding="utf-8"))
    check("A1 节点处理器 body 格危险判定仍在",
          re.search(r"MaidMovement\.isHazard\(state\)", node) is not None)
    check("A2 节点处理器补查脚下 (x, y-1, z) 危险方块",
          re.search(r"isHazard\(world\.getBlockState\(new BlockPos\(x,\s*y\s*-\s*1,\s*z\)\)\)", node) is not None,
          "需镜像上游 y-1 DAMAGING 传播")
    check("A3 脚下检查仅在 WALKABLE 节点触发",
          re.search(r"type\s*==\s*PathNodeType\.WALKABLE\s*&&", node) is not None)

    # B/C. 弹幕
    atk = strip((PKG / "entity/task/AttackTaskExecutor.java").read_text(encoding="utf-8"))
    m = re.search(r"DANMAKU_SCAN_RADIUS\s*=\s*([0-9.]+)D", atk)
    check("B1 弹幕扫描半径 = 64（对齐上游 DANMAKU_RANGE，非旧 16）",
          m is not None and m.group(1) == "64.0", f"实际={m.group(1) if m else '未找到'}")
    check("B2 扫描 AABB 竖向也按半径（不再固定 4.0）",
          "grow(DANMAKU_SCAN_RADIUS, DANMAKU_SCAN_RADIUS, DANMAKU_SCAN_RADIUS)" in atk)
    check("C1 multishot 自机狙档把散布还原满值 (inaccuracy *= 5)",
          re.search(r"enemyCount\s*<=\s*1\s*&&\s*multishot\s*>\s*0[\s\S]{0,80}inaccuracy\s*\*=\s*5", atk) is not None)

    # D.（已撤回）garage_kit 成就是项目有意「未埋点」（见 verify_achievement_hooks.py：占位方块，
    #    玩家拿不到）。不在此处加触发/断言，避免与既有成就契约冲突。

    # E. 近战触及注释
    combat = (PKG / "entity/ai/MaidCombatLogic.java").read_text(encoding="utf-8")
    check("E1 近战基值 = 2.0（r15 对齐上游，注释/常量一致）",
          re.search(r"MELEE_REACH\s*=\s*2\.0D", combat) is not None)

    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    raise SystemExit(main())
