#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把上游 26.1.2 的 3 个家具方块 Bedrock geo 编译成 1.12.2 TESR 可绘制的 quad。

用户反馈「有些物品只有贴图，放出来没有建模」——根因是 garage_kit / picnic_basket /
snack_cabinet 三个方块在 1.12.2 侧只用 block/cube_all 单图立方体占位，而上游有完整
的 Bedrock 3D 几何（手办展台 / 铺开的野餐垫 / 零食柜）。本脚本复用 gen_v96 的
Bedrock→quad 编译器（逐点复刻上游 NewModelReader / FaceItem 变换链），改用单格
方块的坐标映射，产出与 bedrock_bed 同格式的 quad 数据，供 RenderBedrockFurniture
在 TileEntity 上绘制。

数学原语从 gen_v96_bedrock_bed.py 直接导入，避免两份实现漂移。

用法：python3 tools/gen_bedrock_furniture.py
输出：
  assets/.../models/bedrock_furniture/<id>.json   （quad 数据）
  assets/.../textures/bedrock_furniture/<id>.png  （净化后的图集贴图）
"""
from __future__ import annotations

import json
from pathlib import Path

from PIL import Image

import gen_v96_bedrock_bed as bed
import convert_boxuv_to_perface as boxuv

ROOT = Path(__file__).resolve().parents[1]
UPSTREAM = Path("/workspace/tlm-26.1.2-sources/extracted/assets/touhou_little_maid")
OUT_GEO = ROOT / "src/main/resources/assets/touhou_little_maid/models/bedrock_furniture"
OUT_TEX = ROOT / "src/main/resources/assets/touhou_little_maid/textures/bedrock_furniture"

# 家具 id -> (上游 geo 文件名, 上游贴图文件名)
FURNITURE = {
    "garage_kit": ("statue_base", "statue_base"),
    "picnic_basket": ("picnic_mat", "picnic_mat"),
    "snack_cabinet": ("snack_cabinet", "snack_cabinet"),
}


def furniture_place(p):
    """单格方块坐标映射：Bedrock (x,z∈[-8,8], y∈[0,16]) → 1.12.2 方块局部 0..1。

    与床版 place 的差别：床有 T(0.5,1.5,-0.5)·S(-1,-1,1) 的跨格/翻转约定；
    方块家具用标准居中映射。X 取反以匹配上游 S(-1,-1,1) 的世界手性（与床一致），
    Y 不翻转（Bedrock 方块 Y 已是从地面向上）。
    """
    x, y, z = p
    return [round(0.5 - x / 16.0, 7), round(y / 16.0, 7), round(z / 16.0, 7)]


def compile_furniture(doc: dict, source: str) -> dict:
    geo = doc["minecraft:geometry"][0]
    desc = geo["description"]
    tex_w, tex_h = int(desc["texture_width"]), int(desc["texture_height"])
    bones = geo["bones"]
    bones_by_name = {b["name"]: b for b in bones}

    quads = []
    skipped = 0
    for bone in bones:
        bm = bed.bone_matrix(bones_by_name, bone)
        for cube in bone.get("cubes", []):
            origin = [float(v) for v in cube["origin"]]
            size = [float(v) for v in cube["size"]]
            inflate = float(cube.get("inflate", 0.0))
            x0, y0, z0 = (origin[i] - inflate for i in range(3))
            x1, y1, z1 = (origin[i] + size[i] + inflate for i in range(3))

            cm = bed.I()
            if cube.get("rotation"):
                cm = bed.around(cube.get("pivot", [0, 0, 0]), cube["rotation"]) @ cm
            model_m = bm @ cm

            uv = cube.get("uv")
            if not isinstance(uv, dict):
                # Bedrock boxUV 简写 [u, v]：按上游 BedrockCubeBox 布局展开成 per-face。
                # picnic_mat 的 45 个 cube 用此简写，v102 convert_boxuv_to_perface 的
                # expand() 与运行时 GeoCompat 逐字同构，直接复用避免两套规则漂移。
                if not isinstance(uv, list) or len(uv) < 2:
                    raise ValueError("家具 geo uv 既非 per-face 也非 boxUV: " + str(cube)[:120])
                sx, sy, sz = boxuv.floor_size(size)
                uv = boxuv.expand(float(uv[0]), float(uv[1]), sx, sy, sz,
                                  mirror=bool(cube.get("mirror", False)))
            for face, face_item in uv.items():
                us = face_item.get("uv_size", [1, 1])
                if abs(float(us[0])) < 1e-9 and abs(float(us[1])) < 1e-9:
                    skipped += 1
                    continue
                verts = [furniture_place(bed.apply(model_m, v))
                         for v in bed.face_vertices(face, x0, y0, z0, x1, y1, z1)]
                uvs = bed.face_uv(face_item, tex_w, tex_h)
                # furniture_place 线性部分 diag(-1/16, 1/16, 1/16)，det<0：
                # 与床 place 同样只镜像 X，需无条件倒序恢复朝外绕序。
                verts = [verts[0], verts[3], verts[2], verts[1]]
                uvs = [uvs[0], uvs[3], uvs[2], uvs[1]]
                quads.append({"v": verts, "uv": uvs, "l": bed.FACE_LIGHT[face], "f": face})
    return {
        "texture_width": tex_w,
        "texture_height": tex_h,
        "upstream_source": source,
        "quad_count": len(quads),
        "skipped_empty_faces": skipped,
        "quads": quads,
    }


def main() -> int:
    OUT_GEO.mkdir(parents=True, exist_ok=True)
    OUT_TEX.mkdir(parents=True, exist_ok=True)
    print("=== 上游 Bedrock 家具 geo → 1.12.2 TESR quads ===")
    for fid, (geo_name, tex_name) in FURNITURE.items():
        doc = json.loads((UPSTREAM / "models/bedrock/block" / f"{geo_name}.json").read_text("utf-8"))
        compiled = compile_furniture(doc, f"26.1.2 models/bedrock/block/{geo_name}")
        (OUT_GEO / f"{fid}.json").write_text(
            json.dumps(compiled, ensure_ascii=False, separators=(",", ":")), "utf-8")

        src = Image.open(UPSTREAM / "textures/bedrock/block" / f"{tex_name}.png").convert("RGBA")
        bed.clean_rgba(src).save(OUT_TEX / f"{fid}.png")
        print(f"  {fid:15s} quads={compiled['quad_count']:3d} "
              f"跳空面={compiled['skipped_empty_faces']:2d} tex={src.size}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
