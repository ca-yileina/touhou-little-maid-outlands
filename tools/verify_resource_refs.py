#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 资源引用完整性校验 (build 129)

固化为「紫黑方块」事故补的盲区检查：blockstate 引用的 model 必须能被
Minecraft 按 1.12.2 规则解析到真实文件。

1.12.2 的解析规则是**无条件加前缀**：Variant$Deserializer#getResourceLocationBlock
把 path 拼成 "block/" + path（javap -v 的 BootstrapMethods 里是 `block/\u0001`）。所以：

    touhou_little_maid:maid_bed_tesr_empty        -> models/block/maid_bed_tesr_empty.json  OK
    touhou_little_maid:block/maid_bed_tesr_empty  -> models/block/block/...                 断裂

build148 之前本脚本按「models/<path>.json」解析（漏了这层前缀），于是**只有写错才通过**：
163 条错误引用被判成正确，反而把 check_project_integrity 的真话盖掉了。现已修正。

本脚本逐条解析三类引用：
  - blockstates/*  -> models/**（含 namespace 与 block/ 子目录）
  - models/**      -> 父模型 parent
  - models/**      -> textures 贴图（.png）
外加针对床的专项检查：7 色 quad 与贴图齐备、TESR 渲染类接线正确。

不依赖 Minecraft，只读源码/资源。用法: python3 tools/verify_resource_refs.py
"""
from __future__ import annotations

import glob
import json
import os
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "src/main/resources/assets/touhou_little_maid"

PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def resolve(rl: str, base: str, ext: str):
    """按 1.12.2 规则解析 namespace:path -> (是否本命名空间, 本地相对路径)。"""
    ns, _, path = rl.rpartition(":")
    if not ns:
        path, ns = rl, "minecraft"
    if path.startswith("#"):
        return None, "local-var"
    if ns != "touhou_little_maid":
        return None, "external"
    return os.path.join("src/main/resources/assets/touhou_little_maid", base, path + ext), "local"


def resolve_block_model(rl: str):
    """blockstate 的 model：1.12.2 会无条件拼上 "block/"，见文件头。"""
    if ":" in rl:
        ns, path = rl.split(":", 1)
        if ns != "touhou_little_maid":
            return None, "external"
    else:
        path = rl
    if path.startswith(("block/", "item/")):
        return None, "prefixed"
    return RES / "models/block" / (path + ".json"), "local"


def group_blockstate():
    print("[A] blockstate -> model 引用（本次事故盲区）")
    missing = []
    checked = 0
    for f in sorted(glob.glob(str(RES / "blockstates/*.json"))):
        data = json.load(open(f, encoding="utf-8"))

        def walk(o):
            nonlocal checked
            if isinstance(o, dict):
                if "model" in o and not o["model"].startswith("#"):
                    checked += 1
                    target, kind = resolve_block_model(o["model"])
                    if kind == "prefixed":
                        missing.append((os.path.basename(f), o["model"],
                                        "blockstate 的 model 不该带 block/（会被拼成 block/block/）"))
                    elif kind == "local" and not target.exists():
                        missing.append((os.path.basename(f), o["model"], str(target)))
                for v in o.values():
                    walk(v)
            elif isinstance(o, list):
                for v in o:
                    walk(v)

        walk(data.get("variants", {}))
    check("所有 blockstate 均为合法 JSON", True)
    check(f"blockstate model 引用全部可解析（共 {checked} 条）", not missing,
          f"缺失 {len(missing)}: {missing[:3]}")
    # 专项：这 16 个方块的模型文件必须真实存在（引用形式由上面的通用检查覆盖）
    for name in ("bookshelf", "computer", "keyboard", "shrine", "snack_cabinet",
                 "scarecrow_lower", "scarecrow_upper", "maid_bed_tesr_empty",
                 "cchess", "wchess", "gomoku", "garage_kit", "model_switcher",
                 "picnic_basket", "maid_beacon_up", "maid_beacon_down"):
        target = RES / "models/block" / (name + ".json")
        check("方块模型存在 models/block/" + name, target.exists())


def group_model():
    print("[B] model -> parent / texture 引用")
    bad_parent = []
    bad_tex = []
    for f in glob.glob(str(RES / "models/**/*.json"), recursive=True):
        data = json.load(open(f, encoding="utf-8"))
        rel = os.path.relpath(f, ROOT)
        if "parent" in data and not data["parent"].startswith("#"):
            p, kind = resolve(data["parent"], "models", ".json")
            if kind == "local" and not (ROOT / p).exists():
                bad_parent.append((rel, data["parent"]))
        for k, v in data.get("textures", {}).items():
            if isinstance(v, str) and not v.startswith("#"):
                p, kind = resolve(v, "textures", ".png")
                if kind == "local" and not (ROOT / p).exists():
                    bad_tex.append((rel, k, v))
    check("model parent 引用全部可解析", not bad_parent, str(bad_parent[:3]))
    check("model texture 引用全部可解析", not bad_tex, str(bad_tex[:3]))


def group_bed():
    print("[C] 女仆床 TESR 资源齐备")
    colors = ("black", "blue", "green", "pink", "purple", "white", "yellow")
    for c in colors:
        quad = RES / "models/bedrock_bed" / (c + ".json")
        tex = RES / "textures/bedrock/block/maid_bed" / (c + ".png")
        bs = RES / "blockstates" / (c + "_maid_bed.json")
        check(f"{c}: quad / 贴图 / blockstate 齐备",
              quad.exists() and tex.exists() and bs.exists())
    # quad 数据自检
    blue = json.load(open(str(RES / "models/bedrock_bed/blue.json"), encoding="utf-8"))
    check("blue 双人床 quad 数 > 单人床（上游 276）", len(blue.get("quads", [])) > 200,
          f"quads={len(blue.get('quads', []))}")
    check("quad 含 v/uv/l 字段", all("v" in q and "uv" in q and "l" in q
                                   for q in blue["quads"][:20]))
    # TESR 渲染类接线
    java = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client"
    render = (java / "RenderMaidBed.java").read_text(encoding="utf-8")
    model = (java / "BedrockBedModel.java").read_text(encoding="utf-8")
    check("RenderMaidBed 绑定 TileEntityJoy + FOOT 判定",
          "TileEntitySpecialRenderer<TileEntityJoy>" in render and "Part.FOOT" in render)
    check("BedrockBedModel 从 bedrock_bed/<color>.json 加载",
          '"models/bedrock_bed/" + color + ".json"' in model)
    proxy = (java / "ClientProxy.java").read_text(encoding="utf-8")
    check("ClientProxy 注册床 TESR", "new RenderMaidBed()" in proxy)


def main():
    print("=== 资源引用完整性校验 (build 129) ===")
    group_blockstate()
    group_model()
    group_bed()
    print("")
    print(f"VERDICT  PASS={PASS} FAIL={FAIL}")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
