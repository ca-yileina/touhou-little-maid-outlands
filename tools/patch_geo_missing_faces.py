#!/usr/bin/env python3
"""v94 构建期 geo 缺面补齐 —— 与运行期 ``GeoCompat.fillCube`` 严格同构。

背景
----
``tools/convert_bedrock_packs.py`` 的注释明确要求「内置模型构建期处理」与
「下载模型运行期 ``GeoCompat.adapt`` 处理」产出的几何必须同构。但此前
``normalize_geo`` 只做了结构归一 / 剥离变换，**没有补 per-face UV 的缺面**，
而运行期 ``GeoCompat.fillCube`` 会补 —— 于是同一个薄片模型「内置」与
「下载」两种装载方式渲染结果不同。

SauriaLib 的 ``GeoCube.quads`` 是定长 6 数组，per-face UV 缺面处 quad 为
null，``renderCube`` 直接读 ``quad.normal`` 会抛 NPE 崩客户端（v88 真机证据
``geckolib:zhiban``）。必须补面。

补面语义（v94 修正，对照上游 ``BedrockCubePerFace``）
----------------------------------------------------
上游对「不声明某个面」或 ``uv_size == 0`` 的面设 ``emptyFacesMask`` 直接
**跳过渲染**（表达镂空 / 隐藏面）。老实现把首个有效面的花纹 u v 复制到
缺失面，会把错误颜色贴到本该隐藏的面上 —— 用户截图里「手臂成片青绿色块」
的另一半来源。

这里统一补 ``uv:[0,0], uv_size:[0,0]``：SauriaLib 的 ``GeoQuad`` 四角 uv
退化成同一点 → 零面积纹理采样，等价于上游「跳过该面」，且 quad 非 null
不崩。与 ``GeoCompat.fillCube`` 的 v94 实现逐字对应。

只处理 ``minecraft:geometry`` 结构下的对象型 per-face UV；简写 ``[u,v]``
boxUV 由 SauriaLib 自行展开，不动。幂等：只填缺失面，已有面一字节不改。

用法：
    python3 tools/patch_geo_missing_faces.py [--dry-run]
"""
from __future__ import annotations

import argparse
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "src/main/resources/assets"
INDEX = RES / "touhou_little_maid/maid_models.json"
FACES = ("north", "east", "south", "west", "up", "down")
EMPTY_FACE = {"uv": [0, 0], "uv_size": [0, 0]}


def fill_missing(doc: dict) -> int:
    """返回补的面数；与 GeoCompat.fillCube 同语义。"""
    filled = 0

    def walk(bones):
        nonlocal filled
        for bone in bones or []:
            if not isinstance(bone, dict):
                continue
            for cube in bone.get("cubes", []) or []:
                if not isinstance(cube, dict):
                    continue
                uv = cube.get("uv")
                if not isinstance(uv, dict):
                    continue  # 简写 boxUV 交给 SauriaLib
                for face in FACES:
                    f = uv.get(face)
                    if isinstance(f, dict):
                        continue
                    uv[face] = json.loads(json.dumps(EMPTY_FACE))  # deep copy
                    filled += 1
            walk(bone.get("children"))

    for geo in doc.get("minecraft:geometry", []) or []:
        if isinstance(geo, dict):
            walk(geo.get("bones"))
    return filled


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--dry-run", action="store_true")
    args = ap.parse_args()

    index = json.loads(INDEX.read_text("utf-8"))
    geos = sorted({RES / m["geo"].split(":", 1)[0] / m["geo"].split(":", 1)[1]
                   for m in index["models"] if m["kind"] != "BEDROCK"})
    total_files = total_faces = 0
    for p in geos:
        if not p.is_file():
            continue
        doc = json.loads(p.read_text("utf-8"))
        n = fill_missing(doc)
        if n:
            total_files += 1
            total_faces += n
            if not args.dry_run:
                p.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), "utf-8")
    mode = "（dry-run 未写盘）" if args.dry_run else ""
    print(f"OK v94 geo 缺面补齐{mode}: {total_files} 个文件 / 补 {total_faces} 个零尺寸面")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
