#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""精确复刻 simplebedrockmodel 的 Bedrock geo → 1.12.2 TESR quad 编译器（纯标准库）。

为什么重写
----------
旧生成器 gen_v96_bedrock_bed.py / gen_bedrock_furniture.py 在 Bedrock 原始空间
直接套 Rz·Ry·Rx，但上游 simplebedrockmodel 是在 Java model 空间（y-down）里做的：
  * root bone: convertPivot = (pivotX, 24 - pivotY, pivotZ)
  * child bone: convertPivot = (pX-pPX, pPY-pY, pZ-pPZ)
  * cube origin: (ox-pX, pY-oy-sy, oz-pZ)
  * rotation 统一为 R = Rz(rotZ)·Ry(rotY)·Rx(rotX)
把原始空间旋转直接套 Rz·Ry·Rx 在单轴 Y 或绕 Y 轴时碰巧正确，但遇到 X/Z 轴旋转
（pink 床 45°、snack_cabinet 45°、blue 床顶篷、picnic_mat 大量旋转）整块偏移/翻转。
另外旧家具 place() 少了 z+0.5，整件家具向 -Z 偏半格。

本脚本在 Java model 空间逐点变换，再套上游渲染 pose：
  bed:        T(0.5,1.5,-0.5) · S(-1,-1,1)  => (0.5 - x/16, 1.5 - y/16, z/16 - 0.5)
  joy/fixed:  T(0.5,1.5, 0.5) · Rz(180)     => (0.5 - x/16, 1.5 - y/16, 0.5 + z/16)
（两个 pose 的线性部分 det=+1，Java 空间已朝外的绕序保持不变，无需倒序。）

用法：
  python3 tools/compile_bedrock_quads.py [--bed] [--furniture] [--joy] [--all]
"""
from __future__ import annotations

import json
import math
import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))
import paths  # noqa: E402

RES = ROOT / "src/main/resources/assets/touhou_little_maid"
UP = paths.UPSTREAM_ASSETS

# 与上游 BedrockCubeBox / BedrockNativeModel 相同
VERTEX_ORDER = [[5, 4, 0, 1], [2, 3, 7, 6], [1, 0, 3, 2],
                [4, 5, 6, 7], [0, 4, 7, 3], [5, 1, 2, 6]]
FACE_ORDER = ["down", "up", "north", "south", "west", "east"]  # Java Direction 序
# FaceUVsItem.getFace: EAST->west, WEST->east, UP->down, DOWN->up
PERFACE_JSON_KEY = ["up", "down", "north", "south", "east", "west"]
FACE_LIGHT = {"down": 0.62, "up": 1.0, "north": 0.82, "south": 0.86,
              "east": 0.78, "west": 0.78}
UV_ORDER_NO_MIRROR = [[1, 2, 6, 7], [2, 3, 7, 6], [1, 2, 7, 8],
                      [4, 5, 7, 8], [0, 1, 7, 8], [2, 4, 7, 8]]
UV_ORDER_MIRRORED = [[2, 1, 6, 7], [3, 2, 7, 6], [2, 1, 7, 8],
                     [5, 4, 7, 8], [4, 2, 7, 8], [1, 0, 7, 8]]


# ----------------------------- 4x4 矩阵 -----------------------------

def I():
    return [[1.0 if i == j else 0.0 for j in range(4)] for i in range(4)]


def mm(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(4)) for j in range(4)]
            for i in range(4)]


def T(x, y, z):
    m = I()
    m[0][3], m[1][3], m[2][3] = x, y, z
    return m


def Rx(deg):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    m = I()
    m[1][1], m[1][2], m[2][1], m[2][2] = c, -s, s, c
    return m


def Ry(deg):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    m = I()
    m[0][0], m[0][2], m[2][0], m[2][2] = c, s, -s, c
    return m


def Rz(deg):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    m = I()
    m[0][0], m[0][1], m[1][0], m[1][1] = c, -s, s, c
    return m


def rot_zyx(rot):
    if not rot:
        return I()
    x, y, z = (float(v) for v in rot)
    if x == 0 and y == 0 and z == 0:
        return I()
    return mm(Rz(z), mm(Ry(y), Rx(x)))


def apply(m, p):
    x, y, z = float(p[0]), float(p[1]), float(p[2])
    return [m[0][0] * x + m[0][1] * y + m[0][2] * z + m[0][3],
            m[1][0] * x + m[1][1] * y + m[1][2] * z + m[1][3],
            m[2][0] * x + m[2][1] * y + m[2][2] * z + m[2][3]]


# ----------------------------- 变换链 -----------------------------

def bone_chain_matrix(bones_by_name, bone_name):
    """从 root 到该骨骼的 Java model 空间矩阵（不含 cubes）。"""
    chain = []
    cur = bone_name
    seen = set()
    while cur:
        if cur in seen:
            raise ValueError("bone parent 成环: " + cur)
        seen.add(cur)
        b = bones_by_name[cur]
        pv = b.get("pivot", [0, 0, 0])
        parent = b.get("parent")
        if parent:
            pp = bones_by_name[parent].get("pivot", [0, 0, 0])
            pos = [pv[0] - pp[0], pp[1] - pv[1], pv[2] - pp[2]]
        else:
            pos = [pv[0], 24.0 - pv[1], pv[2]]
        m = mm(T(*pos), rot_zyx(b.get("rotation")))
        chain.append(m)
        cur = parent
    out = I()
    for m in reversed(chain):
        out = mm(out, m)
    return out


def compile_geo(doc, place_mode, source="", ignore_zero_size=True, root_bones=None, cut_bones=None):
    """root_bones: 只编译这些「无父骨骼」根组及其子树；None = 全部骨骼。

    上游 SnackCabinetRenderer 把模型分 root / full / half 三组，按方块上方
    是否有蛋糕块决定 full/half 是否显示；这里拆成三个独立文件避免两组叠画。
    """
    geo = doc["minecraft:geometry"][0]
    desc = geo["description"]
    tex_w, tex_h = int(desc["texture_width"]), int(desc["texture_height"])
    bones = geo["bones"]
    by_name = {b["name"]: b for b in bones}
    if root_bones is not None:
        for rb in root_bones:
            if rb not in by_name:
                raise ValueError("root bone 不存在: " + rb)
        root_set = set(root_bones)
        cut_set = set(cut_bones or [])
        keep = set()
        for b in bones:
            chain = []
            cur = b["name"]
            ok = False
            while cur is not None:
                chain.append(cur)
                if cur in root_set:
                    ok = True
                    break
                if cur in cut_set:
                    break
                cur = by_name[cur].get("parent")
            if ok and not any(c in cut_set for c in chain):
                keep.add(b["name"])
        bones = [b for b in bones if b["name"] in keep]

    quads = []
    skipped = 0

    def place(p):
        x, y, z = p
        if place_mode == "bed":
            return [round(0.5 - x / 16.0, 7), round(1.5 - y / 16.0, 7),
                    round(z / 16.0 - 0.5, 7)]
        if place_mode == "altar":
            # 上游 AltarRenderer（h=0 / direction=NORTH）相对 8×6×8 包围盒原点 origin 的摆放：
            # M = T(-GP)·T(0,-1.5,4)·Rz(180)，GP=(-4,-3,0)
            # 展开后 = (4 - x/16, 1.5 - y/16, 4 + z/16)。h=1/2/3 在渲染端绕 (4,0,4) 再转 90/180/270°。
            return [round(4.0 - x / 16.0, 7), round(1.5 - y / 16.0, 7),
                    round(4.0 + z / 16.0, 7)]
        if place_mode == "tombstone":
            # 上游 EntityTombstoneRenderer: scale(-1,-1,1); translate(0,-1.501,0)
            return [round(-x / 16.0, 7), round(1.501 - y / 16.0, 7),
                    round(z / 16.0, 7)]
        # joy / fixed single-block pose: T(0.5,1.5,0.5)·Rz(180)
        return [round(0.5 - x / 16.0, 7), round(1.5 - y / 16.0, 7),
                round(0.5 + z / 16.0, 7)]

    for bone in bones:
        base = bone_chain_matrix(by_name, bone["name"])
        bpv = bone.get("pivot", [0, 0, 0])
        for cube in bone.get("cubes", []):
            origin = [float(v) for v in cube["origin"]]
            size = [float(v) for v in cube["size"]]
            inflate = float(cube.get("inflate", 0.0))
            cube_rot = cube.get("rotation")
            if cube_rot:
                cpv = cube.get("pivot", [0, 0, 0])
                part = mm(T(cpv[0] - bpv[0], bpv[1] - cpv[1], cpv[2] - bpv[2]),
                          rot_zyx(cube_rot))
                jm = mm(base, part)
                eff_pivot = cpv
            else:
                jm = base
                eff_pivot = bpv
            ox = origin[0] - eff_pivot[0]
            oy = eff_pivot[1] - origin[1] - size[1]
            oz = origin[2] - eff_pivot[2]
            lo = [ox - inflate, oy - inflate, oz - inflate]
            hi = [ox + size[0] + inflate, oy + size[1] + inflate,
                  oz + size[2] + inflate]
            # 注意：负 size 时 hi < lo，不排序，保持上游 BedrockCubeBox 的顶点
            # 构造顺序（X2 = X1 + width）。
            vv = [
                [lo[0], lo[1], lo[2]], [hi[0], lo[1], lo[2]],
                [hi[0], hi[1], lo[2]], [lo[0], hi[1], lo[2]],
                [lo[0], lo[1], hi[2]], [hi[0], lo[1], hi[2]],
                [hi[0], hi[1], hi[2]], [lo[0], hi[1], hi[2]],
            ]
            world_v = [apply(jm, p) for p in vv]

            uv = cube.get("uv")
            if isinstance(uv, dict):
                for fi, face_idx_name in enumerate(FACE_ORDER):
                    json_key = PERFACE_JSON_KEY[fi]
                    spec = uv.get(json_key)
                    if not isinstance(spec, dict):
                        continue
                    us = spec.get("uv_size", [1, 1])
                    if ignore_zero_size and abs(float(us[0])) < 1e-9 and abs(float(us[1])) < 1e-9:
                        skipped += 1
                        continue
                    u0, v0 = (float(v) for v in spec["uv"])
                    du, dv = (float(us[0]), float(us[1]))
                    ua, va = u0 / tex_w, v0 / tex_h
                    ub, vb = (u0 + du) / tex_w, (v0 + dv) / tex_h
                    rot = int(spec.get("uv_rotation", 0)) % 360
                    fac_uvs = {
                        0: [(ub, va), (ua, va), (ua, vb), (ub, vb)],
                        90: [(ua, va), (ua, vb), (ub, vb), (ub, va)],
                        180: [(ua, vb), (ub, vb), (ub, va), (ua, va)],
                        270: [(ub, vb), (ub, va), (ua, va), (ua, vb)],
                    }.get(rot, None)
                    if fac_uvs is None:
                        fac_uvs = [(ub, va), (ua, va), (ua, vb), (ub, vb)]
                    vo = VERTEX_ORDER[fi]
                    verts = [place(world_v[vo[k]]) for k in range(4)]
                    uvs = [[round(fac_uvs[k][0], 7), round(fac_uvs[k][1], 7)]
                           for k in range(4)]
                    quads.append({"v": verts, "uv": uvs,
                                  "l": FACE_LIGHT[json_key], "f": json_key})
            elif isinstance(uv, list) and len(uv) >= 2:
                tx, ty = float(uv[0]), float(uv[1])
                dx = math.floor(size[0])
                dy = math.floor(size[1])
                dz = math.floor(size[2])
                uvs9 = [
                    (tx) / tex_w, (tx + dz) / tex_w, (tx + dz + dx) / tex_w,
                    (tx + dz + dx + dx) / tex_w,
                    (tx + dz + dx + dz) / tex_w,
                    (tx + dz + dx + dz + dx) / tex_w,
                    ty / tex_h, (ty + dz) / tex_h, (ty + dz + dy) / tex_h,
                ]
                mirror = bool(cube.get("mirror", bone.get("mirror", False)))
                order = UV_ORDER_MIRRORED if mirror else UV_ORDER_NO_MIRROR
                for fi in range(6):
                    o = order[fi]
                    vo = VERTEX_ORDER[fi]
                    verts = [place(world_v[vo[k]]) for k in range(4)]
                    uvs = [
                        [round(uvs9[o[1]], 7), round(uvs9[o[2]], 7)],
                        [round(uvs9[o[0]], 7), round(uvs9[o[2]], 7)],
                        [round(uvs9[o[0]], 7), round(uvs9[o[3]], 7)],
                        [round(uvs9[o[1]], 7), round(uvs9[o[3]], 7)],
                    ]
                    quads.append({"v": verts, "uv": uvs,
                                  "l": FACE_LIGHT[FACE_ORDER[fi]],
                                  "f": FACE_ORDER[fi]})
            else:
                raise ValueError("cube uv 既非 per-face 也非 boxUV: " + str(cube)[:100])
    return {
        "texture_width": tex_w,
        "texture_height": tex_h,
        "upstream_source": source,
        "quad_count": len(quads),
        "skipped_empty_faces": skipped,
        "quads": quads,
    }


# ----------------------------- 各类资产 -----------------------------

BEDS = ("black", "blue", "green", "pink", "purple", "white", "yellow")
FURNITURE = {
    "garage_kit": ("statue_base", "statue_base"),
    "picnic_basket": ("picnic_mat", "picnic_mat"),
    "snack_cabinet": ("snack_cabinet", "snack_cabinet"),
}
JOY = {
    "bookshelf": "bookshelf",
    "computer": "computer",
    "keyboard": "keyboard",
}


def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")),
                    "utf-8")


def build_beds():
    out = RES / "models/bedrock_bed"
    for color in BEDS:
        gp = RES / "models/bedrock/block/maid_bed" / (color + ".json")
        doc = json.loads(gp.read_text("utf-8"))
        compiled = compile_geo(doc, "bed",
                               f"models/bedrock/block/maid_bed/{color}.json")
        write_json(out / (color + ".json"), compiled)
        print(f"[bed] {color:7s} quads={compiled['quad_count']}")


# 上游 SnackCabinetRenderer：root 永远画；full / half 只有在方块上方放了
# 「整蛋糕 / 派类」时才画（BlockSnackCabinet.TYPE + 标签 snack_cabinet_full/half）。
# 拆成三个文件防止叠画（旧版 54 quad 把 full+half 一起画出来）。
SNACK_PARTS = {
    "snack_cabinet": (["root"], ["full", "half"]),
    "snack_cabinet_full": (["full"], []),
    "snack_cabinet_half": (["half"], []),
}


def build_furniture():
    out = RES / "models/bedrock_furniture"
    tex_out = RES / "textures/bedrock_furniture"
    for fid, (geo_name, tex_name) in FURNITURE.items():
        gp = UP / "models/bedrock/block" / (geo_name + ".json")
        doc = json.loads(gp.read_text("utf-8"))
        tex_out.mkdir(parents=True, exist_ok=True)
        src = UP / "textures/bedrock/block" / (tex_name + ".png")
        shutil.copyfile(src, tex_out / (fid + ".png"))
        if fid == "snack_cabinet":
            for part_id, (root_bones, cut_bones) in SNACK_PARTS.items():
                compiled = compile_geo(
                    doc, "joy", f"26.1.2 models/bedrock/block/{geo_name}",
                    root_bones=root_bones, cut_bones=cut_bones)
                compiled["texture"] = f"textures/bedrock_furniture/{fid}.png"
                compiled["part"] = root_bones[0]
                write_json(out / (part_id + ".json"), compiled)
                print(f"[furniture] {part_id:20s} quads={compiled['quad_count']}")
            continue
        compiled = compile_geo(doc, "joy",
                               f"26.1.2 models/bedrock/block/{geo_name}")
        write_json(out / (fid + ".json"), compiled)
        print(f"[furniture] {fid:15s} quads={compiled['quad_count']}")


def build_joy():
    # 走 BedrockFurnitureModel 的通用 id 路径：joy/<id> →
    #   models/bedrock_furniture/joy/<id>.json
    #   textures/bedrock_furniture/joy/<id>.png
    out = RES / "models/bedrock_furniture/joy"
    tex_out = RES / "textures/bedrock_furniture/joy"
    tex_out.mkdir(parents=True, exist_ok=True)
    for jid, geo_name in JOY.items():
        gp = UP / "models/bedrock/block" / (geo_name + ".json")
        doc = json.loads(gp.read_text("utf-8"))
        compiled = compile_geo(doc, "joy",
                               f"26.1.2 models/bedrock/block/{geo_name}")
        write_json(out / (jid + ".json"), compiled)
        shutil.copyfile(UP / "textures/bedrock/block" / (geo_name + ".png"),
                        tex_out / (jid + ".png"))
        print(f"[joy] {jid:10s} quads={compiled['quad_count']} "
              f"tex=joy/{jid}.png")


def build_tombstone():
    gp = UP / "models/bedrock/entity/tombstone.json"
    doc = json.loads(gp.read_text("utf-8"))
    compiled = compile_geo(doc, "tombstone",
                           "26.1.2 models/bedrock/entity/tombstone",
                           ignore_zero_size=False)
    # 与 BedrockFurnitureModel.get("entity/tombstone") 的路径约定一致：
    # models/bedrock_furniture/entity/tombstone.json（贴图由渲染器按维度绑定）
    write_json(RES / "models/bedrock_furniture/entity/tombstone.json", compiled)
    tex_out = RES / "textures/bedrock/entity/tombstone"
    tex_out.mkdir(parents=True, exist_ok=True)
    for name in ("overworld", "the_nether", "the_end",
                 "twilight_forest", "aether"):
        shutil.copyfile(UP / "textures/bedrock/entity/tombstone" /
                        f"tombstone_{name}.png",
                        tex_out / f"tombstone_{name}.png")
    print(f"[tombstone] quads={compiled['quad_count']} "
          f"boxes={len(doc['minecraft:geometry'][0]['bones'])} bones")


def build_altar():
    gp = UP / "models/bedrock/block/altar.json"
    doc = json.loads(gp.read_text("utf-8"))
    compiled = compile_geo(doc, "altar", "26.1.2 models/bedrock/block/altar.json")
    compiled["texture"] = "textures/bedrock/block/altar.png"
    compiled["origin_relative"] = True
    write_json(RES / "models/bedrock_furniture/altar.json", compiled)
    tex_out = RES / "textures/bedrock/block"
    tex_out.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(UP / "textures/bedrock/block/altar.png", tex_out / "altar.png")
    print(f"[altar] quads={compiled['quad_count']} skipped={compiled['skipped_empty_faces']} "
          f"tex=textures/bedrock/block/altar.png")


def main(argv):
    flags = set(argv[1:])
    do_all = not flags or "--all" in flags
    if do_all or "--bed" in flags:
        build_beds()
    if do_all or "--furniture" in flags:
        build_furniture()
    if do_all or "--joy" in flags:
        build_joy()
    if do_all or "--tombstone" in flags:
        build_tombstone()
    if "--altar" in flags:
        build_altar()
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
