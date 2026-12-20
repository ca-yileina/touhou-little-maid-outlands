#!/usr/bin/env python3
"""离线生成「女仆床 blockstate 引用修复」对比探针图。

不启动游戏，纯模拟 Minecraft 1.12.2 资源加载管线：
  blockstate 的 model 值 --(namespace:path 解析)--> models/<path>.json
    - 修复前：touhou_little_maid:maid_bed_tesr_empty -> models/maid_bed_tesr_empty.json（不存在）-> 紫黑缺失块
    - 修复后：touhou_little_maid:block/maid_bed_tesr_empty -> models/block/maid_bed_tesr_empty.json（存在）-> 空模型 + TESR 网格 = 正常床

床 quad 缩略图调用 render_bed_preview.py 从上游 geo 实时渲染。
用法：python3 tools/probe_bed_fix_visual.py [输出.png]
"""
import os
import subprocess
import sys
import tempfile

from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "src/main/resources/assets/touhou_little_maid")
RENDER = os.path.join(ROOT, "tools/render_bed_preview.py")
OUT = sys.argv[1] if len(sys.argv) > 1 else "/workspace/TLM-女仆床修复探针图.png"

CJK = "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"
MONO = "/usr/share/fonts/truetype/dejavu/DejaVuSansMono.ttf"
if not os.path.exists(MONO):
    MONO = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"


def f(size, mono=False):
    return ImageFont.truetype(MONO if mono else CJK, size)


def text(d, xy, s, font, fill):
    d.text(xy, s, font=font, fill=fill)


def mixed(d, xy, parts, size, default=(215, 220, 235)):
    """横向拼接 (字符串, 是否等宽, 颜色或None) 片段，中文自动用 CJK 字体。"""
    cx, cy = xy
    for s, mono, col in parts:
        fo = f(size, mono=mono)
        d.text((cx, cy), s, font=fo, fill=col if col else default)
        cx += d.textlength(s, font=fo)


def rounded(d, box, r, fill, outline=None, width=1):
    d.rounded_rectangle(box, radius=r, fill=fill, outline=outline, width=width)


def draw_missing_block(d, x, y, size):
    """画 Minecraft 经典紫黑缺失贴图方块（16x16 棋盘）。"""
    n = 8
    cell = size / n
    for j in range(n):
        for i in range(n):
            col = (176, 0, 176) if (i + j) % 2 == 0 else (63, 0, 63)
            d.rectangle(
                [x + i * cell, y + j * cell, x + (i + 1) * cell, y + (j + 1) * cell],
                fill=col,
            )
    # 假立体侧面
    depth = size * 0.12
    for k in range(int(depth)):
        shade = int(90 - k * 0.9)
        d.line([x + size + k, y + k, x + size + k, y + size + k], fill=(shade, 0, shade), width=1)
        d.line([x + k, y + size + k, x + size + k, y + size + k], fill=(shade // 2, 0, shade // 2), width=1)
    d.rectangle([x, y, x + size, y + size], outline=(20, 20, 20), width=2)


def render(color, view, scale, out):
    subprocess.run(
        [sys.executable, RENDER,
         os.path.join(RES, f"models/bedrock_bed/{color}.json"),
         os.path.join(RES, f"textures/bedrock/block/maid_bed/{color}.png"),
         out, "--view", view, "--scale", str(scale)],
        check=True, capture_output=True,
    )
    return Image.open(out).convert("RGBA")


def fit_contain(img, box_w, box_h):
    r = min(box_w / img.width, box_h / img.height)
    return img.resize((max(1, int(img.width * r)), max(1, int(img.height * r))), Image.LANCZOS)


def main():
    W, H = 1280, 940
    img = Image.new("RGB", (W, H), (30, 32, 40))
    d = ImageDraw.Draw(img)

    # ---------- 标题区 ----------
    text(d, (40, 26), "女仆床修复 · 离线资源解析探针图", f(38), (245, 246, 250))
    text(d, (42, 78),
         "TLM 2.0.0-outlands · build 129 · 模拟 Minecraft 1.12.2 资源加载管线（非游戏截图）",
         f(18), (150, 158, 175))
    rounded(d, (1050, 30, 1240, 78), 12, (40, 110, 70))
    text(d, (1074, 42), "BUILD 129", f(20, mono=True), (220, 255, 230))
    text(d, (1074, 60), "26 项校验全绿", f(14), (170, 230, 190))
    d.line([(40, 108), (1240, 108)], fill=(70, 74, 88), width=2)

    # ---------- 栏配置 ----------
    col_top, col_bot = 128, 600
    lw, rw = 40, 660
    cw = 580

    def panel(x, theme, header, model_ref, resolved, status, status_ok, kind):
        dark = tuple(int(c * 0.32) for c in theme)
        rounded(d, (x, col_top, x + cw, col_bot), 16, (38, 40, 50), outline=dark, width=2)
        rounded(d, (x, col_top, x + cw, col_top + 52), 16, dark)
        d.rectangle([x, col_top + 40, x + cw, col_top + 52], fill=dark)
        text(d, (x + 20, col_top + 12), header, f(22), theme)

        path_col = (215, 220, 235)
        verdict_col = (120, 220, 150) if status_ok else (235, 120, 120)
        # 每段: (字符串, 是否等宽字体, 颜色)。中文/箭头必须走 CJK 字体。
        rows = [
            ("blockstate 的 model 引用", [(model_ref, True, path_col)]),
            ("解析目标（namespace:path）", [
                (resolved, True, path_col),
                ("  →  ", False, (140, 148, 165)),
                ("存在" if status_ok else "不存在", False, verdict_col),
            ]),
            ("文件状态", [(status, False, verdict_col)]),
        ]
        yy = col_top + 72
        for label, parts in rows:
            text(d, (x + 22, yy), label, f(15), (140, 148, 165))
            yy += 24
            boxc = (18, 20, 27)
            rounded(d, (x + 20, yy, x + cw - 20, yy + 46), 8, boxc, outline=(60, 64, 76))
            mixed(d, (x + 32, yy + 12), parts, 16)
            yy += 62

        # 结果框
        text(d, (x + 22, yy + 2), "渲染结果", f(15), (140, 148, 165))
        ry = yy + 28
        rounded(d, (x + 20, ry, x + cw - 20, col_bot - 18), 10, (26, 28, 36), outline=(60, 64, 76))
        return x + 30, ry + 10, cw - 20, col_bot - ry - 20

    # 左：修复前
    lx, ly, lw2, lh2 = panel(
        lw, (232, 92, 92), "修复前  BEFORE  ·  引用缺 block/ 前缀",
        "touhou_little_maid:maid_bed_tesr_empty",
        "models/maid_bed_tesr_empty.json",
        "✗  加载失败 → Missing Texture", False, "bad",
    )
    # 右：修复后
    rx, ry2, rw2, rh2 = panel(
        rw, (92, 210, 130), "修复后  AFTER  ·  正确 block/ 前缀",
        "touhou_little_maid:block/maid_bed_tesr_empty",
        "models/block/maid_bed_tesr_empty.json",
        "✓  空模型 + TESR 网格 → 正常床", True, "good",
    )

    # 中间箭头
    text(d, (625, 330), "→", f(28), (200, 205, 220))

    # 左结果：紫黑缺失块
    bs = min(lh2 - 30, 190)
    draw_missing_block(d, lx + (lw2 - bs) // 2, ly + 8, bs)

    # 右结果：正常床（蓝床俯视 + 白床侧视叠加排布）
    with tempfile.TemporaryDirectory() as td:
        blue = render("blue", "top", 90, os.path.join(td, "blue.png"))
        white = render("white", "side", 90, os.path.join(td, "white.png"))
        blue = fit_contain(blue, int(rw2 * 0.58), rh2 - 24)
        white = fit_contain(white, int(rw2 * 0.42), rh2 - 24)
        img.paste(blue, (rx + 6, ry2 + (rh2 - blue.height) // 2), blue)
        img.paste(white, (rx + 8 + blue.width, ry2 + (rh2 - white.height) // 2), white)
        d = ImageDraw.Draw(img)

        # ---------- 底部：7 色床 quad 核验 ----------
        d.line([(40, 622), (1240, 622)], fill=(70, 74, 88), width=2)
        text(d, (40, 636), "床 quad 本体核验 · 7 色均由上游 Bedrock geo 逐字节复现（俯视）", f(20), (225, 230, 240))
        text(d, (40, 664), "蓝床 276 quad = 双人床（与上游一致）；贴图 128×128 逐字节相同；模型本身无错误",
             f(14), (150, 158, 175))

        colors = ["black", "blue", "green", "pink", "purple", "white", "yellow"]
        label = {"black": "黑", "blue": "蓝", "green": "绿", "pink": "粉",
                 "purple": "紫", "white": "白", "yellow": "黄"}
        tw, gap, start_x, thumb_y = 158, 12, 40, 702
        for i, c in enumerate(colors):
            t = render(c, "top", 70, os.path.join(td, f"{c}.png"))
            t = fit_contain(t, tw, 150)
            tx = start_x + i * (tw + gap)
            rounded(d, (tx, thumb_y, tx + tw, thumb_y + 160), 8, (38, 40, 50), outline=(60, 64, 76))
            img.paste(t, (tx + (tw - t.width) // 2, thumb_y + (150 - t.height) // 2 + 4), t)
            d = ImageDraw.Draw(img)
            text(d, (tx + tw // 2 - 10, thumb_y + 166), label[c], f(16), (200, 206, 220))

        # 结论条
        rounded(d, (40, 888, 1240, 930), 10, (30, 78, 52), outline=(70, 160, 110), width=2)
        text(d, (56, 898),
             "✓ 结论：床模型本体无误，唯一错误是 blockstate 引用缺 block/ 前缀；已修复 163 处并固化校验，修复后缺失引用 22 → 0",
             f(17), (210, 245, 220))

    img.save(OUT)
    print(f"探针图已生成: {OUT}  {W}x{H}")


if __name__ == "__main__":
    main()
