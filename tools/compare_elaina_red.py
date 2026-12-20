#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""量化对比：原生引擎截图 vs 上游参考图的「裙摆区酒红色占比」。

用法：python3 tools/compare_elaina_red.py <our.png> <upstream.png> <out.png>
输出并排图 + 各自下半身区域的酒红像素统计。
"""
from __future__ import annotations
import sys
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw

def is_wine(rgb):
    r, g, b = rgb[0], rgb[1], rgb[2]
    # 酒红/深红：R 明显高于 G/B，且不是亮白
    return int(r) > int(g) + 20 and int(r) > int(b) + 15 and int(r) > 40

def is_white(rgb):
    r, g, b = rgb[0], rgb[1], rgb[2]
    return int(r) > 150 and int(g) > 150 and int(b) > 150 and abs(int(r)-int(g)) < 40 and abs(int(g)-int(b)) < 40

def analyze(img, label):
    a = np.asarray(img.convert("RGB"))
    h, w = a.shape[:2]
    # 下半身区域：图中间 25%~75% 宽、50%~90% 高（避开背景/文字）
    sub = a[int(h*0.45):int(h*0.92), int(w*0.28):int(w*0.72)]
    total = sub.shape[0]*sub.shape[1]
    red = sum(1 for y in range(sub.shape[0]) for x in range(sub.shape[1]) if is_wine(sub[y,x]))
    white = sum(1 for y in range(sub.shape[0]) for x in range(sub.shape[1]) if is_white(sub[y,x]))
    return label, total, red, white

def main():
    ours = Image.open(sys.argv[1]).convert("RGB")
    upstream = Image.open(sys.argv[2]).convert("RGB")
    out = Path(sys.argv[3])
    rows = [analyze(ours, "native"), analyze(upstream, "upstream")]
    for label, total, red, white in rows:
        print(f"{label:10s} 下半身区: 酒红 {red:6d}/{total} ({red/total*100:5.1f}%)  白 {white:6d} ({white/total*100:5.1f}%)")
    # 并排
    gap = 12
    W = ours.width + upstream.width + gap
    H = max(ours.height, upstream.height) + 30
    canvas = Image.new("RGB", (W, H), (20,20,20))
    canvas.paste(ours, (0,30))
    canvas.paste(upstream, (ours.width+gap,30))
    d = ImageDraw.Draw(canvas)
    d.text((6,8), "OURS (native engine)", fill=(255,255,255))
    d.text((ours.width+gap+6,8), "UPSTREAM reference", fill=(255,255,255))
    canvas.save(out)
    print(f"并排图 -> {out}")
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
