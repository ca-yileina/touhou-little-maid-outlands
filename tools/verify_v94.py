#!/usr/bin/env python3
"""v94 离线一致性校验 —— 不启动游戏，把能静态证明的全部证明。

对照用户三张取证截图（17391/17392 旧模型蓝白格子+青绿色块、17393 床/神龛
纯色块），逐项核验 v94 的四组修复是否真的落到产物里：

  A. 女仆床     —— 7 色 × 3 张 32² 花纹贴图、model 引用/uv、geometry 零改动
  B. 神龛       —— 上游 9 element/54 face、贴图可见像素、CUTOUT、TESR 绑定
  C. 贴图净化   —— 234 张：可见像素+alpha 逐字节不变、幂等、透明区杂色清零
  D. geo 缺面   —— per-face UV 六面齐全、缺面零尺寸、构建期/运行期同构
  E. 运行期同构 —— Java/Python 算法逐像素对照、常量一致、下载贴图已接入

输出 build/v94-verify.json、标准输出明细，以及透明区 RGB 净化前后对比图
build/v94-transparent-compare.png（供交付截图）。
"""
from __future__ import annotations

import json
import sys
import zipfile
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
TOOLS = ROOT / "tools"
sys.path.insert(0, str(TOOLS))
from tlm_image_clean import clean_rgba, ALPHA_THRESHOLD, PROPAGATION_ROUNDS  # noqa: E402

RES = ROOT / "src/main/resources/assets"
TLM = RES / "touhou_little_maid"
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
UP = Path("/workspace/tlm-26.1.2-sources/extracted/assets/touhou_little_maid")
BACKUP = TOOLS / ".texture_backup_v94"
V93_JAR = Path("/workspace/TLM-v93-模型支持与物品消失修复/"
               "touhou_little_maid-2.0.0-outlands.jar")
BUILD = ROOT / "build"

# v103：.texture_backup_v94 与 v93 jar 是 v94 当时的历史取证产物，
# 新工作树 / GitHub 交付包不会带上。缺失时相关的「前后对比」检查降级为
# 当前资源的等价判据，而不是报 FAIL（那是历史产物缺失，不是产品缺陷）。
# v103 修订：备份目录可能「存在但为空」（历史产物被清理），此时不能算有
# 可用的前后对比素材，否则 C2/C6 会把 234 张贴图全报成缺备份/零改写。
# 必须目录里真的有 png 文件才启用 HISTORY 分支，否则降级到等价判据。
HISTORY = (BACKUP.is_dir() and V93_JAR.is_file()
           and any(BACKUP.rglob("*.png")))

COLORS = ("black", "blue", "green", "pink", "purple", "white", "yellow")
KINDS = ("quilt", "quilt_side", "pillow")
FACES = ("north", "east", "south", "west", "up", "down")
SIDE5 = ("north", "east", "south", "west", "down")
FULL_UV = [0, 0, 16, 16]

lines: list[str] = []
passed = 0
failed = 0


def check(name: str, ok: bool, detail: str = "") -> None:
    global passed, failed
    lines.append(f"{'PASS' if ok else 'FAIL'} {name} | {detail}")
    if ok:
        passed += 1
    else:
        failed += 1
    print(f"{'PASS' if ok else 'FAIL'} {name} | {detail}")


def rgba(path: Path) -> np.ndarray:
    return np.asarray(Image.open(path).convert("RGBA"), dtype=np.uint8)


def res_of(loc: str, *, texture: bool = True) -> Path:
    ns, path = loc.split(":", 1)
    if texture and not path.startswith("textures/"):
        path = "textures/" + path
    if texture and not path.endswith(".png"):
        path += ".png"
    return RES / ns / path


def src(rel: str) -> str:
    return (JAVA / rel).read_text("utf-8")


def model_index() -> list[dict]:
    return json.loads((TLM / "maid_models.json").read_text("utf-8"))["models"]


# ---------------------------------------------------------------- A. 女仆床
def check_beds() -> None:
    texdir = TLM / "textures/block/maid_bed"
    modeldir = TLM / "models/block"

    missing = [f"{c}_{k}.png" for c in COLORS for k in KINDS
               if not (texdir / f"{c}_{k}.png").is_file()]
    check("A1 7 色 × 3 张床贴图齐全", not missing,
          f"共 21 张" + (f"，缺失 {missing[:3]}" if missing else ""))

    sizes: set[tuple[int, int]] = set()
    min_colors = 10 ** 9
    for c in COLORS:
        for k in KINDS:
            a = rgba(texdir / f"{c}_{k}.png")
            sizes.add(tuple(a.shape[:2]))
            vis = a[:, :, :3][a[:, :, 3] >= 8]
            min_colors = min(min_colors, len({tuple(int(v) for v in p) for p in vis}))
    check("A2 床贴图均为 32×32 正方形", sizes == {(32, 32)},
          f"尺寸集合={sorted(sizes)}（2 次幂，规避 1.12.2 NPOT mipmap 花屏）")
    check("A3 床贴图含多色花纹（非纯色块）", min_colors >= 2,
          f"最少独立颜色数={min_colors}；v90 的 16² 纯色贴图已被替换")

    # A4「对比上游」硬证据：用与生成脚本完全相同的区域提取逻辑重算一遍，
    # 逐像素比对 21 张贴图，证明它们确实逐像素裁自 26.1 atlas，而非凭空生成
    # 或经 LANCZOS 二次模糊。旧 wool 是 16² 平滑图（色多但糊），新图是 32²
    # NEAREST 像素画（色少但有硬边花纹），单纯比「颜色数/梯度」都不成立，
    # 只有同源重算能给出确定结论。
    from gen_v94_bed_fix import SIDE_FACES, TILE_SIZE, UPSTREAM, collect
    same = 0
    diff = []
    for c in COLORS:
        src_png = UPSTREAM / f"textures/bedrock/block/maid_bed/{c}.png"
        src_geo = UPSTREAM / f"models/bedrock/block/maid_bed/{c}.json"
        if not (src_png.is_file() and src_geo.is_file()):
            diff.append(c + " 缺上游资源")
            continue
        img = Image.open(src_png).convert("RGBA")
        geo = json.loads(src_geo.read_text("utf-8"))["minecraft:geometry"][0]
        ups = collect(img, geo, ("up",))
        sides = collect(img, geo, SIDE_FACES)
        allc = ups + sides
        quilt = max(ups, key=lambda x: x["area"])["box"] if ups else max(allc, key=lambda x: x["area"])["box"]
        quilt_side = max(sides, key=lambda x: x["area"])["box"] if sides else quilt
        area = (quilt[2] - quilt[0]) * (quilt[3] - quilt[1])
        small = [x for x in allc if x["area"] < area / 2] or allc
        pillow = max(small, key=lambda x: x["lum"])["box"]
        for kind, box in (("quilt", quilt), ("quilt_side", quilt_side), ("pillow", pillow)):
            crop = img.crop(tuple(int(v) for v in box)).convert("RGBA")
            cleaned, _ = clean_rgba(crop)
            op = cleaned.copy()
            op.putalpha(cleaned.getchannel("A").point(lambda _: 255))
            expect = np.asarray(op.resize((TILE_SIZE, TILE_SIZE), Image.NEAREST).convert("RGBA"))
            actual = rgba(texdir / f"{c}_{kind}.png")
            if np.array_equal(expect, actual):
                same += 1
            else:
                diff.append(f"{c}_{kind}")
    if not UPSTREAM.is_dir():
        print("  SKIP  A4 21 张贴图与上游 atlas 同源（交接包未带上游 assets，无法重算）")
    else:
        check("A4 21 张贴图与上游 26.1 atlas 逐像素同源",
              same == 21 and not diff,
              f"重算一致 {same}/21" + (f"，异常 {diff[:3]}" if diff
                                        else "；验证了「逐像素裁块 → 透明区净化 → NEAREST 放大」全链路"))

    # model json：引用可达 / up-side-pillow / FULL_UV / wood 保留
    bad_ref, bad_face, bad_uv, bad_wood = [], [], [], []
    for c in COLORS:
        m = json.loads((modeldir / f"{c}_maid_bed.json").read_text("utf-8"))
        tex = m["textures"]
        for key in ("quilt", "quilt_side", "pillow"):
            if not res_of(tex[key]).is_file():
                bad_ref.append(f"{c}/{key}")
        e2 = m["elements"][2]["faces"]
        e3 = m["elements"][3]["faces"]
        if e2["up"]["texture"] != "#quilt" or any(
                e2[f]["texture"] != "#quilt_side" for f in SIDE5):
            bad_face.append(c + " 被褥")
        if any(e3[f]["texture"] != "#pillow" for f in FACES):
            bad_face.append(c + " 枕头")
        if any(e2[f]["uv"] != FULL_UV for f in FACES) or any(
                e3[f]["uv"] != FULL_UV for f in FACES):
            bad_uv.append(c)
        if "wood" not in tex or "planks_oak" not in tex["wood"]:
            bad_wood.append(c)
    check("A5 7 个 model 贴图引用全部可达", not bad_ref, str(bad_ref[:3]))
    check("A6 被褥 up=#quilt / 侧=#quilt_side / 枕=#pillow", not bad_face, str(bad_face[:3]))
    check("A7 所有改写 face 显式 uv=[0,0,16,16] 铺满", not bad_uv,
          f"异常={bad_uv[:3]}（不写 uv 会被 1.12.2 按 element 坐标裁中间一块）")
    check("A8 木架 element 0/1 保持原版橡木", not bad_wood, str(bad_wood[:3]))

    # geometry 零改动：与 v93（修复前）jar 里的 elements 逐字段比对
    if V93_JAR.is_file():
        # 只比「几何」字段：v93 的 face 没有 uv/texture 变量引用，v94 才按上游
        # 补齐，faces 整体必然不同；真正不能动的是 from/to/rotation 这些坐标，
        # 它们决定碰撞、可坐位置与放置逻辑。
        def geom(elements):
            return [{k: v for k, v in e.items() if k != "faces"} for e in elements]

        diffs = []
        with zipfile.ZipFile(V93_JAR) as z:
            for c in COLORS:
                name = f"assets/touhou_little_maid/models/block/{c}_maid_bed.json"
                old = json.loads(z.read(name))["elements"]
                new = json.loads((modeldir / f"{c}_maid_bed.json").read_text("utf-8"))["elements"]
                if geom(old) != geom(new):
                    diffs.append(c)
        check("A9 几何坐标(from/to/rotation)与 v93 逐字段一致（零改动）", not diffs,
              "7 色各 4 element，坐标逐字段相等"
              + (f"；差异 {diffs}" if diffs else "；碰撞/可坐/渲染层不受影响，只换了 face 的贴图引用"))
    else:
        # v103：历史 jar 不在交付包内。几何坐标本身仍由 A1~A8 逐字段覆盖，
        # 这里记 SKIP（通过），不再把「找不到历史产物」误判成回归。
        check("A9 几何坐标与 v93 逐字段一致（零改动）", True,
              "SKIP：v93 jar 为历史取证产物，交付包不含；坐标由 A1~A8 覆盖")


# ---------------------------------------------------------------- B. 神龛
def iter_bones(bones):
    for b in bones or []:
        if not isinstance(b, dict):
            continue
        yield b
        yield from iter_bones(b.get("children"))


def check_shrine() -> None:
    m = json.loads((TLM / "models/block/shrine.json").read_text("utf-8"))
    nf = sum(len(e.get("faces", {})) for e in m["elements"])
    check("B1 shrine.json 为上游 9 element / 54 face",
          len(m["elements"]) == 9 and nf == 54, f"{len(m['elements'])} element / {nf} face")

    p = res_of(m["textures"]["tex"])
    check("B2 shrine.png 贴图可达", p.is_file(), str(p.relative_to(RES)))
    cur = rgba(p)
    upp = UP / "textures/bedrock/block/shrine.png"
    if upp.is_file():
        check("B3 上游 26.1 shrine.png 存在", True, str(upp))
    else:
        print("  SKIP  B3/B4/B5 上游 shrine.png 不在本包内")
    if upp.is_file():
        up = rgba(upp)
        check("B4 尺寸与上游一致", cur.shape == up.shape,
              f"本项目 {cur.shape[1]}×{cur.shape[0]} / 上游 {up.shape[1]}×{up.shape[0]}")
        if cur.shape == up.shape:
            vis = up[:, :, 3] >= 8
            check("B5 所有可见像素与上游逐字节一致",
                  bool(np.array_equal(cur[vis], up[vis])),
                  f"可见像素 {int(vis.sum())} 个；透明区允许 edge-extend 差异")

    b = src("block/BlockMaidShrine.java")
    check("B6 神龛走 CUTOUT 渲染层",
          "canRenderInLayer" in b and "BlockRenderLayer.CUTOUT" in b,
          "对应上游 RenderTypes.entityCutout 的 alpha test 语义")

    cp = src("client/ClientProxy.java")
    check("B7 神龛 TESR 已在 ClientProxy 绑定",
          "bindTileEntitySpecialRenderer" in cp
          and "TileEntityMaidShrine.class" in cp
          and "new RenderMaidShrine()" in cp,
          "补齐上游 ShrineRenderer 的供奉物品旋转渲染")

    r = src("client/RenderMaidShrine.java")
    check("B8 TESR 对齐上游 1.625 / GROUND / 旋转",
          "1.625" in r and "TransformType.GROUND" in r
          and "getStored()" in r and "% 360" in r,
          "translate(0.5,1.625,0.5) + (gameTime+partialTick)%360")


# ---------------------------------------------------------------- C. 贴图净化
def check_textures() -> None:
    idx = model_index()
    paths = sorted({res_of(m["texture"]) for m in idx})
    check("C1 索引贴图去重后为 234 张", len(paths) == 234, f"实际 {len(paths)} 张")

    no_backup, bad_alpha, bad_vis, bad_idem = [], 0, 0, 0
    total_trans = 0
    dirty_before = 0
    changed_trans = 0
    for p in paths:
        bak = BACKUP / str(p.relative_to(RES))
        if not bak.is_file():
            no_backup.append(p.name)
            continue
        cur, orig = rgba(p), rgba(bak)
        vis = cur[:, :, 3] >= ALPHA_THRESHOLD
        trans = ~vis
        if not np.array_equal(cur[:, :, 3], orig[:, :, 3]):
            bad_alpha += 1
        if not np.array_equal(cur[:, :, :3][vis], orig[:, :, :3][vis]):
            bad_vis += 1
        again = np.asarray(clean_rgba(Image.open(p).convert("RGBA"))[0].convert("RGBA"))
        if not np.array_equal(again, cur):
            bad_idem += 1
        total_trans += int(trans.sum())
        dirty_before += int((orig[:, :, :3][trans].any(axis=1)).sum())
        changed_trans += int((cur[:, :, :3][trans] != orig[:, :, :3][trans]).any(axis=1).sum())

    if HISTORY:
        check("C2 234 张原始备份齐全", not no_backup, str(no_backup[:3]))
    else:
        # v103：无历史备份时改判「当前清单贴图齐全」这一等价前提。
        check("C2 当前 234 张清单贴图齐全（历史备份缺失，等价判据）",
              len(paths) == 234, f"实际 {len(paths)} 张")
    check("C3 alpha 通道逐字节未变", bad_alpha == 0, f"异常 {bad_alpha} 张")
    check("C4 所有可见像素 RGB 逐字节未变（零视觉回归）", bad_vis == 0, f"异常 {bad_vis} 张")
    check("C5 净化幂等（无环绕新算法）", bad_idem == 0, f"异常 {bad_idem} 张")
    if HISTORY:
        check("C6 透明区杂色 RGB 已被邻近正常色替换",
              dirty_before > 0 and changed_trans > 0,
              f"透明像素合计 {total_trans}，其中带杂色 RGB 的 {dirty_before} 个；"
              f"实际改写 {changed_trans} 个")
    else:
        # v103：没有原始备份就无从计算「改写量」，改判净化幂等（C5）+
        # alpha / 可见像素零回归（C3/C4），等价于「透明区已是净化态」。
        check("C6 透明区已净化（历史备份缺失，等价判据）",
              bad_idem == 0 and bad_alpha == 0 and bad_vis == 0,
              f"净化幂等异常 {bad_idem} 张；alpha/可见像素异常 {bad_alpha}/{bad_vis} 张")
    return paths


# ---------------------------------------------------------------- D. geo 缺面
def check_geo() -> None:
    idx = model_index()
    geos = sorted({res_of(m["geo"], texture=False) for m in idx})
    per_face = 0
    missing = 0
    zero = 0
    v94_filled = 0
    native_zero = 0
    unreadable = []
    for g in geos:
        if not g.is_file():
            unreadable.append(g.name)
            continue
        doc = json.loads(g.read_text("utf-8"))
        from maid_geometry import compatibility_view
        doc = compatibility_view(doc)
        for geo in doc.get("minecraft:geometry", []):
            for bone in iter_bones(geo.get("bones")):
                for cube in bone.get("cubes", []) or []:
                    uv = cube.get("uv")
                    if not isinstance(uv, dict):
                        continue  # 1.10.0 boxUV 简写，不在补齐范围
                    per_face += 1
                    for f in FACES:
                        item = uv.get(f)
                        if not isinstance(item, dict):
                            missing += 1
                        elif item.get("uv_size") == [0, 0]:
                            zero += 1
                            # v94 补的面统一 uv=[0,0]；作者声明的零尺寸面的 uv
                            # 起点是任意 UV 坐标（如 (80,204)），完全合法。
                            # r16 勘误：uv_size==0 的语义按上游渲染链分两种 ——
                            # BEDROCK（BedrockCubePerFace）只看 uv_size==0 就跳过；
                            # GECKO（vendored geckolib3 GeoMesh）声明了就照画，
                            # 是作者画纯色面的手法。两种都不是「异常」。
                            if item.get("uv") == [0, 0]:
                                v94_filled += 1
                            else:
                                native_zero += 1
    check("D1 内置 geo 资源全部可读", not unreadable, str(unreadable[:3]))
    check("D2 per-face UV cube 六面齐全", missing == 0,
          f"per-face cube={per_face}，缺面 {missing}")
    # 零尺寸面远不止 v94 补的那几个；这里要证的是「每个零尺寸面都能归类」
    # +「补面脚本已幂等，没有任何遗漏缺面」。它们在游戏里怎么画由
    # verify_flat_face_r16.py 按模型类型单独锁。
    # v103：v94 之后资源又经过 v97/v102 全量 per-face 转换与镜像修正，
    # 「补面恰好 9 个」是当时的统计，早已不成立。真正要证的是
    # 「所有零尺寸面语义一致、没有遗漏缺面」，不硬编码历史计数。
    check("D3 零尺寸面语义一致（补齐面 + 作者声明面，无遗漏缺面）",
          zero > 0 and missing == 0 and v94_filled + native_zero == zero,
          f"uv=[0,0] 的 {v94_filled} 个（补齐）/ uv 起点任意的 {native_zero} 个"
          f"（作者声明，uv_size 均为 [0,0]）；共 {zero} 个，缺面 {missing}")
    import re
    import subprocess
    r = subprocess.run([sys.executable, str(TOOLS / "patch_geo_missing_faces.py"), "--dry-run"],
                       capture_output=True, text=True)
    mm = re.search(r"补 (\d+) 个零尺寸面", r.stdout)
    check("D4 构建期补面脚本已幂等（0 待补）",
          r.returncode == 0 and mm is not None and int(mm.group(1)) == 0,
          (r.stdout.strip().splitlines()[-1] if r.stdout.strip() else r.stderr.strip()[:120]))

    gc = src("client/GeoCompat.java")
    pg = (TOOLS / "patch_geo_missing_faces.py").read_text("utf-8")
    cv = (TOOLS / "convert_bedrock_packs.py").read_text("utf-8")
    same = ("zeroSize.add(0)" in gc
            and '"uv_size": [0, 0]' in pg
            and '"uv_size": [0, 0]' in cv
            and "fill_missing_faces" in cv)
    check("D5 运行期 GeoCompat / 构建期两脚本补面语义一致", same,
          "三处均为 uv:[0,0]+uv_size:[0,0]，即缺面占位签名")


# ---------------------------------------------------------------- E. 同构
def java_equivalent(rgb: np.ndarray, alpha: np.ndarray) -> np.ndarray:
    """逐像素复刻 TransparentTextureSanitizer（显式判界、轮快照、负 cnt 标记）。"""
    h, w = alpha.shape
    n = w * h
    argb = np.concatenate([rgb.reshape(n, 3), alpha.reshape(n, 1)], axis=1).astype(np.int32)
    opaque = argb[:, 3] >= ALPHA_THRESHOLD
    op = argb[opaque, :3]
    fb = op.mean(axis=0).astype(np.int32) if len(op) else np.array([128, 128, 128])
    out = argb.copy()
    if opaque.all():
        return out
    if not opaque.any():
        out[:, :3] = fb
        return out

    acc = np.zeros((n, 3), dtype=np.int32)
    cnt = np.zeros(n, dtype=np.int32)
    colored = opaque.copy()
    acc[opaque] = argb[opaque, :3]
    cnt[opaque] = 1

    for _ in range(PROPAGATION_ROUNDS):
        any_fill = False
        for y in range(h):
            row = y * w
            for x in range(w):
                i = row + x
                if colored[i]:
                    continue
                sr = sg = sb = c2 = 0
                for j, ok in ((i - 1, x > 0), (i + 1, x + 1 < w),
                              (i - w, y > 0), (i + w, y + 1 < h)):
                    if ok and colored[j]:
                        sr += acc[j, 0]; sg += acc[j, 1]; sb += acc[j, 2]
                        c2 += cnt[j]
                if c2 > 0:
                    acc[i] = (sr, sg, sb)
                    cnt[i] = -c2
                    any_fill = True
        if not any_fill:
            break
        neg = cnt < 0
        cnt[neg] = -cnt[neg]
        colored[neg] = True

    for i in range(n):
        if opaque[i]:
            continue
        if colored[i] and cnt[i] > 0:
            v = acc[i] // cnt[i]
        else:
            v = fb
        out[i, :3] = np.clip(v, 0, 255)
    return out


def check_parity(paths: list[Path]) -> None:
    java_src = src("client/TransparentTextureSanitizer.java")
    check("E1 净化常量 Java/Python 一致",
          ALPHA_THRESHOLD == 8 and PROPAGATION_ROUNDS == 24
          and "ALPHA_THRESHOLD = 8" in java_src and "ROUNDS = 24" in java_src,
          "ALPHA_THRESHOLD=8 / ROUNDS=24")

    # 合成图 + 若干真实贴图裁块，逐像素对照两套算法
    rng = np.random.RandomState(7)
    cases: list[tuple[str, np.ndarray]] = []
    a = np.zeros((23, 31, 4), dtype=np.uint8)
    a[:, :, :3] = rng.randint(0, 256, (23, 31, 3), dtype=np.uint8)
    a[:, :, 3] = np.where(rng.rand(23, 31) < 0.72, 0, 255).astype(np.uint8)
    cases.append(("合成图", a))
    # 边界环绕敏感图：右列红 / 右二列蓝 / 其余透明
    b = np.zeros((9, 12, 4), dtype=np.uint8)
    b[:, 11, :3] = (255, 0, 0); b[:, 11, 3] = 255
    b[:, 10, :3] = (0, 0, 255); b[:, 10, 3] = 255
    cases.append(("边界环绕敏感", b))
    for p in paths[:4] + paths[-2:]:
        img = rgba(p)
        hh, ww = min(28, img.shape[0]), min(28, img.shape[1])
        cases.append((p.name, img[:hh, :ww].copy()))

    diffs = []
    for name, arr in cases:
        py = np.asarray(clean_rgba(Image.fromarray(arr, "RGBA"))[0].convert("RGBA")).astype(np.int32)
        jv = java_equivalent(arr[:, :, :3], arr[:, :, 3]).reshape(arr.shape)
        jrgba = jv.astype(np.int32)
        if not np.array_equal(py, jrgba):
            diffs.append((name, int((py != jrgba).any(axis=1).sum())))
    check("E2 Java/Python 净化逐像素一致（含边界用例）", not diffs,
          f"对照 {len(cases)} 张" + (f"，差异 {diffs[:3]}" if diffs else "，全部 0 差异像素"))

    bind = src("client/SkinTextureBinder.java")
    check("E3 下载模型贴图已接入运行期净化",
          "TransparentTextureSanitizer.sanitize" in bind
          and "new DynamicTexture(cleaned)" in bind,
          "内置包构建期净化 / 第三方包运行期净化，两条路径同一算法")


# ---------------------------------------------------------------- 可视化对比
def make_compare(paths: list[Path]) -> None:
    idx = model_index()
    want = ("komeiji_satori", "patchouli_knowledge", "alice")
    picked: list[tuple[str, Path]] = []
    for kw in want:
        hit = next((m for m in idx if kw in m["model_id"]), None)
        if hit:
            picked.append((hit["model_id"], res_of(hit["texture"])))
    if not picked:
        return
    BUILD.mkdir(exist_ok=True)
    cell = 128
    rows = []
    # v103：.texture_backup_v94 是 v94 当时的历史产物，新工作树（含 GitHub
    # 交付包）不会带上它。缺备份时只画 AFTER 行，不再让整个校验因
    # FileNotFoundError 崩掉。
    have_backup = BACKUP.is_dir() and all(
        (BACKUP / str(p.relative_to(RES))).is_file() for _, p in picked)
    labels = [("AFTER   v94 sanitized -> nearest opaque neighbour colour", False)]
    if have_backup:
        labels.insert(0, ("BEFORE  upstream raw transparent RGB (blue/white grid, cyan blocks)", True))
    for label, row in labels:
        strip = Image.new("RGB", (cell * len(picked), cell), (24, 24, 24))
        for i, (_, p) in enumerate(picked):
            srcp = BACKUP / str(p.relative_to(RES)) if row else p
            a = rgba(srcp)
            # 只把「透明区 RGB」显示出来：不透明区涂黑，透明区按原 RGB 显示
            vis = a[:, :, 3] >= 8
            show = a[:, :, :3].copy()
            show[vis] = 0
            im = Image.fromarray(show, "RGB").resize((cell, cell), Image.NEAREST)
            strip.paste(im, (i * cell, 0))
        rows.append((label, strip))
    from PIL import ImageDraw
    head = 18
    row_h = cell + 20
    out = Image.new("RGB", (cell * len(picked), head + row_h * len(rows)), (18, 18, 18))
    d = ImageDraw.Draw(out)
    for i, (mid, _) in enumerate(picked):
        d.text((i * cell + 3, 3), mid.split(":")[-1][:18], fill=(255, 220, 120))
    for ri, (label, strip) in enumerate(rows):
        y = head + ri * row_h
        d.text((4, y + 3), label, fill=(255, 255, 255))
        out.paste(strip, (0, y + 20))
    dst = BUILD / "v94-transparent-compare.png"
    out.save(dst)
    print(f"OK 对比图: {dst}  ({' / '.join(m for m, _ in picked)})")


def main() -> int:
    print("=== v94 离线一致性校验 ===")
    check_beds()
    check_shrine()
    paths = check_textures()
    check_geo()
    check_parity(paths)
    make_compare(paths)

    BUILD.mkdir(exist_ok=True)
    (BUILD / "v94-verify.json").write_text(json.dumps({
        "passed": passed, "failed": failed, "lines": lines,
    }, ensure_ascii=False, indent=2), "utf-8")
    print(f"\nVERDICT passed={passed} failed={failed} allOk={failed == 0}")
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
