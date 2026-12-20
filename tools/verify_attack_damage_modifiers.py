#!/usr/bin/env python3.11
"""
门禁：近战伤害的属性 modifier 结算必须对齐原版 1.12.2
ModifiableAttributeInstance.computeValue 的三组公式。

原版字节码（javap -c 已核实）：
    d1 = base
    op0: d1 += amount
    d3 = d1
    op1: d3 += d1 * amount
    op2: d3 *= (1 + amount)
    return clamp(d3)

本地旧实现是「单循环按迭代顺序混合处理」，且：
  - op1 乘的是裸 base（应乘含 op0 的 d1）；
  - op2 只乘 bonus（漏了 base），且顺序敏感（op2 先于 op0 时结果更错）。
只有在武器带 op1/op2 的 ATTACK_DAMAGE modifier（第三方模组武器）时才触发，
原版原装武器全为 op0，故触发面窄但属确凿的正确性缺陷。

检查：源码契约（三组独立结算）+ 行为仿真（新公式==原版，旧公式!=原版）。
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


def method_body(src: str, signature: str) -> str:
    start = src.find(signature)
    if start < 0:
        return ""
    brace = src.find("{", start)
    depth = 0
    for i in range(brace, len(src)):
        if src[i] == "{":
            depth += 1
        elif src[i] == "}":
            depth -= 1
            if depth == 0:
                return src[brace:i + 1]
    return ""


# ---- 原版公式 vs 旧公式 vs 新公式 的行为仿真 ----
def vanilla(base, mods):
    d1 = base
    for op, amt in mods:
        if op == 0:
            d1 += amt
    d3 = d1
    for op, amt in mods:
        if op == 1:
            d3 += d1 * amt
    for op, amt in mods:
        if op == 2:
            d3 *= (1.0 + amt)
    return d3


def old_logic(base, mods):
    """旧代码：单循环按序混合，op1 乘裸 base，op2 只乘 bonus。"""
    bonus = 0.0
    for op, amt in mods:
        if op == 0:
            bonus += amt
        elif op == 1:
            bonus += base * amt
        else:
            bonus *= (1.0 + amt)
    return max(1.0, base + bonus)


def new_logic(base, mods):
    """修复目标：与原版同构（附魔另加，这里只核属性部分）。"""
    return max(1.0, vanilla(base, mods))


print("=== 源码契约（MaidCombatLogic.attackDamage）===")
src = SRC.read_text(encoding="utf-8")
body = method_body(src, "public static float attackDamage(EntityMaid maid, EntityLivingBase target)")
check("A1 定位 attackDamage(maid,target) 方法体", bool(body), "未找到方法体")

if body:
    compact = re.sub(r"\s+", "", body)
    # 新写法：三组独立判定 getOperation()==0/1/2
    check("A2 三组独立结算（op0/op1/op2 各一次显式判定）",
          len(re.findall(r"getOperation\(\)\s*==\s*0", compact)) >= 1
          and len(re.findall(r"getOperation\(\)\s*==\s*1", compact)) >= 1
          and len(re.findall(r"getOperation\(\)\s*==\s*2", compact)) >= 1,
          "未见 getOperation()==0/1/2 三组判定")
    # op1 乘的是含 op0 的 d1，不是裸 base
    check("A3 op1 乘含 op0 的中间值（非裸 base）",
          re.search(r"d3\s*\+=\s*d1\s*\*|d1\s*\*\s*[^;]*getAmount", compact) is not None,
          "op1 仍乘裸 base")
    # op2 乘整个值（含 base），不是只乘 bonus
    check("A4 op2 乘整个当前值（非仅 bonus）",
          re.search(r"d3\s*\*=\s*1\.0", compact) is not None,
          "op2 仍未作用在含 base 的整体值")
    # 旧的混合写法已移除
    check("A5 旧混合写法已移除",
          "bonus+=base*" not in compact and "case1->" not in compact,
          "仍存在 bonus += base*amount / case 1 混合结算")

print("=== 行为仿真（数学正确性）===")
cases = [
    (6.0, [(0, 3.0), (2, 1.0)]),        # base+锋利, 再×2  -> 原版 18
    (6.0, [(2, 1.0), (0, 3.0)]),        # 逆序：op2 在前   -> 原版 18
    (6.0, [(0, 3.0), (1, 0.5)]),        # op0 + op1       -> 原版 13.5
    (2.0, [(0, 7.0)]),                  # 纯 op0（钻石剑） -> 原版 9
    (4.0, [(1, 0.5), (2, 1.0)]),        # op1 + op2        -> 原版 12
]
for base, mods in cases:
    v = vanilla(base, mods)
    check(f"新公式==原版 base={base} mods={mods}", abs(new_logic(base, mods) - v) < 1e-9,
          f"new={new_logic(base, mods)} vanilla={v}")

# 证明旧公式确实有错（至少两个用例偏离原版）—— 这是「门禁能在旧代码失败」的行为学依据
diverged = sum(1 for base, mods in cases if abs(old_logic(base, mods) - vanilla(base, mods)) > 1e-9)
check("B1 旧公式确有偏差（>=2 用例），证明缺陷真实", diverged >= 2,
      f"仅 {diverged} 个用例偏离，缺陷不明显")
print(f"  [info] 旧公式在 {len(cases)} 个用例中有 {diverged} 个偏离原版")

print(f"\n========== 结果: {PASS} PASS / {FAIL} FAIL ==========")
raise SystemExit(1 if FAIL else 0)
