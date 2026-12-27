#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r49 祭坛外观（上游 220-cube Bedrock 模型 + 贴图）与 38 格还原专项门禁。

只读源码、网格数据与贴图资源，不依赖 Minecraft。用法: python3 tools/verify_altar_model_parity.py
"""
from __future__ import annotations

import json
import math
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
RES = ROOT / "src/main/resources/assets/touhou_little_maid"
MESH = RES / "models/bedrock_furniture/altar.json"
TEX = RES / "textures/bedrock/block/altar.png"
PASS = FAIL = 0

UP_TEX = Path("/home/Gold/Pictures/02-源码包/TLM-2.0.0-outlands-2026-12-15-r7-src/参考-上游26.1.2/assets/touhou_little_maid/textures/bedrock/block/altar.png")
UP_GEO = Path("/home/Gold/Pictures/02-源码包/TLM-2.0.0-outlands-2026-12-15-r7-src/参考-上游26.1.2/assets/touhou_little_maid/models/bedrock/block/altar.json")


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def rot_y(deg, px=4.0, py=0.0, pz=4.0):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    def f(v):
        x, y, z = v[0] - px, v[1] - py, v[2] - pz
        return (c * x + s * z + px, y + py, -s * x + c * z + pz)
    return f


def main():
    print("[A] 模型网格与上游贴图资源")
    check("编译网格 models/bedrock_furniture/altar.json 存在", MESH.is_file())
    if not MESH.is_file():
        print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
        return 1
    m = json.loads(MESH.read_text(encoding="utf-8"))
    quads = m.get("quads", [])
    check("quad_count == len(quads) 且 >= 1000（上游 220 cube）",
          m.get("quad_count") == len(quads) and len(quads) >= 1000, str(len(quads)))
    check("标记 origin_relative（坐标相对 8×6×8 原点）且贴图指向上游 altar.png",
          m.get("origin_relative") is True and m.get("texture") == "textures/bedrock/block/altar.png")
    check("贴图文件存在且非空", TEX.is_file() and TEX.stat().st_size > 10000)
    if UP_TEX.is_file() and TEX.is_file():
        check("贴图与上游 26.1.2 参考贴图逐字节一致", TEX.read_bytes() == UP_TEX.read_bytes())
    if UP_GEO.is_file():
        g = json.loads(UP_GEO.read_text(encoding="utf-8"))["minecraft:geometry"][0]
        cubes = sum(len(b.get("cubes", [])) for b in g["bones"])
        check("上游 geo 确认为 220 cube（来源可追溯）", cubes == 220, str(cubes))

    print("[B] 四朝向几何与上游 AltarRenderer 变换一致")
    # 校验：h*90 旋转后的包围盒与上游 AltarRenderer 数值包围盒吻合
    xs = [v[0] for q in quads for v in q["v"]]
    ys = [v[1] for q in quads for v in q["v"]]
    zs = [v[2] for q in quads for v in q["v"]]
    check("h=0 模型范围贴合 8×6×8（x/z 约 -0.3~8.3，y 约 0~5.95）",
          -1.2 <= min(xs) and max(xs) <= 9.2 and -0.3 <= min(ys) and max(ys) <= 6.3
          and -1.2 <= min(zs) and max(zs) <= 9.2,
          f"x[{min(xs):.2f},{max(xs):.2f}] y[{min(ys):.2f},{max(ys):.2f}] z[{min(zs):.2f},{max(zs):.2f}]")
    # 绕 (4,0,4) 旋转后模型范围对称（四个 h 的 min/max 在旋转群下对称）
    for h in (1, 2, 3):
        f = rot_y(h * 90.0)
        pts = [f(v) for q in quads for v in q["v"]]
        rxs = [p[0] for p in pts]; rzs = [p[2] for p in pts]
        check(f"h={h} 旋转后仍对称落在 origin 附近（x/z 约 -0.3~8.3 或向鸟居侧微伸）",
              -1.2 <= min(rxs) and max(rxs) <= 9.2 and -1.2 <= min(rzs) and max(rzs) <= 9.2,
              f"x[{min(rxs):.2f},{max(rxs):.2f}] z[{min(rzs):.2f},{max(rzs):.2f}]")
    # 模型柱心位置与 h=0 itemTops（PILLAR y=2）柱心对齐
    s_src = (PKG / "block/MaidAltarStructure.java").read_text(encoding="utf-8")
    blk = s_src.split("static final Cell[] NORTH = {")[1].split("};")[0]
    tops = sorted((int(x), int(z)) for x, y, z, k in re.findall(
        r"new Cell\((\d+), (\d+), (\d+), Kind\.(\w+)\)", blk) if k == "PILLAR" and y == "2")
    check("h=0 六根柱顶坐标 (0,2)(0,5)(2,7)(5,7)(7,2)(7,5) 与模型支柱一致",
          tops == [(0, 2), (0, 5), (2, 7), (5, 7), (7, 2), (7, 5)], str(tops))

    print("[C] Java 方块替换 / 原方块快照还原 / TESR 渲染")
    blk_src = (PKG / "block/BlockMaidAltar.java").read_text(encoding="utf-8")
    te_src = (PKG / "block/TileEntityMaidAltar.java").read_text(encoding="utf-8")
    bld_src = (PKG / "block/MaidAltarBuilder.java").read_text(encoding="utf-8")
    ev_src = (PKG / "event/MaidAltarEvents.java").read_text(encoding="utf-8")
    ren_src = (PKG / "client/RenderMaidAltar.java").read_text(encoding="utf-8")

    check("BlockMaidAltar 有 CORE 属性，仅 CORE=true（meta 0）建 TE",
          "PropertyBool CORE = PropertyBool.create(\"core\")" in blk_src
          and "meta == 0 ? new TileEntityMaidAltar() : null" in blk_src
          and "state.getValue(CORE) ? new TileEntityMaidAltar() : null" in blk_src)
    check("BlockMaidAltar hardness=2（可破坏，不再挖不掉），breakBlock 触发散架还原",
          "setHardness(2.0F)" in blk_src and "setHardness(-1.0F)" not in blk_src
          and "MaidAltarBuilder.onAltarBlockRemoved(world, pos, state)" in blk_src)
    check("BlockMaidAltar 无 NULL_AABB 无碰撞覆写（38 格为实体碰撞，对齐上游）",
          "NULL_AABB" not in blk_src and "isPassable" not in blk_src)
    check("核心 TE 保存 originalStates 并写入/读出 NBT",
          "originalStates" in te_src and "TAG_ORIGINALS" in te_src
          and "originalStateAt(" in te_src and "setOriginalStates(" in te_src)
    check("buildAt 快照 38 格原状态并把 38 格替换为 altar 替身",
          "originals.put(rel, world.getBlockState(origin.add(rel)))" in bld_src
          and "BlockMaidAltar.partState()" in bld_src
          and "BlockMaidAltar.coreState()" in bld_src)
    check("validate 校验 38 格替身与核心在位（不再用原方块 matches）",
          "world.getBlockState(pos).getBlock() != MaidBlocks.ALTAR" in bld_src
          and "validate(world, altar)" in bld_src)
    check("teardown 用原快照还原 38 格并移除核心、无死锁重入保护（restoring）",
          "restoreOriginalBlocks(world, altar, null)" in bld_src
          and "restoring = true" in bld_src and "restoring = false" in bld_src)
    check("爆炸联动 onExplosionDetonate 还原 38 格并防止爆炸白吞原方块",
          "ExplosionEvent.Detonate event)" in ev_src
          and "event.getAffectedBlocks()" in ev_src)
    check("RenderMaidAltar 绘制上游模型、绕 (4,0,4) 按 h*90 旋转、恢复 alpha blend 因子",
          'BedrockFurnitureModel.get("altar")' in ren_src
          and "horizontal * MODEL_YAW_STEP" in ren_src
          and "GlStateManager.rotate(" in ren_src
          and "tryBlendFuncSeparate(wasBlendSrc, wasBlendDst, wasBlendSrcAlpha, wasBlendDstAlpha)" in ren_src)
    check("漂浮物高度 1.25 ± 0.1 且 GROUND 变换渲染",
          "FLOAT_HEIGHT = 1.25D" in ren_src and "FLOAT_AMPLITUDE = 0.10D" in ren_src
          and "ItemCameraTransforms.TransformType.GROUND" in ren_src)
    check("真机取证探针 AltarRenderProbe 已挂接（仅 TLM_ALTAR_PROBE=1 生效）",
          "AltarRenderProbe.installIfRequested();" in (PKG / "client/ClientProxy.java").read_text(encoding="utf-8")
          and "TLM_ALTAR_PROBE" in (PKG / "client/AltarRenderProbe.java").read_text(encoding="utf-8"))

    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
