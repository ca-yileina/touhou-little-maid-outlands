#!/usr/bin/env python3
"""离线光栅化 Bedrock geo 模型 —— 不启动游戏，几秒出图，用于核对 UV / 可见性。

用法：
    python3 tools/render_geo_preview.py <geo.json> <texture.png> <out.png> [选项]

选项：
    --hide blink,blink2     隐藏指定骨骼（模拟 BedrockPose 的显隐）
    --yaw 0                 绕 Y 轴旋转的观察角度（度），0 = 正面
    --scale 16              每模型单位对应像素数
    --size 128              贴图尺寸（geo 未写 texturewidth 时用）
    --raw-rot               JSON 空间直译 = 上游效果；
                            默认复现 SauriaLib 镜像语义 = 游戏里实际效果
    --pose 骨:轴:角度,...    覆盖骨骼绝对角度（JSON 空间），
                            如 --pose left_arm:z:-37,head:x:-8

坐标系：模型 y 向上、脚底 y=0、正面朝 -z，与 Bedrock 一致。

两种旋转模式的差别：SauriaLib 把 pivot 与 cube 顶点都做了 X 镜像，rotation
值却原样保留，导致 Y/Z 旋转在游戏里与 JSON 空间相反（X 相同）。默认模式
画出「游戏里就是这样」，--raw-rot 画出「上游应该是什么样」。详见 json_rot。
"""
import json
import math
import sys

from PIL import Image

FACES = ("north", "south", "east", "west", "up", "down")


def load_geo(path):
    data = json.load(open(path, encoding="utf-8"))
    if "minecraft:geometry" in data:
        geo = data["minecraft:geometry"][0]
        tw = geo.get("description", {}).get("texture_width", 128)
        th = geo.get("description", {}).get("texture_height", 128)
        bones = geo["bones"]
    elif "geometry.model" in data:
        geo = data["geometry.model"]
        tw = geo.get("texturewidth", 128)
        th = geo.get("textureheight", 128)
        bones = geo["bones"]
    else:
        raise SystemExit("未知 geo 格式")
    return bones, tw, th


def rot_matrix(rx, ry, rz):
    """Bedrock 欧拉角（度），顺序 Z -> Y -> X。"""
    rx, ry, rz = math.radians(rx), math.radians(ry), math.radians(rz)
    cx, sx = math.cos(rx), math.sin(rx)
    cy, sy = math.cos(ry), math.sin(ry)
    cz, sz = math.cos(rz), math.sin(rz)
    # SauriaLib MatrixStack 依次右乘 Rz -> Ry -> Rx，即 M = Rz*Ry*Rx
    # （对向量而言先绕 X、再绕 Y、最后绕 Z）
    Rx = [[1, 0, 0], [0, cx, -sx], [0, sx, cx]]
    Ry = [[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]]
    Rz = [[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]]
    return [[sum(Rz[i][k] * Ry[k][j] for k in range(3)) for j in range(3)] for i in range(3)] and \
           [[sum(sum(Rz[i][k] * Ry[k][m] for k in range(3)) * Rx[m][j] for m in range(3)) for j in range(3)] for i in range(3)]


# False（默认）= 复现 SauriaLib 的镜像语义，即「游戏里实际会画成什么样」；
# True          = JSON 空间直译，即「上游 simplebedrockmodel 会画成什么样」。
#
# 为什么需要两种：SauriaLib 把 pivot 与 cube 顶点都做了 X 镜像，但 rotation
# 值原样保留。镜像 M = diag(-1,1,1) 的共轭是 M·Rx(a)·M = Rx(a)、
# M·Ry(a)·M = Ry(-a)、M·Rz(a)·M = Rz(-a) —— 所以同一组角度，两边画出来
# Y/Z 方向相反。默认模式用来核对「游戏里就是这么错位的」；--raw-rot 用来
# 核对「上游正确姿态长什么样」。
RAW_ROT = False


def json_rot(rot):
    """JSON 里的 (rx, ry, rz) 度 → 旋转矩阵（模式见 RAW_ROT）。"""
    if RAW_ROT:
        return rot_matrix(rot[0], rot[1], rot[2])
    return rot_matrix(rot[0], -rot[1], -rot[2])


def mat_mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]


def apply(m, v):
    return [
        m[0][0] * v[0] + m[0][1] * v[1] + m[0][2] * v[2],
        m[1][0] * v[0] + m[1][1] * v[1] + m[1][2] * v[2],
        m[2][0] * v[0] + m[2][1] * v[1] + m[2][2] * v[2],
    ]


def uv_face(cube, face, tw, th):
    """返回 (u, v, w, h) 像素矩形。per-face 优先，退化到 box uv 展开。"""
    uv = cube.get("uv")
    if isinstance(uv, dict) and face in uv:
        f = uv[face]
        u, v = f["uv"]
        w, h = f["uv_size"]
        return u, v, w, h
    if isinstance(uv, list):
        u, v = uv
        sx, sy, sz = [int(math.floor(x)) for x in cube["size"]]
        if face == "up":
            return u + sz, v, sx, sz
        if face == "down":
            return u + sz + sx, v, sx, sz
        if face == "north":
            return u + sz, v + sz, sx, sy
        if face == "south":
            return u + sz + sx + sz, v + sz, sx, sy
        if face == "west":
            return u, v + sz, sz, sy
        return u + sz + sx, v + sz, sz, sy
    return None


def face_quad(cube, inherit_inflate=0.0):
    """每个面 4 个角 (x,y,z) 与对应 (s,t)，s/t ∈ [0,1] 左上原点。

    cube 级 pivot/rotation/inflate 在这里结算 —— 上游
    simplebedrockmodel 的 BedrockCubePerFace 会应用它们，SauriaLib 的
    GeoCube/moveToPivot/rotate 同样支持（GeoCube.pivot 的 x 在构建期被取负，
    与 origin.x 的取负一致，所以这里在 JSON 空间里按原符号算等价）。
    """
    x0, y0, z0 = cube["origin"]
    dx, dy, dz = cube["size"]
    inf = cube.get("inflate", inherit_inflate) or 0.0
    if inf:
        x0, y0, z0 = x0 - inf, y0 - inf, z0 - inf
        dx, dy, dz = dx + 2 * inf, dy + 2 * inf, dz + 2 * inf
    x1, y1, z1 = x0 + dx, y0 + dy, z0 + dz

    corners = {
        "north": [(x0, y1, z0), (x1, y1, z0), (x1, y0, z0), (x0, y0, z0)],
        "south": [(x1, y1, z1), (x0, y1, z1), (x0, y0, z1), (x1, y0, z1)],
        "east": [(x1, y1, z1), (x1, y1, z0), (x1, y0, z0), (x1, y0, z1)],
        "west": [(x0, y1, z0), (x0, y1, z1), (x0, y0, z1), (x0, y0, z0)],
        "up": [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)],
        "down": [(x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)],
    }
    rot = cube.get("rotation")
    pivot = cube.get("pivot")
    if rot and pivot and any(rot):
        m = json_rot(rot)
        px, py, pz = pivot

        def tf(p):
            d = apply(m, [p[0] - px, p[1] - py, p[2] - pz])
            return [d[0] + px, d[1] + py, d[2] + pz]
        corners = {k: [tf(p) for p in v] for k, v in corners.items()}

    normals = {"north": (0, 0, -1), "south": (0, 0, 1), "east": (1, 0, 0),
               "west": (-1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0)}
    if rot and any(rot):
        m = json_rot(rot)
        normals = {k: apply(m, list(v)) for k, v in normals.items()}

    return {k: (corners[k], [(0, 0), (1, 0), (1, 1), (0, 1)], normals[k]) for k in FACES}


def main():
    args = sys.argv[1:]
    if len(args) < 3:
        raise SystemExit(__doc__)
    geo_path, tex_path, out_path = args[0], args[1], args[2]
    global RAW_ROT
    hide = set()
    poses = {}
    marker = None
    segments = []
    yaw = 0.0
    scale = 16.0
    strip = False
    for i, a in enumerate(args[3:]):
        if a == "--hide":
            hide = set(args[4 + i].split(","))
        elif a == "--yaw":
            yaw = float(args[4 + i])
        elif a == "--scale":
            scale = float(args[4 + i])
        elif a == "--marker":
            marker = [float(v) for v in args[4 + i].split(",")]
        elif a == "--strip":
            strip = True
        elif a == "--raw-rot":
            RAW_ROT = True
        elif a == "--pose":
            for spec in args[4 + i].split(","):
                if not spec:
                    continue
                nm, ax, dg = spec.split(":")
                poses.setdefault(nm, {})[ax.lower()] = float(dg)
        elif a == "--seg":
            v = [float(t) for t in args[4 + i].split(",")]
            segments.append((v[0:3], v[3:6]))

    bones, tw, th = load_geo(geo_path)
    if strip:
        # 复现 v97 及之前的 GeoCompat.stripCubeTransforms：丢掉 cube 级
        # pivot/rotation/inflate 与骨骼级 inflate，用来对比"剥掉"和"保留"的差别。
        def strip_bones(bs):
            for b in bs:
                b.pop("inflate", None)
                for c in b.get("cubes", []) or []:
                    c.pop("pivot", None)
                    c.pop("rotation", None)
                    c.pop("inflate", None)
                strip_bones(b.get("children", []) or [])
        strip_bones(bones)

    tex = Image.open(tex_path).convert("RGBA")
    if tex.size != (tw, th):
        tex = tex.resize((tw, th), Image.NEAREST)
    tpx = tex.load()

    tris = []  # (4 顶点世界坐标, 4 组 uv, 法线, shade)

    def walk(bone, parent_rot, parent_pos, hidden):
        name = bone.get("name", "")
        hidden = hidden or name in hide
        pivot = bone.get("pivot", [0, 0, 0])
        rot = list(bone.get("rotation", [0, 0, 0]))
        ov = poses.get(name)
        if ov:
            # 覆盖为绝对角度（JSON 空间），只改指定轴
            for ai, ax in enumerate(("x", "y", "z")):
                if ax in ov:
                    rot[ai] = ov[ax]
        rb = json_rot(rot)
        # 本骨骼局部变换：v -> Rb*(v - pivot) + pivot
        # 再叠加父变换：world = R_parent * local + T_parent
        m = mat_mul(parent_rot, rb)
        off = [pivot[i] - sum(rb[i][k] * pivot[k] for k in range(3)) for i in range(3)]
        off = apply(parent_rot, off)
        pos = [off[i] + parent_pos[i] for i in range(3)]

        def xf(p):
            d = apply(m, p)
            return [d[0] + pos[0], d[1] + pos[1], d[2] + pos[2]]

        if not hidden:
            infl = bone.get("inflate", 0.0) or 0.0
            for cube in bone.get("cubes", []) or []:
                quads = face_quad(cube, infl)
                for face in FACES:
                    rect = uv_face(cube, face, tw, th)
                    if rect is None:
                        continue
                    u, v, w, h = rect
                    # uv_size 允许为负 —— 上游 Bedrock 用负值表达镜像（左右眼、
                    # 对称装饰件大量使用）。负号只影响 u/v 的线性方向，
                    # 不需要翻顶点，直接线性插值即可。
                    if w == 0 and h == 0:
                        # r16：与运行期 GECKO 路径同规则（MaidGeoBatch.isFillFace /
                        # GeoCompat.settleFlatFaces）。只有「uv 与 uv_size 都在原点」
                        # 才是缺面占位，不画；作者把 uv_size 写成 [0,0] 是「整面取 uv
                        # 所指像素的颜色」，照画并采样像素中心。
                        # 注意：BEDROCK 模型游戏里走原生引擎，零尺寸面照上游跳过，
                        # 本预览读的是原始 geo，不区分模型类型。
                        if u == 0 and v == 0:
                            continue
                        u, v = math.floor(u) + 0.5, math.floor(v) + 0.5
                    verts, sts, n = quads[face]
                    wv = [xf(p) for p in verts]
                    uvs = [(u + s * w, v + t * h) for s, t in sts]
                    shade = 0.55 + 0.45 * max(0.0, (n[0] * -0.35 + n[1] * 0.72 + n[2] * -0.6))
                    tris.append((wv, uvs, n, min(1.0, shade)))

        for ch in bone.get("children", []) or []:
            walk(ch, m, pos, hidden)

    root = [[1, 0, 0], [0, 1, 0], [0, 0, 1]]
    for b in bones:
        walk(b, root, [0.0, 0.0, 0.0], False)

    # 观察旋转（绕 Y）
    ry = rot_matrix(0, yaw, 0)
    view = []
    for wv, uvs, n, shade in tris:
        pw = [apply(ry, p) for p in wv]
        pn = apply(ry, list(n))
        view.append((pw, uvs, pn, shade))

    # 正交投影：屏幕 x = X, y = -Y, 深度 = Z（越大越远）
    xs = [p[0] for v, _, _, _ in view for p in v]
    ys = [p[1] for v, _, _, _ in view for p in v]
    if not xs:
        raise SystemExit("模型为空")
    for a_, b_ in segments:
        xs.extend([a_[0], b_[0]])
        ys.extend([a_[1], b_[1]])
    minx, maxx = min(xs), max(xs)
    miny, maxy = min(ys), max(ys)
    W = max(1, int((maxx - minx + 2) * scale))
    H = max(1, int((maxy - miny + 2) * scale))

    color = Image.new("RGBA", (W, H), (26, 28, 34, 255))
    cpx = color.load()
    zbuf = [[1e9] * W for _ in range(H)]   # 初始为最远；z 越小越靠前

    def to_px(p):
        return (p[0] - minx + 1) * scale, (maxy - p[1] + 1) * scale

    for pw, uvs, n, shade in view:
        # 背面剔除（正面视角只看朝向相机 -z 的面）
        if n[2] > -0.01:
            continue
        pts = [to_px(p) for p in pw]
        # 三角化 0-1-2, 0-2-3
        for idx in ((0, 1, 2), (0, 2, 3)):
            a, b, c = [pts[i] for i in idx]
            ta, tb, tc = [uvs[i] for i in idx]
            za, zb, zc = [pw[i][2] for i in idx]
            minpx, maxpx = int(min(a[0], b[0], c[0])), int(max(a[0], b[0], c[0])) + 1
            minpy, maxpy = int(min(a[1], b[1], c[1])), int(max(a[1], b[1], c[1])) + 1
            den = (b[1] - c[1]) * (a[0] - c[0]) + (c[0] - b[0]) * (a[1] - c[1])
            if abs(den) < 1e-9:
                continue
            for py in range(max(0, minpy), min(H, maxpy)):
                for px in range(max(0, minpx), min(W, maxpx)):
                    x, y = px + 0.5, py + 0.5
                    w0 = ((b[1] - c[1]) * (x - c[0]) + (c[0] - b[0]) * (y - c[1])) / den
                    w1 = ((c[1] - a[1]) * (x - c[0]) + (a[0] - c[0]) * (y - c[1])) / den
                    w2 = 1 - w0 - w1
                    if w0 < -0.002 or w1 < -0.002 or w2 < -0.002:
                        continue
                    z = w0 * za + w1 * zb + w2 * zc
                    if z >= zbuf[py][px]:
                        continue   # 已有更近的片元
                    uu = w0 * ta[0] + w1 * tb[0] + w2 * tc[0]
                    vv = w0 * ta[1] + w1 * tb[1] + w2 * tc[1]
                    ix = min(tw - 1, max(0, int(uu)))
                    iy = min(th - 1, max(0, int(vv)))
                    r, g, b_, al = tpx[ix, iy]
                    if al < 128:
                        continue
                    zbuf[py][px] = z
                    cpx[px, py] = (int(r * shade), int(g * shade), int(b_ * shade), 255)

    if segments:
        # 把「模型空间线段」按同一套投影画出来（用于核对手持物挂点/朝向）。
        # 顶点要跟 tris 一起参与 min/max 计算，否则线段会画到画布外，
        # 上面 minx/maxy 已经用 tris 算过了，这里只做换算。
        from PIL import ImageDraw
        d = ImageDraw.Draw(color)
        for a, b in segments:
            pa, pb = to_px(apply(ry, a)), to_px(apply(ry, b))
            d.line([pa, pb], fill=(255, 60, 60, 255), width=4)
            d.ellipse([pb[0] - 5, pb[1] - 5, pb[0] + 5, pb[1] + 5],
                      outline=(255, 200, 60, 255), width=3)

    if marker is not None:
        from PIL import ImageDraw
        d = ImageDraw.Draw(color)
        mx = (marker[0] - minx + 1) * scale
        my = (maxy - marker[1] + 1) * scale
        d.ellipse([mx - 6, my - 6, mx + 6, my + 6], outline=(255, 40, 40, 255), width=3)
        d.line([mx - 12, my, mx + 12, my], fill=(255, 40, 40, 255), width=1)
        d.line([mx, my - 12, mx, my + 12], fill=(255, 40, 40, 255), width=1)

    color.convert("RGB").save(out_path)
    print(f"{out_path}  {W}x{H}  faces={len(view)}  hide={sorted(hide) or '-'}")


if __name__ == "__main__":
    main()
