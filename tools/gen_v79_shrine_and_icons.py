#!/usr/bin/env python3
"""v79 资源生成：空槽幽灵图标图集 + 地灵龛 3D 方块模型。

为什么需要这个脚本
------------------
1. **空槽图标**：上游 1.21 的 {@code AbstractContainerScreen} 用
   {@code getNoItemIcon()} 在空格里画 16×16 的<b>幽灵图标</b>（半透明白色轮廓）。
   1.12.2 没有这套 sprite，之前的实现是拿 {@code new ItemStack(Items.IRON_HELMET)}
   之类<b>渲染真实物品</b>顶替 —— 结果是彩色的铁质立体模型，和上游的淡灰轮廓
   一眼就能看出不同，这正是用户说的「盔甲与左右手的 UI 不一样」。
   这里按 1.21 的观感自绘 7 枚 16×16 轮廓图标，拼成 128×16 的横向图集。

2. **地灵龛模型**：上游用 {@code ShrineRenderer} + 基岩模型
   （{@code models/bedrock/block/shrine.json}，9 个 cube）渲染。
   本地只有 {@code block/cube_all}（六面同一张图），所以「放出来只是一层贴图」。
   这里把基岩模型逐 cube 转成 1.12.2 的标准 {@code elements} 方块模型。

坐标约定（关键）
----------------
基岩模型：Y 向上、X/Z 以方块中心为原点、单位 1/16 格。
1.12.2 模型：元素坐标 0..16，原点在方块最小角。
所以映射是 {@code from = (x + 8, y, z + 8)} / {@code to = (x + 8 + w, y + h, z + 8 + d)}。
超出 0..16 的部分（屋顶左右各探出 3px）在 1.12.2 里会正常渲染出去，
碰撞箱仍按方块算 —— 这与上游「模型比方块大一圈」的观感一致。

UV 约定
-------
基岩贴图 128×128，1.12.2 的 uv 以 16 为基准，故 {@code uv = px * 16 / 128}。
基岩的 {@code uv_size} 允许负数表示镜像，直接映射成 {@code u1 > u2} / {@code v1 > v2}
即可（1.12.2 原生支持镜像 uv）。
{@code uv_rotation}（两个 up/down 面对 90/270）在 1.12.2 里没有等价字段，
这里忽略 —— 只影响屋顶瓦片的纹理走向，不影响模型形状与体积。
"""

from __future__ import annotations

import json
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets/touhou_little_maid"
UPSTREAM = Path("/workspace/tlm-26.1.2-sources/extracted/assets/touhou_little_maid")

# ---------------------------------------------------------------------------
# 1) 空槽幽灵图标图集
# ---------------------------------------------------------------------------

# 每枚图标 16×16，'#' 是实心遮罩；脚本会把实心遮罩「掏空」成 1px 轮廓，
# 这样得到的就是 1.21 那种只有描边、中间透光的观感。
ICONS: list[tuple[str, list[str]]] = [
    ("helmet", [
        "................",
        "................",
        ".....######.....",
        "...##########...",
        "..############..",
        "..####....####..",
        ".#####....#####.",
        ".####......####.",
        ".####......####.",
        ".####......####.",
        ".#####....#####.",
        "..####....####..",
        "..############..",
        ".##############.",
        "................",
        "................",
    ]),
    ("chestplate", [
        "................",
        "................",
        ".####......####.",
        "######....######",
        ".#####....#####.",
        "..####....####..",
        "..###......###..",
        "..##........##..",
        "..##........##..",
        "..##........##..",
        "..##........##..",
        "..###......###..",
        "...##########...",
        "....########....",
        "................",
        "................",
    ]),
    ("leggings", [
        "................",
        "..############..",
        "..############..",
        "..###......###..",
        "..###......###..",
        "..###......###..",
        "..###......###..",
        "..###......###..",
        "..###......###..",
        "..###......###..",
        "..###......###..",
        "..###......###..",
        "..###......###..",
        "..###......###..",
        "................",
        "................",
    ]),
    ("boots", [
        "................",
        "................",
        "................",
        "..###......###..",
        "..###......###..",
        "..###......###..",
        "..###......###..",
        "..###......###..",
        "..####....####..",
        "..#####..#####..",
        "..######.#####..",
        "..######.#####..",
        "..######.#####..",
        "..###########...",
        "................",
        "................",
    ]),
    ("sword", [
        "................",
        "...........####.",
        "..........#####.",
        ".........#####..",
        "........#####...",
        ".......#####....",
        "......#####.....",
        ".....#####......",
        "....#####.......",
        "...#####........",
        "..#.#.##........",
        ".####...........",
        "####............",
        "##..............",
        "................",
        "................",
    ]),
    ("shield", [
        "................",
        "................",
        "..############..",
        "..############..",
        "..##........##..",
        "..##........##..",
        "..##........##..",
        "..##........##..",
        "...##......##...",
        "...##......##...",
        "....##....##....",
        "....##....##....",
        ".....##..##.....",
        "......####......",
        ".......##.......",
        "................",
    ]),
]

ICON_W, ICON_H = 16, 16


def dilate(mask: list[list[bool]]) -> list[list[bool]]:
    """4 邻域膨胀一格（越界按 False 处理，所以轮廓不会贴边）。"""
    h = len(mask)
    w = len(mask[0])
    out = [[False] * w for _ in range(h)]
    for y in range(h):
        for x in range(w):
            if not mask[y][x]:
                continue
            for dx, dy in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):
                nx, ny = x + dx, y + dy
                if 0 <= nx < w and 0 <= ny < h:
                    out[ny][nx] = True
    return out


def outline(mask: list[list[bool]]) -> list[list[bool]]:
    """实心遮罩 → 1px 轮廓（遮罩减去腐蚀后的遮罩）。"""
    eroded = [[False] * len(mask[0]) for _ in range(len(mask))]
    for y in range(len(mask)):
        for x in range(len(mask[0])):
            if not mask[y][x]:
                continue
            inner = all(
                0 <= x + dx < len(mask[0]) and 0 <= y + dy < len(mask)
                and mask[y + dy][x + dx]
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))
            )
            eroded[y][x] = inner
    return [[mask[y][x] and not eroded[y][x] for x in range(len(mask[0]))]
            for y in range(len(mask))]


def border_pixels(mask: list[list[bool]]) -> list[list[bool]]:
    """遮罩的边界像素：自身是遮罩、且 4 邻域里有一个不是（越界算非遮罩）。"""
    h, w = len(mask), len(mask[0])
    out = [[False] * w for _ in range(h)]
    for y in range(h):
        for x in range(w):
            if not mask[y][x]:
                continue
            out[y][x] = any(
                not (0 <= x + dx < w and 0 <= y + dy < h and mask[y + dy][x + dx])
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))
            )
    return out


def build_icon_atlas() -> None:
    """生成 7 枚 16×16 空槽图标（112×16 横排图集）。

    素材来源（优先原版，保证与上游<b>逐像素一致</b>）：
    1.25+ 的 {@code container/slot/*.png} 是「16×16、只有 (85,85,85) 线条、内部全透明」
    的线稿，压在灰色槽底上就是上游那套观感。这些图已放在
    {@code textures/gui/sprites/container/slot/}，这里直接拼图集。

    历史上走过两次弯路，都记在这里免得再犯：
    <ul>
      <li>最早用 {@code new ItemStack(Items.IRON_HELMET)} 渲染真实物品 —— 彩色立体铁盔，
          与上游的灰线稿完全不同；</li>
      <li>后来手绘「实心遮罩」再腐蚀取轮廓 —— 细长形状会断线（胸甲只剩两个肩角），
          改成「实心亮白 + 深灰描边」后又变成一块白板。</li>
    </ul>
    结论：不要自己画，直接用原版 sprite。手绘遮罩只在素材缺失时兜底。
    """
    from PIL import Image

    slot_dir = ASSETS / "textures/gui/sprites/container/slot"
    total = len(ICONS) + 1
    atlas = Image.new("RGBA", (ICON_W * total, ICON_H), (0, 0, 0, 0))
    used_vanilla = 0

    for i, (name, rows) in enumerate(ICONS):
        sprite = slot_dir / f"{name}.png"
        if sprite.is_file():
            img = Image.open(sprite).convert("RGBA")
            if img.size != (ICON_W, ICON_H):
                img = img.resize((ICON_W, ICON_H), Image.NEAREST)
            atlas.alpha_composite(img, (i * ICON_W, 0))
            used_vanilla += 1
            continue
        # 兜底：手绘遮罩 → 1px 线稿（只在原版素材缺失时走到这里）
        mask = [[c == "#" for c in row.ljust(ICON_W, ".")[:ICON_W]] for row in rows]
        for y in range(ICON_H):
            for x in range(ICON_W):
                if mask[y][x]:
                    atlas.putpixel((i * ICON_W + x, y), (85, 85, 85, 255))

    back = slot_dir / "back_show.png"
    if back.is_file():
        img = Image.open(back).convert("RGBA")
        atlas.alpha_composite(img, (len(ICONS) * ICON_W, 0))

    out = ASSETS / "textures/gui/maid_slot_icons.png"
    out.parent.mkdir(parents=True, exist_ok=True)
    atlas.save(out)
    print(f"[icons] {out.relative_to(ROOT)}  {atlas.size}  共 {total} 枚"
          f"（原版素材 {used_vanilla}/{len(ICONS)}）")
    for i, (name, _) in enumerate(ICONS):
        print(f"        idx={i} {name:10s} u={i * ICON_W}")
    print(f"        idx={len(ICONS)} back_show  u={len(ICONS) * ICON_W}")


# ---------------------------------------------------------------------------
# 2) 地灵龛：基岩模型 → 1.12.2 方块模型
# ---------------------------------------------------------------------------

# 基岩 6 个面 → 1.12.2 6 个面。基岩模型正面朝 -Z（north），1.12.2 元素
# 的 north 也是 -Z，所以不需要交换，同名字面直接对应。
FACES = ("north", "south", "east", "west", "up", "down")


def convert_shrine() -> None:
    from PIL import Image

    src = UPSTREAM / "models/bedrock/block/shrine.json"
    geo = json.loads(src.read_text(encoding="utf-8"))["minecraft:geometry"][0]
    tl = geo["description"]["texture_width"]      # 128
    tv = geo["description"]["texture_height"]     # 128
    f = 16.0 / tl

    # 上游用「uv 指向图集空白处」来隐藏 cube 的某些面（base.json 里的常规手法）。
    # 1.12.2 没有 alpha 混合，这些面会渲染成一块纯白/纯黑的板子 —— 这就是
    # 实机里「地灵龛旁边一坨贴图错误」的来源。转换时按 uv 区域的不透明率剔除。
    tex = Image.open(UPSTREAM / "textures/bedrock/block/shrine.png").convert("RGBA")
    tpx = tex.load()

    def face_opacity(u: float, v: float, w: float, h: float) -> float:
        x1, x2 = sorted((int(u), int(u + w)))
        y1, y2 = sorted((int(v), int(v + h)))
        total = opaque = 0
        for yy in range(max(0, y1), min(tv, y2)):
            for xx in range(max(0, x1), min(tl, x2)):
                total += 1
                if tpx[xx, yy][3] > 16:
                    opaque += 1
        return 0.0 if total == 0 else opaque / total

    elements = []
    dropped = 0
    for bone in geo["bones"]:
        for cube in bone.get("cubes", []):
            ox, oy, oz = cube["origin"]
            sx, sy, sz = cube["size"]
            x1, y1, z1 = ox + 8, oy, oz + 8
            x2, y2, z2 = x1 + sx, y1 + sy, z1 + sz

            faces = {}
            for face in FACES:
                spec = cube.get("uv", {}).get(face)
                if spec is None:
                    continue
                u, v = spec["uv"]
                w, h = spec["uv_size"]
                if face_opacity(u, v, w, h) < 0.10:
                    # 完全落在空白区：上游用它隐藏这个面，1.12.2 不剔除就会画出白板
                    dropped += 1
                    continue
                faces[face] = {
                    "texture": "#tex",
                    "uv": [round(u * f, 4), round(v * f, 4),
                           round((u + w) * f, 4), round((v + h) * f, 4)],
                }

            el = {
                "from": [round(x1, 3), round(y1, 3), round(z1, 3)],
                "to": [round(x2, 3), round(y2, 3), round(z2, 3)],
                "faces": faces,
            }
            rot = cube.get("rotation")
            if rot:
                px, py, pz = cube["pivot"]
                # 基岩的 rotation 是 [x, y, z] 欧拉角，本项目 9 个 cube 里只用到
                # 绕 Z 轴（屋顶两坡），所以只映射 Z，其余角度直接报错而不是静默丢弃。
                if rot[0] or rot[1]:
                    raise SystemExit(f"未支持的旋转轴: {rot}")
                el["rotation"] = {
                    "origin": [round(px + 8, 3), round(py, 3), round(pz + 8, 3)],
                    "axis": "z",
                    "angle": rot[2],
                    "rescale": False,
                }
            elements.append(el)

    model = {
        "__comment": [
            "由 tools/gen_v79_shrine_model.py 从上游 26.1.2 "
            "models/bedrock/block/shrine.json 自动转换，请勿手改。",
            f"要素 {len(elements)} 个（剔除 {dropped} 个空面），贴图 128x128，"
            "uv 已换算到 1.12.2 的 16 基准。",
        ],
        "textures": {
            "particle": "touhou_little_maid:block/shrine",
            "tex": "touhou_little_maid:block/shrine",
        },
        "elements": elements,
    }

    out = ASSETS / "models/block/shrine.json"
    out.write_text(json.dumps(model, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"[model] {out.relative_to(ROOT)}  要素 {len(elements)}")

    # 贴图：换成上游 128×128 的基岩图集（原来是 16×16 的物品图标，uv 根本对不上）
    tex_src = UPSTREAM / "textures/bedrock/block/shrine.png"
    tex_dst = ASSETS / "textures/block/shrine.png"
    shutil.copyfile(tex_src, tex_dst)
    print(f"[tex]   {tex_dst.relative_to(ROOT)}  ← 上游 128x128")


def main() -> None:
    build_icon_atlas()
    convert_shrine()


if __name__ == "__main__":
    main()
