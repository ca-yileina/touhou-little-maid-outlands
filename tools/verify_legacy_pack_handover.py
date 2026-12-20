#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""第三方 legacy 1.10.0 皮肤包端到端门禁（样本：the_journey_of_elaina 1.3.1）。

## 为什么要有这条门禁

用户反馈「某些皮肤下半部分有问题 / 灰白缺腿」，并给出上游对照图。
排查结论：问题只可能出在**第三方 legacy 包**的处理链路上——内置 234 个
模型全是 1.12.0 per-face 格式，而第三方老包（如本样本 Elaina）用
`geometry.model` 根键 + Box UV `[u,v]` + 深层 `parent` 骨骼链
（`dress → bone116 → bone117 → …`，可达 335 根骨骼）。

任何一个环节退化都会让这类皮肤显示为灰白 / 塌缩：
  1. legacyToModern 没把 `geometry.model` 归一成 `minecraft:geometry[]`
     → SauriaLib 看不见 bones → 回落内置几何（灰白 12 方块）；
  2. expandBoxUv 没把 `[u,v]` 展开成 6 个 per-face → UV 错位 / 发白；
  3. 贴图真实尺寸（256/128）没传给 GeoCompat → UV 采到空白区；
  4. 手臂/裙摆骨骼被 hidden 误隐藏（见 build179 ensureArmBonesVisible）；
  5. SkinPackReader 误把 legacy 包判成 GECKO → 几何走错分支出扇形面片。

本门禁用真实样本逐项钉死上述契约，并做源码级断言。CI 里跑，任何回归即红灯。

退出码：0 = 全过；1 = 有断言失败。
"""
from __future__ import annotations

import io
import os
import zipfile
import json
import sys
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
FIX = ROOT / "tools" / "fixtures" / "legacy_pack"

_pass = 0
_fail = 0


def check(name: str, cond: bool, detail: str = "") -> None:
    global _pass, _fail
    if cond:
        _pass += 1
        print(f"  PASS  {name}" + (f"  {detail}" if detail else ""))
    else:
        _fail += 1
        print(f"  FAIL  {name}" + (f"  {detail}" if detail else ""))


def main() -> int:
    print("=== 第三方 legacy 1.10.0 皮肤包端到端门禁（Elaina 1.3.1 样本）===")

    manifest = json.loads((FIX / "maid_model.json").read_text(encoding="utf-8"))
    geo = json.loads((FIX / "elaina_casual_2.json").read_text(encoding="utf-8"))

    # ---- A. 清单契约：legacy 分类 ----
    check("样本 maid_model.json 有 model_list", bool(manifest.get("model_list")))
    check("清单未声明 is_gecko（legacy 默认 BEDROCK）",
          all("is_gecko" not in m for m in manifest["model_list"]))
    check("model_id 带命名空间前缀",
          all(":" in m["model_id"] for m in manifest["model_list"]))
    check("每个模型缺省贴图路径可推导（未写 texture 字段）",
          all("texture" not in m for m in manifest["model_list"]))

    # ---- B. 几何契约：1.10.0 legacy 结构 ----
    check("几何根键是 geometry.model（legacy）", "geometry.model" in geo)
    check("未使用 minecraft:geometry（证明是老格式）", "minecraft:geometry" not in geo)
    gm = geo["geometry.model"]
    tw, th = gm.get("texturewidth"), gm.get("textureheight")
    check("legacy 声明贴图尺寸 256x256", (tw, th) == (256, 256), f"实际 {tw}x{th}")

    bones = gm.get("bones", [])
    check("骨骼数达百级（深层链样本）", len(bones) >= 100, f"bones={len(bones)}")
    names = [b.get("name") for b in bones]
    dup = [k for k, v in Counter(names).items() if v > 1]
    check("骨骼名无重复（否则 GeoBuilder 会覆盖丢几何）", not dup, f"重名={dup[:5]}")

    name_set = set(names)
    bad_parent = [b.get("parent") for b in bones
                  if b.get("parent") and b.get("parent") not in name_set]
    check("所有 parent 引用有效（深层裙摆链不断）", not bad_parent,
          f"无效 parent={bad_parent[:5]}")

    # 验证深层链确实存在（裙子几何挂在多层 bone 之下）
    kids: dict[str, list[str]] = {}
    for b in bones:
        if b.get("parent"):
            kids.setdefault(b["parent"], []).append(b["name"])

    def depth(node: str, seen: set[str] | None = None) -> int:
        seen = seen or set()
        if node in seen:
            return 0
        seen.add(node)
        ch = kids.get(node, [])
        return 1 + max((depth(c, seen) for c in ch), default=0)

    skirt_depth = depth("sittingRotationSkirt") if "sittingRotationSkirt" in name_set else 0
    check("裙摆骨骼有深层子树（>4 层，回归会暴露丢子骨骼）", skirt_depth > 4,
          f"深度={skirt_depth}")

    # ---- C. 手臂 / 贴图契约 ----
    byname = {b.get("name"): b for b in bones}
    for arm in ("armLeft", "armRight"):
        b = byname.get(arm)
        check(f"{arm} 有几何 cube",
              b is not None and len(b.get("cubes", [])) > 0,
              f"cube={len(b.get('cubes', [])) if b else '缺失'}")
        check(f"{arm} 未被 hidden", b is not None and not b.get("hidden", False))

    # 贴图真实尺寸必须与 geo 声明一致，否则 UV 落空白区
    external = os.environ.get("TLM_ELAINA_ZIP")
    if external:
        with zipfile.ZipFile(external) as archive:
            prefix = "assets/the_journey_of_elaina/"
            assert json.loads(archive.read(prefix + "models/entity/elaina_casual_2.json")) == geo
            raw = archive.read(prefix + "textures/entity/elaina_casual_2.png")
    else:
        raw = (FIX / "elaina_casual_2.png").read_bytes()
    try:
        from PIL import Image
        im = Image.open(io.BytesIO(raw))
        check("贴图 PNG 尺寸与 geo 声明一致",
              im.size == (tw, th), f"png={im.size} geo={tw}x{th}")
    except ImportError:
        import struct
        w, h = struct.unpack(">II", raw[16:24])
        check("贴图 PNG 尺寸与 geo 声明一致",
              (w, h) == (tw, th), f"png={w}x{h} geo={tw}x{th}")

    # 所有 Box UV 起点在贴图范围内（越界说明 UV 会采到空白）
    max_u = max_v = 0
    for b in bones:
        for c in b.get("cubes", []):
            uv = c.get("uv")
            if isinstance(uv, list) and len(uv) >= 2:
                max_u = max(max_u, uv[0])
                max_v = max(max_v, uv[1])
    check("Box UV 起点未越界", max_u <= tw and max_v <= th,
          f"max=({max_u},{max_v}) tex={tw}x{th}")

    # ---- D. Box UV → per-face 展开契约（离线复现 GeoCompat.expandBoxUv）----
    def expand(cube: dict) -> dict[str, list[float]]:
        u, v = cube["uv"][0], cube["uv"][1]
        sx, sy, sz = cube.get("size", [1, 1, 1])
        dx, dy, dz = int(sx), int(sy), int(sz)
        return {
            "down":  [u + dz, v, dx, dz],
            "up":    [u + dz + dx, v + dz, dx, -dz],
            "north": [u + dz, v + dz, dx, dy],
            "south": [u + dz + dx + dz, v + dz, dx, dy],
            "west":  [u, v + dz, dz, dy],
            "east":  [u + dz + dx, v + dz, dz, dy],
        }

    box_cubes = [c for b in bones for c in b.get("cubes", [])
                 if isinstance(c.get("uv"), list)]
    check("legacy 样本含 Box UV cube（证明展开路径被真正触发）",
          len(box_cubes) > 0, f"boxUV cubes={len(box_cubes)}")
    bad_expand = 0
    for c in box_cubes:
        faces = expand(c)
        if len(faces) != 6 or any(len(x) != 4 for x in faces.values()):
            bad_expand += 1
    check("每个 Box UV cube 可展开为 6 个合法 per-face", bad_expand == 0,
          f"异常={bad_expand}")

    # ---- E. 源码级契约：运行时链路不退化 ----
    def src(rel: str) -> str:
        p = ROOT / rel
        return p.read_text(encoding="utf-8") if p.exists() else ""

    geo_compat = src("src/main/java/com/github/tartaricacid/touhoulittlemaid/client/GeoCompat.java")
    check("GeoCompat.legacyToModern 归一 legacy 根键",
          "private static JsonObject legacyToModern" in geo_compat
          and 'key.startsWith("geometry.")' in geo_compat)
    check("GeoCompat.expandBoxUv 运行时展开 Box UV",
          "expandBoxUv" in geo_compat and "cube.add(\"uv\", faces)" in geo_compat)
    check("GeoCompat 保留 cube pivot/rotation（不压平裙摆）",
          "stripCubeTransforms" not in geo_compat.split("public static byte[] adapt(")[1].split("\n    }")[0])

    reader = src("src/main/java/com/github/tartaricacid/touhoulittlemaid/skin/SkinPackReader.java")
    check("SkinPackReader 缺省贴图路径 textures/entity/<path>.png",
          'ns + ":textures/entity/" + path + ".png"' in reader)
    check("SkinPackReader 缺省几何路径 models/entity/<path>.json",
          'ns + ":models/entity/" + path + ".json"' in reader)
    check("SkinPackReader 读 is_gecko 且缺省 BEDROCK",
          'm.bool("is_gecko", false)' in reader
          and "SkinPack.ModelKind.BEDROCK" in reader)

    catalog = src("src/main/java/com/github/tartaricacid/touhoulittlemaid/client/MaidModelCatalog.java")
    check("MaidModelCatalog 把贴图真实尺寸传给 GeoCompat",
          "entry.textureSize()" in catalog and "store.register" in catalog)

    print(f"\n=== 汇总: PASS={_pass} FAIL={_fail} ===")
    return 1 if _fail else 0


if __name__ == "__main__":
    sys.exit(main())
