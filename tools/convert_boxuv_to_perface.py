#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
v97：把内置 Bedrock 模型的 **Box UV** 展开成 **per-face UV**。

为什么必须做
------------
上游 26.1.2 的 SIMPLE_BEDROCK 模型走 `simplebedrockmodel`，Box UV 展开实现在
`BedrockCubeBox`：

    dx = floor(size.x); dy = floor(size.y); dz = floor(size.z)
    uvs[0] = u
    uvs[1] = u + dz
    uvs[2] = u + dz + dx
    uvs[3] = u + dz + dx + dx
    uvs[4] = u + dz + dx + dz
    uvs[5] = u + dz + dx + dz + dx
    uvs[6] = v
    uvs[7] = v + dz
    uvs[8] = v + dz + dy

    down  : u[1..2]  v[6..7]     -> (u+dz,          v),      (dx, dz)
    up    : u[2..3]  v[7..6]     -> (u+dz+dx,       v),      (dx, dz)  (v 反向)
    north : u[1..2]  v[7..8]     -> (u+dz,          v+dz),   (dx, dy)
    south : u[4..5]  v[7..8]     -> (u+dz+dx+dz,    v+dz),   (dx, dy)
    west  : u[0..1]  v[7..8]     -> (u,             v+dz),   (dz, dy)
    east  : u[2..4]  v[7..8]     -> (u+dz+dx,       v+dz),   (dz, dy)

而 1.12.2 侧的 SauriaLib（GeckoLib 3 分叉）的 `GeoCube.createFromPojoCube`
Box UV 分支是：

    west  -> (u+dz,       v+dz)
    east  -> (u,          v+dz)
    south -> (u+dz+dx,    v+dz)     # 少偏移一个 dz

**west / east 的起点互换，south 少一个 depth** —— 三个侧面全部取到错误的
贴图区域。内置 153 个模型里有 151 个、14076 个 cube 用 Box UV，于是每个
非 GeckoLib 模型的左右侧面与背面都「贴图错位」。

既然 SauriaLib 的 per-face 分支是正确的（上游 6 个 per-face 模型渲染正常），
最干净的修法就是：**构建期把 Box UV 按上游公式展开成 6 个面**，让 SauriaLib
走 per-face 分支，不再碰它那套错误展开。运行时下载包由
`GeoCompat.expandBoxUv` 做同样的事（同构）。

幂等：已经是 per-face（uv 为对象）的 cube 原样跳过。
"""
from __future__ import annotations

import json
import sys
import math
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets"
BACKUP = ROOT / "tools/.geo_backup_v97"

# v116：原来只扫 touhou_little_maid/models/entity，漏掉 5 个命名空间：
#   geckolib/geo/                       12 个（含**默认模型 winefox**，408 个 cube）
#   touhou_little_maid_old/models/entity  25 个（整包 face=0）
#   authors_and_credits/models/entity     10 个
#   minecraft_15th/models/entity           4 个
#   touhou_little_maid_seihou/models/entity 5 个
# 合计 64 个模型、6000 个 cube 仍走 SauriaLib 的 boxUV 分支 —— 而那条分支
# west/east 起点互换、south 少一个 depth，正是「侧面/背面贴图错位」的直接原因。
# 现在按目录通配扫描：assets/*/models/entity/*.json 与 assets/*/geo/*.json。
#
# v153：又漏了 `models/bedrock/` 这一整棵树 —— 妖精三模型（maid_fairy 64 /
# new_maid_fairy 72 / baby_maid_fairy 63 = 199 个 cube）与 small 背包的 2 个
# cube 仍是 Box UV。它们要么还没接入渲染（妖精）、要么刚接入（build151 的
# 背包），一旦渲染就直接吃到 SauriaLib 那条 west/east 互换、south 少 dz 的
# 错误分支。**同一个坑第三次踩到，所以这次把 glob 扩到整个 bedrock 目录，
# 并由 verify_boxuv_expanded.py 对全 assets 做兜底断言**（不再依赖本文件的
# 扫描清单，防止再漏第四棵树）。
GEO_GLOBS = ("**/*.json",)

# 与上游 BedrockCubeBox.UV_ORDER 对应的 6 个面
FACES = ("down", "up", "north", "south", "west", "east")


def floor_size(size) -> tuple[int, int, int]:
    """上游 `Mth.floor(width/height/depth)`：向下取整（负数同样向下）。"""
    sx, sy, sz = (float(v) for v in size)
    return math.floor(sx), math.floor(sy), math.floor(sz)


def expand(u: float, v: float, sx: int, sy: int, sz: int, mirror: bool = False) -> dict:
    """按上游 BedrockCubeBox 的 uvs[] 表展开 6 个面。

    v102：上游有 UV_ORDER_NO_MIRROR / UV_ORDER_MIRRORED 两套布局，由 cube 的
    `mirror` 决定。v97 这里把它丢了，导致 128 个内置模型里 829 个镜像立方体
    侧面贴图错位。与运行时 GeoCompat.expandCube 保持逐字同构。
    """
    # ★ v114（真机 GeoDump 定案，勿再改）：
    #   面名直接用 MC 语义（down/up/north/south/west/east），SauriaLib 直取。
    #   mirror 不用 GeoQuad 的 mirror 分支（它会把 up/down 的几何顶点对调），
    #   一律用「起点右移 + 负宽度」表达，cube 的 mirror 字段置 false。
    #   上游 UP 面 UV_ORDER={2,3,7,6}（v 索引 7->6）= 顶面纹理上下翻转，
    #   所以 up 写 v+sz 配 -sz。
    if not mirror:
        return {
            "down":  {"uv": [u + sz,            v],      "uv_size": [sx, sz]},
            "up":    {"uv": [u + sz + sx,       v + sz], "uv_size": [sx, -sz]},
            "north": {"uv": [u + sz,            v + sz], "uv_size": [sx, sy]},
            "south": {"uv": [u + sz + sx + sz,  v + sz], "uv_size": [sx, sy]},
            "west":  {"uv": [u,                 v + sz], "uv_size": [sz, sy]},
            "east":  {"uv": [u + sz + sx,       v + sz], "uv_size": [sz, sy]},
        }
    return {
        "down":  {"uv": [u + sz + sx,           v],      "uv_size": [-sx, sz]},
        "up":    {"uv": [u + sz + sx + sx,      v + sz], "uv_size": [-sx, -sz]},
        "north": {"uv": [u + sz + sx,           v + sz], "uv_size": [-sx, sy]},
        "south": {"uv": [u + sz + sx + sz + sx, v + sz], "uv_size": [-sx, sy]},
        "west":  {"uv": [u + sz + sx + sz,      v + sz], "uv_size": [-sz, sy]},
        "east":  {"uv": [u + sz,                v + sz], "uv_size": [-sz, sy]},
    }


def inherit_bone_mirror(doc: dict) -> int:
    """v116：骨骼级 mirror 继承，**逐位复刻 Java GeoCompat.inheritBoneMirror**。

    上游 Bedrock 允许在 bone 上写 "mirror": true，其下未单独声明 mirror 的 cube
    都按镜像展开 UV。旧脚本直接读 cube.mirror，把骨骼级标记整个丢掉 ——
    这类 cube 会走 NO_MIRROR 布局，6 个面的 u 起点全部偏移。

    边界与 Java/上游 deco() 一致：**只看本骨骼的 mirror，不向父骨骼递归**，
    且只处理 bones 数组里的每个 bone 的**直接** cubes（children 是 GeckoLib
    扩展，上游 deco() 同样不处理）。
    """
    filled = 0

    def apply(bones) -> None:
        nonlocal filled
        if not isinstance(bones, list):
            return
        for bone in bones:
            if not isinstance(bone, dict):
                continue
            bone_mirror = bone.get("mirror") is True
            for cube in bone.get("cubes") or []:
                if isinstance(cube, dict) and "mirror" not in cube:
                    cube["mirror"] = bone_mirror
                    filled += 1

    geometries = doc.get("minecraft:geometry")
    if isinstance(geometries, list):
        for geo in geometries:
            if isinstance(geo, dict):
                apply(geo.get("bones"))
    for key, value in doc.items():
        if key.startswith("geometry.") and isinstance(value, dict):
            apply(value.get("bones"))
    return filled


def convert_doc(doc: dict) -> tuple[int, int]:
    """返回 (转换的 cube 数, 已是 per-face 的 cube 数)。

    v116：**必须递归 children**。Bedrock 的 bones 是平铺数组，但 GeckoLib 导出的
    geo 常把子部件写成 bone.children —— 旧实现只遍历顶层 bones，嵌套的子部件
    （头发、裙摆、尾巴、饰品）全部漏掉。Java 侧 GeoCompat.walkBonesAndCubes
    一直是递归的，两侧必须同构，否则「构建期展开」与「运行期展开」结果不同。
    """
    converted = already = 0

    def walk(bones) -> None:
        nonlocal converted, already
        if not isinstance(bones, list):
            return
        for bone in bones:
            if not isinstance(bone, dict):
                continue
            for cube in bone.get("cubes") or []:
                if not isinstance(cube, dict):
                    continue
                uv = cube.get("uv")
                if isinstance(uv, dict):
                    already += 1
                    continue
                if not isinstance(uv, list) or len(uv) < 2:
                    continue
                sx, sy, sz = floor_size(cube.get("size", [1, 1, 1]))
                # v102：镜像立方体走 UV_ORDER_MIRRORED；normal 立方体输出零变化。
                cube["uv"] = expand(float(uv[0]), float(uv[1]), sx, sy, sz,
                                    bool(cube.get("mirror", False)))
                # 镜像已用负宽度表达，必须关掉 SauriaLib 的 mirror 分支
                cube["mirror"] = False
                converted += 1
            walk(bone.get("children"))

    geometries = doc.get("minecraft:geometry")
    if isinstance(geometries, list):
        for geo in geometries:
            if isinstance(geo, dict):
                walk(geo.get("bones"))
        return converted, already
    # legacy 1.10.0 布局：根级 "geometry.xxx": { bones: [...] }
    for key, value in doc.items():
        if key.startswith("geometry.") and isinstance(value, dict):
            walk(value.get("bones"))
    return converted, already


def main() -> int:
    dry = "--dry-run" in sys.argv
    BACKUP.mkdir(parents=True, exist_ok=True)

    from maid_geometry import NATIVE_PATHS
    seen = set()
    files = []
    for pattern in GEO_GLOBS:
        for p in sorted(ASSETS.glob(pattern)):
            if p in NATIVE_PATHS or p.resolve() in seen:
                continue
            seen.add(p.resolve())
            files.append(p)

    print(f"=== v97/v116 Box UV -> per-face UV（上游 BedrockCubeBox 公式）===")
    print(f"扫描 {len(files)} 个几何文件（assets/*/models/entity + assets/*/geo）")

    total_conv = total_already = changed_files = 0
    skipped = 0
    for path in files:
        raw = path.read_text("utf-8")
        try:
            doc = json.loads(raw)
        except Exception:
            skipped += 1
            continue
        if not isinstance(doc, dict):
            skipped += 1
            continue
        is_geo = ("minecraft:geometry" in doc
                  or any(k.startswith("geometry.") for k in doc))
        if not is_geo:
            skipped += 1
            continue

        # 顺序与 Java GeoCompat.adapt 一致：先继承骨骼 mirror，再展开 Box UV。
        inherit_bone_mirror(doc)
        conv, already = convert_doc(doc)
        if conv == 0:
            total_already += already
            continue

        total_conv += conv
        total_already += already
        changed_files += 1
        rel = path.relative_to(ASSETS)
        print(f"  {str(rel):58s} +{conv:>4} cube")
        if dry:
            continue
        # 备份按相对路径落盘：5 个命名空间都有 models/entity/，
        # 只用文件名会让 touhou_little_maid 与 _old 的同名文件互相覆盖。
        bak = BACKUP / rel
        bak.parent.mkdir(parents=True, exist_ok=True)
        if not bak.exists():
            shutil.copy2(path, bak)
        path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), "utf-8")

    tag = "（dry-run，未写盘）" if dry else ""
    print(f"\n转换 cube: {total_conv}（{changed_files} 个文件）{tag}")
    print(f"原生 per-face: {total_already}")
    print(f"跳过（非几何/解析失败）: {skipped}")
    print(f"备份目录: {BACKUP}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
