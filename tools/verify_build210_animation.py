#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build210 契约：原生引擎接上动画（AnimBone 抽象层）。

背景：原生 Bedrock 引擎（client/bedrock/*）此前只画静态姿态 ——
`BedrockNativeRenderer.render(model, null)`，动画接口 `BedrockNativeModel.Anim`
全项目零实现。而 BedrockAnimation 的 81 个上游脚本是直接操作 SauriaLib
`GeoBone` 的，原生路径搭不上。

build210 引入 `AnimBone` 骨骼视图：脚本只依赖「角度 / 位移 / 显隐 / 子节点 /
初始快照」，两边各自实现（GeoBoneRef 委托、Node 直连），于是同一套脚本同时驱动
两条渲染链。

本契约锁定：
  A. 抽象层存在且 Node 已实现；
  B. 原生入口复用同一份脚本内核（不是另写一套）；
  C. 渲染器真的消费了动画结果（visible 与 offset）；
  D. 数据事实：内置 BEDROCK 模型里有脚本会操作的骨骼名（否则动画等于空转）。
"""
from __future__ import annotations

import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client"
ANIM = BASE / "BedrockAnimation.java"
NATIVE_MODEL = BASE / "bedrock/BedrockNativeModel.java"
NATIVE_RENDERER = BASE / "bedrock/BedrockNativeRenderer.java"
ANIM_BONE = BASE / "bedrock/AnimBone.java"
RENDER_NATIVE = BASE / "RenderMaidNative.java"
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
    print("== A. AnimBone 抽象层 ==")
    check("AnimBone 接口存在", ANIM_BONE.exists())
    bone_src = ANIM_BONE.read_text(encoding="utf-8") if ANIM_BONE.exists() else ""
    for m in ("rotX", "rotY", "rotZ", "posY", "hidden", "ownCubeCount",
              "children", "parent", "initialTransform"):
        check(f"AnimBone 定义 {m}", re.search(rf"\b{m}\(", bone_src) is not None)

    model_src = NATIVE_MODEL.read_text(encoding="utf-8")
    check("原生 Node 实现 AnimBone", "class Node implements AnimBone" in model_src)
    # 位移偏移必须与 base pivot 分开存（上游 BedrockPart.offsetX/Y/Z 语义）
    check("Node 有动画位移偏移 ox/oy/oz", "public float ox, oy, oz;" in model_src)
    check("Node 有可见性开关 visible", "public boolean visible" in model_src)
    check("Node 记录父节点（祖先链兜底要用）", "public Node parent;" in model_src)
    check("解析时回填 parent", "n.parent = p;" in model_src and "n.parent = model.root;" in model_src)

    print("== B. 两条渲染链共用同一份脚本内核 ==")
    anim_src = ANIM.read_text(encoding="utf-8")
    check("存在 GeoModel 入口", "public static void apply(GeoModel model" in anim_src)
    check("存在原生入口", "public static void apply(BedrockNativeModel model" in anim_src)
    check("入口都下发到 Skeleton 内核", anim_src.count("apply(skeletonOf(") >= 2)
    check("Skeleton 内核存在", "private static void apply(Skeleton sk" in anim_src)
    check("骨架按模型缓存（弱引用，换包可回收）",
          "WeakHashMap<>()" in anim_src and "SKELETONS" in anim_src)
    # 脚本注册表只有一份：不允许出现第二套 REGISTRY
    check("脚本注册表唯一", anim_src.count("Map<String, Script> REGISTRY") == 1)

    # 顺序契约：复位 → 脚本循环 → 护甲兜底 → 手臂兜底
    i_reset = anim_src.find("resetToInitial(sk);")
    i_loop = anim_src.find("for (String key : list)")
    i_sole = anim_src.find("ensureSoleArmorPartsVisible(sk);")
    i_arm = anim_src.find("ensureArmBonesVisible(sk);")
    check("顺序：复位→脚本→护甲兜底→手臂兜底",
          0 <= i_reset < i_loop < i_sole < i_arm, f"{i_reset},{i_loop},{i_sole},{i_arm}")

    print("== C. 渲染器消费动画结果 ==")
    rnd = NATIVE_RENDERER.read_text(encoding="utf-8")
    check("不可见骨骼整棵跳过", "n.drawn = n.visible && (n.parent == null || n.parent.drawn)" in model_src and "!node.drawn" in rnd)
    check("平移叠加动画偏移", all(f"(n.p{a} + n.o{a}) / 16.0F" in model_src for a in "xyz"))
    check("每帧先执行动画回调", "if (tick != null) tick.apply(model);" in rnd)

    rn = RENDER_NATIVE.read_text(encoding="utf-8")
    check("原生渲染器接上脚本引擎", "BedrockAnimation.apply(m, maid, framePartial, scripts, frame)" in rn)
    check("拿当前模型的脚本列表", "scriptsFor(d)" in rn)
    check("使用当前渲染帧，退出时恢复嵌套调用的插值", "framePartial = partialTicks;" in rn
          and "framePartial = saved;" in rn and "ageInTicks - maid.ticksExisted" not in rn
          and "RenderFrame(limbSwing, limbSwingAmount, netHeadYaw, headPitch)" in rn)
    check("不再是静态 null 回调", "render(model, null)" not in rn)

    print("== D. 数据事实：脚本操作的骨骼名在 BEDROCK 模型里存在 ==")
    mm = json.load(open(RES / "touhou_little_maid/maid_models.json", encoding="utf-8"))
    bedrock = [m for m in mm.get("models", []) if m.get("kind") == "BEDROCK"]
    check("内置 BEDROCK 模型数 >= 200", len(bedrock) >= 200, str(len(bedrock)))

    # 抽样 40 个 BEDROCK 模型，统计手臂/头部骨骼命名命中率
    import random
    random.seed(20261202)
    sample = random.sample(bedrock, min(40, len(bedrock)))
    hit_arm = 0
    hit_head = 0
    for m in sample:
        geo_rl = m.get("geo") or ""
        ns, _, path = geo_rl.partition(":")
        gp = RES / ns / path
        if not gp.exists():
            continue
        try:
            d = json.load(open(gp, encoding="utf-8"))
        except Exception:
            continue
        names = set()
        for g in d.get("minecraft:geometry") or []:
            for b in g.get("bones") or []:
                names.add((b.get("name") or "").lower())
        if any("arm" in n or "hand" in n for n in names):
            hit_arm += 1
        if "head" in names:
            hit_head += 1
    check("抽样模型普遍有 head 骨骼（头部动画生效）", hit_head >= 30, f"{hit_head}/40")
    check("抽样模型普遍有 arm/hand 骨骼（手臂动画生效）", hit_arm >= 30, f"{hit_arm}/40")

    print(f"\n结果: PASS={PASS} FAIL={FAIL}")
    return 0 if FAIL == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
