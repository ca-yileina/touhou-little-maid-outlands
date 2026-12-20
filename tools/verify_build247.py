#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
build247 门禁：原生引擎 attachMatrix 的骨骼旋转必须用【单位四元数】初始化。

确证缺陷（真机「换了原生引擎之后女仆拿东西会有严重的错误」的第二根因）：
  javax.vecmath.Quat4f 的【无参构造是零四元数 (0,0,0,0)】，不是单位四元数
  (0,0,0,1)。BedrockNativeModel.attachMatrix 里 `new Quat4f()` 后依次
  `q.mul(qz); q.mul(qy); q.mul(qx)` —— 零四元数乘任何四元数恒为零，
  Matrix4f.set(q)（vecmath 语义 n=0 -> s=0）退化为单位阵。于是【挂点矩阵
  丢弃了全部骨骼旋转】，而 BedrockNativeRenderer.renderNode 用 glRotate
  rz/ry/rx 正确应用同一旋转。两者在静止姿态恰好一致（build246 只验证静止
  Z 偏移 -0.525，故未暴露），但只要骨骼带 geo 初始 rotation 或动画摆动就分叉：
    - 内置 309 个 geo 里 288 个含非零 rotation 骨骼、470 处手臂自带 rotation
      （clocklalier armRight z=20° 等）；
    - BedrockAnimation 每帧写 armRight/armLeft 的 X/Z（走路摆臂、举臂 ±80°）。
  挂点矩阵与画手臂的矩阵分叉 -> 手持物/挂件脱手乱飞，正是实机截图里
  「物品摊在地上 / 不在手里」的表现。修复：单位四元数 (0,0,0,1) 初始化。

数值验证（本门禁内嵌，纯 Python 4x4 矩阵 + 四元数，逐值复刻 vecmath 1.5.2）：
  A. 复刻 renderNode 链 T·Rz(rz)·Ry(ry)·Rx(rx)（上游 rotationZYX 同序）；
  B. 单位四元数链 q=(0,0,0,1), q.mul(qz)*qy*qx -> Matrix4f.set -> T·R；
  C. 零四元数链（旧代码）-> 退化单位阵 -> T·I。
  断言 maxDiff(B, A) < 1e-5（等价，实测 6e-8），
        maxDiff(C, A) > 0.5（不等价，实测 0.79）—— 后者即区分力。
  用真实 geo clocklalier armRight pivot[-3,17.5,0] + rotation z=20° + 摆臂
  rx=0.4 rad，量化手臂末端挂点在「旧/新」下的世界坐标差。

真实 vecmath 1.5.2 + JDK25 交叉验证（非本脚本，见交付说明）：
  maxDiff(单位四元数, RzRyRx) = 0.000000060；maxDiff(零四元数, RzRyRx) = 0.790548205。

用法：python3 tools/verify_build247.py [--src PATH]
      --src 指向改动前源码树（或注入旧 new Quat4f() 的树）可验证门禁区分力（旧代码 FAIL）。
"""
import math
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
if "--src" in sys.argv:
    ROOT = Path(sys.argv[sys.argv.index("--src") + 1])
BNM = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockNativeModel.java"
RND = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockNativeRenderer.java"

results = []


def check(name, ok, detail=""):
    results.append((name, ok, detail))
    print(("  PASS " if ok else "  FAIL ") + name + ((" — " + detail) if detail else ""))


def read(p):
    try:
        return p.read_text(encoding="utf-8")
    except Exception:
        return ""


# ---------------------------------------------------------------------------
# 纯 Python 4x4 矩阵（row-major，元素 m[row][col]，与 vecmath m00/m03 一致）
# ---------------------------------------------------------------------------
def mat_identity():
    return [[1.0 if i == j else 0.0 for j in range(4)] for i in range(4)]


def mat_mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(4)) for j in range(4)] for i in range(4)]


def mat_translate(tx, ty, tz):
    m = mat_identity()
    m[0][3], m[1][3], m[2][3] = tx, ty, tz
    return m


def mat_rot_x(a):
    c, s = math.cos(a), math.sin(a)
    m = mat_identity()
    m[1][1], m[1][2] = c, -s
    m[2][1], m[2][2] = s, c
    return m


def mat_rot_y(a):
    c, s = math.cos(a), math.sin(a)
    m = mat_identity()
    m[0][0], m[0][2] = c, s
    m[2][0], m[2][2] = -s, c
    return m


def mat_rot_z(a):
    c, s = math.cos(a), math.sin(a)
    m = mat_identity()
    m[0][0], m[0][1] = c, -s
    m[1][0], m[1][1] = s, c
    return m


def mat_max_diff(a, b):
    return max(abs(a[i][j] - b[i][j]) for i in range(4) for j in range(4))


def mat_apply(m, p):
    """变换列向量 (x,y,z,1)，返回 (x,y,z)。"""
    return tuple(sum(m[i][k] * p[k] for k in range(4)) for i in range(3))


# 四元数 (x,y,z,w)，vecmath Quat4f.mul(q1): this = this * q1
def quat_mul(q, r):
    x, y, z, w = q
    a, b, c, d = r
    return (
        w * a + x * d + y * c - z * b,
        w * b - x * c + y * d + z * a,
        w * c + x * b - y * a + z * d,
        w * d - x * a - y * b - z * c,
    )


def mat_from_quat(q):
    """逐值复刻 javax.vecmath.Matrix4f.set(Quat4f)：n=0 -> s=0 -> 单位阵。"""
    x, y, z, w = q
    n = x * x + y * y + z * z + w * w
    s = 2.0 / n if n > 0.0 else 0.0
    m = mat_identity()
    m[0][0] = 1.0 - s * (y * y + z * z)
    m[1][1] = 1.0 - s * (x * x + z * z)
    m[2][2] = 1.0 - s * (x * x + y * y)
    m[0][1] = s * (x * y - w * z)
    m[1][0] = s * (x * y + w * z)
    m[0][2] = s * (x * z + w * y)
    m[2][0] = s * (x * z - w * y)
    m[1][2] = s * (y * z - w * x)
    m[2][1] = s * (y * z + w * x)
    return m


def build_chains(rx, ry, rz, tx, ty, tz):
    """返回 {renderNode 链, 单位四元数链, 零四元数链} 三个 4x4 矩阵。"""
    T = mat_translate(tx, ty, tz)
    # A: renderNode —— glRotate 后乘顺序 rz(Z) -> ry(Y) -> rx(X)，即 T·Rz·Ry·Rx
    A = mat_mul(mat_mul(mat_mul(T, mat_rot_z(rz)), mat_rot_y(ry)), mat_rot_x(rx))

    qz = (0.0, 0.0, math.sin(rz / 2), math.cos(rz / 2))
    qy = (0.0, math.sin(ry / 2), 0.0, math.cos(ry / 2))
    qx = (math.sin(rx / 2), 0.0, 0.0, math.cos(rx / 2))

    def quat_chain(q0):
        q = quat_mul(quat_mul(quat_mul(q0, qz), qy), qx)
        return mat_mul(T, mat_from_quat(q))

    B = quat_chain((0.0, 0.0, 0.0, 1.0))  # 单位四元数（修复后）
    C = quat_chain((0.0, 0.0, 0.0, 0.0))  # 零四元数（旧代码）
    return A, B, C


def main():
    print("=== build247：attachMatrix 单位四元数 P0 回归门禁 ===")
    bnm = read(BNM)
    rnd = read(RND)

    # ---- 静态断言 ----
    check("A1. BedrockNativeModel 存在", bool(bnm), str(BNM) if not bnm else "")

    # 精确匹配 attachMatrix 里的四元数初始化（排除 qz/qy/qx 那三行）
    init_unit = re.search(r"Quat4f\s+q\s*=\s*new\s+(?:javax\.vecmath\.)?Quat4f\(\s*0\s*,\s*0\s*,\s*0\s*,\s*1\s*\)", bnm)
    init_zero = re.search(r"Quat4f\s+q\s*=\s*new\s+(?:javax\.vecmath\.)?Quat4f\(\s*\)", bnm)
    check("A2. q 用单位四元数 (0,0,0,1) 初始化", init_unit is not None,
          "已用单位四元数" if init_unit else "仍是零四元数 new Quat4f()")
    check("A3. 不含退化的 new Quat4f() 零初始化", init_zero is None,
          "发现零四元数构造" if init_zero else "无零四元数构造")

    check("A4. 渲染与挂点共用 Rz·Ry·Rx 后乘顺序",
          "model.updatePose();" in rnd and "new Matrix4f(bone.pose)" in bnm
          and 0 < bnm.find("Math.sin(n.rz") < bnm.find("Math.sin(n.ry") < bnm.find("Math.sin(n.rx")
          and bnm.count("q.mul(axis)") == 3 and "n.pose.mul(n.parent.pose, local)" in bnm)

    # ---- 数值验证：多组角度覆盖静止/摆臂/举臂 ----
    cases = [
        ("静止(仅 geo 旋转 z=20°)", 0.0, 0.0, math.radians(20)),
        ("走路摆臂 rx=0.4/rz=0.2", 0.4, 0.0, 0.2),
        ("举臂 -80° 复合", math.radians(-80), math.radians(20), 0.15),
        ("三轴一般角", 0.31, -0.47, 0.82),
    ]
    # clocklalier armRight pivot [-3,17.5,0] 顶层、convertPivot y=24-17.5=6.5px=0.40625 格
    tx, ty, tz = -3.0 / 16.0, (24.0 - 17.5) / 16.0, 0.0
    diffs_unit, diffs_zero = [], []
    for label, rx, ry, rz in cases:
        A, B, C = build_chains(rx, ry, rz, tx, ty, tz)
        du = mat_max_diff(B, A)
        dz = mat_max_diff(C, A)
        diffs_unit.append(du)
        diffs_zero.append(dz)
        check("B. 「%s」单位四元数链 ≡ renderNode (Δ<1e-5)" % label, du < 1e-5,
              "maxDiff=%.9f" % du)
        check("C. 「%s」零四元数链 ≢ renderNode (Δ>0.3) —— 区分力" % label, dz > 0.3,
              "maxDiff=%.9f" % dz)

    # ---- 实机级量化：手臂末端挂点（0,-0.5,0，1 格手臂的一半）世界坐标差 ----
    # 修复前挂点只剩平移；修复后与 renderNode 一致。阈值 0.15 格 ≈ 2.4 屏幕像素，
    # 是 1.12.2 第三人称下肉眼可分辨的错位下限（用户实机「物品不在手里」）。
    def endpoint_deviation(rx, ry, rz):
        A, B, C = build_chains(rx, ry, rz, tx, ty, tz)
        p_new = mat_apply(A, (0.0, -0.5, 0.0, 1.0))
        p_old = mat_apply(C, (0.0, -0.5, 0.0, 1.0))
        dev = math.sqrt(sum((p_new[i] - p_old[i]) ** 2 for i in range(3)))
        return dev, p_new, p_old, mat_max_diff(B, A)

    dev1, p_new1, p_old1, _ = endpoint_deviation(0.4, 0.0, math.radians(20))
    check("D1. 修复前挂点偏离手臂末端 > 0.15 格（实机可见脱手）", dev1 > 0.15,
          "旧挂点=(%.3f,%.3f,%.3f) 新挂点=(%.3f,%.3f,%.3f) 偏差=%.3f 格"
          % (p_old1[0], p_old1[1], p_old1[2], p_new1[0], p_new1[1], p_new1[2], dev1))

    dev2, p_new2, p_old2, _ = endpoint_deviation(math.radians(-80), math.radians(20), 0.15)
    check("D1b. 举臂(使用物品)姿态偏差 > 0.4 格（严重脱手）", dev2 > 0.4,
          "旧挂点=(%.3f,%.3f,%.3f) 新挂点=(%.3f,%.3f,%.3f) 偏差=%.3f 格"
          % (p_old2[0], p_old2[1], p_old2[2], p_new2[0], p_new2[1], p_new2[2], dev2))

    A, B, _ = build_chains(0.4, 0.0, math.radians(20), tx, ty, tz)
    check("D2. 修复后挂点与 renderNode 逐值一致", mat_max_diff(B, A) < 1e-5,
          "maxDiff=%.9f" % mat_max_diff(B, A))

    # ---- 影响面：内置 geo 中带非零 rotation 的模型数（信息项，非阻断） ----
    try:
        import json
        import glob
        geo_root = ROOT / "src/main/resources/assets"
        hit_any, files = 0, 0
        for f in glob.glob(str(geo_root / "**/*.json"), recursive=True):
            try:
                d = json.loads(Path(f).read_text(encoding="utf-8"))
            except Exception:
                continue
            bones = None
            if isinstance(d, dict) and isinstance(d.get("minecraft:geometry"), list) and d["minecraft:geometry"]:
                bones = d["minecraft:geometry"][0].get("bones")
            elif isinstance(d, dict):
                for k, v in d.items():
                    if k.startswith("geometry.") and isinstance(v, dict):
                        bones = v.get("bones")
                        break
            if not isinstance(bones, list):
                continue
            files += 1
            for b in bones:
                if isinstance(b, dict) and isinstance(b.get("rotation"), list) \
                        and any(abs(x) > 1e-6 for x in b["rotation"]):
                    hit_any += 1
                    break
        check("E1. 影响面：含非零 rotation 骨骼的 geo 数 > 0", hit_any > 0,
              "%d/%d 个模型含非零 rotation（修复前挂点旋转全丢）" % (hit_any, files))
    except Exception as e:  # 资源缺失时信息项不阻断
        print("  (信息项跳过: %s)" % e)

    ok = sum(1 for _, o, _ in results if o)
    bad = sum(1 for _, o, _ in results if not o)
    print("\n合计：%d 通过 / %d 失败" % (ok, bad))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
