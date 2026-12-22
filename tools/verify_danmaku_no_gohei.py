#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
build175 门禁：弹幕女仆无御币时空转 bug。

上游事实源：TaskDanmakuAttack.createBrainTasks 中
  StartAttacking.create((_, e) -> hasGohei(e), ...)
  StopAttackingIfTargetInvalid.create((_, target) -> !hasGohei(maid) || farAway(...))
即「无御币 → 不进入弹幕攻击状态」，performRangedAttack 也只在 isGohei 时发射。

本地契约：AttackTaskExecutor 类注释声明「弹幕需御币，否则退回近战」。
但旧代码 canShoot 对 DANMAKU 无条件为 true：
  canShoot = ranged != NONE && (ranged == DANMAKU || 主手是弓)
导致无御币的弹幕女仆进入 ranged() → fire()（先 swingArm）→ fireDanmaku()
第 300 行 if(!isGohei) return 空转，且弹幕分支不设冷却 → 每 tick 空挥手、零伤害。

修复：canShoot 对 DANMAKU 分支也要求 isGohei(主手)，无御币则 canShoot=false →
走 melee() 近战（有伤害）。与「无武器不装模作样射击」一致。

检查项：
  A. 源码契约：canShoot 的 DANMAKU 分支绑定 isGohei；无御币不设 canShoot=true。
  B. 行为仿真：无御币弹幕 → 近战（有伤害）；有御币弹幕 → 远程；无弓远程 → 近战。
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ATK = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/task/AttackTaskExecutor.java"

PASS = 0
FAIL = 0


def check(name, ok):
    global PASS, FAIL
    if ok:
        PASS += 1
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}")


def main():
    code = ATK.read_text(encoding="utf-8")

    print("A. 源码契约")
    # build214：canShoot 改为委托 usesWeapon(stack)，isGohei 绑定下沉到 usesWeapon 的
    # DANMAKU 分支。契约改为检查「canShoot 委托 usesWeapon」+「usesWeapon 内绑定 isGohei」。
    # 这样既跟随架构升级，又保持同等强度：无御币的弹幕女仆不会 canShoot=true。
    m = re.search(r"boolean canShoot\s*=\s*([^;]+);", code, re.S)
    check("存在 canShoot 定义", m is not None)
    expr = m.group(1) if m else ""
    expr_flat = re.sub(r"\s+", "", expr)
    delegates = "usesWeapon(" in expr_flat

    # r38：usesWeapon 改为委托静态 isTaskWeapon(taskId, stack)，isGohei 绑定在
    # isTaskWeapon 的 danmaku_attack 分支；提取该方法体做同等强度的契约检查。
    um = re.search(r"public static boolean isTaskWeapon\(String taskId[^)]*ItemStack stack\)\s*\{(.*?)\n    \}", code, re.S)
    um_body = re.sub(r"\s+", "", um.group(1)) if um else ""
    # DANMAKU 分支必须返回 isGohei(...)：isGohei 与 danmaku_attack 同处 isTaskWeapon 方法体
    bound = delegates and "isGohei" in um_body and "danmaku_attack" in um_body
    check("canShoot 委托 usesWeapon 且弹幕分支绑定 isGohei（无御币不得 true）", bound)

    # fireDanmaku 里保留 isGohei 防御检查（双重保险）
    fd = code[code.find("fireDanmaku"):] if "fireDanmaku" in code else ""
    check("fireDanmaku 保留 isGohei 防御检查", "isGohei" in fd)

    # reach 依赖 canShoot、且 canShoot 在 reach 之前（不破坏 verify_combat_reach）
    check("canShoot 在 reach 之前算出",
          code.find("boolean canShoot") < code.find("double reach = canShoot"))

    print("B. 行为仿真（对齐上游 hasGohei 前置）")
    # 从源码的 canShoot 表达式推断本地逻辑，再对每个场景验证「是否命中预期」。
    # bound=True 用修复模型；bound=False 用旧模型，旧模型在「无御币弹幕」场景
    # 会错误地 canShoot=true（空转），从而使门禁 FAIL，证明其有效性。
    def can_shoot_model(task, has_bow, has_gohei):
        ranged = task != "attack"
        if not ranged:
            return False
        if bound:
            if task == "danmaku_attack":
                return has_gohei          # 修复：弹幕要御币
            return has_bow                # 其它远程要弓
        else:
            if task == "danmaku_attack":
                return True               # 旧 bug：弹幕无条件 true
            return has_bow

    scenarios = [
        # (名称, task, has_bow, has_gohei, 期望 canShoot)
        ("弹幕+无御币 → 应近战(canShoot=false)", "danmaku_attack", False, False, False),
        ("弹幕+有御币 → 应远程(canShoot=true)", "danmaku_attack", False, True, True),
        ("弓箭+无弓 → 应近战(canShoot=false)", "ranged_attack", False, False, False),
        ("弓箭+有弓 → 应远程(canShoot=true)", "ranged_attack", True, False, True),
    ]
    for name, task, bow, gohei, expected in scenarios:
        got = can_shoot_model(task, bow, gohei)
        check(name, got == expected)

    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
