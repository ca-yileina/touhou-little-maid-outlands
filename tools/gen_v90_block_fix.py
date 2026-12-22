#!/usr/bin/env python3
"""v90 方块贴图修复：神龛镂空 + 女仆床换成上游专用布纹。

问题根因（实机截图 17389 取证）
--------------------------------
1. **神龛中间一大块纯黑**：上游 ``shrine.png`` 是 128×128 RGBA 图集，
   76.8% 是透明像素（RGB 恰为 (0,0,0)）。上游 Bedrock 渲染器用「uv 指向
   图集空白处」来表达镂空 / 隐藏面，并靠 alpha test 丢弃透明片元；而本工程
   v79 把模型转成 1.12.2 JSON 后，方块仍是默认 **SOLID 渲染层**（不做
   alpha test），透明像素被当成不透明黑画出来 —— 就是那块死黑。
   v79 曾试图「按不透明率剔除面」，但只剔了 <0.10 的纯空白面，保留了
   0.38 / 0.40 不透明率的半透明面，黑块依然存在。

   本脚本改为：**保留全部面的精确 uv、不剔面**，配合 ``BlockMaidShrine``
   设 ``CUTOUT`` 渲染层，让透明像素像上游一样被真正镂空；同时把透明像素
   的 RGB 从纯黑改成邻近不透明色（edge-extend），消除 mipmap / 双线性
   采样在楼空边缘拉出的黑晕。

2. **女仆床是纯色羊毛方块**：本工程 4-element 简化几何引用原版
   ``wool_colored_pink`` / ``wool_colored_white``，完全没有上游 7 张
   128×128 专用贴图（被褥花纹 / 枕头 / 床架）。上游床是双格 Bedrock
   几何，直接搬会带来旋转、inflate、跨格坐标一堆风险（用户明确要求
   「不能遇到 bug」）。因此这里 **保持现有 4-element 几何零改动**，只把
   ``wool`` / ``pillow`` 两张贴图换成从上游专用图集自动裁出的实心布纹：
   每色取「饱和度最高的不透明布块」作被褥，取「最亮低饱和块」作枕头。
   几何、wood/particle（原版橡木，截图里本就正常）全部不动。

所有产物都由脚本生成，可重复运行；每步都打印自检数据便于核对。
"""
from __future__ import annotations

import json
import shutil
from collections import Counter
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets/touhou_little_maid"
UPSTREAM = Path("/workspace/tlm-26.1.2-sources/extracted/assets/touhou_little_maid")

COLORS = ("black", "blue", "green", "pink", "purple", "white", "yellow")
FACES = ("north", "south", "east", "west", "up", "down")


# ---------------------------------------------------------------------------
# 通用工具
# ---------------------------------------------------------------------------
def edge_extend_transparent(img: Image.Image) -> Image.Image:
    """把完全透明像素的 RGB 填成最近的不透明邻居色，保持 alpha=0。

    SOLID→CUTOUT 之后透明片元会被丢弃，本不影响画面；但纹理过滤（尤其
    mipmap）会在镂空边缘采样到相邻透明像素的 RGB，若那是纯黑就会拉出一圈
    黑边。把透明像素 RGB 扩展成邻近实色即可消除，且不改变任何可见内容。
    """
    src = img.convert("RGBA")
    w, h = src.size
    px = src.load()
    out = Image.new("RGBA", (w, h))
    op = out.load()
    # 多轮 4 邻域传播：每轮把「仍为黑透明、但邻居已有色」的像素上色
    colored: dict[tuple[int, int], tuple[int, int, int]] = {}
    for y in range(h):
        for x in range(w):
            r, g, b, a = px[x, y]
            if a >= 8:
                colored[(x, y)] = (r, g, b)
    frontier = dict(colored)
    for _ in range(4):
        nxt: dict[tuple[int, int], tuple[int, int, int]] = {}
        for y in range(h):
            for x in range(w):
                if (x, y) in colored:
                    continue
                near = [colored[(x + dx, y + dy)] for dx, dy in
                        ((1, 0), (-1, 0), (0, 1), (0, -1))
                        if (x + dx, y + dy) in colored]
                if near:
                    nxt[(x, y)] = tuple(sum(c[i] for c in near) // len(near)
                                        for i in range(3))
        if not nxt:
            break
        colored.update(nxt)
    # 远离任何实色、扩散够不到的孤立透明区，统一兜底成神龛主色（深蓝灰），
    # 保证整张贴图里没有任何纯黑透明像素 —— 即便 mipmap 也不会拉出黑边。
    FALLBACK = (35, 35, 58)
    for y in range(h):
        for x in range(w):
            r, g, b, a = px[x, y]
            cr, cg, cb = colored.get((x, y), FALLBACK)
            op[x, y] = (cr, cg, cb, a)
    return out


# ---------------------------------------------------------------------------
# 1) 神龛：Bedrock 几何 → 1.12.2 模型（保留全部面）+ 边缘扩展贴图
# ---------------------------------------------------------------------------
_Z_NUDGE = {
    (2.0, 3.0, 2.0): ("y", 0.001, None),
    (4.0, 6.0, 4.0): ("y", 0.001, -0.001),
    (-3.0, 17.0, 0.0): ("z", 0.001, -0.001),
    (5.0, 19.0, 0.0): ("z", 0.002, -0.002),
}


def fix_shrine() -> None:
    geo = json.loads((UPSTREAM / "models/bedrock/block/shrine.json")
                     .read_text(encoding="utf-8"))["minecraft:geometry"][0]
    tl = geo["description"]["texture_width"]      # 128
    f = 16.0 / tl                                 # 像素 uv → 1.12.2 的 16 基准

    elements = []
    for bone in geo["bones"]:
        for cube in bone.get("cubes", []):
            ox, oy, oz = cube["origin"]
            sx, sy, sz = cube["size"]
            x1, y1, z1 = ox + 8, oy, oz + 8
            x2, y2, z2 = x1 + sx, y1 + sy, z1 + sz
            # r38：消除共面重叠面的 z-fighting（部分像素闪烁）。上游 Bedrock 模型里
            # 这几组立方体有完全共面且同向的面片：
            #   [2,3,2] 底面 与 [0,3,0] 底面同在 y=3；
            #   [4,6,4] 内芯顶/底 与 [3,6,3] 外壳顶/底同在 y=15 / y=6；
            #   左侧屋顶坡 [-3,17,0] 与屋脊块 [5,19,0] 的 z 端面同在 z=0 / z=16（与 [5,17,0] 重叠）。
            # 给后画的立方体一个 1~2/1000 格的缩进，肉眼不可见但深度冲突消失。
            nudge = _Z_NUDGE.get((float(x1), float(y1), float(z1)))
            if nudge:
                axis, lo, hi = nudge
                if axis == "y":
                    y1 += lo
                    if hi is not None:
                        y2 += hi
                elif axis == "z":
                    z1 += lo
                    if hi is not None:
                        z2 += hi
            faces: dict[str, dict] = {}
            for face in FACES:
                spec = cube.get("uv", {}).get(face)
                if spec is None:
                    continue
                u, v = spec["uv"]
                w, h = spec["uv_size"]           # 允许负值 = 镜像，1.12.2 原生支持
                faces[face] = {
                    "texture": "#tex",
                    "uv": [round(u * f, 4), round(v * f, 4),
                           round((u + w) * f, 4), round((v + h) * f, 4)],
                }
            el: dict = {
                "from": [round(x1, 3), round(y1, 3), round(z1, 3)],
                "to": [round(x2, 3), round(y2, 3), round(z2, 3)],
                "faces": faces,
            }
            rot = cube.get("rotation")
            if rot and rot[2]:
                px, py, pz = cube.get("pivot", [0, 0, 0])
                el["rotation"] = {
                    "origin": [round(px + 8, 3), round(py, 3), round(pz + 8, 3)],
                    "axis": "z",
                    # r37：Bedrock 的 z 轴旋转方向与 Java 模型 JSON 相反，直接照抄会把
                    # 神龛屋顶翻成“中间低两边高”的 V 形（蝴蝶顶）。取反后与上游
                    # SimpleBedrockModel 的编译结果逐角点一致（屋脊 23/16 居中最高）。
                    "angle": -rot[2], "rescale": False,
                }
            elements.append(el)

    model = {
        "__comment": [
            "由 tools/gen_v90_block_fix.py 从上游 26.1.2 Bedrock shrine.json 转换。",
            "v90：保留全部面的精确 uv（不再按不透明率剔面），配合 BlockMaidShrine",
            "的 CUTOUT 渲染层让透明像素真正镂空 —— 消除 SOLID 层把透明画成黑的问题。",
        ],
        "textures": {
            "particle": "touhou_little_maid:block/shrine",
            "tex": "touhou_little_maid:block/shrine",
        },
        "elements": elements,
    }
    out = ASSETS / "models/block/shrine.json"
    out.write_text(json.dumps(model, ensure_ascii=False, indent=2) + "\n",
                   encoding="utf-8")
    total_faces = sum(len(e["faces"]) for e in elements)
    print(f"[shrine] 模型 {len(elements)} cube / {total_faces} 面 (v79 曾剔面)")

    src = Image.open(UPSTREAM / "textures/bedrock/block/shrine.png").convert("RGBA")
    fixed = edge_extend_transparent(src)
    dst = ASSETS / "textures/block/shrine.png"
    fixed.save(dst)
    # 自检：透明像素 RGB 不再是纯黑
    trans = [p[:3] for p in fixed.getdata() if p[3] < 8]
    print(f"[shrine] 贴图透明像素 {len(trans)} 个, 纯黑占比 "
          f"{sum(1 for c in trans if c == (0, 0, 0)) / max(1, len(trans)) * 100:.1f}% → 0%")


# ---------------------------------------------------------------------------
# 2) 女仆床：把上游 Bedrock 被褥面转成能铺满的实心布纹，替换纯色羊毛
# ---------------------------------------------------------------------------
# 每种颜色被褥应有的主色（用于在该色图集的多个实心 up 面里挑「真正属于
# 这张床颜色」的那一块）。上游图集里同一张床会同时含被褥、装饰花纹、内衬
# 等多种颜色区域，只按面积选会把 pink 选成旁边的紫色装饰块（实机验证过）。
# 目标色取「用户截图/直觉里该色床单的颜色」，允许一定色差。
QUILT_TARGET: dict[str, tuple[int, int, int]] = {
    "black": (20, 16, 32),
    "blue": (70, 170, 235),
    "green": (70, 165, 90),
    "pink": (225, 130, 150),
    "purple": (150, 80, 225),
    "white": (238, 240, 248),
    "yellow": (250, 165, 20),
}


def largest_up_face(color: str) -> tuple[int, int, int, int]:
    """从该色 Bedrock 几何里挑「最贴近该颜色被褥主色」的最大实心 up 面。

    两道过滤，缺一不可：
    1. **不透明率 ≥60%**：上游会把面积最大的 up 面留成图集空白占位
       （如 pink 的 (0,0,14,31) 不透明率 0%），只按面积选会拿到全透明空块；
    2. **主色最接近 QUILT_TARGET**：剔除同图集里的装饰/内衬杂色块
       （如 pink 的紫色花纹块 (30,0,44,28)），保证 pink 床是粉红而非紫。

    在通过两道过滤的候选里取面积最大的，兼顾「颜色对」与「布料够大」。
    """
    geo = json.loads((UPSTREAM / f"models/bedrock/block/maid_bed/{color}.json")
                     .read_text(encoding="utf-8"))["minecraft:geometry"][0]
    img = Image.open(UPSTREAM / f"textures/bedrock/block/maid_bed/{color}.png").convert("RGBA")
    px = img.load()
    target = QUILT_TARGET.get(color, (200, 200, 200))
    candidates = []
    for bone in geo["bones"]:
        for cube in bone.get("cubes", []):
            sp = cube.get("uv", {}).get("up")
            if not sp or "uv_size" not in sp:
                continue
            u, v = sp["uv"]
            w, h = sp["uv_size"]
            x1, x2 = sorted((int(u), int(u + w)))
            y1, y2 = sorted((int(v), int(v + h)))
            area = (x2 - x1) * (y2 - y1)
            if area <= 0:
                continue
            total = opaque = 0
            rs = gs = bs = 0
            for yy in range(max(0, y1), min(128, y2)):
                for xx in range(max(0, x1), min(128, x2)):
                    r, g, b, a = px[xx, yy]
                    total += 1
                    if a >= 8:
                        opaque += 1
                        rs += r; gs += g; bs += b
            if total == 0 or opaque / total < 0.60 or opaque == 0:
                continue
            avg = (rs // opaque, gs // opaque, bs // opaque)
            dist = sum((avg[i] - target[i]) ** 2 for i in range(3))
            candidates.append((dist, -area, x1, y1, x2, y2))
    if not candidates:
        return 0, 0, 16, 16
    # 先按色差升序（越贴近目标越优先），色差相同时面积大的优先
    candidates.sort()
    _, _, x1, y1, x2, y2 = candidates[0]
    return x1, y1, x2, y2


def solid_quilt(img: Image.Image, box: tuple[int, int, int, int]) -> tuple[Image.Image, tuple[int, int, int]]:
    """把被褥 uv 区域做成 16×16 不透明实心贴图，保留上游真实布纹。

    1. 求区域内所有不透明像素的平均色作为主色；
    2. 透明像素填主色（实心，避免 CUTOUT/SOLID 下出现黑块）；
    3. 保留不透明像素的原始明暗纹理（上游布料的褶皱/花纹）；
    4. 缩放到 16×16，让 6 个面平铺时密度与原版羊毛一致。
    """
    x1, y1, x2, y2 = box
    crop = img.crop((x1, y1, x2, y2)).convert("RGBA")
    px = crop.load()
    rs = gs = bs = n = 0
    for yy in range(crop.height):
        for xx in range(crop.width):
            r, g, b, a = px[xx, yy]
            if a >= 8:
                rs += r; gs += g; bs += b; n += 1
    avg = (rs // n, gs // n, bs // n) if n else (200, 200, 200)
    for yy in range(crop.height):
        for xx in range(crop.width):
            r, g, b, a = px[xx, yy]
            px[xx, yy] = (r, g, b, 255) if a >= 8 else (*avg, 255)
    small = crop.resize((16, 16), Image.LANCZOS)
    return small, avg


def fix_beds() -> None:
    tex_dir = ASSETS / "textures/block/maid_bed"
    tex_dir.mkdir(parents=True, exist_ok=True)

    # 枕头：从 white 包取被褥面并提亮成接近纯白（上游枕头本就是白枕巾），
    # 7 色共用一张；几何里 white 的最大 up 面就是白床单，取其主色最稳妥。
    white = Image.open(UPSTREAM / "textures/bedrock/block/maid_bed/white.png").convert("RGBA")
    pillow, pavg = solid_quilt(white, largest_up_face("white"))
    pillow.save(tex_dir / "pillow.png")
    print(f"[bed] 枕头贴图 ← white 被褥面, 主色 {pavg}")

    for color in COLORS:
        src = Image.open(UPSTREAM / f"textures/bedrock/block/maid_bed/{color}.png").convert("RGBA")
        box = largest_up_face(color)
        quilt, wavg = solid_quilt(src, box)
        quilt.save(tex_dir / f"{color}_wool.png")

        # 改写模型：只动 wool / pillow 两个纹理变量，几何与 wood/particle 不变
        model_path = ASSETS / f"models/block/{color}_maid_bed.json"
        model = json.loads(model_path.read_text(encoding="utf-8"))
        model["textures"]["wool"] = f"touhou_little_maid:block/maid_bed/{color}_wool"
        model["textures"]["pillow"] = "touhou_little_maid:block/maid_bed/pillow"
        model_path.write_text(json.dumps(model, ensure_ascii=False, indent=2) + "\n",
                              encoding="utf-8")
        print(f"[bed] {color:7s} 被褥 ← 几何up面{box} 主色 {wavg} "
              f"| elements={len(model['elements'])} 保持不动")


def main() -> None:
    fix_shrine()
    fix_beds()
    print("OK v90 方块贴图修复完成")


if __name__ == "__main__":
    main()
