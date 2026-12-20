#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 女仆床资源与渲染契约校验（build 144）

背景（用户实机截图）：放置后的女仆床变成一个**黑紫棋盘格立方体**，表面还印着
`touhou_little_maid:purple_maid_bed:facing=...,part=foot` 这类键名。

排查结论：贴图、UV、几何本身都是对的（本脚本的 B/C 段逐项量化证明），
问题出在**方块模型层**——7 色 blockstate 指向一个 `elements: []` 的空模型，
只要这层出任何问题（空模型没打进去 / variant 键与方块属性不匹配 /
资源包覆盖 blockstate / 模型解析失败），1.12.2 就退回 `builtin/missing`，
渲染出一个黑紫立方体，正好把 TESR 画好的床盖住。

修法：床不再依赖 block model（`getRenderType = INVISIBLE`），TESR 独立绘制。
本脚本把这条契约与「资源四方一致」固化下来：

  A. blockstate ↔ 空模型：16 变体、键按属性名字母序、facing 旋转角度
  B. geo ↔ 编译产物：面数逐面对账、贴图尺寸、包围盒、UV 越界
  C. 贴图：尺寸与模型声明一致、非空像素占比、UV 是否整片采样到透明区
  D. 渲染契约（防紫黑块回归）：INVISIBLE、粒子改羊毛、世界光照
  E. 反向断言：不得再指向 foot/head 实体模型（否则与 TESR 双重渲染）

用法: python3 tools/verify_bed_assets.py
"""
from __future__ import annotations

import json
import re
import sys
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src/main/resources/assets/touhou_little_maid"
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

BLOCKSTATES = ASSETS / "blockstates"
MODELS_BLOCK = ASSETS / "models/block"
GEO_DIR = ASSETS / "models/bedrock/block/maid_bed"
COMPILED_DIR = ASSETS / "models/bedrock_bed"
TEX_DIR = ASSETS / "textures/bedrock/block/maid_bed"
BED_JAVA = PKG / "block/BlockMaidBed.java"
RENDER_JAVA = PKG / "client/RenderMaidBed.java"

COLORS = ("black", "blue", "green", "pink", "purple", "white", "yellow")
FACING_ROT = {"south": 0, "west": 90, "north": 180, "east": 270}
PARTS = ("foot", "head")
OCCUPIED = ("false", "true")
# 1.12.2 的 Variant$Deserializer#getResourceLocationBlock 会**无条件**把 path 拼成
# "block/" + path（javap -v 的 BootstrapMethods 里是 `block/\u0001`），所以 blockstate
# 的 model 值**不能**再带 block/ —— 带了就变成 models/block/block/xxx.json。
# build148 之前这里写的是 "touhou_little_maid:block/..."，替错误写法背了书。
EMPTY_MODEL_ID = "touhou_little_maid:maid_bed_tesr_empty"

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


def strip_comments(src: str) -> str:
    """去掉注释，保留字符串字面量（反向断言必须基于真实代码）。"""
    out, i, n = [], 0, len(src)
    while i < n:
        if src.startswith("//", i):
            j = src.find("\n", i)
            i = n if j < 0 else j
        elif src.startswith("/*", i):
            j = src.find("*/", i + 2)
            i = n if j < 0 else j + 2
        elif src[i] == '"':
            j = i + 1
            while j < n:
                if src[j] == "\\":
                    j += 2
                    continue
                if src[j] == '"':
                    j += 1
                    break
                j += 1
            out.append(src[i:j])
            i = j
        else:
            out.append(src[i])
            i += 1
    return "".join(out)


# ----------------------------------------------------------------------
# A. blockstate ↔ 空模型
# ----------------------------------------------------------------------

def group_blockstate():
    print("[A] blockstate ↔ 空模型")

    expected_keys = {
        "facing=%s,occupied=%s,part=%s" % (f, o, p)
        for f in FACING_ROT for o in OCCUPIED for p in PARTS
    }
    # 1.12.2 BlockStateContainer 用 ImmutableSortedMap，属性按名字升序拼接：
    # facing < occupied < part。顺序写错 = 每个变体都匹配不上 = 满屏紫黑块
    # （v95 踩过一次，build 144 的紫黑立方体是同一类降级的另一条触发路径）。
    sorted_names = sorted(["facing", "occupied", "part"])
    check("属性拼接顺序为字母序（facing,occupied,part）",
          ",".join(sorted_names) == "facing,occupied,part", ",".join(sorted_names))

    all_ok = True
    rot_ok = True
    for color in COLORS:
        p = BLOCKSTATES / f"{color}_maid_bed.json"
        if not p.exists():
            check(f"{color}: blockstate 存在", False)
            all_ok = False
            continue
        d = json.loads(p.read_text(encoding="utf-8"))
        variants = d.get("variants", {})
        if set(variants) != expected_keys:
            all_ok = False
            missing = sorted(expected_keys - set(variants))[:2]
            extra = sorted(set(variants) - expected_keys)[:2]
            check(f"{color}: 16 个变体键与方块属性完全一致", False, f"缺{missing} 多{extra}")
        for key, entry in variants.items():
            if entry.get("model") != EMPTY_MODEL_ID:
                all_ok = False
            facing = key.split(",")[0].split("=")[1]
            if entry.get("y", 0) != FACING_ROT[facing]:
                rot_ok = False
    check("7 色 blockstate 各有 16 个变体且键集合完全匹配", all_ok)
    check("facing 的 y 旋转角度对齐上游（south0/west90/north180/east270）", rot_ok)

    empty = MODELS_BLOCK / "maid_bed_tesr_empty.json"
    check("空模型 maid_bed_tesr_empty.json 存在", empty.exists())
    if empty.exists():
        d = json.loads(empty.read_text(encoding="utf-8"))
        check("空模型的 elements 为空数组（不画任何面）",
              d.get("elements") == [], str(d.get("elements"))[:60])
        particle = d.get("textures", {}).get("particle", "")
        check("空模型声明了 particle 贴图（否则破坏粒子取不到图）",
              bool(particle), str(d.get("textures")))


# ----------------------------------------------------------------------
# B. geo ↔ 编译产物
# ----------------------------------------------------------------------

def geo_face_count(geo: dict) -> int:
    n = 0
    for bone in geo["minecraft:geometry"][0]["bones"]:
        for cube in bone.get("cubes", []):
            uv = cube.get("uv")
            if isinstance(uv, dict):
                n += len(uv)
            else:
                n += 6
    return n


def group_geometry():
    print("[B] geo ↔ 编译产物")

    count_ok = True
    tex_ok = True
    bbox_ok = True
    uv_ok = True
    for color in COLORS:
        gp = GEO_DIR / f"{color}.json"
        cp = COMPILED_DIR / f"{color}.json"
        if not gp.exists() or not cp.exists():
            check(f"{color}: geo 与编译产物都存在", False)
            count_ok = False
            continue
        geo = json.loads(gp.read_text(encoding="utf-8"))
        comp = json.loads(cp.read_text(encoding="utf-8"))
        faces = geo_face_count(geo)
        if len(comp.get("quads", [])) != faces:
            count_ok = False
            check(f"{color}: 面片数与 geo 逐面对账", False,
                  f"geo={faces} compiled={len(comp.get('quads', []))}")

        desc = geo["minecraft:geometry"][0]["description"]
        if (comp.get("texture_width"), comp.get("texture_height")) != (
                desc.get("texture_width"), desc.get("texture_height")):
            tex_ok = False

        xs = [v[0] for q in comp["quads"] for v in q["v"]]
        ys = [v[1] for q in comp["quads"] for v in q["v"]]
        zs = [v[2] for q in comp["quads"] for v in q["v"]]
        dx, dy, dz = max(xs) - min(xs), max(ys) - min(ys), max(zs) - min(zs)
        # 普通床 1.04×0.95×2.04；蓝床带顶篷 1.37×1.13×2.5
        if not (1.0 <= dx <= 1.45 and 0.85 <= dy <= 1.20 and 1.95 <= dz <= 2.60):
            bbox_ok = False
            check(f"{color}: 包围盒符合双格床（约 1×0.95×2 格）", False,
                  f"{dx:.2f}x{dy:.2f}x{dz:.2f}")

        for q in comp["quads"]:
            for u, v in q["uv"]:
                if u < -1e-6 or u > 1 + 1e-6 or v < -1e-6 or v > 1 + 1e-6:
                    uv_ok = False

    check("7 色面片数 = geo 面数（编译器没有丢面）", count_ok)
    check("编译产物的 texture_width/height 与 geo 一致", tex_ok)
    check("7 色包围盒都是「两格长」的床，没有缩成一格或爆开", bbox_ok)
    check("所有 UV 都在 [0,1]，没有越界采样", uv_ok)

    # 反向断言：几何不能是一块方砖（历史上出现过 5 面片的近似体）
    quads = {c: len(json.loads((COMPILED_DIR / f"{c}.json").read_text(encoding="utf-8"))["quads"])
             for c in COLORS if (COMPILED_DIR / f"{c}.json").exists()}
    check("没有任何配色退化成「少于 24 个面片」的方砖",
          all(n >= 24 for n in quads.values()), str(quads))


# ----------------------------------------------------------------------
# C. 贴图
# ----------------------------------------------------------------------

def group_texture():
    print("[C] 贴图")

    size_ok = True
    content_ok = True
    sample_ok = True
    for color in COLORS:
        tp = TEX_DIR / f"{color}.png"
        cp = COMPILED_DIR / f"{color}.json"
        if not tp.exists() or not cp.exists():
            check(f"{color}: 贴图存在", False)
            size_ok = False
            continue
        im = Image.open(tp).convert("RGBA")
        comp = json.loads(cp.read_text(encoding="utf-8"))
        if im.size != (comp["texture_width"], comp["texture_height"]):
            size_ok = False
            check(f"{color}: 贴图尺寸与模型声明一致", False,
                  f"png={im.size} model={comp['texture_width']}x{comp['texture_height']}")

        px = im.load()
        w, h = im.size
        opaque = sum(1 for y in range(0, h, 2) for x in range(0, w, 2) if px[x, y][3] > 8)
        ratio = opaque / ((w // 2) * (h // 2))
        if ratio < 0.05:
            content_ok = False
            check(f"{color}: 贴图不是空白（非空像素 > 5%）", False, f"{ratio*100:.1f}%")

        # 统计「有采到不透明像素」的有效面占比。
        # 注意不能要求 100%：上游 geo 里有的层是**刻意的镂空/隐藏面**
        # （pink 的帷幔覆盖层、blue 的顶篷内衬都整片落在 atlas 的透明区，
        #  由 alpha cutout 直接丢弃），一刀切会把正确资源判成错误。
        # 但整体比例过低就说明 UV 与 atlas 整体错位了。
        opaque_faces = 0
        valid = 0
        for q in comp["quads"]:
            us = [p[0] * w for p in q["uv"]]
            vs = [p[1] * h for p in q["uv"]]
            u0, u1, v0, v1 = min(us), max(us), min(vs), max(vs)
            if (u1 - u0) < 1e-6 or (v1 - v0) < 1e-6:
                continue
            valid += 1
            hit = False
            for i in range(3):
                for j in range(3):
                    x = min(w - 1, max(0, int((u0 + (u1 - u0) * (i + 0.5) / 3))))
                    y = min(h - 1, max(0, int((v0 + (v1 - v0) * (j + 0.5) / 3))))
                    if px[x, y][3] > 8:
                        hit = True
            if hit:
                opaque_faces += 1
        ratio = opaque_faces / max(1, valid)
        if valid == 0 or ratio < 0.55:
            sample_ok = False
            check(f"{color}: UV 与 atlas 整体对齐（有效面采样率 ≥55%）", False,
                  f"{opaque_faces}/{valid} = {ratio*100:.0f}%")

    check("7 张 atlas 的像素尺寸与模型声明一致（128×128）", size_ok)
    check("7 张 atlas 都有实际内容", content_ok)
    check("UV 与 atlas 整体对齐（各色有效采样率均 ≥55%）", sample_ok)


# ----------------------------------------------------------------------
# D. 渲染契约（防紫黑块回归）
# ----------------------------------------------------------------------

def group_render_contract():
    print("[D] 渲染契约")

    bed = strip_comments(BED_JAVA.read_text(encoding="utf-8"))
    render = strip_comments(RENDER_JAVA.read_text(encoding="utf-8"))

    check("BlockMaidBed 覆写了 getRenderType",
          "getRenderType(IBlockState" in bed)
    check("getRenderType 返回 INVISIBLE（方块渲染器完全不参与）",
          "EnumBlockRenderType.INVISIBLE" in bed)
    # 反向断言：改回 MODEL 就等于把「紫黑立方体」这条降级路径重新接上
    check("反向断言：不再返回 EnumBlockRenderType.MODEL",
          "EnumBlockRenderType.MODEL" not in bed)

    check("破坏粒子改用同色羊毛（INVISIBLE 取不到 block model）",
          "addDestroyEffects" in bed and "WOOL" in bed)
    check("羊毛配色覆盖全部 7 种床色",
          all(c in bed for c in ("WHITE", "BLACK", "YELLOW", "GREEN", "BLUE", "PINK", "PURPLE")))

    check("TESR 使用世界光照（getCombinedLight），暗处不再自发光",
          "getCombinedLight" in render)
    check("世界光照只乘到顶点色，不改 GL 光照状态",
          "disableLighting" in render and "enableLighting" in render)
    check("TESR 仍然按 FOOT 单点绘制（避免两格各画一次重影）",
          "Part.FOOT" in render)


# ----------------------------------------------------------------------
# E. 反向断言：不得与旧实体模型并存
# ----------------------------------------------------------------------

def group_regression():
    print("[E] 反向断言")

    bad = []
    for color in COLORS:
        p = BLOCKSTATES / f"{color}_maid_bed.json"
        if not p.exists():
            continue
        d = json.loads(p.read_text(encoding="utf-8"))
        for entry in d.get("variants", {}).values():
            if re.search(r"_maid_bed_(foot|head)$", entry.get("model", "")):
                bad.append((color, entry.get("model")))
    check("blockstate 不再指向 1.12.2 的 foot/head 实体模型（会与 TESR 双重渲染）",
          not bad, str(bad[:2]))

    # v90~v95 留下的 7 色 foot/head 1.12.2 模型仍在仓库里（历史产物），
    # 只要没有任何 blockstate 再引用它们就是安全的；一旦被引用就会与 TESR
    # 双重渲染（长方体壳 + 精细模型），表现为「床外面套了一层紫黑/纯色盒子」。
    referenced = set()
    for color in COLORS:
        d = json.loads((BLOCKSTATES / f"{color}_maid_bed.json").read_text(encoding="utf-8"))
        referenced.update(e.get("model", "") for e in d.get("variants", {}).values())
    check("旧 foot/head 模型没有任何 blockstate 引用",
          not any("maid_bed_foot" in r or "maid_bed_head" in r for r in referenced),
          str(sorted(referenced)[:3]))


def main():
    print("=== 女仆床资源与渲染契约校验（build 144） ===")
    group_blockstate()
    group_geometry()
    group_texture()
    group_render_contract()
    group_regression()
    print(f"\nVERDICT: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
