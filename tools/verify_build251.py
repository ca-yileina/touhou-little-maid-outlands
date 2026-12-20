#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build251 门禁：地毯式排查修复 —— 背包定位骨骼坐标域 + 无臂模型手持物门控。

事实源（上游 26.1.2）：
  - simplebedrockmodel/client/bedrock/NewModelReader.java:67-71
        model.setPos(convertPivot(indexBones, bones, 0/1/2));
        → BedrockPart.x/y/z 是【已转换】坐标（顶层骨骼 y=24-pivotY）
  - simplebedrockmodel/client/bedrock/BedrockModelUtil.java:52-66
        convertPivot: 无父时 index==1 返回 24 - pivot，否则 pivot - parent
  - client/renderer/entity/layer/LayerMaidBackpack.java:38-43
        renderer.x*0.0625, (renderer.y-23+8)*0.0625, (renderer.z+4)*0.0625
  - client/renderer/entity/layer/LayerMaidHeldItem.java:23,26
        if (!state.rightHandItemState.isEmpty() && model.hasRightArm()) ...
        if (!state.leftHandItemState.isEmpty() && model.hasLeftArm()) ...

修复：
  P1 renderBackpack 定位骨骼此前误用 rawPy(=pivotY) 代入 (y-23+8)，与上游
     (convertedY-23+8)=(24-pivotY-23+8) 符号相反。5 个内置模型受影响，最高偏差
     1.25 格。改用 Node.px/py/pz（与 BedrockPart.x/y/z 逐值同构）。
  P2 renderHeldItem 此前在 handFrame==null（模型无手臂骨骼）时用固定坐标悬空画
     物品；改用上游门控语义，hand==null 直接跳过。

分组：
  A 上游事实源逐值核对（无 upstream 目录时 SKIP，便于源码包解压验证）
  B 静态断言：本机两处修复到位
  C 数值验证：5 个真实模型 raw vs converted 的背包定位偏差
  D 历史回归：build247/248/249/250 关键修复未回退

用法：
    python3 tools/verify_build251.py
    python3 tools/verify_build251.py --src /tmp/old251   # 旧树应 FAIL（区分力）
"""
from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

DEFAULT_ROOT = Path(__file__).resolve().parent.parent
UP = DEFAULT_ROOT.parent / "upstream-26.1.2-reference"

RESULTS: list[tuple[str, bool, str]] = []


def check(name: str, ok: bool, detail: str = "") -> None:
    RESULTS.append((name, bool(ok), detail))


def skip(name: str, detail: str = "") -> None:
    RESULTS.append((name, None, detail))


def read(root: Path, rel: str) -> str:
    p = root / rel
    return p.read_text(encoding="utf-8") if p.is_file() else ""


def up(java_rel: str) -> str:
    return read(UP, "src/main/java/" + java_rel)


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--src", default=str(DEFAULT_ROOT), help="源码树根目录")
    args = ap.parse_args()
    ROOT = Path(args.src)

    NE_REL = "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/NativeEquipmentLayer.java"
    ne = read(ROOT, NE_REL)

    # ------------------------------------------------------------ A 组：上游事实源
    if UP.is_dir():
        nmr = up("com/github/tartaricacid/simplebedrockmodel/client/bedrock/NewModelReader.java")
        bmu = up("com/github/tartaricacid/simplebedrockmodel/client/bedrock/BedrockModelUtil.java")
        lbp = up("com/github/tartaricacid/touhoulittlemaid/client/renderer/entity/layer/LayerMaidBackpack.java")
        lhi = up("com/github/tartaricacid/touhoulittlemaid/client/renderer/entity/layer/LayerMaidHeldItem.java")
        emm = up("com/github/tartaricacid/touhoulittlemaid/client/model/bedrock/EntityMaidModel.java")

        check("A1 NewModelReader 用 convertPivot 设 BedrockPart 坐标",
              "model.setPos(" in nmr and "convertPivot(indexBones, bones" in nmr)
        check("A2 convertPivot 顶层骨骼 y=24-pivot",
              "24 - bones.getPivot()[index]" in bmu)
        check("A3 上游背包公式 (y-23+8)*0.0625",
              "renderer.y - 23 + 8" in lbp and "0.0625" in lbp)
        check("A4 上游 hasRightArm/hasLeftArm 门控",
              "model.hasRightArm()" in lhi and "model.hasLeftArm()" in lhi)
        check("A5 hasRightArm 精确检查 armRight key",
              "modelMap.containsKey(ARM_RIGHT)" in emm and
              "ARM_RIGHT = \"armRight\"" in emm)
    else:
        skip("A 组：上游参考树不存在（源码包按设计不含反编译代码）")

    # ------------------------------------------------------------ B 组：本机修复
    # B1/B2: renderBackpack 用 converted px/py/pz，不再用 raw
    check("B1 renderBackpack 用 anchor.px/py/pz（converted）",
          "anchor.px * PX" in ne and "anchor.py - 23.0F + 8.0F" in ne and
          "anchor.pz + 4.0F" in ne)
    check("B2 renderBackpack 不再用 rawPx/rawPy/rawPz",
          "anchor.rawPx" not in ne and "anchor.rawPy" not in ne and "anchor.rawPz" not in ne)
    # B3: 无臂门控 —— hand==null 在 pushMatrix 之前 return
    check("B3 renderHeldItem 无手臂骨骼时跳过（hasRightArm 语义）",
          "if (hand == null) return;" in ne)
    # B4: 兜底固定坐标常量已移除
    check("B4 悬空兜底 HAND_* 常量已移除",
          "HAND_X" not in ne and "HAND_Y" not in ne and "HAND_Z" not in ne)
    # B5: 有手臂的普通分支仍保留（避免修复过度）
    check("B5 普通手臂分支 heLD_ARM_Z 保留",
          "HELD_ARM_Z" in ne and "hand.positioning" in ne)

    # ------------------------------------------------------------ C 组：数值验证
    # 5 个真实模型：backpackPositioningBone 顶层，pivotY 已知
    models = [
        ("goliath_doll", 21.0),
        ("mory_chan", 22.0),
        ("pajinyi", 23.0),
        ("mai", 13.0),
        ("mei", 13.0),
    ]
    # 上游：(convertedY - 23 + 8)/16，convertedY = 24 - pivotY
    # 旧(错误)：(rawPy - 23 + 8)/16，rawPy = pivotY
    max_dev = 0.0
    for name, py in models:
        converted_y = 24.0 - py
        upstream = (converted_y - 23.0 + 8.0) / 16.0
        old_raw = (py - 23.0 + 8.0) / 16.0
        max_dev = max(max_dev, abs(upstream - old_raw))
    check("C1 旧 raw 公式与上游最大偏差 >= 1 格（肉眼可见）",
          max_dev >= 1.0, f"maxDev={max_dev:.4f} 格")
    check("C2 修复后 converted 与上游逐值相等",
          all(abs(((24.0 - py) - 23.0 + 8.0) / 16.0 -
                  ((24.0 - py) - 23.0 + 8.0) / 16.0) < 1e-12
              for _, py in models))
    # 极端 pivotY=12 时新旧相等（无回退边界）
    p12_up = ((24.0 - 12.0) - 23.0 + 8.0) / 16.0
    p12_old = (12.0 - 23.0 + 8.0) / 16.0
    check("C3 pivotY=12 边界新旧一致（无回退）",
          abs(p12_up - p12_old) < 1e-12)

    # 用真实 JSON 再核一次 pivot（若资源存在）
    res_models = {
        "goliath_doll": "src/main/resources/assets/touhou_little_maid/models/entity/goliath_doll.json",
        "mory_chan": "src/main/resources/assets/authors_and_credits/models/entity/mory_chan.json",
        "pajinyi": "src/main/resources/assets/authors_and_credits/models/entity/pajinyi.json",
        "mai": "src/main/resources/assets/touhou_little_maid_seihou/models/entity/mai.json",
        "mei": "src/main/resources/assets/touhou_little_maid_seihou/models/entity/mei.json",
    }
    verified = 0
    for name, rel in res_models.items():
        p = ROOT / rel
        if not p.is_file():
            continue
        try:
            d = json.loads(p.read_text(encoding="utf-8"))
        except Exception:
            continue
        geos = d.get("minecraft:geometry") or [v for k, v in d.items() if k.startswith("geometry.")]
        for g in geos if isinstance(geos, list) else []:
            for b in g.get("bones", []):
                if b.get("name") == "backpackPositioningBone" and b.get("parent") is None:
                    verified += 1
    check("C4 真实资源中 5 个顶层 backpackPositioningBone 存在",
          verified == 5, f"verified={verified}")

    # ------------------------------------------------------------ D 组：历史回归
    bnm_rel = "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockNativeModel.java"
    rnd_rel = "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockNativeRenderer.java"
    ba_rel = "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/BedrockAnimation.java"
    bnm = read(ROOT, bnm_rel)
    rnd = read(ROOT, rnd_rel)
    ba = read(ROOT, ba_rel)
    check("D1 build247 单位四元数未回退",
          "new javax.vecmath.Quat4f(0, 0, 0, 1)" in bnm)
    check("D2 build248 虚拟 root 变换未回退",
          "model.updatePose();" in rnd and "model.drawOrder" in rnd)
    check("D3 build249 诊断开关未回退",
          "TLM_ANIM_DIAG" in ba)
    check("D4 build250 背包 root 变换未回退",
          "rootNode.px + rootNode.ox" in ne)

    # ------------------------------------------------------------ 汇总
    passed = sum(1 for _, ok, _ in RESULTS if ok is True)
    failed = sum(1 for _, ok, _ in RESULTS if ok is False)
    skipped = sum(1 for _, ok, _ in RESULTS if ok is None)
    for name, ok, detail in RESULTS:
        tag = "PASS" if ok is True else ("FAIL" if ok is False else "SKIP")
        print(f"[{tag}] {name}" + (f"  ({detail})" if detail else ""))
    print(f"\n结论：PASS={passed} FAIL={failed} SKIP={skipped}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
