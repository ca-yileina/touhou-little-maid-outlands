#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
v96：把上游 26.1.2 的女仆床 Bedrock geo（format_version 1.12.0）编译成
1.12.2 TileEntitySpecialRenderer 可直接绘制的 quad 列表。

为什么需要它
------------
上游 MaidBedRenderer 用 simplebedrockmodel 的 SimpleBedrockModel 在 HEAD 的
方块实体上画整张跨两格网格；1.12.2 没有这套运行时，v90~v95 把 geo「烘焙」
成 block model JSON，只能表达轴对齐长方体 + UV 0..16，128×128 atlas 的
斜面屋檐 / 荷叶边 / 木纹被褥全丢，画面成了纯色块。

本脚本在构建期精确复刻上游变换链（逐行对照 26.1.2 源码）：
  * BedrockModelUtil.convertPivot / convertOrigin / convertRotation
  * NewModelReader：bone parent/pivot/rotation、cube pivot/rotation、inflate
  * FaceItem.getRotatedUVs：像素级 UV 归一化，负 uv_size 自然形成镜像
  * BedrockCubePerFace.emptyFacesMask：uv_size == [0,0] 的面跳过
  * MaidBedRenderer.submit：translate(0.5, 1.5, -0.5) + scale(-1,-1,1)

等价化简（已用 purple.json 逐点验算）
------------------------------------
上游 Java-model 空间顶点是 (X, 24-Y, Z)/16，经
T(0.5,1.5,-0.5) · S(-1,-1,1) 后为：

    P = (0.5 - X/16, Y/16, Z/16 - 0.5)

因为 1.5 - 24/16 == 0，Y 恰好回到 Bedrock 原始高度；X 取反来自 S 的 -1。
bone / cube 的 rotation 在 Bedrock 原始空间绕各自的 raw pivot 施加即可
（Java-model 空间的 Ry(180°) 与 Bedrock 空间 Ry(180°) 同形），按
NewModelReader 的层级「先子后父」依次相乘。

上游 TE 在 HEAD、模型沿局部 +Z 跨到 FOOT；本项目只有 FOOT 有 TE，
因此 Java 端 RenderMaidBed 会把模型沿 FACING 平移一格（见该文件注释），
本脚本只产出以 HEAD 为原点的局部 quad。

输出
----
  assets/touhou_little_maid/models/bedrock_bed/<color>.json
每个 quad = 4 个顶点（格单位）+ 4 个 UV（0..1）+ 面亮度。
"""
from __future__ import annotations

import json
import math
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
UPSTREAM = Path("/workspace/tlm-26.1.2-sources/extracted/assets/touhou_little_maid")
SRC_GEO = UPSTREAM / "models/bedrock/block/maid_bed"
SRC_TEX = UPSTREAM / "textures/bedrock/block/maid_bed"
OUT_GEO = ROOT / "src/main/resources/assets/touhou_little_maid/models/bedrock_bed"
OUT_TEX = ROOT / "src/main/resources/assets/touhou_little_maid/textures/bedrock/block/maid_bed"
COLORS = ("black", "blue", "green", "pink", "purple", "white", "yellow")

# 面亮度：上游 atlas 自带明暗，这里只补一点方向光层次
FACE_LIGHT = {
    "up": 1.0,
    "down": 0.62,
    "north": 0.82,
    "south": 0.86,
    "east": 0.78,
    "west": 0.78,
}


# --------------------------------------------------------------------------
# 4x4 矩阵（列向量约定）
# --------------------------------------------------------------------------

def I() -> np.ndarray:
    return np.eye(4, dtype=np.float64)


def T(x: float, y: float, z: float) -> np.ndarray:
    m = I()
    m[0, 3], m[1, 3], m[2, 3] = x, y, z
    return m


def Rx(deg: float) -> np.ndarray:
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    m = I()
    m[1, 1], m[1, 2] = c, -s
    m[2, 1], m[2, 2] = s, c
    return m


def Ry(deg: float) -> np.ndarray:
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    m = I()
    m[0, 0], m[0, 2] = c, s
    m[2, 0], m[2, 2] = -s, c
    return m


def Rz(deg: float) -> np.ndarray:
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    m = I()
    m[0, 0], m[0, 1] = c, -s
    m[1, 0], m[1, 1] = s, c
    return m


def rotation_zyx(rot) -> np.ndarray:
    """上游 Quaternionf.rotationZYX(zRot, yRot, xRot)。

    geo 里的旋转都是单轴（[0,90,0] / [0,180,0] 等），多轴顺序不影响结果，
    这里仍按 R = Rz·Ry·Rx 组合，与 JOML 一致。
    """
    if not rot:
        return I()
    x, y, z = (float(v) for v in rot)
    return Rz(z) @ Ry(y) @ Rx(x)


def around(pivot, rot) -> np.ndarray:
    """绕 raw pivot 施加 rotation（Bedrock 原始空间）。"""
    if not rot:
        return I()
    px, py, pz = (float(v) for v in pivot)
    return T(px, py, pz) @ rotation_zyx(rot) @ T(-px, -py, -pz)


def apply(m: np.ndarray, p) -> list[float]:
    """把 4x4 矩阵作用到 3D 点（Bedrock 单位，1/16 格）。"""
    x, y, z = (float(v) for v in p)
    r = m @ np.array([x, y, z, 1.0])
    return [float(r[0]), float(r[1]), float(r[2])]


def place(p) -> list[float]:
    """上游 T(0.5,1.5,-0.5)·S(-1,-1,1) 在 Bedrock 空间的等价式。"""
    x, y, z = p
    return [0.5 - x / 16.0, y / 16.0, z / 16.0 - 0.5]


# --------------------------------------------------------------------------
# 面顶点顺序（Bedrock 原始空间，Y-up，从面的外侧看：右上→左上→左下→右下）
# 与 FaceItem.getRotatedUVs(0°) 的 [右上, 左上, 左下, 右下] 一一对应。
# --------------------------------------------------------------------------

def face_vertices(face: str, x0, y0, z0, x1, y1, z1):
    if face == "north":   # -Z
        return [(x0, y1, z0), (x1, y1, z0), (x1, y0, z0), (x0, y0, z0)]
    if face == "south":   # +Z
        return [(x1, y1, z1), (x0, y1, z1), (x0, y0, z1), (x1, y0, z1)]
    if face == "west":    # -X
        return [(x0, y1, z1), (x0, y1, z0), (x0, y0, z0), (x0, y0, z1)]
    if face == "east":    # +X
        return [(x1, y1, z0), (x1, y1, z1), (x1, y0, z1), (x1, y0, z0)]
    if face == "up":      # +Y
        return [(x1, y1, z0), (x0, y1, z0), (x0, y1, z1), (x1, y1, z1)]
    if face == "down":    # -Y
        return [(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)]
    raise ValueError(face)


def face_uv(face_item: dict, tex_w: int, tex_h: int):
    """FaceItem.getRotatedUVs，uv_rotation 为 0（上游床全部如此）。

    负 uv_size 会让 u2<u1 / v2<v1，自然形成镜像，无需额外分支。
    """
    u0, v0 = (float(v) for v in face_item["uv"])
    du, dv = (float(v) for v in face_item["uv_size"])
    u1, v1 = (u0 + du) / tex_w, (v0 + dv) / tex_h
    u0, v0 = u0 / tex_w, v0 / tex_h
    rot = int(face_item.get("uv_rotation", 0))
    corners = {
        0: [(u1, v0), (u0, v0), (u0, v1), (u1, v1)],
        90: [(u0, v0), (u0, v1), (u1, v1), (u1, v0)],
        180: [(u0, v1), (u1, v1), (u1, v0), (u0, v0)],
        270: [(u1, v1), (u1, v0), (u0, v0), (u0, v1)],
    }[rot]
    return [[round(u, 7), round(v, 7)] for u, v in corners]


# --------------------------------------------------------------------------
# geo 编译
# --------------------------------------------------------------------------

def bone_matrix(bones_by_name: dict, bone: dict) -> np.ndarray:
    """按 parent 链累积 rotation（从自身到根，先子后父）。

    NewModelReader 里每个 BedrockPart 的 translate 与 rotation 在
    Java-model 空间；等价到 Bedrock 原始空间后，translate 已被
    convertOrigin/convertPivot 消化掉，只剩绕 raw pivot 的 rotation。
    """
    m = I()
    cur = bone
    seen = set()
    while cur is not None:
        name = cur.get("name", "?")
        if name in seen:
            raise ValueError("bone parent 成环: " + name)
        seen.add(name)
        pivot = cur.get("pivot", [0, 0, 0])
        rot = cur.get("rotation")
        if rot:
            m = around(pivot, rot) @ m
        parent = cur.get("parent")
        cur = bones_by_name.get(parent) if parent else None
    return m


def compile_geo(doc: dict) -> dict:
    geo = doc["minecraft:geometry"][0]
    desc = geo["description"]
    tex_w = int(desc["texture_width"])
    tex_h = int(desc["texture_height"])
    bones = geo["bones"]
    bones_by_name = {b["name"]: b for b in bones}

    quads = []
    skipped_faces = 0
    for bone in bones:
        bm = bone_matrix(bones_by_name, bone)
        for cube in bone.get("cubes", []):
            origin = [float(v) for v in cube["origin"]]
            size = [float(v) for v in cube["size"]]
            inflate = float(cube.get("inflate", 0.0))
            x0, y0, z0 = (origin[i] - inflate for i in range(3))
            x1, y1, z1 = (origin[i] + size[i] + inflate for i in range(3))

            # cube 级 rotation：绕 cube raw pivot（NewModelReader 建成子 part）
            cm = I()
            if cube.get("rotation"):
                cm = around(cube.get("pivot", [0, 0, 0]), cube["rotation"]) @ cm
            # 层级：先 cube，再 bone(自身)，再 bone 的祖先
            model_m = bm @ cm

            uv = cube.get("uv")
            if not isinstance(uv, dict):
                raise ValueError("床 geo 必须是 1.12.0 per-face UV: " + str(cube)[:120])
            for face, face_item in uv.items():
                us = face_item.get("uv_size", [1, 1])
                if abs(float(us[0])) < 1e-9 and abs(float(us[1])) < 1e-9:
                    skipped_faces += 1  # BedrockCubePerFace.emptyFacesMask
                    continue
                verts = []
                for v in face_vertices(face, x0, y0, z0, x1, y1, z1):
                    verts.append([round(c, 7) for c in place(apply(model_m, v))])
                uvs = face_uv(face_item, tex_w, tex_h)
                # ---- 绕序归一化（build 135 修复错误方块/棋盘格/透明的根因）----
                # place() 线性部分 = diag(-1/16, 1/16, 1/16)，只镜像 X，det<0。
                # 上游 T(0.5,1.5,-0.5)·S(-1,-1,1) 的 S det=+1（翻 X、Y 两轴），
                # 保持绕序朝外；把 Y 换算消化进 (24-Y) 后折叠成 place 只剩 X 镜像，
                # det 从 +1 变 -1 → 所有面绕序被翻转（含零厚度贴片，它们同样是
                # det=-1 变换来的，无需 cube 中心判据）。
                # 因此对每面无条件倒序一次 [v0,v3,v2,v1]（UV 同步），即可把朝内
                # 面全部恢复为朝外；这样 cullFace(BACK) 只剔背面、保留完整正面。
                verts = [verts[0], verts[3], verts[2], verts[1]]
                uvs = [uvs[0], uvs[3], uvs[2], uvs[1]]
                quads.append({
                    "v": verts,
                    "uv": uvs,
                    "l": FACE_LIGHT[face],
                    "f": face,
                })
    return {
        "texture_width": tex_w,
        "texture_height": tex_h,
        "upstream_source": "26.1.2 models/bedrock/block/maid_bed",
        "quad_count": len(quads),
        "skipped_empty_faces": skipped_faces,
        "quads": quads,
    }


# --------------------------------------------------------------------------
# 透明像素 RGB 净化（与 v94 tlm_image_clean 同构，只改 alpha<8 的 RGB）
# --------------------------------------------------------------------------

def clean_rgba(img: Image.Image) -> Image.Image:
    """只改 alpha<8 像素的 RGB；alpha 与所有可见像素保持原样。"""
    arr = np.asarray(img.convert("RGBA"), dtype=np.uint8).copy()
    vis = arr[:, :, 3] >= 8
    if vis.all():
        return Image.fromarray(arr, "RGBA")
    colors = arr[:, :, :3].astype(np.int16)
    filled = vis.copy()
    for _ in range(128):
        if filled.all():
            break
        new_filled = filled.copy()
        next_colors = colors.copy()
        for dy, dx in ((0, -1), (0, 1), (-1, 0), (1, 0)):
            src = np.roll(filled, (dy, dx), axis=(0, 1))
            # 显式判界，避免 np.roll 边界环绕串色
            if dy > 0:
                src[:dy, :] = False
            elif dy < 0:
                src[dy:, :] = False
            if dx > 0:
                src[:, :dx] = False
            elif dx < 0:
                src[:, dx:] = False
            take = src & ~filled
            if not take.any():
                continue
            shifted = np.roll(colors, (dy, dx), axis=(0, 1))
            next_colors[take] = shifted[take]
            new_filled |= take
        if new_filled.sum() == filled.sum():
            break
        colors, filled = next_colors, new_filled
    if vis.any():
        avg = arr[:, :, :3][vis].mean(axis=0).astype(np.int16)
        colors[~filled] = avg
    out = arr.copy()
    out[:, :, :3] = np.clip(colors, 0, 255).astype(np.uint8)
    return Image.fromarray(out, "RGBA")


def main() -> int:
    OUT_GEO.mkdir(parents=True, exist_ok=True)
    OUT_TEX.mkdir(parents=True, exist_ok=True)
    print("=== v96 上游 Bedrock 床 geo → 1.12.2 TESR quads ===")
    total = 0
    for color in COLORS:
        doc = json.loads((SRC_GEO / f"{color}.json").read_text("utf-8"))
        compiled = compile_geo(doc)
        (OUT_GEO / f"{color}.json").write_text(
            json.dumps(compiled, ensure_ascii=False, separators=(",", ":")), "utf-8")

        # atlas 原样复制 + 透明 RGB 净化（不改 alpha、不改可见像素）
        src = Image.open(SRC_TEX / f"{color}.png").convert("RGBA")
        cleaned = clean_rgba(src)
        cleaned.save(OUT_TEX / f"{color}.png")

        total += compiled["quad_count"]
        print(f"  {color:7s} quads={compiled['quad_count']:3d} "
              f"跳空面={compiled['skipped_empty_faces']:2d} tex={src.size}")
    print(f"合计 {total} 个 quad，输出 {OUT_GEO}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
