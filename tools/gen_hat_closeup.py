#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""从贴脸截图裁出帽顶花环并放大，生成清晰证据图。"""
from PIL import Image, ImageDraw, ImageFont
import os

SRC = "/workspace/hat-ab/fixed/fixed.png"
OUT = "/workspace/hat-ab/hat-closeup.png"

im = Image.open(SRC).convert("RGB")
print("源尺寸:", im.size)

# 花环位于画面中下部黑帽顶部。按 1280x720 比例裁剪 (按比例缩放)。
W, H = im.size
# 裁剪框（1280x720 基准）
bx0, by0, bx1, by1 = 430, 405, 620, 545
sx, sy = W / 1280.0, H / 720.0
box = (int(bx0 * sx), int(by0 * sy), int(bx1 * sx), int(by1 * sy))
crop = im.crop(box)

scale = 3
crop = crop.resize((crop.width * scale, crop.height * scale), Image.Resampling.LANCZOS)

bar = 44
canvas = Image.new("RGB", (crop.width, crop.height + bar), (20, 20, 20))
canvas.paste(crop, (0, bar))
d = ImageDraw.Draw(canvas)
fp = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
font = ImageFont.truetype(fp, 22) if os.path.exists(fp) else ImageFont.load_default()
d.text((10, 10), "build230 native - hat ring close-up (fixed camera)", fill=(150, 230, 150), font=font)

canvas.save(OUT)
print("已生成:", OUT, canvas.size)
