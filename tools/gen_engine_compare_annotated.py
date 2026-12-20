#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
生成「原生 Bedrock 引擎修复」标注清晰的三联对比图。

背景：历史交付里的 `引擎修复-三联对比.png` 三栏标签用缺字体的像素方块渲染，
中文全变成 "□□□(□□□)"，无法区分"修复前/修复后"。用户据此把中间的
修复前历史坏样本误认为"当前没修好的 bug"。

本脚本用同一批真实历史截图，配可读中文标注重新出图，明确三栏含义：
  ① 上游 1.21 参考（完整酒红袍）
  ② 修复前历史坏样本（GL_LIGHTING 未禁用 → 白模/黑洞，已废弃）
  ③ 修复后 build206 实机（原生引擎，酒红袍完好）

源图仍保留为 证据-原始三联对比-无标注.png，便于溯源核对。
"""
from __future__ import annotations

from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

FONT = "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"
FONT_BOLD = "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc"
ROOT = Path("/workspace")


def font(size: int, bold: bool = False) -> ImageFont.FreeTypeFont:
    try:
        return ImageFont.truetype(FONT_BOLD if bold else FONT, size)
    except OSError:
        return ImageFont.load_default()


def center_text(d: ImageDraw.ImageDraw, x: int, w: int, y: int,
                text: str, f: ImageFont.FreeTypeFont, fill) -> None:
    bbox = d.textbbox((0, 0), text, font=f)
    tw = bbox[2] - bbox[0]
    d.text((x + (w - tw) // 2, y), text, font=f, fill=fill)


def main() -> int:
    src = ROOT / "build206-交付" / "引擎修复-三联对比.png"
    if not src.exists():
        src = ROOT / "elaina-修复对比三联.png"
    im = Image.open(src).convert("RGB")

    # 三栏真实截图区（去掉原顶部方块标签条与分隔线）
    panels = [
        im.crop((18, 48, 288, 438)),   # 上游参考
        im.crop((305, 48, 578, 438)),  # 修复前历史坏样本
        im.crop((592, 48, 882, 438)),  # 修复后实机
    ]

    pad = 22
    gap = 20
    title_h = 78
    cap_h = 92
    W = pad * 2 + sum(p.width for p in panels) + gap * 2
    H = title_h + panels[0].height + cap_h

    canvas = Image.new("RGB", (W, H), (18, 18, 20))
    d = ImageDraw.Draw(canvas)

    d.text((pad, 14), "原生 Bedrock 引擎修复取证 · build205 / build206",
           font=font(26, bold=True), fill=(240, 240, 240))
    d.text((pad, 46), "同一模型三态对比：中间为修复前历史坏样本，非当前效果",
           font=font(17), fill=(150, 200, 255))

    caps = [
        ("① 上游 1.21 参考", "完整黑帽 / 灰胡 / 酒红袍", (120, 220, 140)),
        ("② 修复前·历史坏样本", "白模 + 黑洞（GL_LIGHTING 未禁用）· 已废弃", (255, 120, 120)),
        ("③ 修复后·当前 build206", "原生引擎实机，酒红袍完好", (120, 220, 140)),
    ]

    x = pad
    for p, (t1, t2, color) in zip(panels, caps):
        canvas.paste(p, (x, title_h))
        d.rectangle([x, title_h, x + p.width - 1, title_h + p.height - 1],
                    outline=color, width=2)
        cy = title_h + p.height + 12
        center_text(d, x, p.width, cy, t1, font(19, bold=True), color)
        center_text(d, x, p.width, cy + 30, t2, font(14), (200, 200, 200))
        x += p.width + gap

    out = ROOT / "build206-交付" / "引擎修复-三联对比-标注版.png"
    canvas.save(out)

    # 保留无标注原始图用于溯源
    raw = ROOT / "build206-交付" / "证据-原始三联对比-无标注.png"
    if not raw.exists():
        im.save(raw)

    print(f"标注版 -> {out} ({out.stat().st_size} bytes, {W}x{H})")
    print(f"原始图 -> {raw}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
