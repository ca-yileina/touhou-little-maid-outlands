#!/usr/bin/env python3
"""
妖精手臂旋转回归校验（build177）。

背景（本案的真正根因）
----------------------
玩家反馈「女仆妖精依旧没有手臂」，而运行期诊断日志显示：

    [TLM/diag] fairy arm model=adult bone=left_arm cubes=3 hidden=false cubesHidden=false alpha=1.0

即骨骼在、cube 在、未隐藏、alpha=1 —— 模型和可见性都没问题。
真正的原因是 **旋转符号错了**，手臂被转进躯干内部、被身体几何遮挡。

SauriaLib 的 GeoBuilder#constructBone 原文：

    rotation.x *= -1.0F;
    rotation.y *= -1.0F;     // Z 原样
    geoBone.rotationPointX = -pivot.getX();

所以 Bedrock 空间的增量换算到骨骼空间是「X/Y 取反、Z 不取反」，
且初始值 base（已是骨骼空间值）不能再被取反。
build176 及以前写成 v = -(base + delta)，把 Z 轴也取反了 ——
而手臂恰恰是 Z 轴，于是 -37.9° 变成 +37.9°，整条手臂从外张变成插进身体。

本脚本做两件事：
  1. 源码契约：setRot 必须实现正确换算，且旧错误规则不得回潮；
  2. 行为校验：用与 MatrixStack 等价的手写矩阵，算出最终顶点 X 范围，
     断言「新规则完全在身体左侧（外张）」「旧规则跨过中线（穿模）」。

纯离线、无外部依赖（只用 numpy；缺失时退化为纯 Python 实现）。
"""
import json
import math
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
GEO = ROOT + "/src/main/resources/assets/touhou_little_maid/models/bedrock/entity/"
SRC = ROOT + "/src/main/java/com/github/tartaricacid/touhoulittlemaid/client/FairyGeoModel.java"

passed = 0
failed = 0


def check(name, cond, detail=""):
    global passed, failed
    if cond:
        passed += 1
        print(f"  [OK]   {name}")
    else:
        failed += 1
        print(f"  [FAIL] {name}" + (f"  <- {detail}" if detail else ""))


# ---------------- 极简 4x4 矩阵（与 MatrixStack 语义一致） ----------------

def mat_identity():
    return [[1.0 if i == j else 0.0 for j in range(4)] for i in range(4)]


def mat_mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(4)) for j in range(4)] for i in range(4)]


def mat_translate(x, y, z):
    m = mat_identity()
    m[0][3], m[1][3], m[2][3] = x, y, z
    return m


def mat_rot_x(a):
    c, s = math.cos(a), math.sin(a)
    m = mat_identity()
    m[1][1], m[1][2], m[2][1], m[2][2] = c, -s, s, c
    return m


def mat_rot_y(a):
    c, s = math.cos(a), math.sin(a)
    m = mat_identity()
    m[0][0], m[0][2], m[2][0], m[2][2] = c, s, -s, c
    return m


def mat_rot_z(a):
    c, s = math.cos(a), math.sin(a)
    m = mat_identity()
    m[0][0], m[0][1], m[1][0], m[1][1] = c, -s, s, c
    return m


def mat_apply(m, v):
    return [sum(m[i][k] * v[k] for k in range(4)) for i in range(4)]


# ---------------- 模型变换 ----------------

def load_geo(name):
    with open(GEO + name + ".json", encoding="utf-8") as f:
        data = json.load(f)
    geo = data["minecraft:geometry"][0]
    return {b["name"]: b for b in geo["bones"]}


def parent_chain(bones, name):
    parent = {n: b.get("parent") for n, b in bones.items()}
    out = []
    cur = name
    while cur:
        out.append(cur)
        cur = parent.get(cur)
    return list(reversed(out))


def bone_matrix(bones, name, z_override_deg):
    """严格按 MatrixStack：
    translate(-posX/16, posY/16, posZ/16) · T(rp/16) · Rz·Ry·Rx · S · T(-rp/16)
    其中 rotation 已按 GeoBuilder 做 x/y 取反、z 原样；rotationPointX = -pivotX。
    """
    b = bones[name]
    rot = list(b.get("rotation") or [0, 0, 0])
    if z_override_deg is not None and name in z_override_deg:
        rot[2] = z_override_deg[name]
    rx, ry, rz = (-math.radians(rot[0]), -math.radians(rot[1]), math.radians(rot[2]))
    pv = b["pivot"]
    rp = (-pv[0] / 16.0, pv[1] / 16.0, pv[2] / 16.0)
    pos = b.get("position") or [0, 0, 0]
    m = mat_translate(-pos[0] / 16.0, pos[1] / 16.0, pos[2] / 16.0)
    m = mat_mul(m, mat_translate(*rp))
    m = mat_mul(m, mat_rot_z(rz))
    m = mat_mul(m, mat_rot_y(ry))
    m = mat_mul(m, mat_rot_x(rx))
    m = mat_mul(m, mat_translate(-rp[0], -rp[1], -rp[2]))
    return m


def cube_corners(bones, name):
    """取 cube 的 8 个角点（GeoBuilder/GeoCube 对 x 取反，与 pivot 一致）。"""
    out = []
    for c in bones[name].get("cubes", []):
        o, s = c["origin"], c["size"]
        for x in (o[0], o[0] + s[0]):
            for y in (o[1], o[1] + s[1]):
                for z in (o[2], o[2] + s[2]):
                    out.append([-x / 16.0, y / 16.0, z / 16.0, 1.0])
    return out


def arm_x_range(bones, arm_name, z_deg):
    M = mat_identity()
    for n in parent_chain(bones, arm_name):
        M = mat_mul(M, bone_matrix(bones, n, {arm_name: z_deg}))
    xs = [mat_apply(M, v)[0] for v in cube_corners(bones, arm_name)]
    return min(xs), max(xs)


def body_x_range(bones):
    """躯干（body）在静态下的 X 范围，用于判定手臂是否在体外。"""
    if "body" not in bones:
        return None
    M = mat_identity()
    for n in parent_chain(bones, "body"):
        M = mat_mul(M, bone_matrix(bones, n, None))
    xs = [mat_apply(M, v)[0] for v in cube_corners(bones, "body")]
    return min(xs), max(xs)


def main():
    src = open(SRC, encoding="utf-8").read()

    print("\n=== 1. setRot 源码契约 ===")
    # 正确换算：只对 X/Y 的增量取反，Z 不取反；base 不参与取反
    check("增量按轴换算（X/Y 取反、Z 不取反）",
          re.search(r"float d\s*=\s*\(axis == 0 \|\| axis == 1\)\s*\?\s*-delta\s*:\s*delta\s*;", src) is not None,
          "缺少 float d = (axis == 0 || axis == 1) ? -delta : delta;")
    check("最终值 = base + 换算后的增量",
          re.search(r"float v\s*=\s*base \+ d\s*;", src) is not None,
          "缺少 float v = base + d;")
    check("旧错误规则（v = -(base+delta)，Z 被取反）已移除",
          "if (axis != 0) v = -v;" not in src,
          "仍存在 if (axis != 0) v = -v; —— 会把 Z 轴手臂转向躯干内部")
    check("注释指向 GeoBuilder 作为依据",
          "GeoBuilder" in src and "rotation.x *= -1.0F" in src,
          "缺少换算依据注释，后人容易再改错")

    print("\n=== 2. 手臂几何行为（与 MatrixStack 等价的手写矩阵） ===")
    # 上游语义：left_arm.zRot = -0.4 rad 的增量，叠加 JSON 初始 -15°
    DELTA_Z_DEG = math.degrees(-0.4)
    for geo_file, left, right in (
        ("new_maid_fairy", "left_arm", "right_arm"),
        ("baby_maid_fairy", "armLeft", "armRight"),
    ):
        path = GEO + geo_file + ".json"
        if not os.path.isfile(path):
            check(f"{geo_file} 模型存在", False, path)
            continue
        bones = load_geo(geo_file)
        if left not in bones or right not in bones:
            check(f"{geo_file} 有 {left}/{right} 骨骼", False,
                  f"实际骨骼: {sorted(bones)[:8]}…")
            continue

        init_z = float((bones[left].get("rotation") or [0, 0, 0])[2])
        new_z = init_z + DELTA_Z_DEG                 # 修正后：Z 不取反
        old_z = -(init_z + DELTA_Z_DEG)              # 旧实现：整体取反

        body = body_x_range(bones)
        lo_new, hi_new = arm_x_range(bones, left, new_z)
        lo_old, hi_old = arm_x_range(bones, left, old_z)
        rlo_new, rhi_new = arm_x_range(bones, right, -new_z)

        check(f"{geo_file} 左右手臂镜像对称（X 范围互为相反数）",
              abs(lo_new + rhi_new) < 0.02 and abs(hi_new + rlo_new) < 0.02,
              f"L[{lo_new:+.3f},{hi_new:+.3f}] R[{rlo_new:+.3f},{rhi_new:+.3f}]")

        # 关键判据：修正后左臂整体位于身体左侧（maxX < -0.05），
        # 而旧实现会跨过中线（maxX > 0）——即插进躯干。
        check(f"{geo_file} 修正后左臂完全在体外（maxX < -0.05）",
              hi_new < -0.05,
              f"newZ={new_z:+.1f}° → X[{lo_new:+.3f},{hi_new:+.3f}]")
        check(f"{geo_file} 旧实现复现「手臂跨中线穿进躯干」（maxX > 0）",
              hi_old > 0.0,
              f"oldZ={old_z:+.1f}° → X[{lo_old:+.3f},{hi_old:+.3f}]（若此条失败，说明测试模型失真）")
        if body:
            mid = (body[0] + body[1]) / 2.0
            arm_mid = (lo_new + hi_new) / 2.0
            check(f"{geo_file} 修正后左臂中心位于身体中线外侧",
                  arm_mid < mid - 0.05,
                  f"arm 中心={arm_mid:+.3f} body 中线={mid:+.3f}")

        print(f"     {geo_file}: initZ={init_z:+.1f}° 修正后={new_z:+.1f}° X[{lo_new:+.3f},{hi_new:+.3f}]"
              f" / 旧={old_z:+.1f}° X[{lo_old:+.3f},{hi_old:+.3f}]")

    print(f"\n结果: PASS={passed} FAIL={failed}")
    print(f"VERDICT: {'PASS' if failed == 0 else 'FAIL'}")
    sys.exit(0 if failed == 0 else 1)


if __name__ == "__main__":
    main()
