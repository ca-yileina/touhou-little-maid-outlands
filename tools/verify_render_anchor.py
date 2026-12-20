#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 女仆背包模型 / 头顶气泡锚点契约

用户反馈：
  1) 「背包显示的问题还是没有修好」—— GUI 三档锁格已修，但女仆背上的
     3D 背包模型位置/朝向仍不对。
  2) 「女仆表情显示的位置也不是在头上」—— 气泡落在胸口。

两处根因（均有源码依据）：
  A. LayerMaidEquipment.trunkOffsetY 直接读 GeoBone.getPositionY() * PX。
     BedrockAnimation.apply 每帧写回的是 `init + delta` 的绝对值
     （BedrockAnimation.java:957），默认模型 body.pivotY = 10.5px。
     于是「躯干下沉量」被算成 10.5px，背包整体抬高 0.66 格贴到后脑。
     正确值必须减去 BedrockAnimation.initialPositionY(bone)。

  B. GeoRenderMaid 气泡锚点用 maid.height(1.5) + 0.35，再被
     render_entity_scale(0.65) 缩放 → 世界高度 1.20 格。
     而默认模型 head 立方体到 44px、头饰到 52.5px，即 1.79~2.13 格。
     气泡实际画在胸口。正确做法是按模型几何最高点定位（MaidModelBounds）。

用法: python3 tools/verify_render_anchor.py
"""
from __future__ import annotations

import json
import re
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
RES = ROOT / "src/main/resources/assets"

PASS = 0
FAIL = 0
SKIP = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + ((" :: " + detail) if detail else ""))


def skip(name, why):
    global SKIP
    SKIP += 1
    print("  SKIP  " + name + " :: " + why)


def read(rel):
    p = JAVA / rel
    return p.read_text(encoding="utf-8") if p.exists() else ""


def compact(s):
    return re.sub(r"\s+", "", s)


def layer_body(src):
    """截取 renderBackpack 方法体，避免断言命中别的分支。"""
    i = src.find("private void renderBackpack")
    if i < 0:
        return ""
    # 到下一个同级方法（4 空格缩进的 @Override / private）
    tail = src[i:]
    m = re.search(r"\n    (?:@Override|private |public |protected )", tail[10:])
    return tail[: 10 + m.start()] if m else tail


def main():
    print("[1] 背包：躯干偏移必须是增量，不是绝对 pivot")
    layer = read("client/LayerMaidEquipment.java")
    body = compact(layer)
    check("trunkOffsetY 调用 BedrockAnimation.initialPositionY",
          "initialPositionY(trunk)" in body,
          "缺少减法 → 背包抬高 body.pivotY(10.5px)")
    check("不再直接 positionY * PX 当偏移",
          "trunk.getPositionY()*PX" not in body.replace(" ", ""))
    check("偏移量有 ±2 格防御夹取",
          "limit=2.0F/PX" in body or "limit = 2.0F / PX" in layer)

    print("[2] 背包：定位骨骼 + 上游 scale(1.01)")
    rb = compact(layer_body(layer))
    check("renderBackpack 走 backpackAnchorY()",
          "backpackAnchorY(maid)" in rb)
    check("支持 backpackPositioningBone（上游 BEDROCK 路径）",
          "backpackPositioningBone" in body
          and "anchor.rotationPointY-23.0F+8.0F" in body)
    check("上游 scale(1.01) 防 z-fighting",
          "GlStateManager.scale(1.01F,1.01F,1.01F)" in rb)
    check("仍然不绕 Y 翻 180°（否则口袋插进后背）",
          "rotate(180" not in rb and "rotate(180.0F" not in rb)
    # 实机对照：有 scale(PX) → 背包一个像素都不出现；去掉 → 正常显示。
    # GeoCube 解析阶段已把像素换成格（three ldc 0.0625d），外部不能再压 1/16。
    check("不得再对背包做 1/16 缩放", "scale(PX,PX,PX)" not in rb)
    check("包底挂点 0.45 格（实拍标定）", "return0.45F" in body)

    print("[3] 气泡：锚点按模型几何顶部，不用碰撞箱")
    geo = read("client/GeoRenderMaid.java")
    gbody = compact(geo)
    check("存在 emoteAnchorY 计算", "privatefloatemoteAnchorY" in gbody)
    # r19：气泡改在模型缩放矩阵之外画（避免被 render_entity_scale 再乘一次），
    # 世界锚点 = y + s * emoteAnchorY(maid)；原生路径同理 y + s * anchorY(...)。
    check("主渲染路径用 emoteAnchorY 且按模型缩放换算世界锚点（气泡不被缩放矩阵二次缩放）",
          "y+s*emoteAnchorY(maid)" in gbody and "y+s*anchorY(maid,model.topPx())" in gbody)
    # 旧模型兜底路径（renderFallback）保留固定 1.85，只允许出现 1 处
    check("主路径不再用 maid.height + 0.35",
          gbody.count("y+maid.height+0.35D") <= 1)
    check("锚点读 MaidModelBounds.topPx",
          "MaidModelBounds.topPx(model)" in gbody)
    check("坐姿下沉补偿", "maid.isSitting()" in gbody)

    emote = read("client/MaidEmoteRenderer.java")
    ebody = compact(emote)
    check("图片气泡关闭背面剔除（负缩放会翻转绕序）",
          "GlStateManager.disableCull()" in ebody and "GlStateManager.enableCull()" in ebody)

    print("[4] 模型包围高度工具")
    bounds = read("client/MaidModelBounds.java")
    bb = compact(bounds)
    check("MaidModelBounds 文件存在", bool(bounds))
    batch = compact(read("client/MaidGeoBatch.java"))
    check("锚点取当前姿态实际提交的顶点高度",
          "if(y>top)top=y" in batch and "MaidModelBounds.recordTop(model,top)" in batch)
    check("以格换算为像素，忽略无效高度", "topBlocks*16" in bb and "Float.isFinite(pixels)" in bb)
    check("递归带深度上限（防自引用）", "depth>256" in batch)
    check("按 GeoModel 缓存", "TOP_CACHE" in bounds)

    print("[5] 数值校验：默认模型气泡必须高于旧锚点")
    model = RES / "touhou_little_maid/models/entity/hakurei_reimu.json"
    top_px = None
    if model.exists():
        d = json.loads(model.read_text(encoding="utf-8"))
        geo_d = d.get("minecraft:geometry", [{}])[0]

        def walk(bones):
            best = 0.0
            for b in bones:
                py = b.get("pivot", [0, 0, 0])[1]
                for c in b.get("cubes", []) or []:
                    o = c.get("origin", [0, 0, 0])
                    s = c.get("size", [0, 0, 0])
                    best = max(best, py + o[1] + max(s[1], 0))
                best = max(best, walk(b.get("children", []) or []))
            return best

        top_px = walk(geo_d.get("bones", []))
    if top_px is None:
        skip("默认模型高度解析", "模型文件缺失")
    else:
        scale = 0.65
        old_world = scale * (1.5 + 0.35)
        new_world = scale * (top_px / 16.0 + 0.25)
        check(f"默认模型最高点解析为 {top_px:.1f}px", top_px > 40)
        check(f"新锚点 {new_world:.2f} 格 > 旧锚点 {old_world:.2f} 格",
              new_world > old_world + 0.4,
              f"旧锚点落在胸口（模型 head 顶 {top_px:.0f}px）")

    print("[6] 发布包字节码")
    jars = [j for j in sorted((ROOT / "build/libs").glob("*.jar"),
                              key=lambda p: p.stat().st_mtime)
            if "-sources" not in j.name and "-dev" not in j.name]
    if not jars:
        skip("jar 字节码校验", "尚未 build")
    else:
        jarpath = jars[-1]
        try:
            with zipfile.ZipFile(jarpath) as z:
                names = z.namelist()
            check("jar 内含 MaidModelBounds",
                  any(n.endswith("client/MaidModelBounds.class") for n in names),
                  jarpath.name)
            # 必须带 -c：javap -p 只列方法签名，看不到方法体里对
            # BedrockAnimation.initialPositionY 的调用
            out = subprocess.run(["javap", "-p", "-c", "-classpath", str(jarpath),
                                  "com.github.tartaricacid.touhoulittlemaid.client.LayerMaidEquipment"],
                                 capture_output=True, text=True).stdout
            check("jar 内 LayerMaidEquipment 引用 initialPositionY",
                  "initialPositionY" in out)
        except Exception as e:  # noqa: BLE001
            skip("jar 字节码校验", str(e)[:80])

    print()
    print(f"结果: {PASS} PASS / {FAIL} FAIL / {SKIP} SKIP")
    return 0 if FAIL == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
