#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
项目一致性校验 —— 把「只做了贴图、没做功能 / 资源路径写错」变成可自动检查的问题。

背景：本项目是 26.1.2 → 1.12.2 + Outlands 的手工移植，代码 200+ 个类、
资源 300+ 个文件，靠人眼维护必然腐烂。历史真实事故：
  1) 66 个物品的 inventory 模型映射从未注册，创造栏全是紫黑方块；
  2) 全部 blockstates 的 model 路径漏了 `block/` 前缀，方块放下后没有实体模型；
  3) 17 个物品注册成 `new Item()` 空壳，有贴图没行为。
这三类问题编译、服务端启动、主菜单都测不出来，只有真开客户端才暴露。

本脚本做纯静态检查（不需要启动 Minecraft），可在每次改动后 / 追随上游前运行：

  python3 tools/check_project_integrity.py                 # 人类可读报告
  python3 tools/check_project_integrity.py --strict       # 有 ERROR 时 exit 1（可接 CI）
  python3 tools/check_project_integrity.py --json out.json
  python3 tools/check_project_integrity.py --upstream /path/to/26.1.2/extracted

检查项：
  A. 注册物品：models/item 模型、lang 键、是否为空壳 new Item()
  B. 方块资源：blockstates 引用的 model 是否真实存在、variant 是否带 1.12.2 的 normal
  C. 贴图引用：模型 JSON 里本 mod 命名空间的贴图是否真实存在
  D. 源码标注：@upstream / @parity 覆盖率（追随上游的元数据基线）
  E. 上游快照：上游包 / 类数量与本地对比（仅 --upstream 指向目录存在时）
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from collections import Counter
from pathlib import Path

MOD_ID = "touhou_little_maid"
ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets" / MOD_ID
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
ITEMS_REG = JAVA / "registry/MaidItems.java"

errors: list[str] = []
warns: list[str] = []
info: list[str] = []
stats: dict[str, object] = {}


def err(msg: str) -> None:
    errors.append(msg)


def warn(msg: str) -> None:
    warns.append(msg)


def note(msg: str) -> None:
    info.append(msg)


def read_ids() -> list[str]:
    """从 MaidItems.REGISTERED_IDS 里抽出注册清单，作为「物品应当有什么」的唯一真相。"""
    if not ITEMS_REG.exists():
        err(f"找不到 {ITEMS_REG}")
        return []
    text = ITEMS_REG.read_text(encoding="utf-8")
    m = re.search(r"REGISTERED_IDS\s*=\s*List\.of\((.*?)\n\s*\);", text, re.S)
    if not m:
        err("MaidItems.java 里没找到 REGISTERED_IDS = List.of(...)；注册清单口径变了，请更新本脚本")
        return []
    ids = re.findall(r'"([a-z0-9_]+)"', m.group(1))
    return list(dict.fromkeys(ids))


def load_json(path: Path) -> dict | list | None:
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except Exception as exc:  # noqa: BLE001
        err(f"JSON 解析失败 {path.relative_to(ROOT)}: {exc}")
        return None


def walk_json_strings(node):
    if isinstance(node, dict):
        for v in node.values():
            yield from walk_json_strings(v)
    elif isinstance(node, list):
        for v in node:
            yield from walk_json_strings(v)
    elif isinstance(node, str):
        yield node


# ---------------------------------------------------------------- A 物品
def check_items(ids: list[str]) -> None:
    item_models = ASSETS / "models/item"
    lang_files = sorted((ASSETS / "lang").glob("*.lang"))
    zh = ASSETS / "lang/zh_cn.lang"
    lang_text = "\n".join(p.read_text(encoding="utf-8") for p in lang_files if p.exists())

    missing_model = [i for i in ids if not (item_models / f"{i}.json").exists()]
    # 1.12.2 的 lang 有三种常见写法：item.<id>= / item.<id>.name= / tile.<id>.name=
    missing_lang = [
        i for i in ids
        if not re.search(
            rf"^(?:item|tile)\.{MOD_ID}\.{re.escape(i)}(?:\.name|\.tip)?=",
            lang_text, re.M)
    ]
    reg_text = ITEMS_REG.read_text(encoding="utf-8") if ITEMS_REG.exists() else ""
    shells = re.findall(r"configure\(\s*new\s+Item\(\)\s*,\s*\"([a-z0-9_]+)\"\s*\)", reg_text)
    default_shells = bool(re.search(r"default\s*->\s*configure\(\s*new\s+Item\(\)", reg_text))

    # 注册清单与 build() 的差集：上游新增物品却忘了接实现时，这里立刻点名。
    uncovered: list[str] = []
    b = re.search(r"private static Item build\(String id\) \{(.*?)\n    \}", reg_text, re.S)
    if b:
        covered: set[str] = set()
        for seg in re.findall(r"case\s+(.*?)\s*->", b.group(1), re.S):
            covered.update(re.findall(r'"([a-z0-9_]+)"', seg))
        uncovered = [i for i in ids if i not in covered]
    else:
        warn("[A] 没找到 build() 方法体，跳过注册清单 / case 差集检查")

    stats["registered_items"] = len(ids)
    stats["item_models_present"] = len(ids) - len(missing_model)
    stats["empty_shell_items"] = len(shells) + (1 if default_shells else 0)
    stats["build_uncovered_ids"] = len(uncovered)
    stats["item_models"] = len(list(item_models.glob("*.json")))

    if missing_model:
        err(f"[A] {len(missing_model)} 个注册物品缺 models/item/<id>.json: {', '.join(missing_model)}")
    if missing_lang:
        err(f"[A] {len(missing_lang)} 个注册物品缺 lang 键: {', '.join(missing_lang)}")
    if shells:
        err(f"[A] {len(shells)} 个物品仍是 new Item() 空壳: {', '.join(shells)}")
    if default_shells:
        err("[A] MaidItems.build() 的 default 分支仍静默返回 new Item() 空壳")
    if uncovered:
        err(f"[A] {len(uncovered)} 个注册 id 在 build() 里没有 case（会走 default）: {', '.join(uncovered)}")
    if not zh.exists():
        err("[A] 缺 zh_cn.lang")
    note(f"[A] 注册物品 {len(ids)} 个 / item 模型文件 {stats['item_models']} 个 / 空壳 {stats['empty_shell_items']} 个")


# ---------------------------------------------------------------- B 方块模型
def check_blockstates() -> None:
    bs_dir = ASSETS / "blockstates"
    files = sorted(bs_dir.glob("*.json"))
    stats["blockstates_files"] = len(files)
    broken: list[str] = []
    variant_issues: list[str] = []

    for f in files:
        data = load_json(f)
        if not isinstance(data, dict):
            continue
        variants = data.get("variants")
        if not isinstance(variants, dict):
            err(f"[B] {f.name} 没有 variants（1.12.2 必需）")
            continue
        for variant, body in variants.items():
            model = None
            if isinstance(body, dict):
                model = body.get("model")
            elif isinstance(body, list) and body and isinstance(body[0], dict):
                model = body[0].get("model")
            elif isinstance(body, str):  # 1.13+ 简写
                model = body
            if not model:
                err(f"[B] {f.name} 的 variant '{variant}' 没有 model")
                continue
            # 1.13+ 的空 variant 在 1.12.2 不存在；无属性方块必须用 "normal"
            if variant == "":
                variant_issues.append(f"{f.name}: 空 variant（1.12.2 应写 normal）")
            if ":" not in model:
                # 无命名空间 == minecraft，交给原版，不检查
                continue
            ns, path = model.split(":", 1)
            if ns != MOD_ID:
                continue
            # 1.12.2 的 Variant$Deserializer#getResourceLocationBlock **无条件**把 path 拼成
            # "block/" + path（javap -v 的 BootstrapMethods 里就是 `block/\u0001`，
            # 方法体 29 字节，没有 startsWith 判断）。所以：
            #   touhou_little_maid:xxx       -> models/block/xxx.json        （正确）
            #   touhou_little_maid:block/xxx -> models/block/block/xxx.json  （FileNotFound）
            # 26.1 是 1.21 格式，必须显式写 block/；两个版本不能混用。
            # 真机日志里表现为 "Exception loading model ...:block/block/xxx"。
            # build148 之前 verify_resource_refs.py / verify_bed_assets.py 把这条规则写反了，
            # 替错误写法背书；现已统一，见 tools/verify_block_model_refs.py。
            if path.startswith("block/") or path.startswith("item/"):
                broken.append(f"{f.name}:{variant} -> {model} "
                              f"(1.12.2 不要写 block/ 前缀，Forge 会自动补，否则变成 block/block/)")
                continue
            target = ASSETS / "models/block" / f"{path}.json"
            if not target.exists():
                broken.append(f"{f.name}:{variant} -> {model} (期望 models/block/{path}.json)")

    stats["blockstates_broken_model_refs"] = len(broken)
    if broken:
        err(f"[B] {len(broken)} 条 blockstates 的 model 指向不存在的模型文件:")
        for b in broken[:30]:
            err(f"      {b}")
        if len(broken) > 30:
            err(f"      ... 另有 {len(broken) - 30} 条")
    if variant_issues:
        err(f"[B] {len(variant_issues)} 个文件用了 1.13+ 的空 variant: {', '.join(variant_issues)}")
    note(f"[B] blockstates {len(files)} 个 / 断链 {len(broken)} 条")


# ---------------------------------------------------------------- C 贴图引用
def texture_refs(node):
    """只取 JSON 里 textures 字典的值；parent 是模型引用，不在这里校验（见 B）。"""
    if isinstance(node, dict):
        for key, value in node.items():
            if key == "textures":
                yield from walk_json_strings(value)
            else:
                yield from texture_refs(value)
    elif isinstance(node, list):
        for value in node:
            yield from texture_refs(value)


def check_textures() -> None:
    models_dir = ASSETS / "models"
    missing: list[str] = []
    checked = 0
    for f in sorted(models_dir.rglob("*.json")):
        data = load_json(f)
        if data is None:
            continue
        for s in texture_refs(data):
            if not isinstance(s, str) or ":" not in s:
                continue
            ns, path = s.split(":", 1)
            if ns != MOD_ID:
                continue
            if not (path.startswith("item/") or path.startswith("block/")
                    or path.startswith("textures/")):
                continue
            checked += 1
            rel = path[9:] if path.startswith("textures/") else path
            png = ASSETS / "textures" / f"{rel}.png"
            if not png.exists():
                missing.append(f"{f.relative_to(ROOT)} -> {s}")
    stats["texture_refs_checked"] = checked
    stats["texture_refs_missing"] = len(missing)
    if missing:
        err(f"[C] {len(missing)} 条模型贴图引用找不到 PNG:")
        for m in missing[:20]:
            err(f"      {m}")
    note(f"[C] 校验贴图引用 {checked} 条 / 缺失 {len(missing)} 条")


# ---------------------------------------------------------------- D 源码标注
UPSTREAM_TAG = re.compile(r"@upstream\s+\S+")
PARITY_TAG = re.compile(r"@parity\s+\S+")


def check_annotations() -> None:
    files = sorted(JAVA.rglob("*.java"))
    with_up, with_parity, unannotated = [], [], []
    for f in files:
        text = f.read_text(encoding="utf-8")
        head = text[:3000]  # 类 Javadoc 一定在文件头
        u = bool(UPSTREAM_TAG.search(head))
        p = bool(PARITY_TAG.search(head))
        rel = str(f.relative_to(JAVA))
        if u:
            with_up.append(rel)
        if p:
            with_parity.append(rel)
        if not u:
            unannotated.append(rel)
    stats["java_files"] = len(files)
    stats["java_with_upstream"] = len(with_up)
    stats["java_with_parity"] = len(with_parity)
    stats["java_unannotated"] = len(unannotated)
    note(f"[D] Java 文件 {len(files)} 个 / @upstream {len(with_up)} / @parity {len(with_parity)}")
    # 标注不全不是 ERROR：这是渐进式补齐的基线，只作提醒
    if unannotated:
        warn(f"[D] {len(unannotated)} 个类尚无 @upstream 标注（追随上游时按清单补齐）")


# ---------------------------------------------------------------- E 上游快照
def check_upstream(up: Path | None) -> None:
    if up is None:
        # 常见位置自动探测：不强制要求，缺上游目录时脚本仍可跑 A~D
        for cand in (ROOT.parent / "tlm-26.1.2-sources/extracted",
                     Path("/workspace/tlm-26.1.2-sources/extracted")):
            if cand.exists():
                up = cand
                break
    if up is None or not up.exists():
        note("[E] 未提供上游源码目录，跳过包结构对比（用 --upstream 指定）")
        return
    up_java = up / "com/github/tartaricacid/touhoulittlemaid"
    if not up_java.exists():
        note(f"[E] {up} 下没找到主包，跳过")
        return
    up_files = list(up_java.rglob("*.java"))
    up_pkgs = Counter(str(p.parent.relative_to(up_java)) for p in up_files)
    local_files = list(JAVA.rglob("*.java"))
    local_pkgs = Counter(str(p.parent.relative_to(JAVA)) for p in local_files)
    stats["upstream_java_files"] = len(up_files)
    stats["upstream_packages"] = len(up_pkgs)
    stats["local_java_files"] = len(local_files)
    stats["local_packages"] = len(local_pkgs)
    note(f"[E] 上游 {len(up_files)} 类 / {len(up_pkgs)} 包；本地 {len(local_files)} 类 / {len(local_pkgs)} 包")
    # 输出上游 Top 包，提醒「上游大改时要重新对齐哪些域」
    top = up_pkgs.most_common(12)
    info.append("      上游包规模 Top12: " + ", ".join(f"{k}({v})" for k, v in top))


def main() -> int:
    ap = argparse.ArgumentParser(description="TLM 1.12.2 移植项目一致性校验")
    ap.add_argument("--strict", action="store_true", help="存在 ERROR 时返回非 0")
    ap.add_argument("--json", type=str, default="", help="把结果另存为 JSON")
    ap.add_argument("--upstream", type=str, default="", help="上游 26.1.2 反编译源码目录")
    args = ap.parse_args()

    up = Path(args.upstream) if args.upstream else None
    ids = read_ids()
    check_items(ids)
    check_blockstates()
    check_textures()
    check_annotations()
    check_upstream(up)

    print("=" * 72)
    print("TLM 1.12.2 移植项目 —— 一致性校验报告")
    print("=" * 72)
    for line in info:
        print(line)
    if warns:
        print("\n--- WARN ---")
        for w in warns:
            print(w)
    if errors:
        print(f"\n--- ERROR ({len(errors)}) ---")
        for e in errors:
            print(e)
    else:
        print("\n--- ERROR --- 无")
    print(f"\n结论: {len(errors)} ERROR / {len(warns)} WARN")

    if args.json:
        out = {"stats": stats, "errors": errors, "warns": warns, "info": info}
        Path(args.json).write_text(json.dumps(out, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"JSON 已写入 {args.json}")

    return 1 if (args.strict and errors) else 0


if __name__ == "__main__":
    sys.exit(main())
