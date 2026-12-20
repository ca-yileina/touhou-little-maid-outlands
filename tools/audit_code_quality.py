#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""TLM 1.12.2 代码质量体检（只读，不修改任何文件）。

对 src/main/java 下全部 .java 做静态扫描，输出可复现的量化结论：
  1. 未使用的 import（编译期可证，删除零功能影响）
  2. 零引用的 private 方法 / 字段（疑似死代码）
  3. 空 catch / 吞异常
  4. 超大文件 / 超长方法 / 深层嵌套
  5. 跨文件类引用图 -> 疑似死类候选（标注 MC 反射风险）
  6. 硬编码绝对路径 / 过时路径的脚本
  7. 重复代码块（>12 行的完全重复）

用法: python3 tools/audit_code_quality.py [--json]
退出码 0 恒为成功；本脚本是体检器，不是门禁。
"""
import re
import json
import sys
import hashlib
import collections
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src" / "main" / "java"
TOOLS = ROOT / "tools"

# ---------- 词法：去掉注释与字符串，但保留换行与结构 ----------
def strip_noise(s: str) -> str:
    out = []
    i, n = 0, len(s)
    while i < n:
        c = s[i]
        nxt = s[i + 1] if i + 1 < n else ""
        if c == "/" and nxt == "/":
            j = s.find("\n", i)
            if j < 0:
                break
            out.append("\n")
            i = j + 1
            continue
        if c == "/" and nxt == "*":
            j = s.find("*/", i + 2)
            if j < 0:
                break
            out.append("\n" * s[i:j].count("\n"))
            i = j + 2
            continue
        if c == '"':
            i += 1
            while i < n:
                if s[i] == "\\":
                    i += 2
                    continue
                if s[i] == '"':
                    i += 1
                    break
                if s[i] == "\n":
                    out.append("\n")
                i += 1
            out.append('""')
            continue
        if c == "'":
            i += 1
            while i < n:
                if s[i] == "\\":
                    i += 2
                    continue
                if s[i] == "'":
                    i += 1
                    break
                i += 1
            out.append("''")
            continue
        out.append(c)
        i += 1
    return "".join(out)


def body_without_imports(clean: str) -> str:
    lines = []
    for ln in clean.splitlines():
        t = ln.strip()
        if t.startswith("import ") or t.startswith("package "):
            continue
        lines.append(ln)
    return "\n".join(lines)


def top_level_class_name(clean: str):
    m = re.search(r"\b(?:public\s+|final\s+|abstract\s+)*(?:class|interface|enum)\s+(\w+)", clean)
    return m.group(1) if m else None


def method_bodies(clean: str):
    """返回 (方法名, 起始行, 行数, 最大嵌套深度) 列表，基于大括号配对。"""
    res = []
    lines = clean.splitlines()
    # 找方法声明：以 ) 开头后跟 { 的行（排除控制语句）
    pat = re.compile(r"^\s*(?:(?:public|private|protected|static|final|synchronized|native|abstract)\s+)*"
                     r"[\w<>,\[\].?\s]+?\s+(\w+)\s*\([^;{]*\)\s*(?:throws [\w.,\s]+)?\{")
    for idx, ln in enumerate(lines):
        m = pat.match(ln)
        if not m:
            continue
        name = m.group(1)
        if name in ("if", "for", "while", "switch", "catch", "try", "synchronized", "else"):
            continue
        # 从该行起做大括号配对
        depth = 0
        started = False
        maxdepth = 0
        end = idx
        for j in range(idx, len(lines)):
            for ch in lines[j]:
                if ch == "{":
                    depth += 1
                    started = True
                    maxdepth = max(maxdepth, depth)
                elif ch == "}":
                    depth -= 1
            if started and depth <= 0:
                end = j
                break
        res.append((name, idx + 1, end - idx + 1, maxdepth))
    return res


def main():
    files = sorted(SRC.rglob("*.java"))
    report = {
        "java_files": len(files),
        "total_lines": 0,
        "unused_imports": [],
        "dead_private_methods": [],
        "dead_private_fields": [],
        "empty_catch": [],
        "large_files": [],
        "long_methods": [],
        "deep_nesting": [],
        "hardcoded_paths": [],
        "duplicate_blocks": [],
        "class_refcount": {},
        "suspected_dead_classes": [],
        "notes": [],
    }

    # 全文（去注释/字符串）缓存，供跨文件引用统计
    cleaned = {}
    raw = {}
    for f in files:
        t = f.read_text(encoding="utf-8", errors="replace")
        raw[f] = t
        cleaned[f] = strip_noise(t)
        report["total_lines"] += t.count("\n") + 1

    # ---- 1. 未使用 import ----
    # Javadoc 里的 {@link X} / {@code X} / @see X 也算「已使用」——
    # 删掉这类 import 会破坏文档链接解析。故在去噪正文之外，额外收集 Javadoc 引用名。
    for f, clean in cleaned.items():
        body = body_without_imports(clean)
        raw_text = raw[f]
        javadoc_names = set()
        # 抓完整 {@link Xxx#method(Arg1, Arg2)} 内容，方法签名参数里的类型也算「已使用」
        for jm in re.finditer(r"\{@(?:link|code|linkplain|value)\s+([^}]*)\}", raw_text):
            for ident in re.findall(r"\b([A-Z][A-Za-z0-9_]*)\b", jm.group(1)):
                javadoc_names.add(ident)
        for jm in re.finditer(r"@see\s+([\w.#(),\s]+)", raw_text):
            for ident in re.findall(r"\b([A-Z][A-Za-z0-9_]*)\b", jm.group(1)):
                javadoc_names.add(ident)
        for m in re.finditer(r"^\s*import\s+(static\s+)?([\w.]+)\s*;", clean, re.M):
            full = m.group(2)
            if full.endswith(".*"):
                continue  # 通配 import 不做判断
            simple = full.rsplit(".", 1)[-1]
            if simple == "*":
                continue
            # 该简单名是否在正文或 Javadoc 引用里出现（词边界）
            if not re.search(r"\b" + re.escape(simple) + r"\b", body) and simple not in javadoc_names:
                report["unused_imports"].append({"file": str(f.relative_to(ROOT)), "import": full})

    # ---- 2. 零引用 private 成员 ----
    field_pat = re.compile(
        r"^\s*private\s+(?:static\s+)?(?:final\s+)?[\w<>,\[\].?\s]+?\s+(\w+)\s*(?:=|;)", re.M)
    method_pat = re.compile(
        r"^\s*private\s+(?:static\s+)?(?:final\s+)?[\w<>,\[\].?\s]+?\s+(\w+)\s*\(", re.M)
    for f, clean in cleaned.items():
        rel = str(f.relative_to(ROOT))
        # 字段：出现次数（声明里 1 次）；带注解的（@DataParameter 等）跳过，可能被反射用
        for m in field_pat.finditer(clean):
            name = m.group(1)
            if len(re.findall(r"\b" + re.escape(name) + r"\b", clean)) <= 1:
                # 检查前一行是否有注解
                before = clean[:m.start()].splitlines()[-2:]
                if any("@" in b for b in before):
                    continue
                report["dead_private_fields"].append({"file": rel, "field": name})
        for m in method_pat.finditer(clean):
            name = m.group(1)
            if name in ("<init>",):
                continue
            if len(re.findall(r"\b" + re.escape(name) + r"\b", clean)) <= 1:
                before = clean[:m.start()].splitlines()[-2:]
                if any("@" in b for b in before):
                    continue
                report["dead_private_methods"].append({"file": rel, "method": name})

    # ---- 3. 空 catch ----
    for f, t in raw.items():
        for m in re.finditer(r"catch\s*\([^)]*\)\s*\{([\s\S]{0,220}?)\}", t):
            inner = m.group(1)
            code = re.sub(r"//[^\n]*|/\*[\s\S]*?\*/", "", inner).strip()
            if code == "" or code in (";", "{}"):
                report["empty_catch"].append({"file": str(f.relative_to(ROOT)),
                                              "line": t[:m.start()].count("\n") + 1})

    # ---- 4. 大文件 / 长方法 / 深嵌套 ----
    braces_by_file = {}
    for f, t in raw.items():
        rel = str(f.relative_to(ROOT))
        lines = t.count("\n") + 1
        if lines > 500:
            report["large_files"].append({"file": rel, "lines": lines})
        clean = cleaned[f]
        for (name, ln, size, depth) in method_bodies(clean):
            if size > 80:
                report["long_methods"].append({"file": rel, "method": name, "line": ln, "lines": size})
            if depth >= 6:
                report["deep_nesting"].append({"file": rel, "method": name, "line": ln, "depth": depth})

    # ---- 5. 跨文件类引用（把 测试/tools/字符串反射 都算进来，避免误报）----
    classes = {}
    for f, clean in cleaned.items():
        cn = top_level_class_name(clean)
        if cn:
            classes[cn] = f
    # 引用语料：主源码(去噪) + 测试源码 + tools 脚本 + gradle/properties 配置
    # 每个元素为 (来源标识, 文本)，统计时排除该类自身文件
    corpus_docs = [(str(f), clean) for f, clean in cleaned.items()]
    if (ROOT / "src" / "test" / "java").exists():
        corpus_docs += [(str(p), p.read_text(encoding="utf-8", errors="replace"))
                        for p in (ROOT / "src" / "test" / "java").rglob("*.java")]
    if TOOLS.exists():
        corpus_docs += [(str(p), p.read_text(encoding="utf-8", errors="replace"))
                        for p in TOOLS.rglob("*")
                        if p.is_file() and p.suffix in (".py", ".sh", ".java")]
    for cfg in list(ROOT.glob("*.gradle")) + list(ROOT.glob("*.properties")):
        if cfg.is_file():
            corpus_docs.append((str(cfg), cfg.read_text(encoding="utf-8", errors="replace")))
    for cn, f in classes.items():
        cnt = 0
        for src_id, text in corpus_docs:
            if src_id == str(f):
                continue
            cnt += len(re.findall(r"\b" + re.escape(cn) + r"\b", text))
        report["class_refcount"][cn] = cnt
    # 疑似死类：全语料 0 引用，且排除框架入口特征
    entry_markers = ("@Mod", "@SubscribeEvent", "@EventHandler", "@EventBusSubscriber",
                     "ITickable", "extends Entity", "implements IMaid", "FMLPreInit",
                     "class TouhouLittleMaid", "clientSide =")
    for cn, f in classes.items():
        if report["class_refcount"][cn] == 0:
            t = raw[f]
            if any(mk in t for mk in entry_markers):
                continue
            report["suspected_dead_classes"].append({"class": cn, "file": str(f.relative_to(ROOT))})

    # ---- 6. 脚本硬编码路径 ----
    for f in sorted(TOOLS.rglob("*.py")) + sorted(TOOLS.rglob("*.sh")):
        # 检测器自身含有这些字符串作为「匹配模式」，不是路径依赖，排除避免自我命中
        if f.name in ("audit_code_quality.py", "prune_dead_code.py"):
            continue
        t = f.read_text(encoding="utf-8", errors="replace")
        for m in re.finditer(r"(/workspace/tlm-maid\b|/workspace/v68\b|/root/\.codebuddy\b)", t):
            report["hardcoded_paths"].append({"file": str(f.relative_to(ROOT)),
                                              "token": m.group(1),
                                              "line": t[:m.start()].count("\n") + 1})
            break  # 每个文件只记一次

    # ---- 7. 重复代码块（只统计「跨文件」重复，排除同文件滑窗自重叠）----
    seen = collections.defaultdict(list)
    for f, t in raw.items():
        lines = [re.sub(r"\s+", " ", l).strip() for l in t.splitlines()]
        for i in range(len(lines) - 12):
            block = tuple(l for l in lines[i:i + 12] if l and not l.startswith("//") and not l.startswith("*"))
            if len(block) < 10:
                continue
            h = hashlib.md5("\n".join(block).encode()).hexdigest()
            seen[h].append((str(f.relative_to(ROOT)), i + 1, "\n".join(block[:3])))
    for h, occ in seen.items():
        files = {o[0] for o in occ}
        if len(files) > 1:  # 真正跨文件才算「复制粘贴」
            report["duplicate_blocks"].append({"count": len(occ), "files": len(files), "sample": occ[:4]})

    # ---- 输出 ----
    if "--json" in sys.argv:
        print(json.dumps(report, ensure_ascii=False, indent=2))
        return
    p = print
    p("=" * 66)
    p("TLM 1.12.2 代码质量体检（只读扫描）")
    p("=" * 66)
    p(f"Java 文件 {report['java_files']} 个 / {report['total_lines']} 行")
    p(f"[1] 未使用 import            : {len(report['unused_imports'])} 处")
    for x in report["unused_imports"]:
        p(f"      - {x['import']}   @ {x['file']}")
    p(f"[2] 零引用 private 方法      : {len(report['dead_private_methods'])} 处")
    for x in report["dead_private_methods"]:
        p(f"      - {x['method']}()   @ {x['file']}")
    p(f"[2] 零引用 private 字段      : {len(report['dead_private_fields'])} 处")
    for x in report["dead_private_fields"]:
        p(f"      - {x['field']}   @ {x['file']}")
    p(f"[3] 空 catch / 吞异常        : {len(report['empty_catch'])} 处")
    for x in report["empty_catch"]:
        p(f"      - {x['file']}:{x['line']}")
    p(f"[4] >500 行大文件            : {len(report['large_files'])} 个")
    for x in sorted(report["large_files"], key=lambda a: -a["lines"]):
        p(f"      - {x['lines']:5d}  {x['file']}")
    p(f"[4] >80 行超长方法          : {len(report['long_methods'])} 个")
    for x in sorted(report["long_methods"], key=lambda a: -a["lines"])[:15]:
        p(f"      - {x['lines']:4d} 行  {x['method']}()  @ {x['file']}:{x['line']}")
    p(f"[4] 嵌套>=6 层方法          : {len(report['deep_nesting'])} 个")
    for x in report["deep_nesting"][:10]:
        p(f"      - depth {x['depth']}  {x['method']}()  @ {x['file']}:{x['line']}")
    p(f"[5] 疑似死类(0 引用, 已排除框架入口): {len(report['suspected_dead_classes'])} 个")
    for x in report["suspected_dead_classes"]:
        p(f"      - {x['class']}   @ {x['file']}")
    p(f"[6] 硬编码绝对路径脚本      : {len(report['hardcoded_paths'])} 个")
    for x in report["hardcoded_paths"]:
        p(f"      - {x['token']}   @ {x['file']}:{x['line']}")
    p(f"[7] 跨文件重复代码块(>=12行)  : {len(report['duplicate_blocks'])} 组")
    for x in report["duplicate_blocks"][:8]:
        p(f"      - 跨 {x['files']} 文件 / {x['count']} 处  {x['sample'][0][0]}:{x['sample'][0][1]}")
    p("=" * 66)
    p("注：疑似死类仅供参考。Forge 大量类靠 @Mod 字符串反射、依赖注入或网络包 ID")
    p("    实例化；本工具已把 测试/tools/gradle 文本纳入引用语料并排除框架入口，")
    p("    但「0 次引用」仍 ≠ 「可安全删除」——删除前必须人工确认。")


if __name__ == "__main__":
    main()
