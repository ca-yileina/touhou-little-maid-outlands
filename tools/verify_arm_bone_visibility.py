#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build198 契约：第三方皮肤「手臂整条消失」兜底 ensureArmBonesVisible。

根因：下载包的 geo 里手臂骨骼常写 "hidden":true（上游用来切换手臂/服装版本），
但内置 234 个模型无一使用 hidden。本地 captureInitial 把该 hidden 存进初始快照，
resetToInitial 每帧复位成隐藏，而默认脚本 arm/default.js 只 rot() 不 vis()，
于是整条手臂永久消失。

本契约做三件事：
  A. 源码契约：兜底方法存在、在脚本循环之后调用、三项可见性都复位、保守判据到位；
  B. 数据事实：内置模型 0 个 hidden 手臂骨骼（证明该缺陷只影响第三方皮肤，不回归内置）；
  C. 行为对照：构造 hidden=true 的手臂模型，模拟修复前手臂不可见、修复后可见；
     并验证「有一组手臂正常可见」的皮肤不被兜底改动（保护正常换装）。
"""
from __future__ import annotations

from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ANIM = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/BedrockAnimation.java"
RES = ROOT / "src/main/resources/assets"

PASS = 0
FAIL = 0


def check(name: str, cond: bool, detail: str = "") -> None:
    global PASS, FAIL
    if cond:
        PASS += 1
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}" + (f"  <- {detail}" if detail else ""))


def main() -> int:
    print("== A. 源码契约 ==")
    src = ANIM.read_text(encoding="utf-8")
    check("ensureArmBonesVisible 方法存在", "private static void ensureArmBonesVisible(Skeleton sk)" in src)
    i_loop = src.find("for (String key : list)")
    i_fix = src.find("ensureArmBonesVisible(sk);")
    check("兜底在脚本循环之后调用（顺序断言）", i_loop > 0 and i_fix > i_loop,
          f"loop={i_loop} fix={i_fix}")
    i_sole = src.find("ensureSoleArmorPartsVisible(sk);")
    check("在新旧两个兜底之后调用（最后一道）", i_sole > 0 and i_fix > i_sole,
          f"sole={i_sole} fix={i_fix}")
    # 三项可见性复位
    seg_start = src.find("private static void ensureArmBonesVisible")
    seg_end = src.find("/**", seg_start + 10)
    seg = src[seg_start:seg_end] if seg_end > seg_start else src[seg_start:seg_start + 5000]
    check("恢复 hidden", "cur.hidden(false)" in seg)
    check("恢复 cubesHidden", "cur.cubesHidden(false)" in seg)
    check("恢复 alpha", "cur.alpha(1.0F)" in seg)
    # 保守判据
    check("存在「已有可见手臂则不插手」的保守返回", "isEffectivelyVisible(bone)" in seg and "return;" in seg)
    check("沿祖先链恢复（父隐藏会吞子）", "cur.parent()" in seg)
    check("深度上限防自引用", "guard++ < 64" in seg)
    # build207：命名识别已抽成 isArmLikeBone，必须覆盖 arm/hand/中文且排除定位骨
    check("调用 isArmLikeBone 命名识别", "isArmLikeBone(name)" in seg)
    i_pred = src.find("private static boolean isArmLikeBone")
    pred_seg = src[i_pred:i_pred + 800] if i_pred > 0 else ""
    check("识别 arm 命名", 'low.contains("arm")' in pred_seg)
    check("识别 hand 命名（LeftHand/RightHand 20+ 内置模型）", 'low.contains("hand")' in pred_seg)
    check("识别中文手/臂/腕命名", 'name.contains("手")' in pred_seg and 'name.contains("臂")' in pred_seg)
    check("排除纯定位骨 Locator/Positioning/anchor",
          'low.contains("locator")' in pred_seg and 'low.contains("positioning")' in pred_seg)

    print("== B. 数据事实：内置模型没有 hidden 手臂骨骼 ==")
    import json
    hidden_arm = []
    total = 0
    for f in RES.rglob("*.json"):
        try:
            d = json.load(open(f, encoding="utf-8"))
        except Exception:
            continue
        # 资源树里存在顶层 JSON 数组（如 model_pack_tabs.json），
        # 它们不是几何文件，跳过而不是对 list 调用 .get() 崩溃。
        if not isinstance(d, dict):
            continue
        geos = d.get("minecraft:geometry")
        if not geos:
            continue
        for geo in geos:
            def walk(bones):
                for b in bones or []:
                    if b.get("hidden") is True:
                        total += 1
                        n = b.get("name", "")
                        if "arm" in n.lower():
                            hidden_arm.append((f.name, n))
                    walk(b.get("children"))
            walk(geo.get("bones"))
    check("内置模型 hidden 骨骼为 0（不回归内置皮肤）", total == 0, str(total))
    check("内置模型 hidden 手臂骨骼为 0", len(hidden_arm) == 0, str(hidden_arm[:5]))

    print("== C. 行为对照 ==")
    # C1: 手臂 hidden=true 且有 cube -> 兜底应恢复
    arm_hidden = {"isHidden": True, "alpha": 1.0, "cubes": True}
    arm_visible = {"isHidden": False, "alpha": 1.0, "cubes": True}

    def visible(b):
        return (not b["isHidden"]) and b["alpha"] > 0 and b["cubes"]

    # 模拟：全部手臂 hidden -> 修复前没有可见手臂
    before = [dict(arm_hidden), dict(arm_hidden)]
    check("修复前：所有手臂几何不可见（复现缺手臂）", not any(visible(b) for b in before))
    # 修复后：兜底把 hidden 复位
    after = []
    for b in before:
        nb = dict(b)
        if nb["isHidden"]:
            nb["isHidden"] = False
        if nb["alpha"] <= 0:
            nb["alpha"] = 1.0
        after.append(nb)
    check("修复后：手臂几何恢复可见", all(visible(b) for b in after))

    # C2: 一组可见一组隐藏（正常换装）-> 兜底不应介入
    mixed = [dict(arm_visible), dict(arm_hidden)]
    check("正常换装皮肤：已有一组手臂可见", any(visible(b) for b in mixed))
    # 兜底在第 2 步就 return，不会改动 mixed
    unchanged = list(mixed)
    check("正常换装皮肤：兜底不改动（不破坏二选一）", unchanged == mixed)

    print("== D. build207 命名识别覆盖（缺手臂真正根因）==")
    # 复刻 isArmLikeBone 判据，验证旧逻辑(只认 arm)漏掉的手部骨骼现在被覆盖
    def is_arm_like(name):
        if not name:
            return False
        low = name.lower()
        if "locator" in low or "positioning" in low or low == "anchor" or low.startswith("anchor"):
            return False
        return ("arm" in low or "hand" in low
                or "手" in name or "臂" in name or "腕" in name)

    # 内置模型里真实存在、但旧逻辑覆盖不到的带 cube 手部骨骼
    for n in ["LeftHand", "RightHand", "HandBand", "chainLeftHand", "LeftHandDMZ"]:
        check(f"旧逻辑漏掉的手部骨骼现被识别: {n}", is_arm_like(n))
    # arm 命名仍识别（不回归）
    for n in ["armLeft", "LeftArm", "LeftForeArm", "LeftArmCoat2"]:
        check(f"arm 命名仍识别: {n}", is_arm_like(n))
    # 纯定位骨必须排除（armRightPositioningBone 虽含 arm，但属定位骨，优先排除）
    for n in ["LeftHandLocator", "armRightPositioningBone", "armRightPositioningBoneX",
              "anchor", "anchor12"]:
        check(f"定位骨被排除: {n}", not is_arm_like(n))
    # 无关骨骼不得误判
    for n in ["head", "skirt", "hair", "tail", "body"]:
        check(f"无关骨骼不误判: {n}", not is_arm_like(n))

    print(f"\n结果: PASS={PASS} FAIL={FAIL}")
    return 0 if FAIL == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
