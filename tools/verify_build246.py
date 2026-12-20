#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
build246 门禁：原生装备层手持物 Z 偏移必须用上游 y-down 语义的 -0.525。

确证缺陷（真机「女仆拿东西有严重错误」）：
  原生引擎 BedrockNativeModel 逐行复刻上游 BedrockModelUtil 的
  convertPivot(y=24-pivot.y)/convertOrigin，是【y-down】模型空间，与上游 26.1
  LayerMaidHeldItem 同源。但 build241 的 NativeEquipmentLayer 把手持物局部变换
  从 GEO 层(LayerMaidEquipment, SauriaLib y-up)整段照抄，连 GEO 层【专为 y-up
  把上游 -0.525 翻成 +0.525】的符号也抄了过来 —— 在 y-down 空间里方向正好
  反了，物品被推到模型外(头顶上方/地面)，完全脱手。

  统计：234 个内置 geo 里 206 个有 armRight、仅 9 个有定位骨骼，
  即 197 个(94%)普通模型走 HELD_ARM_Z 非定位分支 —— 这就是「普遍严重错误」。

数值验证（本门禁内嵌，纯 Python 4x4 矩阵，不依赖 JDK/vecmath）：
  用真实 geo clocklalier 的 armRight pivot=[-3,17.5,0] 逐值复刻
  attachMatrix -> rotate(-90,X) -> rotate(180,Y) -> translate(±1/16,0.125,Z)，
  算物品原点世界 y：
    y-down 手心 = (24-9.5)/16 = 0.906 格
    Z=+0.525(旧, 照抄GEO) -> y=-0.119 格（模型外脱手，偏差 1.025）✗
    Z=-0.525(上游)        -> y= 0.931 格（手心，偏差 0.025）    ✓
  同一矩阵链在 GEO y-up 用 +0.525 得 0.569，与 GEO 层注释「真机实测 0.569」
  逐值吻合 —— 证明本门禁复刻的变换链正确，不是算错。

用法：python3 tools/verify_build246.py [--src PATH]
      --src 指向改动前源码树可验证门禁区分力（旧代码 FAIL）。
"""
import math
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
if "--src" in sys.argv:
    ROOT = Path(sys.argv[sys.argv.index("--src") + 1])
BASE = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
CLIENT = BASE / "client"

results = []


def check(name, ok, detail=""):
    results.append((name, ok, detail))
    print(("  PASS " if ok else "  FAIL ") + name + ((" — " + detail) if detail else ""))


def read(p):
    try:
        return p.read_text(encoding="utf-8")
    except Exception:
        return ""


def strip_comments(s):
    s = re.sub(r"/\*.*?\*/", "", s, flags=re.S)
    s = re.sub(r"//[^\n]*", "", s)
    return s


# ------------------------------------------------------------------
# 纯 Python 4x4 列主序矩阵（与 GlStateManager.multMatrix/rotate/translate 同语义）
# 用行向量表示 m[row][col]，右乘累积：out = out · local
# ------------------------------------------------------------------
def ident():
    return [[1.0 if i == j else 0.0 for j in range(4)] for i in range(4)]


def mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(4)) for j in range(4)] for i in range(4)]


def translate(x, y, z):
    m = ident()
    m[0][3], m[1][3], m[2][3] = x, y, z
    return m


def rot_x(deg):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    m = ident()
    m[1][1], m[1][2] = c, -s
    m[2][1], m[2][2] = s, c
    return m


def rot_y(deg):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    m = ident()
    m[0][0], m[0][2] = c, s
    m[2][0], m[2][2] = -s, c
    return m


def held_origin(m):
    """矩阵平移列 = 物品原点世界坐标 (x,y,z)。"""
    return (m[0][3], m[1][3], m[2][3])


def native_held(attach_y, z_value, main_hand=True):
    """复刻 NativeEquipmentLayer.renderHeldItem 非定位分支整条变换链。"""
    m = translate(-3.0 / 16.0, attach_y, 0.0)  # attachMatrix(armRight) 的平移部分
    m = mul(m, rot_x(-90.0))
    m = mul(m, rot_y(180.0))
    m = mul(m, translate((1.0 if main_hand else -1.0) / 16.0, 0.125, z_value))
    return held_origin(m)


def main():
    print("=== build246：原生装备层手持物坐标系回归门禁 ===")
    layer = read(CLIENT / "NativeEquipmentLayer.java")
    geo = read(CLIENT / "LayerMaidEquipment.java")
    model = read(CLIENT / "bedrock/BedrockNativeModel.java")
    code = strip_comments(layer)

    # ---- A. 存在性 ----
    check("A1. 原生装备层存在", "class NativeEquipmentLayer" in layer)

    # ---- B. 坐标系事实：原生引擎必须是 y-down（与上游同源）----
    mdl = strip_comments(model)
    ydown = ("24.0F - pivot" in mdl) or ("24 - pivot" in mdl)
    check("B1. BedrockNativeModel 用 convertPivot y=24-pivot（y-down）", ydown,
          "坐标系若变，HELD_ARM_Z 符号需重新推导")

    # ---- C. 核心：HELD_ARM_Z 必须是上游 y-down 的 -0.525 ----
    m = re.search(r"HELD_ARM_Z\s*=\s*(-?[0-9.]+)F", code)
    z = float(m.group(1)) if m else None
    check("C1. HELD_ARM_Z 定义为 -0.525F（上游 y-down 语义）",
          z is not None and abs(z - (-0.525)) < 1e-6,
          f"实际={z}（+0.525 是 GEO y-up 的翻转值，照抄会脱手）")

    # ---- D. 数值验证：物品必须命中手心，且旧值确实会脱手 ----
    # y-down: 肩 py=(24-17.5)/16=0.40625，手心=(24-9.5)/16=0.90625
    shoulder = (24.0 - 17.5) / 16.0
    hand_y = (24.0 - 9.5) / 16.0
    y_fixed = native_held(shoulder, -0.525)[1]
    y_old = native_held(shoulder, +0.525)[1]
    check("D1. Z=-0.525 物品命中手心(|Δ|<0.1)",
          abs(y_fixed - hand_y) < 0.1,
          f"物品 y={y_fixed:.4f} 手心 y={hand_y:.4f} Δ={abs(y_fixed-hand_y):.4f}")
    check("D2. Z=+0.525 物品脱手(|Δ|>0.9)——区分力",
          abs(y_old - hand_y) > 0.9,
          f"物品 y={y_old:.4f} 手心 y={hand_y:.4f} Δ={abs(y_old-hand_y):.4f}")

    # ---- E. 变换链自身正确性交叉验证（GEO y-up）----
    # GEO 层 attach 是 rotationPointY=+pivot.y /16 = 17.5/16=1.09375，手心 9.5/16=0.59375
    geo_shoulder = 17.5 / 16.0
    geo_hand = 9.5 / 16.0
    y_geo = native_held(geo_shoulder, +0.525)[1]
    check("E1. 同一矩阵链在 GEO y-up 用 +0.525 得 ≈0.569（证明链复刻正确）",
          abs(y_geo - 0.569) < 0.02 and abs(y_geo - geo_hand) < 0.1,
          f"物品 y={y_geo:.4f}，GEO 真机实测 0.569")

    # ---- F. GEO 层保持自己的 +0.525（两套坐标系各自正确，不许被误统一）----
    geocode = strip_comments(geo)
    mg = re.search(r"HELD_ARM_Z\s*=\s*(-?[0-9.]+)F", geocode)
    gz = float(mg.group(1)) if mg else None
    check("F1. GEO 层 HELD_ARM_Z 仍为 +0.525（y-up 语义独立）",
          gz is not None and abs(gz - 0.525) < 1e-6,
          f"实际={gz}")

    # ---- G. 定位骨骼分支与上游一致，不受本次影响 ----
    mp = re.search(r"HELD_POS_Z\s*=\s*(-?[0-9.]+)F", code)
    pz = float(mp.group(1)) if mp else None
    check("G1. 定位骨骼 HELD_POS_Z 仍为 -0.0625（上游逐值一致）",
          pz is not None and abs(pz - (-0.0625)) < 1e-6,
          f"实际={pz}")
    check("G2. rotate(-90,X) 与 rotate(180,Y) 顺序保持",
          "-90.0F, 1.0F, 0.0F, 0.0F" in code and "180.0F, 0.0F, 1.0F, 0.0F" in code)

    fail = sum(1 for _, ok, _ in results if not ok)
    print(f"\n合计：{len(results) - fail} 通过 / {fail} 失败")
    return 0 if fail == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
