#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
v114：把内置 Bedrock 模型的 per-face UV 重算成「SauriaLib 语义正确」的形式。

为什么会有这一步
----------------
v97/v102 的 `convert_boxuv_to_perface.py` 已经把这些模型的 Box UV 展开成
per-face 了，但当时的两条假设被真机字节码 dump 证伪：

1. **UP 面没有垂直翻转**。上游 `BedrockCubeBox.UV_ORDER_NO_MIRROR[1]` 是
   `{2,3,7,6}`，v 索引 `7 -> 6`，即顶面纹理上下翻转。旧展开用正高度，
   顶面纹理是倒的。

2. **镜像立方体依赖了 SauriaLib 的 `mirror` 字段**。dump 证据：
   `GeoQuad` 的 `mirror=true` 分支只改 UV 顺序，但 `GeoCube.createFromPojoCube`
   在 mirror 时**把 up/down 的几何顶点整组对调**（UP 跑到 y=0、DOWN 跑到
   y=max），facing 标签却不变 —— 829 个镜像立方体的上下两面几何是坏的，
   光照方向也是反的。上游 `BedrockCubeBox` 的 mirror **只改 uvOrder、不动几何**。

修法
----
镜像一律用**负 `uv_size`** 表达（SauriaLib 的 `GeoQuad` 会把 `u2 = u + w`
算成小于 `u1`，四个顶点的 UV 顺序正好等于上游 MIRRORED），并把 cube 的
`mirror` 显式写成 `false`，从此不走那条会破坏几何的分支。

反解
----
原始 `uv:[u,v]` 已不在（v97 已就地覆盖，备份目录是转换后的版本）。
但旧脚本的两套公式是确定的，可以从 6 个 per-face 精确反解
`(u, v, dx, dy, dz, mirrored)`，并用「重新正向生成后逐面比对」自校验：
不匹配的一律当原生 per-face 跳过，绝不猜。

幂等：本脚本对已是目标格式的 cube 反解后会生成同样结果。
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets"
# v116：原来只扫 touhou_little_maid/models/entity，其余 4 个命名空间
# （geckolib / _old / authors_and_credits / minecraft_15th / _seihou）里
# 原生 per-face 且 mirror=true 的 cube 从来没人处理过。改为全量扫描。
GEO_GLOBS = ("*/models/entity/*.json", "*/geo/*.json")
FACES = ("up", "down", "north", "south", "west", "east")
EPS = 1e-6


def eq(a: float, b: float) -> bool:
    return abs(a - b) <= EPS


# ── 旧公式（v97 NO_MIRROR / v102 MIRRORED），只用于反解 ──────────────────
def gen_old_no_mirror(u, v, sx, sy, sz):
    return {
        "up":    (u + sz,           v,      sx,  sz),
        "down":  (u + sz + sx,      v,      sx,  sz),
        "north": (u + sz,           v + sz, sx,  sy),
        "south": (u + sz + sx + sz, v + sz, sx,  sy),
        "west":  (u,                v + sz, sz,  sy),
        "east":  (u + sz + sx,      v + sz, sz,  sy),
    }


def gen_old_mirrored(u, v, sx, sy, sz):
    return {
        "up":    (u + sz + sx,          v,      -sx,  sz),
        "down":  (u + sz + sx + sx,     v,      -sx,  sz),
        "north": (u + sz + sx,          v + sz, -sx,  sy),
        "south": (u + sz + sx + sz + sx, v + sz, -sx, sy),
        "west":  (u + sz + sx + sz,     v + sz, -sz,  sy),
        "east":  (u + sz,               v + sz, -sz,  sy),
    }


# ── 正确公式（SauriaLib mirror=false + 负宽度表达镜像）────────────────────
def gen_fixed_no_mirror(u, v, sx, sy, sz):
    # up 的 v 起点下移一个 dz、高度取负 —— 与上游 UV_ORDER[1]={2,3,7,6} 的
    # 「v 索引 7->6」等价，即顶面纹理上下翻转。
    return {
        "down":  (u + sz,               v,      sx,  sz),
        "up":    (u + sz + sx,          v + sz, sx,  -sz),
        "north": (u + sz,               v + sz, sx,  sy),
        "south": (u + sz + sx + sz,     v + sz, sx,  sy),
        "west":  (u,                    v + sz, sz,  sy),
        "east":  (u + sz + sx,          v + sz, sz,  sy),
    }


def gen_fixed_mirrored(u, v, sx, sy, sz):
    # 起点取右端、宽度取负：SauriaLib 的 GeoQuad 会算出 u2 < u1，
    # 顶点 UV 顺序恰好等于上游 UV_ORDER_MIRRORED。
    return {
        "down":  (u + sz + sx,              v,      -sx,  sz),
        "up":    (u + sz + sx + sx,         v + sz, -sx, -sz),
        "north": (u + sz + sx,              v + sz, -sx,  sy),
        "south": (u + sz + sx + sz + sx,    v + sz, -sx,  sy),
        "west":  (u + sz + sx + sz,         v + sz, -sz,  sy),
        "east":  (u + sz,                   v + sz, -sz,  sy),
    }


def matches(cube: dict, gen: dict) -> bool:
    uv = cube["uv"]
    for face, (gu, gv, gw, gh) in gen.items():
        obj = uv.get(face)
        if not isinstance(obj, dict):
            return False
        a, b = obj.get("uv"), obj.get("uv_size")
        if not a or not b:
            return False
        if not (eq(a[0], gu) and eq(a[1], gv) and eq(b[0], gw) and eq(b[1], gh)):
            return False
    return True


def solve(cube: dict):
    """返回 (u,v,dx,dy,dz,mirrored)；反解失败返回 None。"""
    uv = cube["uv"]
    if any(not isinstance(uv.get(f), dict) for f in FACES):
        return None
    # 先试 NO_MIRROR
    try:
        sz = uv["west"]["uv_size"][0]
        sy = uv["west"]["uv_size"][1]
        u = uv["west"]["uv"][0]
        v = uv["west"]["uv"][1] - sz
        sx = uv["north"]["uv_size"][0]
        if matches(cube, gen_old_no_mirror(u, v, sx, sy, sz)):
            return u, v, sx, sy, sz, False
    except Exception:
        pass
    # 再试 MIRRORED
    try:
        sz = -uv["west"]["uv_size"][0]
        u = uv["east"]["uv"][0] - sz
        sx = -uv["north"]["uv_size"][0]
        sy = uv["west"]["uv_size"][1]
        v = uv["west"]["uv"][1] - sz
        if matches(cube, gen_old_mirrored(u, v, sx, sy, sz)):
            return u, v, sx, sy, sz, True
    except Exception:
        pass
    return None


def write_faces(cube: dict, gen: dict) -> None:
    faces = {}
    for face, (u, v, w, h) in gen.items():
        faces[face] = {"uv": [u, v], "uv_size": [w, h]}
    cube["uv"] = faces
    # 关键：永不启用 SauriaLib 的 mirror（它会破坏 up/down 几何）
    cube["mirror"] = False


def main() -> int:
    dry = "--dry-run" in sys.argv
    from maid_geometry import NATIVE_PATHS
    seen = set()
    files = []
    for pattern in GEO_GLOBS:
        for p in sorted(ASSETS.glob(pattern)):
            if p in NATIVE_PATHS or p.resolve() in seen:
                continue
            seen.add(p.resolve())
            files.append(p)

    rebuilt = mirrored = native = changed_files = 0

    def process(cubes, state) -> None:
        """递归处理一组 cube；state 是可变 dict，承载计数与 file_changed。"""
        nonlocal rebuilt, mirrored, native
        for cube in cubes or []:
            if not isinstance(cube, dict):
                continue
            if not isinstance(cube.get("uv"), dict):
                continue
            solved = solve(cube)
            if solved is None:
                native += 1
                # 原生 per-face：只做「关掉 mirror」这一件事，
                # 避免几何被 SauriaLib 的 mirror 分支破坏。
                if cube.get("mirror"):
                    cube["mirror"] = False
                    state["changed"] = True
                continue
            u, v, sx, sy, sz, is_mirror = solved
            gen = gen_fixed_mirrored(u, v, sx, sy, sz) if is_mirror \
                else gen_fixed_no_mirror(u, v, sx, sy, sz)
            write_faces(cube, gen)
            rebuilt += 1
            if is_mirror:
                mirrored += 1
            state["changed"] = True

    def walk(bones, state) -> None:
        """v116：必须递归 children —— 旧实现只遍历顶层 bones，
        嵌套子部件（头发/裙摆/尾巴）里的 per-face cube 全部漏掉。
        与 Java GeoCompat.walkBonesAndCubes 同构。"""
        if not isinstance(bones, list):
            return
        for bone in bones:
            if not isinstance(bone, dict):
                continue
            process(bone.get("cubes"), state)
            walk(bone.get("children"), state)

    for path in files:
        try:
            doc = json.loads(path.read_text("utf-8"))
        except Exception:
            continue
        if not isinstance(doc, dict):
            continue
        is_geo = ("minecraft:geometry" in doc
                  or any(k.startswith("geometry.") for k in doc))
        if not is_geo:
            continue

        state = {"changed": False}
        geometries = doc.get("minecraft:geometry")
        if isinstance(geometries, list):
            for geo in geometries:
                if isinstance(geo, dict):
                    walk(geo.get("bones"), state)
        for key, value in doc.items():
            if key.startswith("geometry.") and isinstance(value, dict):
                walk(value.get("bones"), state)

        if state["changed"]:
            if not dry:
                path.write_text(
                    json.dumps(doc, ensure_ascii=False, separators=(",", ":")), "utf-8")
            changed_files += 1

    print("=== v114 per-face UV 重算 ===")
    print(f"文件 {len(files)} 个，改动 {changed_files} 个"
          + ("（dry-run，未写盘）" if dry else ""))
    print(f"重写 cube {rebuilt}（其中镜像 {mirrored}）")
    print(f"原生 per-face 跳过 {native}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
