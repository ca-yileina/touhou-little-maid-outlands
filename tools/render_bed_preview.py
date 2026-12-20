#!/usr/bin/env python3
"""离线渲染 maid_bed 的 quad 模型（俯视 / 侧视），不启动游戏。

用法：
    python3 tools/render_bed_preview.py <quads.json> <texture.png> <out.png> [--view top|front|side] [--scale 24]
"""
import json
import math
import sys

from PIL import Image


def main():
    a = sys.argv[1:]
    if len(a) < 3:
        raise SystemExit(__doc__)
    jp, tp, op = a[0], a[1], a[2]
    view = "top"
    scale = 24.0
    for i, x in enumerate(a[3:]):
        if x == "--view":
            view = a[4 + i]
        elif x == "--scale":
            scale = float(a[4 + i])

    d = json.load(open(jp, encoding="utf-8"))
    quads = d["quads"]
    tex = Image.open(tp).convert("RGBA")
    tw, th = tex.size
    tpx = tex.load()

    # 投影：返回 (u_px, v_px, depth)，depth 越大越远
    def proj(p):
        x, y, z = p
        if view == "top":
            return x, z, -y      # 俯视：屏幕 x=X, 屏幕 y=-Z, 深度=-Y（y 大更靠近相机）
        if view == "front":
            return x, -y, z      # 正面 -z
        return z, -y, -x         # 侧视 +x

    prims = []
    for q in quads:
        vs = [proj(p) for p in q["v"]]
        depths = [v[2] for v in vs]
        # 背面剔除：法线朝相机
        v = q["v"]
        ax = [v[1][i] - v[0][i] for i in range(3)]
        bx = [v[2][i] - v[0][i] for i in range(3)]
        n = [ax[1] * bx[2] - ax[2] * bx[1],
             ax[2] * bx[0] - ax[0] * bx[2],
             ax[0] * bx[1] - ax[1] * bx[0]]
        L = math.sqrt(sum(c * c for c in n)) or 1.0
        n = [c / L for c in n]
        facing = {"top": n[1] > 0.01, "front": n[2] < -0.01, "side": n[0] > 0.01}[view]
        if not facing:
            continue
        prims.append((sum(depths) / 4.0, vs, q["uv"], q["l"]))

    prims.sort(key=lambda t: -t[0])   # 远的先画

    xs = [p[0] for _, vs, _, _ in prims for p in vs]
    ys = [p[1] for _, vs, _, _ in prims for p in vs]
    minx, maxx, miny, maxy = min(xs), max(xs), min(ys), max(ys)
    W = max(1, int((maxx - minx) * scale) + 8)
    H = max(1, int((maxy - miny) * scale) + 8)
    img = Image.new("RGBA", (W, H), (26, 28, 34, 255))
    px = img.load()

    def tp_px(p):
        return (p[0] - minx) * scale + 4, (p[1] - miny) * scale + 4

    for _, vs, uvs, l in prims:
        pts = [tp_px(p) for p in vs]
        # 两个三角形
        for idx in ((0, 1, 2), (0, 2, 3)):
            A, B, C = [pts[i] for i in idx]
            TA, TB, TC = [uvs[i] for i in idx]
            minpx = int(min(A[0], B[0], C[0])); maxpx = int(max(A[0], B[0], C[0])) + 1
            minpy = int(min(A[1], B[1], C[1])); maxpy = int(max(A[1], B[1], C[1])) + 1
            den = (B[1] - C[1]) * (A[0] - C[0]) + (C[0] - B[0]) * (A[1] - C[1])
            if abs(den) < 1e-9:
                continue
            for py in range(max(0, minpy), min(H, maxpy)):
                for pxx in range(max(0, minpx), min(W, maxpx)):
                    x, y = pxx + 0.5, py + 0.5
                    w0 = ((B[1] - C[1]) * (x - C[0]) + (C[0] - B[0]) * (y - C[1])) / den
                    w1 = ((C[1] - A[1]) * (x - C[0]) + (A[0] - C[0]) * (y - C[1])) / den
                    w2 = 1 - w0 - w1
                    if w0 < -0.002 or w1 < -0.002 or w2 < -0.002:
                        continue
                    u = w0 * TA[0] + w1 * TB[0] + w2 * TC[0]
                    vv = w0 * TA[1] + w1 * TB[1] + w2 * TC[1]
                    ix = min(tw - 1, max(0, int(u * tw)))
                    iy = min(th - 1, max(0, int(vv * th)))
                    r, g, b_, al = tpx[ix, iy]
                    if al < 40:
                        continue
                    px[pxx, py] = (int(r * l), int(g * l), int(b_ * l), 255)

    img.convert("RGB").save(op)
    print(f"{op}  {W}x{H}  view={view}  quads={len(prims)}")


if __name__ == "__main__":
    main()
