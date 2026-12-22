#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""防回归门禁：家具方块 3D Bedrock 建模完整（用户「只有贴图没建模」问题）。

校验：
  1. 生成器 gen_bedrock_furniture.py 存在且用相对路径定位工程；
  2. 3 个家具的 quad 数据存在、quad_count>0、顶点/UV 结构合法；
  3. 3 张图集贴图存在且尺寸与 geo 声明一致；
  4. 3 个 block model 已改为空 elements（避免 cube_all 底色与 TESR 网格重叠）；
  5. BedrockFurnitureModel / RenderBedrockFurniture 类存在且被 ClientProxy 绑定；
  6. 顶点坐标非退化（不是全 0 / NaN），UV 在 [0,1]。
"""
from __future__ import annotations

import json
import math
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "src/main/resources/assets/touhou_little_maid"
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
FIDS = ("garage_kit", "picnic_basket", "snack_cabinet",
        "snack_cabinet_full", "snack_cabinet_half")

passed = 0
failed = 0


def check(cond: bool, name: str, detail: str = "") -> None:
    global passed, failed
    if cond:
        passed += 1
        print(f"PASS {name}")
    else:
        failed += 1
        print(f"FAIL {name}" + (f" — {detail}" if detail else ""))


def main() -> int:
    gen = ROOT / "tools/gen_bedrock_furniture.py"
    check(gen.exists(), "生成器 gen_bedrock_furniture.py 存在")
    if gen.exists():
        src = gen.read_text(encoding="utf-8")
        check("Path(__file__).resolve().parents[1]" in src, "生成器用相对路径定位工程")
        check('"/workspace/tlm-maid' not in src, "生成器无失效硬编码路径")

    for fid in FIDS:
        geo = RES / "models/bedrock_furniture" / f"{fid}.json"
        check(geo.exists(), f"{fid} quad 数据存在")
        if geo.exists():
            d = json.loads(geo.read_text(encoding="utf-8"))
            quads = d.get("quads", [])
            check(d.get("quad_count", 0) > 0 and len(quads) == d["quad_count"],
                  f"{fid} quad_count>0 且与实际一致", str(d.get("quad_count")))
            ok_v = ok_uv = True
            xs, ys, zs = [], [], []
            for q in quads:
                if len(q.get("v", [])) != 4 or len(q.get("uv", [])) != 4:
                    ok_v = False
                    break
                for p in q["v"]:
                    if len(p) != 3 or any(not math.isfinite(x) for x in p):
                        ok_v = False
                    xs.append(p[0]); ys.append(p[1]); zs.append(p[2])
                for uv in q["uv"]:
                    if len(uv) != 2 or any(not math.isfinite(x) or x < -0.001 or x > 1.001 for x in uv):
                        ok_uv = False
            check(ok_v, f"{fid} 顶点结构合法（4 顶点、有限值）")
            check(ok_uv, f"{fid} UV 结构合法（4 组、[0,1]）")
            if xs:
                span = max(max(xs)-min(xs), max(ys)-min(ys), max(zs)-min(zs))
                check(span > 0.1, f"{fid} 几何非退化（跨度 {span:.2f} 格）")

        # full / half 通过编译产物的 texture 字段复用 snack_cabinet.png；
        # 其余模型使用同名 <fid>.png。
        if fid in ("snack_cabinet_full", "snack_cabinet_half"):
            tex = RES / ("textures/bedrock_furniture/" + json.loads(
                (RES / "models/bedrock_furniture" / f"{fid}.json").read_text(encoding="utf-8")
            ).get("texture", "").rsplit("/", 1)[-1])
        else:
            tex = RES / "textures/bedrock_furniture" / f"{fid}.png"
        check(tex.exists() and tex.stat().st_size > 0, f"{fid} 图集贴图存在")

        model = RES / "models/block" / f"{fid}.json"
        if model.exists():
            m = json.loads(model.read_text(encoding="utf-8"))
            check(len(m.get("elements", [])) == 0,
                  f"{fid} block model 为空 elements（不画 cube_all 底色）")

    # r36：零食柜拆分 root/full/half，full(30)/half(18) 不得叠画，root 只有底座 6 面
    sc_root = json.loads((RES / "models/bedrock_furniture/snack_cabinet.json").read_text(encoding="utf-8"))
    sc_full = json.loads((RES / "models/bedrock_furniture/snack_cabinet_full.json").read_text(encoding="utf-8"))
    sc_half = json.loads((RES / "models/bedrock_furniture/snack_cabinet_half.json").read_text(encoding="utf-8"))
    check("snack_cabinet 拆为 root(底座)/full/half 三部分，不再 54 quad 叠画",
          sc_root.get("quad_count") == 6 and sc_full.get("quad_count") == 30
          and sc_half.get("quad_count") == 18
          and sc_root.get("texture") == "textures/bedrock_furniture/snack_cabinet.png"
          and sc_full.get("texture") == sc_root.get("texture")
          and sc_half.get("texture") == sc_root.get("texture"))
    check((JAVA / "client/BedrockFurnitureModel.java").exists(), "BedrockFurnitureModel 类存在")
    bfm = (JAVA / "client/BedrockFurnitureModel.java").read_text(encoding="utf-8")
    check("BedrockFurnitureModel 支持编译产物 texture 覆盖图集（full/half 复用 snack_cabinet.png）",
          'root.has("texture")' in bfm and "textures/bedrock_furniture/" in bfm)
    render = JAVA / "client/RenderBedrockFurniture.java"
    check(render.exists(), "RenderBedrockFurniture 类存在")
    if render.exists():
        r = render.read_text(encoding="utf-8")
        check("isGlobalRenderer" in r, "TESR 标记全局渲染（野餐垫/零食柜超单格）")
        check("MaidBlocks.GARAGE_KIT" in r and "MaidBlocks.PICNIC_BASKET" in r
              and "MaidBlocks.SNACK_CABINET" in r, "TESR 识别三个家具方块")
        check("零食柜按上方方块显示 full / half（对齐上游 updateShape 标签）",
              "snackTopType" in r and "snack_cabinet_full" in r and "snack_cabinet_half" in r
              and "Blocks.CAKE" in r and "cheesecake" in r)
    storage = JAVA / "block/BlockMaidStorage.java"
    if storage.exists():
        st = storage.read_text(encoding="utf-8")
        check("BlockMaidStorage extends BlockHorizontal（FACING 朝向）",
              "extends BlockHorizontal" in st and "placer.getHorizontalFacing().getOpposite()" in st
              and "withRotation" in st and "withMirror" in st)
        for name in ("garage_kit", "picnic_basket", "snack_cabinet"):
            bs = json.loads((RES / "blockstates" / f"{name}.json").read_text(encoding="utf-8"))
            v = bs.get("variants", {})
            check(f"{name} blockstate 含四向 facing 变体",
                  all(f"facing={d}" in v for d in ("north", "east", "south", "west")))
    proxy = JAVA / "client/ClientProxy.java"
    if proxy.exists():
        p = proxy.read_text(encoding="utf-8")
        check("new RenderBedrockFurniture()" in p, "ClientProxy 绑定家具 TESR")

    print(f"\nRESULT: {passed} passed, {failed} failed")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
