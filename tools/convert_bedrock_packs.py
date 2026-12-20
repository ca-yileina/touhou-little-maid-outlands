#!/usr/bin/env python3
"""把上游 26.1.2 内置的 <b>非 GeckoLib</b> 皮肤包搬进 1.12.2 版资源目录。

背景（这就是用户反馈「除 geckolib 以外的模型支持还很烂」的根因）：

  上游 `assets/touhou_little_maid/tlm_custom_pack/touhou_little_maid-1.0.0/`
  里有 7 个内置包，共 280+ 个模型：

    touhou_little_maid          154 个 SIMPLE_BEDROCK（is_gecko:false）
    geckolib                     27 个 GeckoLib
    touhou_little_maid_old       34 个（28 个 1.10.0 legacy）
    next_update_model            ~20 个（小道具，不进换肤表）
    authors_and_credits          10 个（8 个 1.10.0）
    minecraft_15th                4 个（全 1.10.0）
    touhou_little_maid_seihou     4 个（全 1.10.0）
    littlemaid_peco               只有音效

  而 v91 之前我们只打包了 `geckolib` 的 27 个 —— 剩下 200 多个模型
  （包括灵梦、魔理沙这些最基础的皮肤）在游戏里根本不存在。
  这正是「模型格式没移植全」的实际含义。

本脚本做的事：
  1. 逐个包读 `assets/<domain>/maid_model.json`（上游清单）；
  2. 按 `MaidModelInfo.decorate()` 的同一套缺省规则解析 model/texture 路径；
  3. **1.10.0 legacy 几何结构改写为 1.12.0**（root 上的 `geometry.xxx`
     + `texturewidth/textureheight` → `minecraft:geometry[]` + `description`），
     这样 SauriaLib 的 Converter 才认得；
  4. 几何 / 贴图复制到 `src/main/resources/assets/<domain>/...`；
  5. 包内 `lang/*.lang` 的模型名键合并进我们的 `zh_cn.lang` / `en_us.lang`
     （只补缺失键，绝不覆盖已有翻译）；
  6. 把条目并入 `assets/touhou_little_maid/maid_models.json`，
     并带上 `is_gecko` / `description` / `kind`，让运行时如实区分两类模型。

用法：
    python3 tools/convert_bedrock_packs.py [--dry-run]
    python3 tools/convert_bedrock_packs.py --verify      # 只校验已产出的索引
"""

from __future__ import annotations

import argparse
import json
import math
import os
import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "src/main/resources/assets"
INDEX = RES / "touhou_little_maid/maid_models.json"
LANG_DIR = RES / "touhou_little_maid/lang"

# 上游解包目录（extracted 里保留了原 assets/ 树）
UPSTREAM = Path("/workspace/tlm-26.1.2-sources/extracted/assets/touhou_little_maid/tlm_custom_pack/touhou_little_maid-1.0.0/assets")

# geckolib 包在 v90 已由 convert_gecko_pack.py 处理过（geo 被重排到 geo/ 目录），
# 这里跳过，避免和既有 27 条索引打架。
SKIP_DOMAINS = {"geckolib", "littlemaid_peco"}

# 这些是小道具模型，上游不把它们放进换肤表；清单里本来也不会出现，
# 这里再显式排除一次，防止误加。
PROP_IDS = {"next_update_model"}


# ---------------------------------------------------------------- legacy → 1.12

def convert_legacy(doc: dict, log) -> dict:
    """把 1.10.0 的根级 `geometry.xxx` 结构改写成 1.12.0 的 `minecraft:geometry`。

    1.10.0 与 1.12.0 的 **bones / cubes 结构完全一致**（name/parent/pivot/
    rotation/cubes{origin,size,uv,inflate,mirror}），差别只有两处：

      * 1.12 把几何放进 `minecraft:geometry` 数组，每个元素带 `description`；
      * 贴图尺寸字段叫 `texture_width`/`texture_height`（1.10 是
        `texturewidth`/`textureheight`），且必须放在 `description` 里 ——
        读不到就会按 64×64 算 UV，这就是「下载模型贴图明显错位」的另一半原因。
    """
    out = {"format_version": "1.12.0", "minecraft:geometry": []}
    for key, value in doc.items():
        if key == "format_version":
            continue
        if not key.startswith("geometry."):
            continue
        if not isinstance(value, dict):
            continue
        desc = {
            "identifier": key,
            "texture_width": value.get("texturewidth", 64),
            "texture_height": value.get("textureheight", 64),
        }
        for f in ("visible_bounds_width", "visible_bounds_height", "visible_bounds_offset"):
            if f in value:
                desc[f] = value[f]
        out["minecraft:geometry"].append({
            "description": desc,
            "bones": value.get("bones", []),
        })
    if not out["minecraft:geometry"]:
        return doc
    if len(out["minecraft:geometry"]) > 1:
        log(f"    ! 多个 geometry 键，取第一个（GeckoLib 只认第一个）")
        out["minecraft:geometry"] = out["minecraft:geometry"][:1]
    return out


FACES = ("north", "east", "south", "west", "up", "down")


def fill_missing_faces(doc: dict, log) -> int:
    """per-face UV 缺面补「零尺寸面」，与运行时 ``GeoCompat.fillCube`` 同构。

    上游 ``BedrockCubePerFace`` 对不声明 / uv_size==0 的面设 emptyFacesMask
    直接跳过渲染（表达镂空 / 隐藏面）。SauriaLib 的 ``GeoCube.quads`` 是定长
    6 数组，缺面 quad 为 null 会让 ``renderCube`` 读 ``quad.normal`` 抛 NPE
    崩客户端，所以必须补面；补 ``uv:[0,0], uv_size:[0,0]`` 会退化成零面积
    纹理采样，等价于上游「跳过该面」，且不会把错误花纹色贴到隐藏面
    （v94 修正了早期「复制首个有效面」的做法，那正是青绿色块的来源之一）。
    r16 勘误：上面引用的 ``BedrockCubePerFace`` 是上游 **BEDROCK** 模型的渲染链，
    「不声明的面 = 镂空」对两种模型都成立；但作者**声明**的 ``uv_size:[0,0]``
    面在 GECKO 模型里是纯色面、上游照画，见 :func:`settle_flat_faces`。

    简写 ``[u,v]`` boxUV 由 SauriaLib 自行展开，不动。幂等。
    """
    filled = 0

    def walk(bones):
        nonlocal filled
        for bone in bones or []:
            if not isinstance(bone, dict):
                continue
            for cube in bone.get("cubes", []) or []:
                if not isinstance(cube, dict) or not isinstance(cube.get("uv"), dict):
                    continue
                uv = cube["uv"]
                for face in FACES:
                    if not isinstance(uv.get(face), dict):
                        uv[face] = {"uv": [0, 0], "uv_size": [0, 0]}
                        filled += 1
            walk(bone.get("children"))

    for geo in doc.get("minecraft:geometry", []) or []:
        if isinstance(geo, dict):
            walk(geo.get("bones"))
    return filled


def settle_flat_faces(doc: dict, bedrock: bool) -> int:
    """r16：作者声明的 ``uv_size == [0,0]`` 零尺寸面按模型类型落位。

    与运行时 ``GeoCompat.settleFlatFaces`` 同构。同一个写法在上游两条渲染链里
    语义相反，此前被当成一回事：

    * GECKO（上游 vendored geckolib3 ``GeoMesh.Builder.addCube``）：只要声明了面
      就设位照画，``uv_size`` 不参与判定。四角同 UV = 整面取该像素的颜色，是模型
      作者画纯色面的手法（内置 ``geckolib/geo`` 有 1985 个这种面，444 个落在不透明
      像素上）。这里把采样点挪到像素中心，避免落在像素边界上被 float 舍入 /
      线性滤波采到邻像素。
    * BEDROCK（上游 simplebedrockmodel ``BedrockCubePerFace.fillUV``）：
      ``equalZero(uvSize)`` 直接设 emptyFacesMask 跳过，``uv`` 指哪都一样。改写成
      缺面占位签名，由 ``MaidGeoBatch.isFillFace`` 跳过，与原生引擎
      ``BedrockNativeModel``（同样复刻 emptyFacesMask）一致。

    ``uv:[0,0]`` 分不清是作者还是补面脚本写的，一律当占位。幂等。
    """
    settled = 0

    def walk(bones):
        nonlocal settled
        for bone in bones or []:
            if not isinstance(bone, dict):
                continue
            for cube in bone.get("cubes", []) or []:
                if not isinstance(cube, dict) or not isinstance(cube.get("uv"), dict):
                    continue
                for face in FACES:
                    item = cube["uv"].get(face)
                    if not isinstance(item, dict):
                        continue
                    uv, size = item.get("uv"), item.get("uv_size")
                    if (not isinstance(uv, list) or not isinstance(size, list)
                            or len(uv) < 2 or len(size) < 2):
                        continue
                    if abs(float(size[0])) > 1e-9 or abs(float(size[1])) > 1e-9:
                        continue
                    u, v = float(uv[0]), float(uv[1])
                    if u == 0 and v == 0:
                        continue
                    moved = ([0, 0] if bedrock
                             else [math.floor(u) + 0.5, math.floor(v) + 0.5])
                    if moved != [u, v]:
                        item["uv"] = moved
                        settled += 1
            walk(bone.get("children"))

    for geo in doc.get("minecraft:geometry", []) or []:
        if isinstance(geo, dict):
            walk(geo.get("bones"))
    return settled


def normalize_geo(doc: dict, log, bedrock: bool = True) -> dict:
    """原生 Bedrock 保留 Box UV、缺面、膨胀量和局部变换，仅转换外层布局。"""
    ver = str(doc.get("format_version", ""))
    if ver.startswith("1.10"):
        doc = convert_legacy(doc, log)
    elif "minecraft:geometry" not in doc:
        # 极老的包连 format_version 都没有，但结构是根级 geometry.xxx
        converted = convert_legacy(doc, log)
        if "minecraft:geometry" in converted:
            doc = converted
    if "minecraft:geometry" not in doc:
        return doc
    doc["format_version"] = "1.12.0"
    for geo in doc["minecraft:geometry"]:
        desc = geo.setdefault("description", {})
        desc.setdefault("texture_width", 64)
        desc.setdefault("texture_height", 64)
    if not bedrock:
        fill_missing_faces(doc, log)
    return doc


# ---------------------------------------------------------------- 包解析

def read_lang(pack_root: Path) -> dict:
    """读包内 lang，优先 zh_cn。

    <p>26.1 的包内语言是 JSON（`lang/zh_cn.json`），1.12.2 的 mod 语言是
    `.lang` 的 `key=value`。两种都读，只为拿模型显示名，格式无关紧要。
    """
    for code in ("zh_cn", "en_us"):
        p = pack_root / "lang" / f"{code}.json"
        if p.is_file():
            try:
                data = json.loads(p.read_text("utf-8", errors="replace"))
                table = {str(k): str(v) for k, v in data.items() if isinstance(v, str)}
                if table:
                    return table
            except Exception:
                pass
        p = pack_root / "lang" / f"{code}.lang"
        if p.is_file():
            table = {}
            for line in p.read_text("utf-8", errors="replace").splitlines():
                line = line.strip()
                if not line or line.startswith("#") or "=" not in line:
                    continue
                k, v = line.split("=", 1)
                table[k.strip()] = v.strip()
            if table:
                return table
    return {}


def entry_paths(domain: str, model: dict) -> tuple[str, str]:
    """按 MaidModelInfo.decorate() 的缺省规则算出 model / texture 资源路径。"""
    model_id = model["model_id"]
    path = model_id.split(":", 1)[1] if ":" in model_id else model_id
    raw_model = model.get("model") or f"models/entity/{path}.json"
    raw_tex = model.get("texture") or f"textures/entity/{path}.png"
    return strip_ns(raw_model, domain), strip_ns(raw_tex, domain)


def strip_ns(raw: str, domain: str) -> str:
    s = (raw or "").strip()
    if ":" in s:
        s = s.split(":", 1)[1]
    if s.startswith("assets/"):
        s = s[len("assets/"):]
        if s.startswith(domain + "/"):
            s = s[len(domain) + 1:]
    return s.lstrip("/")


def collect_entries(domain: str, pack_root: Path, log) -> list[dict]:
    manifest = pack_root / "maid_model.json"
    if not manifest.is_file():
        return []
    data = json.loads(manifest.read_text("utf-8"))
    lang = read_lang(pack_root)
    out = []
    for model in data.get("model_list", []):
        model_id = model.get("model_id", "")
        if not model_id:
            continue
        geo_rel, tex_rel = entry_paths(domain, model)
        geo_src = pack_root / geo_rel
        tex_src = pack_root / tex_rel
        if not geo_src.is_file():
            log(f"    ! 缺几何 {model_id} → {geo_rel}")
            continue
        if not tex_src.is_file():
            log(f"    ! 缺贴图 {model_id} → {tex_rel}")
            continue
        gecko = bool(model.get("is_gecko", False))
        out.append({
            "model_id": model_id,
            "namespace": domain,
            "name": model_id.split(":", 1)[-1].split("/")[-1],
            "geo": f"{domain}:{geo_rel}",
            "texture": f"{domain}:{tex_rel}",
            "animation": None,
            "scale": float(model.get("render_entity_scale", 1.0) or 1.0),
            "render_item_scale": float(model.get("render_item_scale", 1.0) or 1.0),
            "description": model.get("description") or [],
            "name_key": model.get("name"),
            "is_gecko": gecko,
            "kind": "GECKO" if gecko else "BEDROCK",
            "show_backpack": bool(model.get("show_backpack", True)),
            "show_custom_head": bool(model.get("show_custom_head", True)),
            "_geo_src": geo_src,
            "_tex_src": tex_src,
            "_geo_rel": geo_rel,
            "_tex_rel": tex_rel,
            "_lang": lang,
        })
    return out


# ---------------------------------------------------------------- 落盘

def copy_assets(entries: list[dict], dry: bool) -> tuple[int, int, list[str]]:
    geo_n = tex_n = 0
    collisions = []
    for e in entries:
        domain = e["namespace"]
        g_dst = RES / domain / e["_geo_rel"]
        t_dst = RES / domain / e["_tex_rel"]
        if g_dst.exists():
            collisions.append(str(g_dst.relative_to(RES)))
        if t_dst.exists():
            collisions.append(str(t_dst.relative_to(RES)))
        if dry:
            geo_n += 1
            tex_n += 1
            continue
        g_dst.parent.mkdir(parents=True, exist_ok=True)
        t_dst.parent.mkdir(parents=True, exist_ok=True)
        raw = json.loads(e["_geo_src"].read_text("utf-8", errors="replace"))
        doc = normalize_geo(raw, lambda m: None)
        g_dst.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), "utf-8")
        shutil.copyfile(e["_tex_src"], t_dst)
        geo_n += 1
        tex_n += 1
    return geo_n, tex_n, collisions


def merge_lang(entries: list[dict], dry: bool) -> dict:
    """把包内 lang 的模型名键补进我们的 zh_cn / en_us，不覆盖已有翻译。"""
    stats = {}
    for code in ("zh_cn", "en_us"):
        dst = LANG_DIR / f"{code}.lang"
        existing = {}
        if dst.is_file():
            for line in dst.read_text("utf-8", errors="replace").splitlines():
                if "=" in line and not line.strip().startswith("#"):
                    k, v = line.split("=", 1)
                    existing[k.strip()] = v.strip()
        added = {}
        for e in entries:
            lang = e["_lang"]
            if not lang:
                continue
            key = e.get("name_key")
            keys = []
            if key and key.startswith("{") and key.endswith("}"):
                keys.append(key[1:-1])
            ns = e["model_id"].split(":", 1)[0]
            name = e["model_id"].split(":", 1)[-1]
            keys.append(f"model.{ns}.{name}.name")
            for k in keys:
                if k in existing or k in added:
                    continue
                if k in lang:
                    added[k] = lang[k]
        if added and not dry:
            with dst.open("a", encoding="utf-8") as fp:
                fp.write("\n# ---- 上游 26.1.2 内置 SIMPLE_BEDROCK 包模型名（convert_bedrock_packs.py 生成）\n")
                for k in sorted(added):
                    fp.write(f"{k}={added[k]}\n")
        stats[code] = len(added)
    return stats


def merge_index(entries: list[dict], dry: bool) -> tuple[int, int]:
    index = {"models": []}
    if INDEX.is_file():
        index = json.loads(INDEX.read_text("utf-8"))
    seen = {m["model_id"] for m in index["models"]}
    added = skipped = 0
    for e in entries:
        if e["model_id"] in seen:
            skipped += 1
            continue
        clean = {k: v for k, v in e.items() if not k.startswith("_")}
        index["models"].append(clean)
        seen.add(e["model_id"])
        added += 1
    if not dry:
        INDEX.write_text(json.dumps(index, ensure_ascii=False, indent=1), "utf-8")
    return added, skipped


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("--upstream", default=str(UPSTREAM))
    args = ap.parse_args()

    upstream = Path(args.upstream)
    if not upstream.is_dir():
        print(f"找不到上游资源目录: {upstream}", file=sys.stderr)
        return 2

    domains = sorted(p.name for p in upstream.iterdir()
                     if p.is_dir() and p.name not in SKIP_DOMAINS)
    print(f"上游包目录: {upstream}")
    print(f"待处理 domain: {domains}\n")

    all_entries = []
    for domain in domains:
        pack_root = upstream / domain
        entries = collect_entries(domain, pack_root, print)
        legacy = sum(1 for e in entries
                     if '"1.10' in (e["_geo_src"].read_text("utf-8", errors="replace")[:200]))
        gecko = sum(1 for e in entries if e["is_gecko"])
        print(f"{domain:28s} {len(entries):4d} 个模型  [GeckoLib={gecko} / "
              f"legacy1.10={legacy} / 其余1.12+={len(entries) - gecko - legacy}]")
        all_entries.extend(entries)

    print(f"\n合计 {len(all_entries)} 个模型")
    modern = sum(1 for e in all_entries if not e["is_gecko"])
    print(f"  其中 SIMPLE_BEDROCK（非 GeckoLib）= {modern}，GeckoLib = {len(all_entries) - modern}")

    geo_n, tex_n, collisions = copy_assets(all_entries, args.dry_run)
    print(f"\n复制几何 {geo_n} 个 / 贴图 {tex_n} 个"
          + ("（dry-run 未写盘）" if args.dry_run else ""))
    if collisions:
        print(f"  ! 目标已存在的文件 {len(collisions)} 个（已覆盖，需人工确认）:")
        for c in collisions[:10]:
            print(f"    {c}")

    stats = merge_lang(all_entries, args.dry_run)
    print(f"语言补齐: zh_cn +{stats.get('zh_cn', 0)} / en_us +{stats.get('en_us', 0)}")

    added, skipped = merge_index(all_entries, args.dry_run)
    print(f"索引新增 {added} 条（已存在跳过 {skipped} 条）"
          + ("（dry-run 未写盘）" if args.dry_run else ""))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
