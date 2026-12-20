#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""装备在女仆背上的 3D 背包渲染位置门禁。

原生 BEDROCK 路径（RenderMaidNative → NativeEquipmentLayer.renderBackpack）是
y-down 模型空间：标准女仆模型 head y=-2..6、body y=6..14、脚底 y=24（像素）。
三档背包模型经 BedrockNativeModel 解析后的自带 y 区间约为：
  small 13..22 / middle 12..23.25 / big 8.58..24。
上游 LayerMaidBackpack 无定位骨骼分支是 translate(0, -0.5, 0.25)（y 向上抬 8px）；
本地此前误抄 GEO(y-up) 层的 +0.45（在 y-down 中向下推 7.2px），背包落到脚底/地下。
GECKO 路径上游为 translate(0, 1, 0.25)+rotate Z180（作用于 y-down 网格），换算到
SauriaLib 直接加载的 y-up/x 镜像网格后等价于 translate(0, -0.5, 0.25)。

只读源码与 JSON，不依赖 Minecraft。用法: python3 tools/verify_backpack_model_render.py
"""
from __future__ import annotations

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
RES = ROOT / "src/main/resources/assets/touhou_little_maid"
PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def strip(s):
    s = re.sub(r"/\*.*?\*/", "", s, flags=re.S)
    return re.sub(r"//[^\n]*", "", s)


def native_bounds(path: Path):
    """复刻 BedrockNativeModel 的平移合成（忽略旋转；背包/标准模型均以平移定位）。"""
    d = json.loads(path.read_text(encoding="utf-8"))
    geo = (d.get("minecraft:geometry") or [None])[0]
    bones = geo["bones"]
    raw = {}
    for b in bones:
        raw[b.get("name", "")] = (b.get("pivot") or [0, 0, 0], b.get("parent") or "")
    memo = {}

    def pos(name, depth=0):
        if name in memo:
            return memo[name]
        if depth > 64 or name not in raw:
            return [0.0, 0.0, 0.0]
        pv, parent = raw[name]
        if not parent or parent not in raw:
            p = [float(pv[0]), 24.0 - float(pv[1]), float(pv[2])]
        else:
            pp = pos(parent, depth + 1)
            ppv = raw[parent][0]
            p = [pp[0] + (pv[0] - ppv[0]),
                 pp[1] + (ppv[1] - pv[1]),
                 pp[2] + (pv[2] - ppv[2])]
        memo[name] = p
        return p

    ys, zs = [], []
    for b in bones:
        name = b.get("name", "")
        pv = raw[name][0]
        bp = pos(name)
        for c in b.get("cubes", []):
            o = c.get("origin", [0, 0, 0])
            s = c.get("size", [0, 0, 0])
            oy = pv[1] - o[1] - s[1]
            ys.extend([bp[1] + oy, bp[1] + oy + s[1]])
            z0 = bp[2] + (o[2] - pv[2])
            zs.extend([z0, z0 + s[2]])
    return (min(ys), max(ys)), (min(zs), max(zs))


def main():
    native = strip((PKG / "client/NativeEquipmentLayer.java").read_text(encoding="utf-8"))
    geo_layer = strip((PKG / "client/LayerMaidEquipment.java").read_text(encoding="utf-8"))

    print("[1] 原生无定位骨骼分支对齐上游 -0.5 / 0.25")
    check("NativeEquipmentLayer 使用 translate(0.0F, -0.5F, 0.25F)",
          "GlStateManager.translate(0.0F, -0.5F, 0.25F);" in native)
    check("NativeEquipmentLayer 不再使用错误的 +0.45F 兜底",
          "0.45F" not in native)
    check("定位骨骼分支仍使用 converted anchor.px/py/pz 上游公式",
          "anchor.px * PX" in native
          and "(anchor.py - 23.0F + 8.0F) * PX" in native
          and "(anchor.pz + 4.0F) * PX" in native)
    check("build250 的 root 整体变换与 build251 的无臂门控未回退",
          "rootNode.px + rootNode.ox" in native and "if (hand == null) return;" in native)
    check("GEO(y-up) 层原有 0.45F 标定保留，未误改",
          "return 0.45F;" in geo_layer)

    print("[2] 纯几何：新偏移让三档背包贴住躯干，旧偏移落脚下")
    torso_y = (6.0, 14.0)  # 标准模型 body 实体区间（hakurei_reimu 等无定位骨骼模型）
    for tier, expect in (("small", (5.0, 14.0)), ("middle", (4.0, 15.25)), ("big", (0.58, 16.0))):
        p = RES / f"models/bedrock/backpack/{tier}_backpack.json"
        (y0, y1), (z0, z1) = native_bounds(p)
        new0, new1 = y0 - 8.0, y1 - 8.0
        old0, old1 = y0 + 7.2, y1 + 7.2
        check(f"{tier} 原生自带 y≈{y0:.2f}..{y1:.2f}",
              abs(new0 - expect[0]) < 0.05 and abs(new1 - expect[1]) < 0.05,
              f"new={new0:.2f}..{new1:.2f}")
        overlap = min(new1, torso_y[1]) - max(new0, torso_y[0])
        check(f"{tier} 新偏移覆盖躯干（overlap={overlap:.2f}px）", overlap >= 7.0)
        old_overlap = min(old1, torso_y[1]) - max(old0, torso_y[0])
        check(f"{tier} 旧 +0.45 偏移与躯干零重叠（min_y={old0:.2f} / overlap={old_overlap:.2f}）",
              old_overlap <= 0.0)
        check(f"{tier} 背包 Z 范围外贴后背（zmax>0）", z1 > 0.0)

    print("[3] GECKO 模型：BackpackLocator 骨骼矩阵 + y-up 换算 translate(0,-0.5,0.25)")
    layer = strip((PKG / "client/LayerMaidEquipment.java").read_text(encoding="utf-8"))
    check("renderBackpack 按模型类型分流 GECKO / BEDROCK",
          "boolean gecko = skinDef != null && !skinDef.isBedrock();" in layer)
    check("GECKO 分支使用 BackpackLocator 定位骨骼（支持数字后缀）",
          'BACKPACK_LOCATOR = "BackpackLocator"' in layer
          and "findBackpackLocator(maid)" in layer
          and "name.startsWith(BACKPACK_LOCATOR)" in layer
          and "Character.isDigit" in layer)
    check("GECKO 分支用 frameForBone 构建定位骨骼矩阵并 applyMatrix",
          "HandFrame frame = frameForBone(locator, true);" in layer
          and "applyMatrix(frame.matrix);" in layer)
    check("GECKO 分支 translate(0,-0.5,0.25)（上游 y-down +1/Z180 换算到 y-up：+1-24/16=-0.5）且不翻转模型",
          "GlStateManager.translate(0.0F, -0.5F, 0.25F);" in layer
          and "GlStateManager.translate(0.0F, -1.0F, 0.25F);" not in layer
          and "GlStateManager.rotate(180.0F, 0.0F, 0.0F, 1.0F);" not in layer)
    check("无 BackpackLocator 时不回退到错误常量（与上游空 locator 组一致）",
          "GeoBone locator = findBackpackLocator(maid);\n                if (locator == null) return;" in layer)
    # 数据：27 个内置 GECKO 模型，至少 26 个带 BackpackLocator（winefox_astronaut 自带背包几何）
    catalog = json.loads((RES / "maid_models.json").read_text(encoding="utf-8"))["models"]
    gecko_models = [m for m in catalog if m.get("kind") == "GECKO"]
    with_loc = []
    for m in gecko_models:
        geo = m.get("geo") or ""
        if ":" not in geo:
            continue
        ns, path = geo.split(":", 1)
        fp = RES.parent / ns / path
        if not fp.is_file():
            continue
        d = json.loads(fp.read_text(encoding="utf-8"))
        bones = d.get("minecraft:geometry", [{}])[0].get("bones", [])
        if any((b.get("name") or "") == "BackpackLocator" for b in bones):
            with_loc.append(m["model_id"])
    check("内置 GECKO 模型带 BackpackLocator（>=26/27）",
          len(with_loc) >= 26 and "geckolib:winefox" in with_loc,
          f"{len(with_loc)}/{len(gecko_models)}")

    # 纯几何：winefox locator y=29px；背包 raw y=2..11px（small）。
    # 上游 GeckoLayerMaidBackpack（simplebedrockmodel y-down 网格 y_v=24px-y_j）：
    #   y_world = locatorY + 16px + (y_j - 24px) = locatorY - 8px + y_j。
    # 本地 SauriaLib 网格 y 就是 y_j，故 translate 必须为 -8px/16 = -0.5 格。
    wine = json.loads((RES.parent / "geckolib/geo/winefox.json").read_text(encoding="utf-8"))
    wb = {b.get("name"): b for b in wine["minecraft:geometry"][0]["bones"]}
    loc_y = wb["BackpackLocator"]["pivot"][1] / 16.0
    upper_y = []
    for c in wb["UpperBody"].get("cubes", []):
        o = c.get("origin", [0, 0, 0]); sz = c.get("size", [0, 0, 0])
        upper_y.extend([o[1] / 16.0, (o[1] + sz[1]) / 16.0])
    all_y = []
    for b in wb.values():
        for c in b.get("cubes", []):
            o = c.get("origin", [0, 0, 0]); sz = c.get("size", [0, 0, 0])
            all_y.extend([o[1] / 16.0, (o[1] + sz[1]) / 16.0])
    torso_bottom, torso_top = min(upper_y), max(upper_y)
    model_top = max(all_y)
    raw_small = (2 / 16.0, 11 / 16.0)
    new0, new1 = loc_y - 0.5 + raw_small[0], loc_y - 0.5 + raw_small[1]
    low0, low1 = loc_y - 1.0 + raw_small[0], loc_y - 1.0 + raw_small[1]
    old0, old1 = 0.45 + raw_small[0], 0.45 + raw_small[1]
    check(f"winefox BackpackLocator y={loc_y:.2f}，新偏移小包 y={new0:.2f}..{new1:.2f}",
          abs(loc_y - 29 / 16.0) < 1e-9)
    check("新偏移落在模型上半身范围（不高于模型顶、覆盖 UpperBody）",
          new0 >= raw_small[0] and new1 <= model_top and new0 <= torso_top and new1 >= torso_bottom,
          f"upper={torso_bottom:.2f}..{torso_top:.2f}, model_top={model_top:.2f}")
    check("旧 -1.0 偏移比上游低 8px（0.5 格）",
          abs((new0 - low0) - 0.5) < 1e-9, f"low={low0:.2f}..{low1:.2f}, new={new0:.2f}..{new1:.2f}")
    check("旧 +0.45 偏移明显更低（GECKO 高模型落到腰腿以下）",
          old1 < new0 + 0.25,
          f"old={old0:.2f}..{old1:.2f}, new={new0:.2f}..{new1:.2f}")

    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
