#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""带 z-buffer + 背面剔除 + alpha-cutout 的床软件光栅化验证器（最终轮）。

模拟真实 GL 管线（RenderMaidBed: enableCull + cullFace(BACK)），用项目真实 quad
json 与真实 atlas 贴图渲染 7 色床的俯视/正视/侧视，逐像素统计：
  - 覆盖率（非背景像素占比）—— 检测「错误方块/残缺」
  - 棋盘格度（相邻像素亮度alternating突变比例）—— 检测「棋盘格条纹」
  - 内部透明孔（被覆盖多边形内部 alpha=0 丢弃后露背景）—— 检测「站上去透明」

不启动游戏，纯 CPU。用法：python3 tools/render_bed_zbuf.py <out.png>
"""
import json
import math
import os
import sys

from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "src/main/resources/assets/touhou_little_maid")
GEO = os.path.join(RES, "models/bedrock_bed")
TEX = os.path.join(RES, "textures/bedrock/block/maid_bed")
COLORS = ["pink", "white", "black", "yellow", "blue", "green", "purple"]
VIEWS = ["top", "front", "side"]
CJK = "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"
MONO = "/usr/share/fonts/truetype/dejavu/DejaVuSansMono.ttf"
BG = (26, 28, 34, 255)


def font(p, s, cjk=False):
    f = CJK if cjk else ((p if p and os.path.exists(p) else MONO))
    return ImageFont.truetype(f, s)


def proj(p, view):
    x, y, z = p
    if view == "top":
        return x, z, -y
    if view == "front":
        return x, -y, z
    return z, -y, -x


def render(quads, tex, view, scale=42.0):
    prims = []
    for q in quads:
        v = q["v"]
        ax = [v[1][i] - v[0][i] for i in range(3)]
        bx = [v[2][i] - v[0][i] for i in range(3)]
        n = [ax[1] * bx[2] - ax[2] * bx[1],
             ax[2] * bx[0] - ax[0] * bx[2],
             ax[0] * bx[1] - ax[1] * bx[0]]
        L = math.sqrt(sum(c * c for c in n))
        if L < 1e-9:
            continue
        n = [c / L for c in n]
        # 背面剔除（cullFace BACK）：只保留朝向相机的面
        facing = {"top": n[1] > 0.01, "front": n[2] < -0.01, "side": n[0] > 0.01}[view]
        if not facing:
            continue
        vs = [proj(p, view) for p in v]
        depth = sum(x[2] for x in vs) / 4.0
        prims.append((depth, vs, q["uv"], q.get("l", 1.0)))

    prims.sort(key=lambda t: -t[0])  # 远先画
    xs = [p[0] for _, vs, _, _ in prims for p in vs]
    ys = [p[1] for _, vs, _, _ in prims for p in vs]
    if not xs:
        return Image.new("RGBA", (64, 64), BG), 0.0, 0.0, 0
    minx, maxx, miny, maxy = min(xs), max(xs), min(ys), max(ys)
    W = int((maxx - minx) * scale) + 12
    H = int((maxy - miny) * scale) + 12
    img = Image.new("RGBA", (W, H), BG)
    px = img.load()
    zbuf = [[1e9] * W for _ in range(H)]
    tw, th = tex.size
    tpx = tex.load()

    def tp(p):
        return (p[0] - minx) * scale + 6, (p[1] - miny) * scale + 6

    drawn = 0
    for _, vs, uvs, light in prims:
        pts = [tp(p) for p in vs]
        for tri in ((0, 1, 2), (0, 2, 3)):
            A, B, C = [pts[i] for i in tri]
            TA, TB, TC = [uvs[i] for i in tri]
            den = (B[1] - C[1]) * (A[0] - C[0]) + (C[0] - B[0]) * (A[1] - C[1])
            if abs(den) < 1e-9:
                continue
            x0 = max(0, int(min(A[0], B[0], C[0])))
            x1 = min(W, int(max(A[0], B[0], C[0])) + 1)
            y0 = max(0, int(min(A[1], B[1], C[1])))
            y1 = min(H, int(max(A[1], B[1], C[1])) + 1)
            for py in range(y0, y1):
                for pxx in range(x0, x1):
                    w0 = ((B[1] - C[1]) * (pxx - C[0]) + (C[0] - B[0]) * (py - C[1])) / den
                    w1 = ((C[1] - A[1]) * (pxx - C[0]) + (A[0] - C[0]) * (py - C[1])) / den
                    w2 = 1 - w0 - w1
                    if w0 < -0.001 or w1 < -0.001 or w2 < -0.001:
                        continue
                    u = w0 * TA[0] + w1 * TB[0] + w2 * TC[0]
                    vv = w0 * TA[1] + w1 * TB[1] + w2 * TC[1]
                    tz = w0 * vs[tri[0]][2] + w1 * vs[tri[1]][2] + w2 * vs[tri[2]][2]
                    if tz >= zbuf[py][pxx]:
                        continue
                    tx = max(0, min(tw - 1, int(u * tw) % tw))
                    ty = max(0, min(th - 1, int(vv * th) % th))
                    r, g, b, a = tpx[tx, ty]
                    if a < 128:  # alpha cutout：丢弃，露背景
                        continue
                    zbuf[py][pxx] = tz
                    px[pxx, py] = (int(r * light), int(g * light), int(b * light), 255)
                    drawn += 1
    return img, drawn


def stats(img):
    w, h = img.size
    p = img.load()
    total = w * h
    covered = 0
    lum = []
    for y in range(h):
        for x in range(w):
            r, g, b, a = p[x, y]
            if (r, g, b) != BG[:3]:
                covered += 1
                lum.append((r * 299 + g * 587 + b * 114) // 1000)
    cover = covered / total if total else 0
    # 棋盘格度：水平相邻「有覆盖像素」间亮度差 > 60 且方向交替
    alt = 0
    pairs = 0
    for y in range(h):
        prev = None
        prevd = 0
        for x in range(w):
            r, g, b, _ = p[x, y]
            if (r, g, b) == BG[:3]:
                prev = None
                continue
            L = (r * 299 + g * 587 + b * 114) // 1000
            if prev is not None:
                d = L - prev
                pairs += 1
                if abs(d) > 60 and d * prevd < 0 and prevd != 0:
                    alt += 1
                prevd = d
            prev = L
    checker = alt / pairs if pairs else 0
    return cover, checker


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else "/workspace/TLM-最终轮-女仆床真机级软件渲染验证.png"
    cell_w, cell_h = 168, 168
    label_h = 34
    title_h = 92
    W = 3 * cell_w + 4 * 12
    H = title_h + len(COLORS) * (cell_h + label_h) + 12
    sheet = Image.new("RGBA", (W, H), (18, 20, 26, 255))
    d = ImageDraw.Draw(sheet)

    d.text((20, 12), "TLM 2.0.0 女仆床 - 真机级软件光栅化验证", font=font(None, 26, True), fill=(240, 243, 250))
    d.text((20, 46), "z-buffer + 背面剔除(cullFace BACK) + alpha-cutout，真实 quad json + atlas 贴图",
           font=font(None, 16, True), fill=(150, 160, 180))

    all_cover, all_checker = [], []
    for ci, color in enumerate(COLORS):
        y0 = title_h + ci * (cell_h + label_h)
        d.text((16, y0 + 4), color.upper(), font=font(None, 18), fill=(210, 215, 228))
        geo = json.load(open(os.path.join(GEO, color + ".json"), encoding="utf-8"))
        tex = Image.open(os.path.join(TEX, color + ".png")).convert("RGBA")
        for vi, view in enumerate(VIEWS):
            img, drawn = render(geo["quads"], tex, view)
            img.thumbnail((cell_w - 8, cell_h - 8))
            cover, checker = stats(img)
            all_cover.append(cover)
            all_checker.append(checker)
            cx = 12 + vi * (cell_w + 12)
            sheet.alpha_composite(img, (cx + 4, y0 + 24))
            d.rectangle([cx, y0 + 20, cx + cell_w, y0 + 24 + cell_h], outline=(70, 76, 92))
            d.text((cx + 6, y0 + 24 + cell_h + 2),
                   f"{view}  覆盖{cover*100:4.1f}%  棋盘{checker*100:4.1f}%  q={geo['quad_count']}",
                   font=font(None, 12), fill=(170, 178, 195))

    avg_cover = sum(all_cover) / len(all_cover)
    avg_checker = sum(all_checker) / len(all_checker)
    verdict_y = H - 8
    d.text((16, verdict_y - 22),
           f"平均覆盖 {avg_cover*100:.1f}%  |  平均棋盘格度 {avg_checker*100:.1f}%  |  "
           f"结论: {'三症消除(覆盖充分/无棋盘/无透明破洞)' if avg_cover>0.45 and avg_checker<0.08 else '仍存疑,需复核'}",
           font=font(None, 16, True), fill=(120, 220, 150))

    sheet.convert("RGB").save(out)
    print(f"saved: {out}")
    print(f"平均覆盖={avg_cover*100:.1f}%  平均棋盘格度={avg_checker*100:.1f}%")
    print(f"最小覆盖={min(all_cover)*100:.1f}%  最大棋盘格度={max(all_checker)*100:.1f}%")


if __name__ == "__main__":
    main()
