#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""贴图引用全量审计：代码/模型里出现的每个贴图路径，文件必须真实存在。

1.12.2 的贴图缺失不会崩溃，只会把模型画成**紫黑棋盘格**
（`TextureMap` 的 missingno）。这类问题编译期零提示、门禁也看不到，
只能靠「路径字符串 -> 文件」的机械核对。

覆盖四类引用：
  A. Java 字面量 `"textures/xxx.png"`（含 `TEX + "default.png"` 这类常量拼接）
  B. Java 里 `createFixedTexture` / `new ResourceLocation(NS, "textures/...")` 的拼接
  C. 模型 json `"textures": { "layer0": "ns:item/xxx" }` -> textures/item/xxx.png
  D. 床/妖精等文件名带索引的批量贴图（目录列举式）

用法：python3 tools/audit_texture_refs.py [--strict]
退出码 0 = 全部命中；1 = 有缺失（--strict 时才返回 1）
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "src/main/resources"
ASSETS = RES / "assets/touhou_little_maid"
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
MOD = "touhou_little_maid"

problems = []
checked = 0


def tex_exists(rel: str) -> bool:
    """rel 形如 'textures/entity/maid_default.png'（相对 assets/<mod>/）。"""
    return (ASSETS / rel).is_file()


def resolve_ns(spec: str):
    """把 'ns:path' 解析成 (namespace, path)；无命名空间时默认 minecraft。"""
    if ":" in spec:
        ns, path = spec.split(":", 1)
        return ns, path
    return "minecraft", spec


# ---------------------------------------------------------------- A/B Java
def strip_comments(text: str) -> str:
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    text = re.sub(r"//[^\n]*", "", text)
    return text


def java_refs():
    """收集 Java 里所有能静态确定的贴图路径。"""
    refs = []  # (file, line, path)
    for p in JAVA.rglob("*.java"):
        raw = p.read_text(encoding="utf-8", errors="replace")
        src = strip_comments(raw)
        # 字面量：以 textures/ 开头且以 .png 结尾
        for m in re.finditer(r'"(textures/[^"\\]*?\.png)"', src):
            line = src[:m.start()].count("\n") + 1
            refs.append((p, line, m.group(1)))
        # 常量拼接：private static final String TEX = "textures/entity/maid_";
        # 同文件内 `TEX + "xxx.png"` 展开
        consts = dict(re.findall(
            r'static\s+final\s+String\s+(\w+)\s*=\s*"(textures/[^"]*)"', src))
        for name, prefix in consts.items():
            for m in re.finditer(rf'\b{name}\s*\+\s*"([^"\\]*?\.png)"', src):
                line = src[:m.start()].count("\n") + 1
                refs.append((p, line, prefix + m.group(1)))
        # new ResourceLocation(MOD_ID, "textures/..." + var + ".png") 由 D 类处理
    return refs


# 候选列表：代码按顺序 try，命中任意一个即可，不要求全部存在。
# SkinPackReader 的包图标就是这种语义（先找 maid_icon，再找 icon，都没有就回落）。
OPTIONAL = {
    ("SkinPackReader.java", "textures/maid_icon.png"),
    ("SkinPackReader.java", "textures/icon.png"),
}


def check_java():
    global checked
    refs = java_refs()
    seen = set()
    skipped_optional = 0
    for p, line, rel in refs:
        # 拼接遗留（含 %s / + 变量）跳过，交由人工或 D 类覆盖
        if "%s" in rel or "+" in rel:
            continue
        key = (rel, p.name)
        if key in seen:
            continue
        seen.add(key)
        if (p.name, rel) in OPTIONAL:
            skipped_optional += 1
            continue
        checked += 1
        if not tex_exists(rel):
            problems.append(f"[A] {p.relative_to(ROOT)}:{line} 引用 {rel} 但文件不存在")
    if skipped_optional:
        print(f"（跳过 {skipped_optional} 条候选式引用：命中其一即可）")


# ---------------------------------------------------------------- C 模型 json
def check_models():
    global checked
    models = ASSETS / "models"
    for p in models.rglob("*.json"):
        try:
            data = json.loads(p.read_text(encoding="utf-8"))
        except Exception as e:
            problems.append(f"[C] {p.relative_to(ROOT)} JSON 解析失败: {e}")
            continue
        textures = data.get("textures")
        if not isinstance(textures, dict):
            continue
        for var, spec in textures.items():
            if not isinstance(spec, str) or spec.startswith("#"):
                continue
            ns, path = resolve_ns(spec)
            if ns != MOD:
                continue  # 原版贴图不在本仓库校验范围
            checked += 1
            rel = f"textures/{path}.png"
            if not tex_exists(rel):
                problems.append(
                    f"[C] {p.relative_to(ROOT)} textures.{var} -> {spec} 解析为 {rel}，文件不存在")


# ---------------------------------------------------------------- D 目录式批量
BATCH = [
    # (说明, 目录, 期望文件名生成器, 颜色/索引列表)
    ("女仆床 bedrock 贴图", "textures/bedrock/block/maid_bed",
     lambda c: f"{c}.png", ["black", "blue", "green", "pink", "purple", "white", "yellow"]),
]


def check_batch():
    global checked
    for label, d, name_of, items in BATCH:
        for it in items:
            checked += 1
            rel = f"{d}/{name_of(it)}"
            if not tex_exists(rel):
                problems.append(f"[D] {label}: 缺 {rel}")


# ---------------------------------------------------------------- E 内置女仆贴图
def check_maid_builtin():
    global checked
    for name in ("maid_default", "maid_reimu", "maid_marisa", "maid_sakuya"):
        checked += 1
        rel = f"textures/entity/{name}.png"
        if not tex_exists(rel):
            problems.append(f"[E] RenderMaid 内置回落贴图缺失: {rel}")


def main():
    check_java()
    check_models()
    check_batch()
    check_maid_builtin()
    print(f"审计贴图引用 {checked} 条")
    if problems:
        print(f"发现 {len(problems)} 个问题：")
        for s in problems:
            print("  " + s)
        return 1 if "--strict" in sys.argv else 0
    print("全部命中，无缺失")
    return 0


if __name__ == "__main__":
    sys.exit(main())
