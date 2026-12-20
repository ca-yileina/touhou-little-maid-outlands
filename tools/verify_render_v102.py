#!/usr/bin/env python3
"""v102 渲染层离线校验：武器挂点 + Box UV 镜像 + 皮肤资源一致性。

不依赖 Minecraft / JDK，只读仓库内文件：

1. **武器**：27 个 GECKO 模型必须带 RightHandLocator / LeftHandLocator；
   LayerMaidEquipment 必须按 Def.kind 分两套变换，且 GECKO 分支不得有 180°Y。
2. **Box UV 镜像**：从上游 BedrockCubeBox 的 ``uvs[]`` + UV_ORDER 两张表
   独立算出 6 个面的 UV 区间，与 ``convert_boxuv_to_perface.py`` 的
   ``expand()`` 以及 ``GeoCompat.java`` 的 ``addFace(...)`` 表达式三方比对。
   normal 立方体输出必须与 v97 逐字一致（零回归）。
3. **皮肤资源**：234 个模型的 geo/texture 路径存在、贴图净化幂等、
   description.texture_* 与 UV 上限相容。

用法： ``python3 tools/verify_render_v102.py``  （工作目录 tlm-maid/）
"""
from __future__ import annotations

import json
import math
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "src/main/resources/assets"
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client"

PASS = 0
FAIL = 0


def check(name: str, ok: bool, detail: str = "") -> None:
    global PASS, FAIL
    if ok:
        PASS += 1
        print(f"  OK   {name}")
    else:
        FAIL += 1
        print(f"  FAIL {name}" + (f"  -- {detail}" if detail else ""))


# ----------------------------------------------------------------------
# 上游 BedrockCubeBox 的权威数据（原样抄自 26.1.2 源码）
# ----------------------------------------------------------------------
UV_ORDER_NO_MIRROR = [
    (1, 2, 6, 7), (2, 3, 7, 6), (1, 2, 7, 8),
    (4, 5, 7, 8), (0, 1, 7, 8), (2, 4, 7, 8),
]
UV_ORDER_MIRRORED = [
    (2, 1, 6, 7), (3, 2, 7, 6), (2, 1, 7, 8),
    (5, 4, 7, 8), (4, 2, 7, 8), (1, 0, 7, 8),
]
# UV_ORDER 索引 i -> 面名。上游 BedrockCubeBox.compile() 用 uvOrder[i] 配
# ModelPart.Cube.VERTEX_ORDER[i]，而后者的权威面序是 down/up/north/south/west/east
# （上游 geckolib3/geo/render/built/GeoMesh.java 注释即 "Down, Up, North, South, West, East"）。
# 即 uvOrder[0]={1,2,6,7} 是 down 面、[1]={2,3,7,6} 是 up 面。
# 与 convert_boxuv_to_perface.py 的 FACES、fix_perface_uv_v114.py 的 FACES 保持一致。
FACE_ORDER = ("down", "up", "north", "south", "west", "east")


def upstream_uvs(u, v, dx, dy, dz):
    """BedrockCubeBox 构造器里的 uvs[0..8]（未乘 scaleU/scaleV，用像素值）。"""
    return [
        u, u + dz, u + dz + dx, u + dz + dx + dx,
        u + dz + dx + dz, u + dz + dx + dz + dx,
        v, v + dz, v + dz + dy,
    ]


def upstream_rects(u, v, dx, dy, dz, mirrored):
    """按 compile() 的顶点赋值推出每面的 u/v 区间（min/max，忽略方向）。"""
    uvs = upstream_uvs(u, v, dx, dy, dz)
    order = UV_ORDER_MIRRORED if mirrored else UV_ORDER_NO_MIRROR
    out = {}
    for i, (a, b, c, d) in enumerate(order):
        # 顶点0 u=uvs[b] v=uvs[c]; 顶点2 u=uvs[a] v=uvs[d]
        xs = (uvs[a], uvs[b])
        ys = (uvs[c], uvs[d])
        out[FACE_ORDER[i]] = (min(xs), max(xs), min(ys), max(ys))
    return out


def rect_of_face(face):
    """per-face UV -> (umin, umax, vmin, vmax)，兼容负 uv_size。"""
    u, v = face["uv"][0], face["uv"][1]
    w, h = face["uv_size"][0], face["uv_size"][1]
    x0, x1 = u, u + w
    y0, y1 = v, v + h
    return (min(x0, x1), max(x0, x1), min(y0, y1), max(y0, y1))


def main() -> int:
    print("=== v102 渲染层离线校验 ===\n")

    # ------------------------------------------------------------------
    print("[1] 武器挂点（上游 GeoLocatorType.RIGHT_HAND / LEFT_HAND）")
    index = json.loads((RES / "touhou_little_maid/maid_models.json").read_text("utf-8"))
    models = index["models"]

    def res_path(rl):
        ns, p = rl.split(":", 1)
        return RES / ns / p

    def bone_names(geo):
        names = set()

        def walk(bs):
            for b in bs:
                names.add(b.get("name", ""))
                walk(b.get("children") or [])

        walk(geo.get("bones") or [])
        return names

    gecko = [m for m in models if m.get("kind") == "GECKO"]
    bedrock = [m for m in models if m.get("kind") == "BEDROCK"]
    with_loc = 0
    for m in gecko:
        g = res_path(m["geo"])
        if not g.is_file():
            continue
        try:
            from maid_geometry import compatibility_view
            geo = compatibility_view(json.loads(g.read_text("utf-8")))["minecraft:geometry"][0]
            names = bone_names(geo)
            if "RightHandLocator" in names and "LeftHandLocator" in names:
                with_loc += 1
        except Exception:
            pass
    check(f"GECKO 模型 {len(gecko)} 个", len(gecko) == 27, f"实际 {len(gecko)}")
    check(f"其中带左右手 locator 的 {with_loc} 个", with_loc == len(gecko),
          f"实际 {with_loc}/{len(gecko)}")

    layer = (JAVA / "LayerMaidEquipment.java").read_text("utf-8")
    check("候选表含 RightHandLocator", '"RightHandLocator"' in layer)
    check("候选表含 LeftHandLocator", '"LeftHandLocator"' in layer)
    check("按 Def.kind 分两套挂点", "boolean gecko = def != null && !def.isBedrock()" in layer)
    check("GECKO 分支对齐上游 translate(0,-0.0625,-0.1)",
          "GlStateManager.translate(0.0F, -0.0625F, -0.1F);" in layer)
    # 按分支切片判定：全文计数会被 renderBackpack 里的 180°Y 污染
    rh = layer[layer.index("private void renderHeldItem"):]
    gi = rh.index("if (gecko) {")
    ge = rh.index("} else {", gi)
    gecko_seg, bed_seg = rh[gi:ge], rh[ge:rh.index("GlStateManager.scale", ge)]
    check("GECKO 分支只有 -90°X、没有 180°Y",
          "rotate(-90.0F, 1.0F, 0.0F, 0.0F);" in gecko_seg
          and "rotate(180" not in gecko_seg)
    check("BEDROCK 分支保留上游的 -90°X + 180°Y",
          "rotate(-90.0F, 1.0F, 0.0F, 0.0F);" in bed_seg
          and "rotate(180.0F, 0.0F, 1.0F, 0.0F);" in bed_seg)
    check("positioning 字段真正被读取（骨骼缺失也走定位语义）",
          "hand == null || hand.positioning" in layer)
    # v151 起握持点直接取骨骼链矩阵（不再二次 transform rotationPoint）。
    check("handFrame 用骨骼链矩阵作握持点（v151 语义）",
          "private HandFrame handFrame(" in layer
          and "new javax.vecmath.Matrix4f(ms.getModelMatrix())" in layer)
    # v152：定位骨骼判据只认骨骼名，不再用「无 cube」兜底 ——
    # clownpiece / yuugen_magan 的 armRight 是空容器（pivot 就是肩关节），
    # 按 noCubes 判会把物品挂到肩上。
    check("定位骨骼只认骨骼名（noCubes 不再参与判定）",
          "namedLocator || handBone" in layer and "noCubes" not in layer)

    # ------------------------------------------------------------------
    print("\n[2] Box UV 镜像：上游表 / Python / Java 三方比对")
    sys.path.insert(0, str(ROOT / "tools"))
    from convert_boxuv_to_perface import expand  # noqa: E402

    U, V, DX, DY, DZ = 10.0, 20.0, 4, 6, 3
    for mirrored in (False, True):
        want = upstream_rects(U, V, DX, DY, DZ, mirrored)
        got = {k: rect_of_face(f) for k, f in
               expand(U, V, DX, DY, DZ, mirrored).items()}
        tag = "MIRRORED" if mirrored else "NO_MIRROR"
        bad = [k for k in want if want[k] != got.get(k)]
        check(f"Python expand({tag}) 与上游 UV_ORDER 逐面一致", not bad,
              f"不一致面 {bad}: want={[want[k] for k in bad]} got={[got.get(k) for k in bad]}")

    # normal 立方体必须与上游 uvOrder 逐面一致（v114 定案布局）。
    # v114 按真机 GeoDump 修正了 v97 的两处错误：① UP 面垂直翻转
    # （上游 uvOrder[1]={2,3,7,6} 的 v 索引 7->6），写成 v+dz 配 -dz；
    # ② 面名改用 MC 语义 down/up/... 直取。故旧的「与 v97 逐字一致」断言
    # 已在 v114 主动废弃，这里改为锁定 v114 定案值（可由上游 uvs[] 独立推出）。
    normal = expand(U, V, DX, DY, DZ, False)
    v114 = {
        "down":  {"uv": [U + DZ, V],        "uv_size": [DX,  DZ]},
        "up":    {"uv": [U + DZ + DX, V + DZ], "uv_size": [DX, -DZ]},
        "north": {"uv": [U + DZ, V + DZ],   "uv_size": [DX,  DY]},
        "south": {"uv": [U + DZ + DX + DZ, V + DZ], "uv_size": [DX, DY]},
        "west":  {"uv": [U, V + DZ],        "uv_size": [DZ,  DY]},
        "east":  {"uv": [U + DZ + DX, V + DZ], "uv_size": [DZ, DY]},
    }
    check("normal 立方体输出与 v114 定案布局逐字一致（UP 面负高度=上游翻转）",
          normal == v114)

    # 从 Java 源码解析 addFace 表达式并求值，与 Python 比对
    geo_java = (JAVA / "GeoCompat.java").read_text("utf-8")
    body = geo_java[geo_java.index("private static void expandCube"):]
    body = body[:body.index("private static void addFace")]
    mir_part = body[body.index("if (mirror) {"):body.index("} else {")]
    nor_part = body[body.index("} else {"):]

    def parse_faces(segment):
        out = {}
        pat = re.compile(
            r'addFace\(faces,\s*"(\w+)",\s*([^,]+),\s*([^,]+),\s*([^,]+),\s*([^,]+)\);')
        for m in pat.finditer(segment):
            name = m.group(1)
            env = {"u": U, "v": V, "dx": DX, "dy": DY, "dz": DZ}
            vals = []
            for expr in m.groups()[1:]:
                e = expr.strip()
                check_expr = re.sub(r"[^a-zA-Z0-9_+\- ]", "", e)
                vals.append(float(eval(check_expr, {"__builtins__": {}}, env)))
            out[name] = (vals[0], vals[1], vals[2], vals[3])
        return out

    jf_mir, jf_nor = parse_faces(mir_part), parse_faces(nor_part)

    def java_rect(t):
        u, v, w, h = t
        return (min(u, u + w), max(u, u + w), min(v, v + h), max(v, v + h))

    for tag, jf, mirrored in (("NO_MIRROR", jf_nor, False), ("MIRRORED", jf_mir, True)):
        want = upstream_rects(U, V, DX, DY, DZ, mirrored)
        check(f"Java expandCube({tag}) 解析出 6 个面", len(jf) == 6, f"实际 {len(jf)}")
        bad = [k for k in want if want[k] != java_rect(jf[k])] if len(jf) == 6 else list(want)
        check(f"Java expandCube({tag}) 与上游 UV_ORDER 逐面一致", not bad,
              f"不一致 {bad}")
        py = {k: rect_of_face(f) for k, f in expand(U, V, DX, DY, DZ, mirrored).items()}
        check(f"Java / Python {tag} 同构",
              len(jf) == 6 and all(java_rect(jf[k]) == py[k] for k in py))

    check("Java 读取 cube.mirror", 'cube.get("mirror").getAsBoolean()' in geo_java)
    check("convert_doc 传入 mirror", "bool(cube.get(\"mirror\", False))" in
          (ROOT / "tools/convert_boxuv_to_perface.py").read_text("utf-8"))

    # 构建期修正：内置 1030 个 mirror per-face cube 必须已是 MIRRORED 布局
    sys.path.insert(0, str(ROOT / "tools"))
    from fix_mirror_perface_v102 import recover_no_mirror  # noqa: E402
    GEO_DIR = RES / "touhou_little_maid/models/entity"
    stale = corrected = degenerate = 0
    for p in sorted(GEO_DIR.glob("*.json")):
        doc = json.loads(p.read_text("utf-8"))
        for geo in doc.get("minecraft:geometry", []):
            if not isinstance(geo, dict):
                continue

            def walk_pf(bones):
                nonlocal stale, corrected, degenerate
                for b in bones:
                    for c in b.get("cubes") or []:
                        # v114 后所有镜像 per-face cube 都已写成 mirror=false
                        # + 负 uv_size（不依赖 SauriaLib 的 mirror 几何分支）。
                        # 旧脚本只统计 mirror=true 的 cube，导致修复后 corrected 恒为 0。
                        # 这里直接按「是否带负 uv_size」判定 v114 镜像修复产物。
                        if not isinstance(c.get("uv"), dict):
                            continue  # Box UV 走运行时 expandCube，不在此统计
                        neg = any(f.get("uv_size", [0])[0] < 0
                                  for f in c["uv"].values() if isinstance(f, dict))
                        if neg:
                            corrected += 1
                        elif c.get("mirror") and recover_no_mirror(c) is not None:
                            stale += 1  # 仍是 v97 NO_MIRROR 且 mirror=true 的残留
                        else:
                            degenerate += 1  # dx=dz=0 薄片 / 正常正面
                    walk_pf(b.get("children") or [])

            walk_pf(geo.get("bones") or [])
    check("per-face cube 无 v97 NO_MIRROR 镜像残留（未转负 uv_size）",
          stale == 0, f"残留 {stale} 个未修正")
    check("镜像面使用负 uv_size 表达水平翻转（v114 定案）", corrected > 0,
          f"负 uv_size cube {corrected}")
    print(f"       v114 负 uv_size cube {corrected} 个 / 其它 {degenerate} 个 / 残留 {stale} 个")

    # 统计受影响的镜像立方体
    mirror_box = mirror_face = 0
    mirror_models = set()
    for m in models:
        g = res_path(m["geo"])
        if not g.is_file():
            continue
        try:
            from maid_geometry import compatibility_view
            geo = compatibility_view(json.loads(g.read_text("utf-8")))["minecraft:geometry"][0]
        except Exception:
            continue

        def walk(bs):
            nonlocal mirror_box, mirror_face
            for b in bs:
                for c in b.get("cubes") or []:
                    if c.get("mirror"):
                        if isinstance(c.get("uv"), list):
                            mirror_box += 1
                        else:
                            mirror_face += 1
                        mirror_models.add(m["model_id"])
                walk(b.get("children") or [])

        walk(geo.get("bones") or [])
    # v116：口径已换。v102 时这里的断言是「镜像 Box UV cube 必须 > 0」——
    # 那是在「Box UV 还要留给 SauriaLib 展开、只能靠 v102 事后修镜像」的前提下
    # 写的。现在 Box UV 已在构建期**全量**展开成 per-face（v116 补跑了漏掉的
    # 63 个文件 / 6000 个 cube，含默认模型 winefox），镜像一律用负 uv_size 表达，
    # 「镜像 Box UV cube」必然为 0。继续断言 > 0 会变成永久红灯噪音。
    # 新的正确口径：**Box UV 一个都不许剩**。
    check("内置几何兼容视图已无 Box UV 残留（v116 全量展开）", mirror_box == 0,
          f"残留 {mirror_box} 个，跑 tools/convert_boxuv_to_perface.py")
    print(f"       Box UV 残留: {mirror_box} 个；"
          f"原生 per-face 镜像 cube: {mirror_face} 个（用负 uv_size 表达，不改）")

    # ------------------------------------------------------------------
    print("\n[3] 皮肤资源一致性")
    missing = [(m["model_id"], k) for m in models for k in ("geo", "texture")
               if not res_path(m[k]).is_file()]
    check("234 个模型的 geo/texture 路径全部存在", not missing, str(missing[:3]))

    # 净化幂等（delay import，numpy 缺失时跳过而不判失败）
    try:
        import numpy as np
        from PIL import Image
        from tlm_image_clean import clean_rgba
        paths = sorted({res_path(m["texture"]) for m in models})
        dirty = []
        for p in paths:
            im = Image.open(p).convert("RGBA")
            a = np.asarray(im, dtype=np.uint8)
            out, _ = clean_rgba(im)
            b = np.asarray(out, dtype=np.uint8)
            if (a != b).any():
                dirty.append(p.name)
        check(f"{len(paths)} 张清单贴图净化幂等（透明区无残留杂色）", not dirty,
              str(dirty[:3]))
    except ImportError as e:
        print(f"  SKIP 净化幂等（缺 {e}）")

    # description 尺度与 UV 上限相容（UV 按 description 归一化，见 GeoCube）
    oversize = []
    for m in models:
        g = res_path(m["geo"])
        if not g.is_file():
            continue
        try:
            from maid_geometry import compatibility_view
            geo = compatibility_view(json.loads(g.read_text("utf-8")))["minecraft:geometry"][0]
        except Exception:
            continue
        desc = geo.get("description") or {}
        if "texture_width" not in desc or "texture_height" not in desc:
            oversize.append(m["model_id"])
    check("全部 geo 都带 description.texture_width/height", not oversize, str(oversize[:3]))

    print(f"\n=== 合计 {PASS} 通过 / {FAIL} 失败 ===")
    return 1 if FAIL else 0


if __name__ == "__main__":
    raise SystemExit(main())
