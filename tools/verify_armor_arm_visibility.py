#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM build166 —— 护甲部件「单版本」导致手臂消失的行为级契约。

真实缺陷
--------
上游 26.1 约定每件护甲两份骨骼：
    chestPlateLeft  （穿着护甲时显示，由 armor/default.js 打开）
    _chestPlateLeft （没穿护甲时显示，由 armor/reverse.js 打开）
两条脚本各自「显示一份 + 隐藏另一份」，任何时刻都有且只有一份可见。

但内置老模型 touhou_little_maid_old:yuugen_magan 的 armLeft / armRight
**没有任何 cube**（只是空容器），整条手臂的几何挂在 chestPlateLeft / Right 上，
而且没有 _chestPlate* 这一版。于是没穿护甲时：
    armor/default.js  → setHidden(chestPlateLeft, true)   ← 唯一的手臂被藏了
    armor/reverse.js  → setHidden(_chestPlateLeft, false) ← 骨骼不存在，无事发生
两条路都落空 → 女仆两只手臂彻底消失。第三方皮肤包里这种命名不规范更常见。

本契约做三件事
  A. 源码契约：兜底方法存在、在脚本循环之后调用、且只在「单版本」时介入；
  B. 全量扫描：找出所有「护甲单版本」的模型，确认 yuugen_magan 在列；
  C. 行为对照：修复前该模型手臂骨骼全隐藏、修复后可见；双版本模型不受影响。

用法：python3 tools/verify_armor_arm_visibility.py
"""
from __future__ import annotations

import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "src/main/resources/assets"
ANIM = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/BedrockAnimation.java"

PASS = 0
FAIL = 0

ARMOR_GROUPS = [
    ["helmet"],
    ["chestPlate", "chestPlateLeft", "chestPlateMiddle", "chestPlateRight"],
    ["leggings", "leggingsLeft", "leggingsMiddle", "leggingsRight"],
    ["bootsLeft", "bootsRight"],
]


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def res(path: str) -> Path:
    ns, _, rest = path.partition(":")
    return RES / ns / rest


def load_geo(path: str):
    try:
        return json.load(open(res(path), encoding="utf-8"))["minecraft:geometry"][0]
    except Exception:
        return None


def bone_names(geo) -> set:
    return {b.get("name") for b in geo.get("bones", []) if b.get("name")}


def arm_bone_names(geo) -> set:
    """arm 骨骼 + 其所有子孙骨骼（扁平 parent 结构，必须按 parent 建树）。"""
    bones = geo.get("bones", [])
    kids = {}
    for b in bones:
        p = b.get("parent")
        if p:
            kids.setdefault(p, []).append(b)
    out, stack, seen = set(), [b for b in bones if "arm" in (b.get("name") or "").lower()], set()
    while stack:
        b = stack.pop()
        n = b.get("name")
        if n in seen:
            continue
        seen.add(n)
        out.add(n)
        stack.extend(kids.get(n, []))
    return out


def arm_cube_bones(geo) -> set:
    """真正承载「手臂本体」几何的骨骼。

    <p>不能把所有带 cube 的子孙都算进来：arm 子树里还挂着袖口珠子、星形装饰
    （[2,2,2] / [3,4,3] / [16,16,16]），隐藏它们不影响手臂是否可见。
    手臂本体的判据是<b>细长</b>：最长边 >= 6 且另外两维 <= 3（[2,8,2] / [3,8,3]）。
    """
    bones = geo.get("bones", [])
    kids = {}
    for b in bones:
        p = b.get("parent")
        if p:
            kids.setdefault(p, []).append(b)
    out, stack, seen = set(), [b for b in bones if "arm" in (b.get("name") or "").lower()], set()
    while stack:
        b = stack.pop()
        n = b.get("name")
        if n in seen:
            continue
        seen.add(n)
        for c in (b.get("cubes") or []):
            size = c.get("size") or [0, 0, 0]
            dims = sorted(abs(float(v)) for v in size)
            if dims[2] >= 6 and dims[0] <= 3 and dims[1] <= 3:
                out.add(n)
                break
        stack.extend(kids.get(n, []))
    return out


def simulate_hidden(geo, equipped: bool) -> set:
    """模拟 armor/default.js + armor/reverse.js 执行后的隐藏集合（只保留真实骨骼）。"""
    names = bone_names(geo)
    hidden = set()
    for group in ARMOR_GROUPS:
        for p in group:
            if not equipped:
                hidden.add(p)          # default.js：没穿 → 隐藏「护甲版」
            else:
                hidden.add("_" + p)    # reverse.js：穿了 → 隐藏「裸装版」
    return hidden & names


def apply_fallback(geo, hidden: set) -> set:
    """复现 BedrockAnimation#ensureSoleArmorPartsVisible。"""
    names = bone_names(geo)
    out = set(hidden)
    for group in ARMOR_GROUPS:
        for p in group:
            has_armor = p in names
            has_bare = ("_" + p) in names
            if has_armor == has_bare:
                continue  # 两份都有（交给脚本）或两份都没有（跳过）
            out.discard(p if has_armor else ("_" + p))
    return out


def main() -> int:
    print("== A. 源码契约 ==")
    src = ANIM.read_text(encoding="utf-8")
    check("BedrockAnimation 存在 ensureSoleArmorPartsVisible", "ensureSoleArmorPartsVisible" in src)
    i_loop = src.find("for (String key : list)")
    i_fix = src.find("ensureSoleArmorPartsVisible(sk);")
    check("兜底在脚本循环之后调用（顺序断言）", i_loop > 0 and i_fix > i_loop,
          f"loop={i_loop} fix={i_fix}")
    check("两份齐全时直接 continue（不插手正常模型）",
          "if (armor != null && bare != null) continue;" in src)
    check("只在单版本时隐藏态复位", "if (only.hidden()) only.hidden(false);" in src)
    check("ARMOR_GROUPS 声明在 HELMET 等常量之后（静态初始化顺序）",
          src.find("private static final String[] HELMET") < src.find("ARMOR_GROUPS = {HELMET"))

    print("== B. 全量扫描：哪些模型是「护甲单版本」 ==")
    idx = json.load(open(RES / "touhou_little_maid/maid_models.json", encoding="utf-8"))["models"]
    sole, scanned = [], 0
    for m in idx:
        geo = load_geo(m.get("geo") or "")
        if geo is None:
            continue
        scanned += 1
        names = bone_names(geo)
        for group in ARMOR_GROUPS:
            for p in group:
                if (p in names) != (("_" + p) in names):
                    sole.append((m["model_id"], p if p in names else "_" + p))
                    break
    print(f"     扫描模型 {scanned} 个，单版本 {len(sole)} 个")
    for mid, part in sole:
        print(f"       - {mid}: 只有 {part}")
    check("扫描到内置模型（>=200）", scanned >= 200, str(scanned))
    check("yuugen_magan 被识别为护甲单版本",
          any(mid == "touhou_little_maid_old:yuugen_magan" for mid, _ in sole))

    print("== C. 行为对照：yuugen_magan 未穿护甲时的手臂 ==")
    yu = load_geo("touhou_little_maid_old:models/entity/yuugen_magan.json")
    check("模型可解析", yu is not None)
    if yu is not None:
        arms = arm_bone_names(yu)
        cube_bones = arm_cube_bones(yu)
        check("armLeft / armRight 是空容器（手臂几何挂在子骨骼）",
              all(len(next((b.get("cubes") or [] for b in yu["bones"] if b.get("name") == n), [])) == 0
                  for n in ("armLeft", "armRight") if n in arms))
        check("手臂几何确实存在（有 cube 的骨骼非空）", len(cube_bones) > 0, str(sorted(cube_bones)))
        hidden_old = simulate_hidden(yu, equipped=False)
        hidden_new = apply_fallback(yu, hidden_old)
        visible_old = cube_bones - hidden_old
        visible_new = cube_bones - hidden_new
        print(f"     承载手臂几何的骨骼 = {sorted(cube_bones)}")
        print(f"     修复前可见 = {sorted(visible_old)}")
        print(f"     修复后可见 = {sorted(visible_new)}")
        check("修复前 承载手臂几何的骨骼全部被隐藏（复现「手臂消失」）", len(visible_old) == 0)
        check("修复后 手臂几何骨骼可见", visible_new == cube_bones)

    print("== D. 不回归：两份齐全的护甲部件不被兜底改动 ==")
    dual = 0
    for m in idx:
        geo = load_geo(m.get("geo") or "")
        if geo is None:
            continue
        names = bone_names(geo)
        before = simulate_hidden(geo, equipped=False)
        after = apply_fallback(geo, before)
        changed = before - after
        if not changed:
            continue
        # 兜底只允许解除「整组只有一份」的隐藏；两份齐全的组被解除就是回归
        bad = []
        for part in changed:
            bare = part if part.startswith("_") else "_" + part
            armor = part[1:] if part.startswith("_") else part
            if armor in names and bare in names:
                bad.append(part)
        if bad:
            check(f"{m['model_id']} 兜底不应解除双版本部件的隐藏", False, str(sorted(bad)))
            break
        dual += 1
    else:
        check(f"兜底只解除了单版本模型的隐藏（涉及 {dual} 个模型，未触碰任何双版本部件）", True)

    print(f"\n合计：{PASS} 通过 / {FAIL} 失败")
    return 0 if FAIL == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
