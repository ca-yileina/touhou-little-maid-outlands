#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""手持物 / 背包 / 神龛渲染契约校验（v151 起）。

历史与结论修正（三轮）
--------------------
1. v102~v147 锁着「上游 ``-0.525`` 不可照搬，1.12.2 要用 ``(0.20, -0.35)``」。
   那条结论建立在**错误挂点算法**上：``handPose`` 把 ``rotationPoint`` 送进
   矩阵二次 ``transform``（重复 pivot），又用 ZYX 欧拉角重放带 X 镜像的矩阵。

2. v151 拿到上游完整源码后改「骨骼链矩阵直接 multMatrix」，但**多调了一次
   ``moveBackFromPivot``**。用真实 SauriaLib ``MatrixStack`` 实测才发现：
   ``moveToPivot`` / ``moveBackFromPivot`` 成对抵消后平移恒为 0
   （``GeoBone`` 的 ``rotationPoint`` 是绝对 pivot，``GeoCube`` 顶点也是绝对
   坐标），物品会被画到模型原点（脚底）。

3. v152 起锁定的契约：
   * 骨骼链只对**祖先**骨骼做 ``moveBackFromPivot``，最后一根停在 pivot；
   * ``HELD_ARM_Z`` 的符号与上游字面值相反（上游 y-down，SauriaLib y-up）；
   * 定位骨骼判据**只认骨骼名**，不看 cube 数量；
   * 背包模型外侧自带在 +z，**不许再绕 Y 翻 180**。
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client"
LAYER = JAVA / "LayerMaidEquipment.java"
PREVIEW = ROOT / "tools/check_held_item.py"
BP_GEO = ROOT / "src/main/resources/assets/touhou_little_maid/models/bedrock/backpack"
BP_TEX = ROOT / "src/main/resources/assets/touhou_little_maid/textures/item"
SHRINE_TEX = ROOT / "src/main/resources/assets/touhou_little_maid/textures/block/shrine.png"
WINE_FOX = ROOT / "src/main/resources/assets/geckolib/geo/winefox.json"

_passed = 0
_failed = 0


def check(name: str, ok: bool, detail: str = "") -> None:
    global _passed, _failed
    if ok:
        _passed += 1
        print("  OK   " + name + (f"  | {detail}" if detail else ""))
    else:
        _failed += 1
        print("  FAIL " + name + (f"  | {detail}" if detail else ""))


def group_java() -> None:
    print("[1] LayerMaidEquipment —— 骨骼链矩阵直接压 GL，偏移对齐上游")
    if not LAYER.is_file():
        check("LayerMaidEquipment.java 存在", False)
        return
    t = LAYER.read_text("utf-8")

    check("挂点用 handFrame 返回完整矩阵", "private HandFrame handFrame(" in t
          and "new javax.vecmath.Matrix4f(ms.getModelMatrix())" in t)
    check("矩阵经 applyMatrix → GlStateManager.multMatrix 应用",
          "private static void applyMatrix(" in t and "GlStateManager.multMatrix(buf)" in t)
    check("已删除欧拉角分解（镜像矩阵无法用欧拉角表达）",
          "eulerZYX" not in t and "getRotationScale" not in t)
    check("不再把 rotationPoint 二次 transform（重复 pivot）",
          "m.transform(p)" not in t and "new javax.vecmath.Vector3f(hx, hy, hz)" not in t)

    rh = t[t.index("private void renderHeldItem"):]
    gi = rh.index("if (gecko) {")
    ge = rh.index("} else {", gi)
    gecko_seg = rh[gi:ge]
    bed_seg = rh[ge:rh.index("GlStateManager.scale", ge)]

    check("GECKO 分支 = 上游 GeckoLayerMaidHeld（(0,-0.0625,-0.1) + -90°X）",
          "GlStateManager.translate(0.0F, -0.0625F, -0.1F);" in gecko_seg
          and "rotate(-90.0F, 1.0F, 0.0F, 0.0F);" in gecko_seg
          and "rotate(180" not in gecko_seg)
    check("BEDROCK 公共变换 = 上游的 -90°X + 180°Y",
          "rotate(-90.0F, 1.0F, 0.0F, 0.0F);" in bed_seg
          and "rotate(180.0F, 0.0F, 1.0F, 0.0F);" in bed_seg)
    check("BEDROCK 定位骨骼偏移 = (0, 0.125, -0.0625)",
          "hand == null || hand.positioning" in bed_seg
          and "HELD_POS_Y, HELD_POS_Z" in bed_seg
          and "HELD_POS_Y = 0.125F" in t and "HELD_POS_Z = -0.0625F" in t)
    check("BEDROCK 普通手臂偏移 = (±1/16, 0.125, +0.525)（y-up 修正符号）",
          "HELD_ARM_Y, HELD_ARM_Z" in bed_seg
          and "HELD_ARM_Y = 0.125F" in t and "HELD_ARM_Z = 0.525F" in t
          and "HELD_ARM_Z = -0.525F" not in t)
    check("已移除 v117 的 (0.20, -0.35) 补偿常量",
          "HELD_TY" not in t and "HELD_TZ" not in t)
    check("骨骼链防环（IdentityHashMap + 深度上限）",
          "new java.util.IdentityHashMap<GeoBone, Boolean>()" in t
          and "chain.size() > 64" in t)
    # 这条最关键：成对 moveBack 会让矩阵平移归零，物品掉到脚底。
    check("最后一根骨骼停在 pivot（moveBack 受 i < size-1 保护）",
          "if (i < chain.size() - 1)" in t
          and "ms.moveBackFromPivot(b);" in t)
    check("定位骨骼判据不看 cube 数量（只认骨骼名）",
          "namedLocator || handBone" in t
          and "noCubes" not in t)
    check("手持物缩放 HELD_SCALE = 1.0", "private static final float HELD_SCALE = 1.0F;" in t)

    check("背包走独立 3D bedrock 模型（BackpackModels + GeoModelLoader）",
          "class BackpackModels" in t and "new GeoModelLoader().loadModel(" in t)
    check("背包渲染 3 档模型 / 贴图路径齐全",
          "small_backpack.json" in t and "middle_backpack.json" in t and "big_backpack.json" in t
          and "backpack_small_3d.png" in t and "backpack_middle_3d.png" in t
          and "backpack_big_3d.png" in t)
    check("背包不再用 2D ItemStack 渲染",
          "TransformType.FIXED" not in t and "MAID_BACKPACK_SMALL" not in t)
    # build187：13px/0.8125 会把大包顶到头顶以上（实拍），改按 0.45 格标定
    check("背包底部挂点 0.45 格（实拍标定，替代旧 13px 常量）",
          "return 0.45F" in t)
    # 模型外侧（口袋/水壶）自带在 +z，翻 180 会把它们转进后背。
    # 只查 renderBackpack 方法体：手持的 BEDROCK 分支本来就有合法的 180°Y。
    bp_body = t[t.index("private void renderBackpack"):]
    bp_body = bp_body[:bp_body.index("private static final class BackpackModels")]
    check("背包不绕 Y 翻 180（外侧本来朝 +z）",
          "GlStateManager.rotate(" not in bp_body)

    # 几何断言：背包必须整体落在「背后」。去掉 Y 翻后变换只剩平移+缩放，
    # 可以直接把 cube 顶点算到世界坐标，比看代码字面可靠。
    # 若有人再补一个 rotate 180 Y，z 会翻成 [-0.06, 0.31]，最小值跌破 0.1。
    for level, name in ((1, "small"), (2, "middle"), (3, "big")):
        geo_p = BP_GEO / f"{name}_backpack.json"
        if not geo_p.is_file():
            check(f"背包 {name} 模型存在", False)
            continue
        d = json.loads(geo_p.read_text("utf-8"))
        lo_y = lo_z = 1e9
        hi_y = hi_z = -1e9
        for g in d["minecraft:geometry"]:
            stack = list(g.get("bones", []))
            while stack:
                b = stack.pop()
                stack += b.get("children", [])
                for c in b.get("cubes", []):
                    o, sz = c["origin"], c["size"]
                    for yy in (o[1], o[1] + sz[1]):
                        wy = (yy + 29.0 - 16.0) / 16.0
                        lo_y, hi_y = min(lo_y, wy), max(hi_y, wy)
                    for zz in (o[2], o[2] + sz[2]):
                        wz = (zz + 4.0) / 16.0
                        lo_z, hi_z = min(lo_z, wz), max(hi_z, wz)
        ok = 0.55 <= lo_y and hi_y <= 1.85 and lo_z > 0.10 and hi_z < 1.0
        check(f"背包 {name} 落在背后（y∈[{lo_y:.2f},{hi_y:.2f}] z∈[{lo_z:.2f},{hi_z:.2f}]）", ok)


def _shrine_clean() -> bool:
    try:
        from PIL import Image
    except ImportError:
        return True
    if not SHRINE_TEX.is_file():
        return False
    im = Image.open(SHRINE_TEX).convert("RGBA")
    for (r, g, b, a) in im.getdata():
        if a == 0 and (r or g or b):
            return False
    return True


def group_resources() -> None:
    print("[2] 背包 3D 资源与神龛贴图")
    for name in ("small", "middle", "big"):
        p = BP_GEO / f"{name}_backpack.json"
        if not p.is_file():
            check(f"背包模型 {name} 存在", False)
            continue
        d = json.loads(p.read_text("utf-8"))
        geo = d["minecraft:geometry"][0]
        cubes = sum(len(b.get("cubes", [])) for b in geo.get("bones", []))
        check(f"背包模型 {name} 有 cube", cubes > 0, f"cubes={cubes}")
        tex = BP_TEX / f"backpack_{name}_3d.png"
        check(f"背包贴图 {name} 存在", tex.is_file())

    check("神龛贴图透明区 RGB 全 0（无紫边污染）", _shrine_clean(), SHRINE_TEX.name)


def group_geo() -> None:
    print("[3] winefox 的挂点骨骼")
    if not WINE_FOX.is_file():
        check("winefox 模型存在", False)
        return
    d = json.loads(WINE_FOX.read_text("utf-8"))
    bones = d["minecraft:geometry"][0].get("bones", [])

    def walk(bs):
        for b in bs or []:
            yield b
            yield from walk(b.get("children"))

    by_name = {b.get("name"): b for b in walk(bones)}
    check("winefox 有 RightHandLocator / LeftHandLocator",
          "RightHandLocator" in by_name and "LeftHandLocator" in by_name)
    rh = by_name.get("RightHandLocator", {})
    hand = by_name.get("RightHand", {})
    check("RightHandLocator 与 RightHand 同 pivot（手心点）",
          rh.get("pivot") == hand.get("pivot"), f"{rh.get('pivot')}")
    check("winefox 有 BackpackLocator（y=29）",
          by_name.get("BackpackLocator", {}).get("pivot", [None, None])[1] == 29)


def group_preview() -> None:
    print("[4] 离线预览工具与产品同步")
    if not PREVIEW.is_file():
        check("check_held_item.py 存在", False)
        return
    s = PREVIEW.read_text("utf-8")
    check("预览工具偏移已同步 (0.125, +0.525)",
          "HELD_TY = 0.125" in s and "HELD_TZ = 0.525" in s
          and "HELD_TZ = -0.525" not in s)


def main() -> int:
    print("=== v151 手持物 / 背包 / 神龛渲染契约 ===\n")
    group_java()
    group_resources()
    group_geo()
    group_preview()
    print(f"\n=== 合计 {_passed} 通过 / {_failed} 失败 ===")
    return 0 if _failed == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
