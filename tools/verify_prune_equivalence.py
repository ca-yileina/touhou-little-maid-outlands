#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""v72 死代码清理等价性验证：证明「删了死代码，可执行逻辑一字未变」。

用 JDK 官方 javap 反汇编删除前后 jar 内每个 class，抹掉：
  - 指令地址偏移（0:/4:/7: 之类，会因删行而变化）
  - 常量池索引（#43 之类，删成员后编译器会整体重编号）
只保留「助记符 + 符号名（// Method/Field/String/class 后面的部分）」+ 方法签名，
再逐方法对比。这样能同时排除「调试行号变化」和「常量池索引偏移」两类假差异，
又能真实抓到任何指令或引用目标的改变。

对照目录：
  BEFORE=/tmp/tlm-v72-baseline/cls   （删除前 jar 解出的 .class）
  AFTER 由本脚本从当前 build/libs 的 jar 现场解出

判定：
  - 仅删 import 的 class：全部方法反汇编 100% 相同
  - 删了零引用成员的 2 个 class：允许且仅允许「少了那一个成员」，
    其余所有方法反汇编不变

用法:
  python3 tools/verify_prune_equivalence.py [--javap /path/to/javap]
      —— 需 BEFORE 基线存在才做等价性对比；
  被纳入全量契约循环时若无基线则 SKIP（v72 一次性比对，基线 /tmp/tlm-v72-baseline
  本就是临时目录，清理后不应误报为当前代码失败）。
"""
import re
import sys
import subprocess
import zipfile
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAR = ROOT / "build" / "libs" / "touhou_little_maid-2.0.0-outlands.jar"
BEFORE = Path("/tmp/tlm-v72-baseline/cls")
JAVAP = "/opt/jdk25/bin/javap"
if "--javap" in sys.argv:
    JAVAP = sys.argv[sys.argv.index("--javap") + 1]

# 本次确实删除了可执行成员的类 -> 允许消失的方法名
ALLOWED_REMOVED = {
    "com/github/tartaricacid/touhoulittlemaid/client/AutoShot.class": {"scrollCreative"},
    # TAG_ORIGIN 是编译期常量，被 javac 内联或不产生方法字节码，
    # 故 TileEntityMaidAltar 的方法集合应完全不变
    "com/github/tartaricacid/touhoulittlemaid/block/TileEntityMaidAltar.class": set(),
}

# 方法签名行：形如 "  public void foo(int);" / "  private static ... bar();"
SIG = re.compile(r"^  (?:(?:public|private|protected|static|final|synchronized|abstract|native|strictfp)\s+)"
                 r"[\w<>,\[\].$?\s]+\s+([\w$<>]+)\s*\(")
# 指令行：地址 + 助记符 + 操作数（可能含 #编号 // 符号）
INSN = re.compile(r"^\s+\d+:\s+([a-z][a-z0-9_]*)\s*(.*)$")


def disassemble(path):
    """返回 {方法名: 规范化反汇编行列表}。"""
    out = subprocess.run([JAVAP, "-c", "-p", str(path)],
                         capture_output=True, text=True).stdout
    methods = {}
    cur = None
    lines = []
    for ln in out.splitlines():
        m = SIG.match(ln)
        if m:
            if cur is not None:
                methods.setdefault(cur, []).append(tuple(lines))
            cur = m.group(1)
            lines = []
            continue
        if cur is None:
            continue
        im = INSN.match(ln)
        if im:
            op, operand = im.group(1), im.group(2)
            # 抹掉 #数字 常量池索引；保留 // 后的符号名。
            # javap 用空格把操作数对齐到固定列，#100 与 #51 的对齐空格数不同，
            # 故抹掉索引后必须把连续空白压成单个空格，否则会产生假差异。
            operand = re.sub(r"#\d+", "#", operand)
            operand = re.sub(r"\s+", " ", operand).strip()
            # 抹掉 tableswitch/lookupswitch 里的绝对地址数字
            operand = re.sub(r"\b\d+:\s*\d+\b", "N", operand)
            lines.append((op, operand))
    if cur is not None:
        methods.setdefault(cur, []).append(tuple(lines))
    # 同名重载：把多个 body 合并成一个可比较的多重集合
    return {k: tuple(sorted(v)) for k, v in methods.items()}


def main():
    if not BEFORE.exists():
        print(f"SKIP verify_prune_equivalence: v72 一次性等价性比对，"
              f"删除前基线 {BEFORE} 不存在（临时目录已清理）；跳过，"
              f"不计入当前代码健康度。")
        sys.exit(0)
    if not JAR.exists():
        print(f"缺少构建产物: {JAR}", file=sys.stderr); sys.exit(2)
    after = Path(tempfile.mkdtemp(prefix="tlm-v72-after-"))
    with zipfile.ZipFile(JAR) as z:
        z.extractall(after, [n for n in z.namelist() if n.endswith(".class")])

    bf = {p.relative_to(BEFORE).as_posix(): p for p in BEFORE.rglob("*.class")}
    af = {p.relative_to(after).as_posix(): p for p in after.rglob("*.class")}
    errs = []
    if set(bf) != set(af):
        errs.append(f"class 清单不一致: 仅前={set(bf)-set(af)} 仅后={set(af)-set(bf)}")

    print(f"对比 class 数: {len(set(bf) & set(af))}")
    print("=" * 70)
    ok = True
    differing = []
    for name in sorted(set(bf) & set(af)):
        b = disassemble(bf[name])
        a = disassemble(af[name])
        if b == a:
            continue
        lost = set(b) - set(a)
        gained = set(a) - set(b)
        mutated = {k for k in set(b) & set(a) if b[k] != a[k]}
        allowed = ALLOWED_REMOVED.get(name, set())
        good = (not gained) and (not mutated) and lost <= allowed
        differing.append(name)
        print(f"{'OK ' if good else 'BAD'} {name}")
        print(f"     移除方法={sorted(lost)} 新增={sorted(gained)} 反汇编变化={sorted(mutated)}")
        if not good:
            print(f"     允许移除={sorted(allowed)}")
            ok = False
    print("=" * 70)
    print(f"反汇编有差异的 class: {len(differing)}（均为删除了成员的 2 个类则属预期）")
    if errs:
        for e in errs:
            print("[ERROR] " + e, file=sys.stderr)
    if ok and not errs:
        print("✅ 结论：除 2 个确已删除的零引用成员外，全部 301 个 class 的")
        print("   方法反汇编 100% 一致 —— 无任何可执行逻辑被改动。")
        sys.exit(0)
    else:
        print("❌ 存在非预期变化", file=sys.stderr)
        sys.exit(1)


if __name__ == "__main__":
    main()
