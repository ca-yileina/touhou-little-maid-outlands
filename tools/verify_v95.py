#!/usr/bin/env python3
"""v95 离线一致性校验 —— 双格女仆床 + 神龛胶片位置。

分组：
  A 双格 Java 契约（BlockMaidBed 源码静态检查）
  B 资源完整性（7 色 x 2 model / 7 blockstate / 28 贴图）
  C 与上游 atlas 逐像素同源（重算裁块，逐字节比对）
  D 神龛胶片渲染参数（高度 / 无额外缩放 / 剔除盒 / 单次绘制）
  E v94 修复未被回归（234 张贴图净化幂等、geo 六面齐、Java/Python 同构）
  F 胶片残留清理防回归（探针 isDead 过滤 / removeEntity / runtime 硬门禁）
  G 历史修复未回归（v92 打开界面丢物品 / v93 模型格式 / v94 贴图净化）
"""

from __future__ import annotations

import json
import re
import sys
from pathlib import Path

import numpy as np
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
from tlm_image_clean import clean_rgba  # noqa: E402
import gen_v95_double_bed as gen  # noqa: E402

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(Path(__file__).resolve().parent))
from paths import UPSTREAM_ASSETS  # noqa: E402
ASSETS = ROOT / "src/main/resources/assets"
RES = ASSETS / "touhou_little_maid"
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
UP = UPSTREAM_ASSETS if UPSTREAM_ASSETS is not None else Path("/nonexistent/upstream-assets")

COLORS = ("black", "blue", "green", "pink", "purple", "white", "yellow")
KINDS = ("quilt_foot", "quilt_head", "quilt_side", "pillow")
PARTS = ("foot", "head")

PASSED = 0
FAILED = 0
REPORT: dict = {"checks": []}


def check(name: str, ok: bool, detail: str = "") -> None:
    global PASSED, FAILED
    if ok:
        PASSED += 1
    else:
        FAILED += 1
    REPORT["checks"].append({"name": name, "ok": bool(ok), "detail": detail})
    print(("PASS " if ok else "FAIL ") + name + (" | " + detail if detail else ""))


def src(rel: str) -> str:
    return (JAVA / rel).read_text("utf-8")


def jload(p: Path):
    return json.loads(p.read_text("utf-8"))


def rgba(p: Path) -> np.ndarray:
    return np.asarray(Image.open(p).convert("RGBA"), dtype=np.uint8)


# ---------------------------------------------------------------- A 双格契约
def group_a() -> None:
    s = src("block/BlockMaidBed.java")
    check("A1 定义 PART(FOOT/HEAD) 与 OCCUPIED 属性",
          "PropertyEnum<Part> PART" in s and "PropertyBool OCCUPIED" in s
          and 'FOOT("foot")' in s and 'HEAD("head")' in s)
    check("A2 createBlockState 含 FACING/PART/OCCUPIED 三属性",
          "new BlockStateContainer(this, FACING, PART, OCCUPIED)" in s)
    check("A3 meta 用 4 bit 编码 facing2+part1+occupied1",
          "meta & 4" in s and "meta & 8" in s and "value |= 4" in s and "value |= 8" in s)
    check("A4 放置时按上游 getHorizontalDirection() 用玩家朝向（不取反）",
          "placer.getHorizontalFacing()" in s and "getHorizontalFacing().getOpposite()" not in s)
    check("A5 setPlacedBy 在 FACING 相邻格生成 HEAD",
          "pos.offset(facing)" in s and 'withProperty(PART, Part.HEAD)' in s
          and "setBlockState(headPos" in s)
    check("A6 放置空间不足会回退并掉物品，不留半张床",
          "setBlockToAir(pos)" in s and "EntityItem" in s and "isCreativeMode" in s)
    check("A7 破坏任一半联动清除另一半",
          "public void breakBlock" in s and "setBlockToAir(other)" in s
          and "Part expected = foot ? Part.HEAD : Part.FOOT" in s)
    check("A8 只有 FOOT 创建 TileEntityJoy（对齐上游单一承载点）",
          "createNewTileEntity" in s and "Part.HEAD\n                ? null" in s.replace("\r", ""))
    check("A9 HEAD 右键转发到 FOOT",
          "onBlockActivated" in s and "Part.FOOT" in s and "target = foot" in s)
    check("A10 坐垫沿 FACING 偏移半格到两格交界",
          "createSit" in s and "getDirectionVec()" in s and "* 0.5D" in s)
    check("A11 形状仍是每格 16x9x16（上游 Block.box(0,0,0,16,9,16)）",
          "9 / 16.0D" in s)

    # blockstate 必须覆盖全部 4 facing x 2 part x 2 occupied = 16 状态
    for c in COLORS:
        bs = jload(RES / f"blockstates/{c}_maid_bed.json")["variants"]
        # 属性名按字母序：facing,occupied,part（与 1.12.2 StateMapperBase 输出一致）
        expected = {f"facing={f},occupied={o},part={p}"
                    for f in ("north", "south", "east", "west")
                    for p in PARTS for o in ("false", "true")}
        if set(bs) != expected:
            check(f"A12 {c} blockstate 覆盖 16 个双格状态", False,
                  f"实际 {len(bs)} 变体，缺失 {expected - set(bs)}")
            break
    else:
        check("A12 7 色 blockstate 均覆盖 4x2x2=16 个双格状态", True,
              "每色 16 变体，无遗漏、无歧义")

    rot_ok = True
    for c in COLORS:
        bs = jload(RES / f"blockstates/{c}_maid_bed.json")["variants"]
        for f, rot in (("south", 0), ("west", 90), ("north", 180), ("east", 270)):
            v = bs[f"facing={f},occupied=false,part=foot"]
            if (rot == 0 and "y" in v) or (rot and v.get("y") != rot):
                rot_ok = False
            h = bs[f"facing={f},occupied=false,part=head"]
            # v96：FOOT/HEAD 都不再画 JSON 长方体，整张床由 RenderMaidBed TESR
            # 绘制；两格共用同一个空模型，FACING 的 y 旋转仍由 blockstate 提供。
            # v129：blockstate 引用补齐 block/ 前缀（对齐上游），此前缺前缀导致
            # 解析到不存在的 models/xxx.json → 紫黑方块。新旧写法都接受。
            if not h["model"].endswith("maid_bed_tesr_empty"):
                rot_ok = False
    check("A13 FOOT/HEAD 共用把 +z 转到 FACING 的 y 旋转（v96 空模型 + TESR）",
          rot_ok, "south=0 west=90 north=180 east=270；两格均指向空模型，几何由 TESR 画")


# ---------------------------------------------------------------- B 资源完整性
def group_b() -> None:
    # v96：v94/v95 的 <color>_maid_bed_foot/head.json 与 28 张 32x32 裁块贴图
    # 作为历史遗留保留在资源树里，但**不再被任何 blockstate 引用**，不参与渲染。
    # 床几何改由 TESR 直接画上游 128x128 Bedrock 网格（见 H 组）。
    legacy_referenced = []
    for c in COLORS:
        bs = jload(RES / f"blockstates/{c}_maid_bed.json")["variants"]
        for key, v in bs.items():
            if v.get("model", "").endswith(("_foot", "_head")):
                legacy_referenced.append(f"{c}:{key}")
        for p in PARTS:
            m = jload(RES / f"models/block/{c}_maid_bed_{p}.json")
            if not m.get("elements"):
                legacy_referenced.append(f"{c}_{p}: 遗留 model 无 elements")
    check("B1 v94/v95 遗留 JSON 长方体 model 不再参与渲染（v96 TESR 接管）",
          not legacy_referenced,
          "14 个遗留 model 保留但零引用" if not legacy_referenced
          else "; ".join(legacy_referenced[:4]))

    tex_ok = True
    detail = []
    for c in COLORS:
        for k in KINDS:
            p = RES / f"textures/block/maid_bed/{c}_{k}.png"
            a = rgba(p)
            flat = a[:, :, :3].reshape(-1, 3)
            colors = len({tuple(int(v) for v in px) for px in flat})
            if a.shape[:2] != (32, 32) or (a[:, :, 3] != 255).any() or colors < 2:
                tex_ok = False
                detail.append(f"{c}_{k}: {a.shape} 色{colors}")
    check("B2 28 张贴图均为 32x32 不透明且有花纹",
          tex_ok, "全部 32² / alpha=255 / >=2 色" if not detail else "; ".join(detail[:4]))

    # HEAD 半必须有花纹（v95 中途方案「切半」曾让 HEAD 变纯色块）
    head_colors = {}
    for c in COLORS:
        a = rgba(RES / f"textures/block/maid_bed/{c}_quilt_head.png")
        flat = a[:, :, :3].reshape(-1, 3)
        head_colors[c] = len({tuple(int(v) for v in px) for px in flat})
    check("B3 两格被褥都不是纯色块（切半方案已废弃）",
          all(v >= 2 for v in head_colors.values()) and
          all(rgba(RES / f"textures/block/maid_bed/{c}_quilt_foot.png").shape[:2] == (32, 32)
              for c in COLORS),
          "; ".join(f"{c}={v}色" for c, v in head_colors.items()))


# ---------------------------------------------------------------- C 与上游逐像素同源
def group_c() -> None:
    same = 0
    bad = []
    for c in COLORS:
        img = Image.open(UP / f"textures/bedrock/block/maid_bed/{c}.png").convert("RGBA")
        geo = jload(UP / f"models/bedrock/block/maid_bed/{c}.json")["minecraft:geometry"][0]
        ups = gen.collect(img, geo, ("up",))
        sides = gen.collect(img, geo, gen.SIDE_FACES)
        allc = ups + sides
        quilt = max(ups, key=lambda x: x["area"])["box"] if ups else \
            max(allc, key=lambda x: x["area"])["box"]
        side = max(sides, key=lambda x: x["area"])["box"] if sides else quilt
        area = (quilt[2] - quilt[0]) * (quilt[3] - quilt[1])
        small = [x for x in allc if x["area"] < area / 2] or allc
        pillow = max(small, key=lambda x: x["lum"])["box"]
        # 两格各铺上游整块被褥大面（split_quilt 返回原 box 两次）
        boxes = {"quilt_foot": quilt, "quilt_head": quilt,
                 "quilt_side": side, "pillow": pillow}
        for kind, box in boxes.items():
            crop = img.crop(tuple(int(v) for v in box)).convert("RGBA")
            cleaned, _ = clean_rgba(crop)
            opaque = cleaned.copy()
            opaque.putalpha(cleaned.getchannel("A").point(lambda _: 255))
            expect = np.asarray(opaque.resize((32, 32), Image.NEAREST).convert("RGBA"))
            actual = rgba(RES / f"textures/block/maid_bed/{c}_{kind}.png")
            if np.array_equal(expect, actual):
                same += 1
            else:
                bad.append(f"{c}_{kind}")
    check("C1 28 张贴图与上游 atlas 逐像素同源重算一致",
          same == 28 and not bad, f"{same}/28" + (f" 不一致={bad}" if bad else ""))


# ---------------------------------------------------------------- D 神龛胶片
def group_d() -> None:
    r = src("client/RenderMaidShrine.java")
    te = src("block/TileEntityMaidShrine.java")
    check("D1 胶片高度按本项目神龛本体 23/16 屋顶校准为 1.5625",
          "1.5625D" in r and "23/16" in r)
    # 只看实际代码行：Javadoc 里解释 v94 问题时必然会出现 "scale(0.55)" 字样
    code = "\n".join(l for l in r.splitlines()
                     if not l.strip().startswith(("*", "//", "/*")))
    check("D2 去掉了 v94 额外叠加的 scale(0.55)",
          "GlStateManager.scale" not in code
          and "private static final float SCALE" not in code)
    check("D3 仍用上游 GROUND 上下文 + gameTime 自转角",
          "TransformType.GROUND" in r and "getTotalWorldTime()" in r
          and "Axis.YN" in r)
    check("D4 isGlobalRenderer 改回 false（避免重复绘制）",
          "return false;" in r and "isGlobalRenderer" in r)
    check("D5 TE 剔除盒覆盖本体 + 屋顶上方胶片",
          "getRenderBoundingBox" in te and "+ 2.0D" in te)

    # 本体仍与上游几何一致
    ours = jload(RES / "models/block/shrine.json")["elements"]
    up_geo = jload(UP / "models/bedrock/block/shrine.json")["minecraft:geometry"][0]
    up_cubes = [c for b in up_geo["bones"] for c in (b.get("cubes") or [])]
    check("D6 神龛本体仍与上游 9 cube 几何对应",
          len(ours) == len(up_cubes) == 9,
          f"本项目 {len(ours)} element / 上游 {len(up_cubes)} cube")
    ymax = max(e["to"][1] for e in ours)
    check("D7 神龛本体顶 = 23/16 格（胶片高度校准依据）",
          ymax == 23, f"y_max={ymax}")


# ---------------------------------------------------------------- E v94 未回归
def group_e() -> None:
    idx = jload(ASSETS / "touhou_little_maid/maid_models.json")["models"]
    def asset(ns_path: str) -> Path:
        ns, path = ns_path.split(":", 1)
        return ASSETS / ns / path

    paths = sorted({asset(m["texture"]) for m in idx})
    bad = 0
    for p in paths:
        a = rgba(p)
        b = np.asarray(clean_rgba(Image.open(p).convert("RGBA"))[0].convert("RGBA"))
        if not np.array_equal(a, b):
            bad += 1
    check("E1 234 张内置模型贴图净化仍逐字节幂等", bad == 0,
          f"{len(paths)} 张，非幂等 {bad}")

    geos = sorted({asset(m["geo"]) for m in idx if "geo" in m})
    faces = ("north", "east", "south", "west", "up", "down")
    missing = 0
    zero = 0

    def bones(bs):
        for b in bs or []:
            yield b
            yield from bones(b.get("children"))

    from maid_geometry import NATIVE_PATHS, compatibility_view
    raw_missing = 0
    for g in geos:
        doc = jload(g)
        if g in NATIVE_PATHS:
            # 原生数据保留上游省略面，Sauria 的兼容视图才填零尺寸面。
            # bedrock=True：BEDROCK 来源的零尺寸面按上游 BedrockCubePerFace 落位成占位（r16）。
            for bone in doc["minecraft:geometry"][0]["bones"]:
                for cube in bone.get("cubes", []):
                    uv = cube.get("uv")
                    if isinstance(uv, dict):
                        raw_missing += sum(f not in uv for f in faces)
            doc = compatibility_view(doc, bedrock=True)
        for geo in doc.get("minecraft:geometry", []):
            for bone in bones(geo.get("bones")):
                for cube in bone.get("cubes", []) or []:
                    uv = cube.get("uv")
                    if not isinstance(uv, dict):
                        continue  # 简写 boxUV，不适用 per-face 六面检查
                    for f in faces:
                        it = uv.get(f)
                        if not isinstance(it, dict):
                            missing += 1  # 真缺面：SauriaLib 会读 null quad 抛 NPE
                        elif it.get("uv_size") == [0, 0]:
                            zero += 1     # 零尺寸面：BEDROCK 上游跳过；GECKO 里是作者纯色面（r16 起照画）
    check("E2 原生保留 9 处上游省略面，Sauria 兼容视图六面齐", raw_missing == 9 and missing == 0,
          f"{len(geos)} 个 geo，真缺面 {missing}，零尺寸跳面 {zero}，原生省略 {raw_missing}")


# ------------------------------------------------- F 胶片残留清理防回归
def group_f() -> None:
    """v95 返工：用户截图里「多枚紫色胶片错位」的根因是持久化探针世界
    跨 v88-v95 累积的游离 EntityItem。这里静态锁死清理契约，防止以后
    有人把 ``setDead()`` 当成「立即移除」再写回假阳性统计。
    """
    p = src("client/MaidV94Probe.java")
    start = p.find("private void setupWorld")
    end = p.find("/** 让第一人称视角对准中间那张床")
    body = p[start:end] if start >= 0 and end > start else ""
    check("F1 布场前清理过滤 isDead，且用 removeEntity 下发销毁包",
          "if (e.isDead) continue;" in body
          and body.count("world.removeEntity(e)") >= 2,
          "removeEntity 命中 %d 处" % body.count("world.removeEntity(e)"))
    check("F2 布场后统计跳过已标记死亡实体（消除 3 枚假阳性）",
          "skippedDead++" in body and "if (e.isDead)" in body
          and "布场后新增游离胶片" in body)
    check("F3 布场后兜底清除新增掉落物，保证画面无游离胶片",
          "stray++" in body and "removed++" in body)
    check("F4 case 6 断言 0 个游离胶片 + 恰好 1 个神龛持胶片",
          "strayFilms == 0" in p and "shrineWithFilm == 1" in p)
    rt = (ROOT / "tools/verify_v95_runtime.py").read_text("utf-8")
    need = ("布场后 0 个游离胶片掉落物",
            "恰好 1 个神龛持有 1 枚胶片",
            "神龛胶片特写已渲染")
    check("F5 真机日志门禁覆盖 3 项胶片根治硬指标",
          all(n in rt for n in need),
          f"{sum(n in rt for n in need)}/3")
    # v95 返工踩过的坑：删掉污染存档后，launchIntegratedServer 传 settings=null
    # 且世界不存在时，1.12.2 会直接 return（不建世界），探针静默卡到 TIMEOUT。
    check("F6 探针建世界传非 null WorldSettings（删存档后不卡死）",
          "new net.minecraft.world.WorldSettings" in p
          and 'launchIntegratedServer("New World", "New World", null)' not in p)
    # v103：探针把超时从 45s 放宽到 120s（软件渲染下建世界更慢），
    # 保护机制本身没变，判据同步到现行文案。
    check("F7 探针有集成世界超时保护，失败写 VERDICT 而非静默卡死",
          "集成世界在 120 秒内就绪" in p and "VERDICT" in p)


# ------------------------------------------------- G 历史修复未回归
def group_g() -> None:
    """「继续完善项目」的底线：v95 大改双格床 / 神龛时不能把 v92-v94
    修好的东西弄坏。这里对历史修复的关键契约做静态回归。
    """
    em = src("entity/EntityMaid.java")
    opener = src("gui/MaidGuiOpener.java")
    handler = src("gui/MaidGuiHandler.java")
    compat = src("client/GeoCompat.java")
    binder = src("client/SkinTextureBinder.java")
    check("G1 v92 背包等级走 dataManager 同步（打开界面不丢物品）",
          "BACKPACK_LEVEL" in em and "notifyDataManagerChange" in em
          and "VARINT" in em)
    check("G2 openGui 容量塞进 y + 客户端建容器前先对齐槽数",
          "capacityFor(maid.getBackpackLevel())" in opener
          and "alignClientBackpackCapacity(y)" in handler)
    check("G3 运行期下载模型贴图仍走透明区 RGB 净化",
          "TransparentTextureSanitizer.sanitize" in binder)
    check("G4 GeoCompat 缺面补零尺寸面（占位签名 uv:[0,0]+uv_size:[0,0]）",
          "zeroSize.add(0)" in compat and "emptyFacesMask" in compat)
    # r16：上游 emptyFacesMask 只属于 BEDROCK 渲染链；GECKO 模型声明的零尺寸面上游照画。
    # 旧 MaidGeoBatch 把所有四角同 UV 的面都当占位丢掉，现只隐藏原点占位。
    check("G4b r16 零尺寸面按模型类型落位（GECKO 照画取像素中心 / BEDROCK 改写占位）",
          "settleFlatFaces(root, bedrock)" in compat
          and "bedrock ? 0 : Math.floor(u) + 0.5" in compat
          and "isFillFace(v)" in src("client/MaidGeoBatch.java")
          and "v[0].textureU == v[2].textureU && v[0].textureV == v[2].textureV\n                && v[0].textureU == 0 && v[0].textureV == 0"
          in src("client/MaidGeoBatch.java"))
    check("G5 双格床 7 色 blockstate 与 PART/OCCUPIED 契约未回退",
          "PropertyEnum<Part> PART" in src("block/BlockMaidBed.java")
          and all((RES / f"blockstates/{c}_maid_bed.json").is_file() for c in COLORS))


# ------------------------------------------------- H v96 上游 Bedrock 床渲染路径
def group_h() -> None:
    """用户问「是不是少了 API」：真正缺的是 simplebedrockmodel 运行时，
    不是 1.12.2 的渲染 API。v96 把床从 block model JSON 近似换成与上游
    26.1.2 MaidBedRenderer 同构的 TESR + 完整 Bedrock geo/atlas。
    """
    import hashlib
    upstream = UP
    geo_dir = RES / "models/bedrock_bed"
    quad_dir = RES / "models/bedrock/bedrock_bed"  # 占位，实际在 models/bedrock_bed

    # H1 上游 7 色 geo + 128x128 atlas 原样导入
    same = 0
    for c in COLORS:
        a = upstream / f"models/bedrock/block/maid_bed/{c}.json"
        b = RES / f"models/bedrock/block/maid_bed/{c}.json"
        ta = upstream / f"textures/bedrock/block/maid_bed/{c}.png"
        tb = RES / f"textures/bedrock/block/maid_bed/{c}.png"
        if a.is_file() and b.is_file() and a.read_bytes() == b.read_bytes():
            same += 1
    check("H1 上游 26.1.2 七色 Bedrock geo 原样导入（非猜测/简化）",
          same == 7, f"{same}/7 逐字节同源")

    # H2 quad 编译结果与上游 atlas 尺寸、跨两格坐标
    quads_ok = 0
    total_quads = 0
    for c in COLORS:
        f = geo_dir / f"{c}.json"
        if not f.is_file():
            continue
        d = json.loads(f.read_text("utf-8"))
        vs = [v for q in d["quads"] for v in q["v"]]
        xs = [v[0] for v in vs]
        zs = [v[2] for v in vs]
        if (d["texture_width"] == 128 and d["texture_height"] == 128
                and d["quad_count"] > 0
                and min(xs) > -0.4 and max(xs) < 1.3
                and min(zs) > -1.4 and max(zs) < 1.4):
            quads_ok += 1
        total_quads += d["quad_count"]
    check("H2 七色 geo 编译为 1 格宽 / 跨 2 格长的 quad（上游 128x128 UV）",
          quads_ok == 7 and total_quads == 510,
          f"合规={quads_ok}/7 quad 合计={total_quads}")

    # H3 TESR 渲染器与上游 API 一一对应
    r = src("client/RenderMaidBed.java")
    check("H3 床 TESR 用 GlStateManager + Tessellator + entityCutout/Translucent",
          "TileEntitySpecialRenderer" in r and "Tessellator" in r
          and "GL_GREATER" in r and "entityTranslucent" in r
          and "BED_Z_OFFSET" in r and "getHorizontalIndex" in r)
    cp = src("client/ClientProxy.java")
    check("H4 RenderMaidBed 已绑定到 TileEntityJoy（FOOT 单一承载点）",
          "TileEntityJoy.class" in cp and "new RenderMaidBed()" in cp)

    # H5 block model 必须为空（上游 maid_bed_head/foot 也只有 particle）
    empty = {}
    for c in COLORS:
        bs = json.loads((RES / f"blockstates/{c}_maid_bed.json").read_text("utf-8"))
        empty[c] = len(bs["variants"]) == 16 and all(
            v.get("model", "").endswith("maid_bed_tesr_empty")
            for v in bs["variants"].values())
    em = RES / "models/block/maid_bed_tesr_empty.json"
    check("H5 七色 blockstate 16 变体全指向空模型（不再画 JSON 长方体）",
          all(empty.values()) and em.is_file()
          and json.loads(em.read_text("utf-8")).get("elements") == [],
          f"合规={sum(empty.values())}/7")
    up_head = upstream / "models/block/maid_bed_head.json"
    up_foot = upstream / "models/block/maid_bed_foot.json"
    check("H6 上游 26.1.2 床方块模型本身也只有 particle（证 TESR 路径正确）",
          up_head.is_file() and up_foot.is_file()
          and "elements" not in json.loads(up_head.read_text("utf-8"))
          and "elements" not in json.loads(up_foot.read_text("utf-8")))

    # H7 生成器逐行复刻上游变换链
    g = (ROOT / "tools/gen_v96_bedrock_bed.py").read_text("utf-8") + "\n" + (
        (ROOT / "tools/compile_bedrock_quads.py").read_text("utf-8")
        if (ROOT / "tools/compile_bedrock_quads.py").is_file() else "")
    check("H7 生成器复刻 NewModelReader / convertOrigin / getRotatedUVs / emptyFacesMask",
          all(k in g for k in ("convertOrigin", "convertPivot", "getRotatedUVs",
                               "emptyFacesMask", "T(0.5,1.5,-0.5)", "uv_rotation")))

    # H8 atlas 透明 RGB 净化：alpha 与可见像素逐字节不变
    import numpy as np
    from PIL import Image
    clean = 0
    for c in COLORS:
        a = np.asarray(Image.open(upstream / f"textures/bedrock/block/maid_bed/{c}.png").convert("RGBA"))
        b = np.asarray(Image.open(RES / f"textures/bedrock/block/maid_bed/{c}.png").convert("RGBA"))
        vis = a[:, :, 3] >= 8
        if np.array_equal(a[:, :, 3], b[:, :, 3]) and np.array_equal(a[:, :, :3][vis], b[:, :, :3][vis]):
            clean += 1
    check("H8 七色 atlas 净化只改 alpha<8 的 RGB（alpha/可见像素不变）",
          clean == 7, f"{clean}/7")


def main() -> int:
    if not UP.is_dir():
        print("[SKIP] 未提供上游 assets（床 atlas / geo 不在交接包内），无法做逐像素同源校验")
        print("       设置 TLM_UPSTREAM_2612 指向 extracted 目录后重跑")
        return 2
    print("=== v95/v96 离线一致性校验 ===")
    group_a()
    group_b()
    group_c()
    group_d()
    group_e()
    group_f()
    group_g()
    group_h()
    REPORT["passed"] = PASSED
    REPORT["failed"] = FAILED
    out = ROOT / "build/v95-verify.json"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(REPORT, ensure_ascii=False, indent=2) + "\n", "utf-8")
    print(f"\nVERDICT passed={PASSED} failed={FAILED}")
    return 0 if FAILED == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
