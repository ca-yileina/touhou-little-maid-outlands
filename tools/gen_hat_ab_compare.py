#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把贴脸帽顶 A/B 两张截图拼成一张对比图，并标注状态。"""
from PIL import Image, ImageDraw, ImageFont
import os

BASE = "/workspace/hat-ab"
OUT = "/workspace/hat-ab-compare.png"

paths = {
    "broken": f"{BASE}/broken/fixed.png",
    "fixed": f"{BASE}/fixed/fixed.png",
}
imgs = {}
for k, p in paths.items():
    if not os.path.exists(p):
        raise SystemExit(f"缺少截图: {p}")
    imgs[k] = Image.open(p).convert("RGB")

# 统一尺寸
w, h = imgs["fixed"].size
imgs["broken"] = imgs["broken"].resize((w, h))

def font(sz):
    for fp in ["/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
               "/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc"]:
        if os.path.exists(fp):
            return ImageFont.truetype(fp, sz)
    return ImageFont.load_default()

f_title = font(30)
f_sub = font(20)

bar = 56
canvas = Image.new("RGB", (w * 2, h + bar), (24, 24, 24))
d = ImageDraw.Draw(canvas)
labels = [
    ("broken", "A | THIN_CULL=1  (build229 破碎态)", (220, 90, 90)),
    ("fixed",  "B | build230 修复态  (薄片双面)", (120, 220, 120)),
]
for i, (key, text, color) in enumerate(labels):
    canvas.paste(imgs[key], (i * w, bar))
    d.text((i * w + 16, 12), text, fill=color, font=f_title)

canvas.save(OUT)
print(f"已生成: {OUT}  ({canvas.size})")
