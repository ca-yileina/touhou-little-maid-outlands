#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
按 model/MaidModelSpec.java 的 PARTS 表生成女仆实体贴图 PNG。

要点：1.12.2 的 ModelBox UV 展开是固定的
    top    = (u+d,       v,   w, d)
    bottom = (u+d+w,     v,   w, d)
    front  = (u+d,       v+d, w, h)
    right  = (u,         v+d, d, h)
    back   = (u+d+w,     v+d, w, h)
    left   = (u+d+w+d,   v+d, d, h)
总宽 2w+2d、总高 d+h —— 与 MaidModelSpec.Part.uvWidth/uvHeight 完全一致。
脚本直接解析 Java 源码的 part(...) 行，保证贴图与模型 UV 单一数据源。

输出 4 套配色（对应 26.1 的模型包切换语义）：
  maid_default / maid_reimu / maid_marisa / maid_sakuya
素材为程序生成，不触碰上游 CC BY-NC-SA 资源。
"""
import re
from pathlib import Path
from PIL import Image, ImageDraw

# 基于脚本自身位置定位仓库根，避免硬编码旧目录 /workspace/tlm-maid
# （CHANGELOG 已记录：多个脚本因硬编码旧目录产生假警报）
ROOT = Path(__file__).resolve().parent.parent
SPEC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/model/MaidModelSpec.java"
OUT_DIR = ROOT / "src/main/resources/assets/touhou_little_maid/textures/entity"

PART_RE = re.compile(
    r'part\("(\w+)",\s*new float\[\]\{([^}]*)\},\s*(\d+),\s*(\d+),\s*(\d+),\s*'
    r'new float\[\]\{([^}]*)\},\s*(\d+),\s*(\d+),\s*"(#[0-9A-Fa-f]{6})"\)',
    re.S,
)

# 配色变体：原色 -> 新色
PALETTES = {
    "default": {},
    "reimu": {
        "#F2C9A0": "#F6D2AE", "#3B2A33": "#2C1A20", "#C8324B": "#D42A3C",
        "#2A2430": "#F0EDE6", "#F5F2EC": "#C8324B", "#1B1720": "#3A2A30",
        "#211C28": "#D8CFC6",
    },
    "marisa": {
        "#F2C9A0": "#F6D2AE", "#3B2A33": "#E8C84A", "#C8324B": "#2A2430",
        "#2A2430": "#2A2430", "#F5F2EC": "#F5F2EC", "#1B1720": "#1B1720",
        "#211C28": "#211C28",
    },
    "sakuya": {
        "#F2C9A0": "#F0D6C4", "#3B2A33": "#D8DCE6", "#C8324B": "#6E86B8",
        "#2A2430": "#3A4A66", "#F5F2EC": "#EDEFF4", "#1B1720": "#26304A",
        "#211C28": "#2E3C58",
    },
}


def hexrgb(h: str):
    return tuple(int(h[i:i + 2], 16) for i in (1, 3, 5))


def shade(color, factor: float):
    return tuple(max(0, min(255, int(c * factor))) for c in color)


def parse_parts():
    src = SPEC.read_text(encoding="utf-8")
    parts = []
    for m in PART_RE.finditer(src):
        name, _box, w, h, d, _pivot, u, v, color = m.groups()
        parts.append(dict(name=name, w=int(w), h=int(h), d=int(d),
                          u=int(u), v=int(v), color=color))
    return parts


def draw_face(draw, x, y, w, h, color, factor):
    c = shade(color, factor)
    draw.rectangle([x, y, x + w - 1, y + h - 1], fill=c + (255,))


def build(variant: str, parts):
    palette = PALETTES[variant]
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    for p in parts:
        u, v, w, h, d = p["u"], p["v"], p["w"], p["h"], p["d"]
        base = hexrgb(palette.get(p["color"], p["color"]))
        # 六个面：顶亮、底暗、左右中、正面主色、背面略暗
        draw_face(draw, u + d, v, w, d, base, 1.12)              # top
        draw_face(draw, u + d + w, v, w, d, base, 0.72)          # bottom
        draw_face(draw, u, v + d, d, h, base, 0.86)               # right
        draw_face(draw, u + d, v + d, w, h, base, 1.00)           # front
        draw_face(draw, u + d + w, v + d, w, h, base, 0.90)       # back
        draw_face(draw, u + d + w + d, v + d, d, h, base, 0.80)   # left

        fx, fy = u + d, v + d  # front face 左上角
        name = p["name"]
        if name == "head":
            # 眼睛 + 高光 + 腮红（都在 front face 上）
            eye_y = fy + int(h * 0.46)
            for ex in (fx + int(w * 0.28), fx + int(w * 0.68)):
                draw.rectangle([ex, eye_y, ex + 1, eye_y + 1], fill=(40, 30, 36, 255))
                draw.point((ex, eye_y), fill=(255, 255, 255, 255))
            blush_y = fy + int(h * 0.62)
            for bx in (fx + int(w * 0.18), fx + int(w * 0.74)):
                draw.rectangle([bx, blush_y, bx + 1, blush_y], fill=(232, 150, 158, 255))
        elif name == "apron":
            # 围裙口袋横线 + 两条肩带
            draw.line([fx + 1, fy + h - 2, fx + w - 2, fy + h - 2],
                      fill=shade(base, 0.78) + (255,), width=1)
            draw.line([fx + 1, fy, fx + 1, fy + 2], fill=shade(base, 1.12) + (255,))
            draw.line([fx + w - 2, fy, fx + w - 2, fy + 2], fill=shade(base, 1.12) + (255,))
        elif name == "skirt":
            # 裙褶竖线
            for k in range(1, 4):
                gx = fx + int(w * k / 4)
                draw.line([gx, fy + 1, gx, fy + h - 2],
                          fill=shade(base, 0.82) + (255,), width=1)
        elif name == "bow":
            draw.point((fx + w // 2, fy + h // 2), fill=(255, 236, 238, 255))
        elif name in ("twinTailL", "twinTailR"):
            # 发梢略亮
            draw.line([fx, fy + h - 1, fx + w - 1, fy + h - 1],
                      fill=shade(base, 1.18) + (255,))
    return img


def main():
    parts = parse_parts()
    print(f"解析 {SPEC.name}: {len(parts)} 个部件")
    for p in parts:
        print(f"  {p['name']:10s} uv=({p['u']:2d},{p['v']:2d}) "
              f"{2*p['w']+2*p['d']:2d}x{p['h']+p['d']:2d} {p['color']}")
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    for variant in PALETTES:
        out = OUT_DIR / f"maid_{variant}.png"
        build(variant, parts).save(out)
        print(f"  写出 {out.name} {out.stat().st_size} bytes")


if __name__ == "__main__":
    main()
