#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r16 零尺寸面（uv_size == [0,0]）渲染语义门禁（只读源码与资源，不依赖 Minecraft / JDK / PIL）。

背景：P0「部分 GECKO 模型只显示一部分」。同一个 uv_size:[0,0] 写法在上游两条渲染链里
语义相反，此前被当成一回事：

  A. BEDROCK（simplebedrockmodel BedrockCubePerFace.fillUV）：equalZero(uvSize) 直接设
     emptyFacesMask 跳过，uv 指哪都一样。工程原生引擎 BedrockNativeModel 同构，保持不动。
  B. GECKO（vendored geckolib3 GeoMesh.Builder.addCube）：FaceUv 非 null 就设面位照画，
     uv_size 不参与判定 —— 四角同 UV = 整面取该像素的颜色，是作者画纯色面的手法。
     旧 MaidGeoBatch.emit 把所有「四角同 UV」的面当缺面占位丢掉，作者的纯色面全部消失。

固化：
  1. 上游证据（参照目录仍在时逐文件断言，防止断言失去依据）。
  2. 工程三条路径的源码契约：原生引擎照旧跳过；GeoCompat 按模型类型落位；
     MaidGeoBatch 只隐藏原点占位；离线预览 / 门禁镜像同步。
  3. 资源普查 + 新旧规则重算：被旧规则丢掉的 GECKO 面恰好等于作者零尺寸面数。
  4. Python 镜像 settle_flat_faces 的行为与 JUnit GeoCompatTest 同一组样本一致。

用法: python3 tools/verify_flat_face_r16.py
"""
from pathlib import Path
import json
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
ASSETS = ROOT / "src/main/resources/assets"
UP_JAVA = ROOT.parent / "参考-上游26.1.2/src/main/java"
UP_TLM = UP_JAVA / "com/github/tartaricacid/touhoulittlemaid"
UP_SBM = UP_JAVA / "com/github/tartaricacid/simplebedrockmodel"
PASS = FAIL = 0
FACES = ("north", "south", "west", "east", "up", "down")


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def strip(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def read(rel, base=PKG):
    p = base / rel
    return strip(p.read_text(encoding="utf-8")) if p.exists() else ""


def body(text, header):
    idx = text.find(header)
    if idx < 0:
        return ""
    start = text.index("{", idx)
    depth = 0
    for i in range(start, len(text)):
        if text[i] == "{":
            depth += 1
        elif text[i] == "}":
            depth -= 1
            if depth == 0:
                return text[start:i]
    return ""


def old_hidden(u, v, w, h):
    """旧 MaidGeoBatch.emit：v0 == v2（即 w == 0 且 h == 0）就跳过，uv 指哪都一样。"""
    return w == 0 and h == 0


def new_hidden(u, v, w, h):
    """新 MaidGeoBatch.isFillFace：四角同 UV 且落在贴图原点才是占位。"""
    return w == 0 and h == 0 and u == 0 and v == 0


def census():
    """assets 下所有 per-face 面：零尺寸面按目录类别与是否原点占位分类，
    并逐面套用旧 / 新两条渲染判定，得到各自会隐藏的面数。"""
    out = {"placeholder": {"gecko": 0, "native": 0, "other": 0},
           "authored": {"gecko": 0, "native": 0, "other": 0},
           "hidden_old": {"gecko": 0, "native": 0, "other": 0},
           "hidden_new": {"gecko": 0, "native": 0, "other": 0},
           "per_model": {}}
    for p in sorted(ASSETS.rglob("*.json")):
        try:
            doc = json.loads(p.read_text(encoding="utf-8"))
        except Exception:
            continue
        rel = p.relative_to(ASSETS).as_posix()
        kind = "gecko" if rel.startswith("geckolib/geo/") else "native" if "/models/entity/" in rel else "other"

        def walk(o):
            if isinstance(o, dict):
                if isinstance(o.get("uv"), dict) and isinstance(o.get("origin"), list) and "size" in o:
                    for face in FACES:
                        f = o["uv"].get(face)
                        if not isinstance(f, dict):
                            continue
                        size, uv = f.get("uv_size"), f.get("uv")
                        if not (isinstance(size, list) and len(size) == 2 and isinstance(uv, list) and len(uv) == 2):
                            continue
                        u, v, w, h = (float(x) for x in (uv[0], uv[1], size[0], size[1]))
                        if old_hidden(u, v, w, h):
                            out["hidden_old"][kind] += 1
                        if new_hidden(u, v, w, h):
                            out["hidden_new"][kind] += 1
                        if not (w == 0 and h == 0):
                            continue
                        if u == 0 and v == 0:
                            out["placeholder"][kind] += 1
                        else:
                            out["authored"][kind] += 1
                            if kind == "gecko":
                                out["per_model"][p.stem] = out["per_model"].get(p.stem, 0) + 1
                for v in o.values():
                    walk(v)
            elif isinstance(o, list):
                for v in o:
                    walk(v)
        walk(doc)
    return out


def main():
    print("== 1. 上游证据（参照目录仍在，防止断言失去依据）==")
    if UP_JAVA.exists():
        per_face = read("client/bedrock/model/BedrockCubePerFace.java", UP_SBM)
        fill = body(per_face, "private void fillUV(")
        check("上游 BEDROCK：BedrockCubePerFace.fillUV 对 equalZero(uvSize) 设 emptyFacesMask",
              "equalZero(face.getUvSize())" in fill and "emptyFacesMask |=" in fill)
        check("上游 BEDROCK：compile 对 emptyFacesMask 的面 continue",
              "emptyFacesMask & (1 << i)) != 0" in body(per_face, "public void compile(")
              and "continue;" in body(per_face, "public void compile("))
        mesh = read("geckolib3/geo/render/built/GeoMesh.java", UP_TLM)
        add_cube = body(mesh, "public void addCube(")
        guards = re.findall(r"if \((down|up|north|south|west|east) != null\) \{\s*faces \|=", add_cube)
        check("上游 GECKO：GeoMesh.Builder.addCube 六个面都只以 FaceUv != null 为准设面位",
              len(guards) == 6 and len(set(guards)) == 6)
        check("上游 GECKO：addCube 不按 uv_size 判空（无 equalZero / 1e-9 / 零尺寸比较）",
              "equalZero" not in add_cube and "1e-9" not in add_cube
              and "emptyFacesMask" not in mesh)
        renderer = read("client/renderer/entity/EntityMaidRenderer.java", UP_TLM)
        check("上游按 ModelType 分派两条渲染链（GECKO → geckolib，SIMPLE_BEDROCK → simplebedrockmodel）",
              "state.modelType == ModelType.GECKO" in renderer
              and "state.modelType == ModelType.SIMPLE_BEDROCK" in renderer)
    else:
        print("  （参照目录不存在，跳过上游证据）")

    print("== 2. 工程源码契约 ==")
    native_raw = (PKG / "client/bedrock/BedrockNativeModel.java").read_text(encoding="utf-8")
    native = strip(native_raw)
    bake = body(native, "private void bakeCube(")
    check("原生引擎照旧：uv_size == [0,0] 跳面（与上游 BedrockCubePerFace 同构，r16 未动）",
          "Math.abs(du) < 1e-9F && Math.abs(dv) < 1e-9F) continue;" in bake
          and "emptyFacesMask" in native_raw)
    check("原生引擎不按 uv 原点区分（上游也不区分）", "u == 0" not in bake and "isZero(u)" not in bake)

    compat = read("client/GeoCompat.java")
    settle = body(compat, "private static void settleFlatFaces(")
    check("GeoCompat.settleFlatFaces(root, bedrock) 已存在且带模型类型参数",
          "private static void settleFlatFaces(JsonObject root, boolean bedrock)" in compat)
    check("零尺寸判定与上游 equalZero 同阈：两轴 |uv_size| <= 1e-9",
          settle.count("> 1e-9") == 2 and "size.get(0).getAsDouble()" in settle and "size.get(1).getAsDouble()" in settle)
    check("uv:[0,0] 一律保持占位（分不清作者还是补面脚本写的）", "if (u == 0 && v == 0) continue;" in settle)
    check("GECKO → 像素中心 floor(u)+0.5 / floor(v)+0.5",
          "bedrock ? 0 : Math.floor(u) + 0.5" in settle and "bedrock ? 0 : Math.floor(v) + 0.5" in settle)
    adapt = body(compat, "private static byte[] adapt(byte[] raw, boolean bedrock, int texW, int texH, boolean board)")
    i_fill, i_settle = adapt.find("fillMissingFaces(root);"), adapt.find("settleFlatFaces(root, bedrock);")
    check("adapt 流程：先补缺面再落位，且都在 Box UV 展开 / 贴图尺寸之后",
          0 < adapt.find("expandBoxUv(root);") < i_fill < i_settle)
    check("fillCube 仍只给没声明的面补 uv:[0,0]+uv_size:[0,0]",
          "zeroSize.add(0)" in body(compat, "private static void fillCube(")
          and "if (f != null && f.isJsonObject()) continue;" in body(compat, "private static void fillCube("))
    check("棋盘几何按 BEDROCK 来源落位", "return adapt(raw, true, 0, 0, true);" in compat)
    store = read("client/DynamicGeoStore.java")
    check("下载包的模型类型一路传到 adapt（bytesOf 传 source.bedrock()）",
          "GeoCompat.adapt(source.bytes(), source.bedrock(), source.width(), source.height())" in store)
    check("原生引擎的 forNative 不补面、不落位（交给 BedrockNativeModel 自己跳面）",
          "settleFlatFaces" not in body(compat, "static byte[] forNative(")
          and "fillMissingFaces" not in body(compat, "static byte[] forNative("))

    batch = read("client/MaidGeoBatch.java")
    emit = body(batch, "private void emit(MatrixStack pose, GeoCube cube, int pass, float alpha)")
    guard = body(batch, "static boolean isFillFace(")
    old_rule = "if (v[0].textureU == v[2].textureU && v[0].textureV == v[2].textureV) continue;"
    check("MaidGeoBatch.emit 只用 isFillFace 判定，旧的「v0 与 v2 同 UV 就跳过」已删除",
          emit.count("isFillFace(v)") == 1 and emit.find("isFillFace(v)") < emit.find("buffer(pass)")
          and old_rule not in batch)
    check("isFillFace = 四角同 UV 且 U、V 都为 0（原点占位）",
          "v[0].textureU == v[2].textureU && v[0].textureV == v[2].textureV" in guard
          and "v[0].textureU == 0 && v[0].textureV == 0" in guard)
    check("GeoCompat 的 logger 延迟初始化（纯几何适配可在无 log4j 的单测里运行）",
          "private static final class Log {" in compat and "Log.LOG.info(" in compat)

    preview = (ROOT / "tools/render_geo_preview.py").read_text(encoding="utf-8")
    check("离线预览与运行期同规则：只跳原点占位，作者面取像素中心",
          "if u == 0 and v == 0:" in preview and "math.floor(u) + 0.5, math.floor(v) + 0.5" in preview
          and "if w == 0 or h == 0:" not in preview)
    mirror = (ROOT / "tools/maid_geometry.py").read_text(encoding="utf-8")
    check("门禁镜像 compatibility_view 同步调用 settle_flat_faces(doc, bedrock)",
          "def compatibility_view(doc, bedrock=False):" in mirror and "settle_flat_faces(doc, bedrock)" in mirror)

    print("== 3. 资源普查 + 新旧规则重算 ==")
    c = census()
    kinds = ("gecko", "native", "other")
    fill_total = sum(c["placeholder"][k] for k in kinds)
    print(f"  原点占位面 {fill_total} 个；作者零尺寸面：geckolib/geo {c['authored']['gecko']}，"
          f"原生 models/entity {c['authored']['native']}，其余 {c['authored']['other']}")
    check("内置资源里没有原点占位面 —— 原点规则不会误伤任何作者面",
          fill_total == 0, f"占位 {fill_total} 个")
    check("GECKO 模型的作者零尺寸面达到会肉眼可见的规模（≥ 1900）", c["authored"]["gecko"] >= 1900,
          str(c["authored"]["gecko"]))
    check("winefox_tactics 是重灾区（≥ 400 个）", c["per_model"].get("winefox_tactics", 0) >= 400,
          str(c["per_model"].get("winefox_tactics", 0)))
    check("逐面重算：旧规则隐藏的 GECKO 面数 == 占位 + 作者零尺寸面",
          c["hidden_old"]["gecko"] == c["placeholder"]["gecko"] + c["authored"]["gecko"],
          f"旧 {c['hidden_old']['gecko']}")
    check("逐面重算：新规则多画出来的 GECKO 面数 == 作者零尺寸面数",
          c["hidden_old"]["gecko"] - c["hidden_new"]["gecko"] == c["authored"]["gecko"],
          f"旧 {c['hidden_old']['gecko']} → 新 {c['hidden_new']['gecko']}")
    check("原生 models/entity 的作者零尺寸面上游同样跳过（≥ 100，行为未改）",
          c["authored"]["native"] >= 100, str(c["authored"]["native"]))

    print("== 4. 纯逻辑复算（Python 镜像 settle_flat_faces 与 JUnit GeoCompatTest 同一组样本）==")
    sys.path.insert(0, str(ROOT / "tools"))
    from convert_bedrock_packs import settle_flat_faces
    sample = {"minecraft:geometry": [{"bones": [{"name": "root", "cubes": [{"origin": [0, 0, 0], "size": [4, 4, 4], "uv": {
        "north": {"uv": [36, 67], "uv_size": [0, 0]},
        "east": {"uv": [-1, 5], "uv_size": [0, 0]},
        "up": {"uv": [0, 0], "uv_size": [0, 0]},
        "west": {"uv": [2, 2], "uv_size": [4, 4]},
        "south": {"uv": [1, 1], "uv_size": [0, 4]},
    }}]}]}]}

    def faces(doc):
        return doc["minecraft:geometry"][0]["bones"][0]["cubes"][0]["uv"]
    gecko = json.loads(json.dumps(sample))
    check("镜像 GECKO：36,67 → 36.5,67.5；-1,5 → -0.5,5.5；0,0 保持占位",
          settle_flat_faces(gecko, False) == 2
          and faces(gecko)["north"]["uv"] == [36.5, 67.5] and faces(gecko)["east"]["uv"] == [-0.5, 5.5]
          and faces(gecko)["up"]["uv"] == [0, 0])
    check("镜像不碰普通面和单轴为零的面",
          faces(gecko)["west"]["uv"] == [2, 2] and faces(gecko)["south"]["uv"] == [1, 1])
    check("镜像幂等：再跑一遍 0 个待落位", settle_flat_faces(gecko, False) == 0)
    bedrock = json.loads(json.dumps(sample))
    check("镜像 BEDROCK：作者零尺寸面全部改写成占位 0,0",
          settle_flat_faces(bedrock, True) == 2
          and faces(bedrock)["north"]["uv"] == [0, 0] and faces(bedrock)["east"]["uv"] == [0, 0]
          and faces(bedrock)["west"]["uv"] == [2, 2])
    # 经镜像落位后的 UV 再过渲染判定：GECKO 作者面被画、占位被藏；BEDROCK 全藏。
    gx = faces(gecko)
    check("落位后过 isFillFace：GECKO 作者面可见、占位隐藏",
          not new_hidden(gx["north"]["uv"][0], gx["north"]["uv"][1], 0, 0)
          and new_hidden(gx["up"]["uv"][0], gx["up"]["uv"][1], 0, 0)
          and not new_hidden(gx["west"]["uv"][0], gx["west"]["uv"][1], 4, 4)
          and not new_hidden(gx["south"]["uv"][0], gx["south"]["uv"][1], 0, 4))
    bx = faces(bedrock)
    check("落位后过 isFillFace：BEDROCK 零尺寸面全部隐藏", new_hidden(bx["north"]["uv"][0], bx["north"]["uv"][1], 0, 0))
    check("旧规则在同一组样本上把 GECKO 作者面也藏了（即本次修复的差集）",
          old_hidden(36, 67, 0, 0) and old_hidden(-1, 5, 0, 0) and old_hidden(0, 0, 0, 0)
          and not old_hidden(0, 0, 4, 4) and not old_hidden(1, 1, 0, 4))
    # 非 2 次幂贴图上边界采样会错一格，像素中心不会（float32 复算）。
    import struct
    f32 = lambda x: struct.unpack("f", struct.pack("f", x))[0]
    import math
    width = 100
    edge_bad = sum(1 for u in range(1, width) if math.floor(f32(f32(u / width) * width)) != u)
    centre_bad = sum(1 for u in range(1, width) if math.floor(f32(f32((u + 0.5) / width) * width)) != u)
    check("像素中心消除了 100 宽贴图上的 float32 舍入错格", edge_bad > 0 and centre_bad == 0,
          f"边界 {edge_bad} / 中心 {centre_bad}")

    print(f"\n{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    raise SystemExit(main())
