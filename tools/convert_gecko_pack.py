#!/usr/bin/env python3
"""
把上游 26.1.2 内置默认皮肤包 (tlm_custom_pack/touhou_little_maid-1.0.0)
转换成 SauriaLib (GeckoLib 3 / 1.12.2) 能直接消费的资源布局。

上游布局:
  assets/<ns>/maid_model.json                  模型清单
  assets/<ns>/models/entity/<name>.json        Bedrock geo 模型
  assets/<ns>/animation/<name>.animation.json  动画 (每个模型 1~4 个文件)
  assets/<ns>/textures/entity/<name>.png       贴图

SauriaLib 的 GeckoLibCache 只扫描 assets/*/geo/*.json 与
assets/*/animations/*.json，因此必须重排目录；同时把同一模型的多个
动画文件合并成一个 animations map，因为 AnimatedGeoModel 的
getAnimationFileLocation() 只返回一个 ResourceLocation。

1.12.2 / GeckoLib 3 兼容性降级（真机日志驱动，见 README）:
  1) geo: 上游 3 个模型带 Bedrock 1.21 的 cube.uv.<face>.uv_rotation，
     SauriaLib 的 FaceUv POJO 只认 uv / uv_size / material_instance，
     命中即抛 UnrecognizedPropertyException 让整个 geo 加载失败 → 剥离。
  2) 动画关键帧: 上游 YSM 模型包用 query.* / ysm.* / v.* / tlm.* 等
     Molang 变量与 cond?a:b 三元表达式驱动骨骼；SauriaLib 内置的旧
     MolangParser 不支持 '?' 运算符、query.position_delta 等函数，
     解析时刷屏抛异常且该帧姿态失效 → 降级成常量数值（取 else 分支 /
     变量置 0 的受限算术求值），保留 lerp_mode 等合法结构字符串。
  3) timeline: 上游把物理模拟脚本写在 timeline.<t>[i] 字符串里
     (v.xxx=...; query.position_delta(...))，1.12.2 无对应变量 → 移除。
  4) geo per-face UV 缺面: 上游 Bedrock geo 允许 cube 只声明部分面的 uv，
     但 SauriaLib 的 GeoCube.quads 是定长 6 数组，缺面处 quad=null，
     renderCube 读 quad.normal 直接让客户端崩溃（换肤到 zhiban 实测）。
     27 个模型中 11 个有此问题 → 转换期用同 cube 已有面补齐 6 面。

产物:
  assets/<ns>/geo/<name>.json
  assets/<ns>/animations/<name>.json          (合并 + 清洗后)
  assets/<ns>/textures/entity/<name>.png
  assets/touhou_little_maid/maid_models.json (客户端索引)

用法:
  python3 tools/convert_gecko_pack.py --probe   # 只转 geckolib:winefox
  python3 tools/convert_gecko_pack.py          # 转全部 is_gecko 模型
"""
import argparse
import json
import math
import re
import shutil
from collections import Counter
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]

UPSTREAM = Path("/workspace/tlm-26.1.2-sources/extracted/assets/touhou_little_maid/"
                "tlm_custom_pack/touhou_little_maid-1.0.0/assets")
OUT = ROOT / "src/main/resources/assets"

STATS = Counter()

# ---------------------------------------------------------------- geo 降级

def strip_unsupported_geo_fields(obj):
    """递归剥离 GeckoLib3 FaceUv 不认识的 1.21 字段（当前只有 uv_rotation）。"""
    if isinstance(obj, dict):
        for k in list(obj.keys()):
            if k == "uv_rotation":
                del obj[k]
                STATS["geo.uv_rotation 剥离"] += 1
            else:
                strip_unsupported_geo_fields(obj[k])
    elif isinstance(obj, list):
        for v in obj:
            strip_unsupported_geo_fields(v)
    return obj


# --------------------------------------------------- geo per-face UV 补齐
# SauriaLib 的 GeoCube.quads 是定长 6 数组，IGeoRenderer.renderCube 会遍历
# 全部元素并直接读 quad.normal。上游 Bedrock geo 允许 per-face uv 省略某些面
# （薄片/装饰部件很常见），解析后对应 quad 为 null → 客户端渲染崩溃。
# 真机证据: crash-2026-11-08_03.07.52-client.txt，换肤到 geckolib:zhiban 时
# NPE "Cannot read field \"normal\" because \"quad\" is null"。
# 27 个模型里有 11 个存在缺面，必须在转换期补齐 6 面。
GEO_FACES = ("north", "east", "south", "west", "up", "down")


def fill_missing_cube_faces(geo_data):
    """把 per-face uv 的 cube 补齐 6 个面，避免 GeckoLib3 拿到 null quad。

    缺失面复用同一 cube 里已有的合法面 uv（保证 uv_size 非零、quad 可构建）；
    简写数组 uv 由 GeckoLib3 自行展开 6 面，不处理。
    """
    def walk(bones):
        for b in bones or []:
            if not isinstance(b, dict):
                continue
            for c in b.get("cubes", []) or []:
                if not isinstance(c, dict):
                    continue
                uv = c.get("uv")
                if not isinstance(uv, dict):
                    continue  # 简写 [u, v] uv 由 GeckoLib3 自行展开
                template = None
                for f in GEO_FACES:
                    v = uv.get(f)
                    if not (isinstance(v, dict) and isinstance(v.get("uv"), list)):
                        continue
                    size = v.get("uv_size", [1, 1])
                    if isinstance(size, list) and len(size) >= 2 and size[0] and size[1]:
                        template = {"uv": list(v["uv"]), "uv_size": list(size)}
                        break
                if template is None:
                    template = {"uv": [0, 0], "uv_size": [1, 1]}
                for f in GEO_FACES:
                    if not isinstance(uv.get(f), dict):
                        uv[f] = dict(template)
                        STATS["geo.缺面补齐"] += 1
            walk(b.get("children"))

    for g in geo_data.get("minecraft:geometry") or []:
        if isinstance(g, dict):
            walk(g.get("bones"))
    walk(geo_data.get("bones"))
    return geo_data


# ------------------------------------------------- 动画 Molang → 常量降级

_MATH = {
    "min": min, "max": max, "abs": abs, "exp": math.exp,
    "sin": math.sin, "cos": math.cos, "tan": math.tan,
    "sqrt": math.sqrt, "floor": math.floor, "ceil": math.ceil,
    "round": round, "pow": math.pow, "atan": math.atan,
    "atan2": math.atan2, "log": math.log, "trunc": math.trunc,
    "clamp": lambda x, a, b: max(a, min(b, x)),
    "lerp": lambda a, b, t: a + (b - a) * t,
}

class _NameSpace(dict):
    """未知标识符（未登记的 math 函数 / 变量）一律求值成 0，不让 eval 炸。"""
    def __missing__(self, key):
        return 0.0 if not key.startswith("__m_") else _zero_func

def _zero_func(*_a):
    return 0.0

_NS = _NameSpace({"__builtins__": {}, "pi": math.pi,
                  "true": 1.0, "false": 0.0, "True": 1.0, "False": 0.0})
for _k, _f in _MATH.items():
    _NS["__m_" + _k] = _f

_MOLANG_VAR = re.compile(
    r"\b(?:query|q|v|variable|temp|ysm|tlm|c|math.molang)\.[\w.]+")
_NUMERIC = re.compile(r"^[+-]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d+)?$")
_SAFE = re.compile(r"^[\s0-9eE+\-*/().,<>=_A-Za-z]+$")


def _top_level_index(s: str, ch: str) -> int:
    depth = 0
    for i, c in enumerate(s):
        if c == "(":
            depth += 1
        elif c == ")":
            depth -= 1
        elif c == ch and depth == 0:
            return i
    return -1


def _fold_ternary(s: str) -> str:
    """把 cond?a:b 折叠为 else 分支 b（1.12.2 无对应变量，条件均按 false 处理）。
    反复处理以覆盖嵌套；顶层用括号深度定位，避免被内层括号干扰。"""
    for _ in range(32):
        q = _top_level_index(s, "?")
        if q < 0:
            return s
        depth, colon = 0, -1
        for i in range(q + 1, len(s)):
            c = s[i]
            if c == "(":
                depth += 1
            elif c == ")":
                depth -= 1
            elif c == ":" and depth == 0:
                colon = i
                break
        if colon < 0:
            return "0"
        s = s[colon + 1:].strip()
    return "0"


def molang_to_const(expr: str):
    """Molang 表达式 → 1.12.2 GeckoLib3 可直接解析的 float。
    只做数值降级，不追求还原上游动态变量（1.12.2 本就无驱动源）。"""
    s = expr.strip()
    if _NUMERIC.match(s):
        return float(s)
    # 赋值/物理模拟脚本（timeline）不是姿态数值，直接 0
    if "=" in s or ";" in s:
        STATS["anim.timeline/脚本置0"] += 1
        return 0.0
    s = _fold_ternary(s)
    s = re.sub(r"\bmath\.(\w+)\s*\(", r"__m_\1(", s)
    s = _MOLANG_VAR.sub("0", s)
    s = s.replace("&&", " and ").replace("||", " or ")
    s = re.sub(r"!(?!=)", " not ", s)
    if not _SAFE.match(s):
        STATS["anim.无法降级置0"] += 1
        return 0.0
    try:
        val = float(eval(s, _NS))  # noqa: S307 - 表达式来自本地资源且已过字符白名单
        if not math.isfinite(val):
            raise ValueError
        STATS["anim.Molang降级为常量"] += 1
        return val
    except Exception:
        STATS["anim.求值失败置0"] += 1
        return 0.0


def clean_keyframe_value(v):
    """只清洗关键帧的数值部分，lerp_mode 等结构字符串原样保留。"""
    if isinstance(v, str):
        return molang_to_const(v)
    if isinstance(v, list):
        return [clean_keyframe_value(x) for x in v]
    if isinstance(v, dict):
        return {k: (v2 if k == "lerp_mode" else clean_keyframe_value(v2))
                for k, v2 in v.items()}
    return v


def clean_animation(data):
    """精确路径清洗：bones.*.{rotation,position,scale} 的关键帧 + timeline 脚本。"""
    for _an, ad in data.get("animations", {}).items():
        if not isinstance(ad, dict):
            continue
        for _bone, bd in ad.get("bones", {}).items():
            if not isinstance(bd, dict):
                continue
            for chan in ("rotation", "position", "scale"):
                if chan not in bd:
                    continue
                frames = bd[chan]
                if isinstance(frames, dict):
                    # { "0.0": [x,y,z] | {"lerp_mode":..., "post":[...]}, ... }
                    for t, val in list(frames.items()):
                        frames[t] = clean_keyframe_value(val)
                else:
                    # 上游约一半动画用数组形式：rotation: [x,y,z] 或单个字符串/数值
                    bd[chan] = clean_keyframe_value(frames)
        # 动画级 Molang 字段：blend_weight 等（不在 bones 下）
        for key in ("blend_weight", "start_delay", "loop_delay"):
            if isinstance(ad.get(key), str):
                ad[key] = molang_to_const(ad[key])
        tl = ad.get("timeline")
        if isinstance(tl, dict):
            for t, val in list(tl.items()):
                if isinstance(val, list):
                    kept = [x for x in val if not isinstance(x, str)]
                    if len(kept) != len(val):
                        STATS["anim.timeline脚本移除"] += len(val) - len(kept)
                    tl[t] = kept
                elif isinstance(val, str):
                    STATS["anim.timeline脚本移除"] += 1
                    tl[t] = []
    return data


# ------------------------------------------------------------------ 主流程

def load_json(p: Path):
    return json.loads(p.read_text(encoding="utf-8"))


def parse_rl(s: str):
    """'geckolib:models/entity/winefox.json' -> ('geckolib', 'models/entity/winefox.json')"""
    if ":" in s:
        ns, path = s.split(":", 1)
        return ns, path
    return "minecraft", s


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--probe", action="store_true", help="只转换 geckolib:winefox 一个模型")
    args = ap.parse_args()

    entries = []
    for manifest in sorted(UPSTREAM.glob("*/maid_model.json")):
        data = load_json(manifest)
        for m in data.get("model_list", []):
            if not m.get("is_gecko"):
                continue  # 非 GeckoLib 模型先不接，避免格式不兼容拖垮缓存
            if args.probe and m["model_id"] != "geckolib:winefox":
                continue
            entries.append((manifest.parent.name, m))

    print(f"待转换模型: {len(entries)}")
    index = []
    for ns, m in entries:
        model_id = m["model_id"]
        name = model_id.split(":", 1)[1]
        base = UPSTREAM / ns

        # geo: models/entity/<name>.json -> geo/<name>.json
        geo_src = base / "models" / "entity" / f"{name}.json"
        if not geo_src.exists():
            explicit = m.get("model")
            if explicit:
                ens, ep = parse_rl(explicit)
                geo_src = UPSTREAM / ens / ep
        if not geo_src.exists():
            print(f"  [跳过] {model_id}: 找不到 geo {geo_src}")
            continue
        geo_dst = OUT / ns / "geo" / f"{name}.json"
        geo_dst.parent.mkdir(parents=True, exist_ok=True)
        geo_data = load_json(geo_src)
        # 上游少数模型标 1.21.0，结构仍是 minecraft:geometry（Bedrock 1.12 布局）
        if geo_data.get("format_version") == "1.21.0" and "minecraft:geometry" in geo_data:
            geo_data["format_version"] = "1.12.0"
            STATS["geo.1.21.0版本号归一化"] += 1
        strip_unsupported_geo_fields(geo_data)
        fill_missing_cube_faces(geo_data)
        geo_dst.write_text(json.dumps(geo_data, ensure_ascii=False, indent=1), encoding="utf-8")

        # 贴图
        tex_src = base / "textures" / "entity" / f"{name}.png"
        tex_dst = OUT / ns / "textures" / "entity" / f"{name}.png"
        if tex_src.exists():
            tex_dst.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(tex_src, tex_dst)
            tex_ok = True
        else:
            tex_ok = False
            print(f"  [警告] {model_id}: 缺少贴图 {tex_src.name}")

        # 合并动画: animation/xxx.json -> animations/<name>.json
        merged = {"format_version": "1.8.0", "animations": {}}
        anim_count = 0
        for rl in m.get("animation", []):
            ans, apath = parse_rl(rl)
            src = UPSTREAM / ans / apath
            if not src.exists():
                src = base / apath
            if not src.exists():
                print(f"  [警告] {model_id}: 找不到动画 {rl}")
                continue
            merged["animations"].update(load_json(src).get("animations", {}))
            anim_count += 1
        clean_animation(merged)
        anim_dst = OUT / ns / "animations" / f"{name}.json"
        anim_dst.parent.mkdir(parents=True, exist_ok=True)
        anim_dst.write_text(json.dumps(merged, ensure_ascii=False, indent=1), encoding="utf-8")

        index.append({
            "model_id": model_id,
            "namespace": ns,
            "name": name,
            "geo": f"{ns}:geo/{name}.json",
            "texture": f"{ns}:textures/entity/{name}.png" if tex_ok else None,
            "animation": f"{ns}:animations/{name}.json" if anim_count else None,
            "scale": m.get("render_entity_scale", 1.0),
            "render_item_scale": float(m.get("render_item_scale", 1.0) or 1.0),
            "description": m.get("description", []),
            "name_key": m.get("name"),
        })
        print(f"  [OK] {model_id}: geo=1 tex={int(tex_ok)} anim文件={anim_count} "
              f"合并动画={len(merged['animations'])} scale={m.get('render_entity_scale', 1.0)}")

    idx = OUT / "touhou_little_maid" / "maid_models.json"
    idx.parent.mkdir(parents=True, exist_ok=True)
    idx.write_text(json.dumps({"models": index}, ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"\n索引写入: {idx} ({len(index)} 个模型)")

    credits = OUT / "touhou_little_maid" / "MODEL_PACK_CREDITS.txt"
    credits.write_text(
        "女仆模型 / 贴图 / 动画资源来自 TouhouLittleMaid 26.1.2 内置默认模型包\n"
        "原作者: TartaricAcid 及模型包贡献者 (见各 pack 的 lang/*_credits 与 authors_and_credits)\n"
        "许可: 代码 MIT / 美术模型 CC BY-NC-SA 4.0 (署名-非商业性使用-相同方式共享)\n"
        "本移植仅用于 1.12.2 兼容性验证，未做任何商业使用。\n",
        encoding="utf-8")
    print(f"署名文件: {credits}")

    print("\n=== 兼容性降级统计 ===")
    for k, v in sorted(STATS.items()):
        print(f"  {k:28s} {v}")


if __name__ == "__main__":
    main()
