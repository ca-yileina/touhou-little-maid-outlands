#!/usr/bin/env python3
"""Java 25 目标门禁（build 148）。

本工程是「Java 25 源码 + Outlands 加载器」的回移植，不是「1.12.2 所以只能写 Java 8」那种。

这条边界很容易被后来的维护者（或 AI）好心改坏：

  - 看到 1.12.2，顺手把 `sourceCompatibility` 降成 1.8；
  - 看到 mod 要兼容老版本，加一条 `--release 8`；
  - 把 `record` / `switch` 模式匹配改回 Java 8 写法"以兼容"。

后果不是"跑得慢"，而是**产物根本加载不了**：原版 Forge 1.12.2 自带 ASM 5.x，
只认到 Java 8（major 52），读到 major 69 会在 mod 扫描阶段抛
`Unsupported class file major version 69`。反过来，Outlands 用的是新版 ASM，
target 25 才是它支持的目标。

本门禁把「toolchain=25 / target=25 / 产物 major=69」钉在构建脚本与字节码上，
任何一处被降级都会失败。

用法: python3 tools/verify_java25_target.py
（产物不存在时该项记 SKIP，不记 FAIL —— 与 probe_held_item 的口径一致）
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BUILD = ROOT / "build.gradle"
README = ROOT / "README.md"
HANDOVER = ROOT / "交接文档.md"
MAIN_CLASS = ROOT / "build/classes/java/main/com/github/tartaricacid/touhoulittlemaid/TouhouLittleMaid.class"

PASS = 0
FAIL = 0
SKIP = 0


def check(name: str, cond: bool, detail: str = "") -> None:
    global PASS, FAIL
    if cond:
        PASS += 1
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}" + (f"  [{detail}]" if detail else ""))


def skip(name: str, why: str) -> None:
    global SKIP
    SKIP += 1
    print(f"  SKIP  {name}  [{why}]")


def strip_comments(src: str) -> str:
    src = re.sub(r"/\*.*?\*/", "", src, flags=re.S)
    src = re.sub(r"//[^\n]*", "", src)
    return src


def class_major(path: Path) -> int | None:
    """class 文件第 6~7 字节是大版本号（big-endian）。"""
    try:
        with path.open("rb") as f:
            head = f.read(8)
        if len(head) < 8 or head[:4] != b"\xca\xfe\xba\xbe":
            return None
        return int.from_bytes(head[6:8], "big")
    except OSError:
        return None


def main() -> int:
    print("A. 构建脚本")
    gradle = strip_comments(BUILD.read_text(encoding="utf-8"))
    check("toolchain 声明为 25",
          re.search(r"JavaLanguageVersion\.of\(\s*25\s*\)", gradle) is not None)
    check("compileJava 的 source/target 都是 VERSION_25",
          re.search(r"sourceCompatibility\s*=\s*targetCompatibility\s*=\s*JavaVersion\.VERSION_25", gradle) is not None)
    check("compileTestJava 的 source/target 都是 VERSION_25",
          len(re.findall(r"sourceCompatibility\s*=\s*targetCompatibility\s*=\s*JavaVersion\.VERSION_25", gradle)) >= 2)
    check("test 任务用 25 的 launcher",
          re.search(r"javaLauncher\.set\(javaToolchains\.launcherFor\s*\{[^}]*JavaLanguageVersion\.of\(\s*25\s*\)", gradle, re.S) is not None)

    print("B. 没有被降级成 Java 8")
    check("没有 VERSION_1_8", "VERSION_1_8" not in gradle)
    check("没有 --release 8", re.search(r"--release\s*[= ]?8\b", gradle) is None)
    check("没有 1.8 字面量兼容声明", re.search(r"(?:source|target)Compatibility\s*=\s*[\"']?1\.8", gradle) is None)
    check("javac 参数里没有 -source/-target 8",
          re.search(r"-source\s+8\b|-target\s+8\b", gradle) is None)

    print("C. 产物字节码")
    major = class_major(MAIN_CLASS)
    if major is None:
        skip("产物 class major == 69", f"未找到 {MAIN_CLASS.relative_to(ROOT)}，先跑 compileJava")
    else:
        check("产物 class major == 69（Java 25）", major == 69, f"实际 {major}")
        check("不是 Java 8 的 52", major != 52, "产物被降级到 Java 8")

    print("D. 文档口径")
    readme = README.read_text(encoding="utf-8")
    check("README 声明 toolchain 为 JDK 25", "JDK 25" in readme)
    check("README 声明运行端 JVM ≥ 25",
          re.search(r"运行端\s*JVM.*?≥\s*\**\s*25", readme) is not None)

    handover = HANDOVER.read_text(encoding="utf-8")
    # 允许保留「历史上曾经需要 JDK 8」的记录，但必须带失效标记；
    # 不允许出现「Unimined 需要 JDK8」这种会被当成现行结论的句子。
    check("交接文档不含「Unimined 需要 JDK8」的现行结论",
          "Unimined 需要 JDK8" not in handover)
    check("交接文档写明产物 major 69 与加载器边界",
          "major 69" in handover and "Outlands" in handover)
    check("交接文档明确「不要 --release 8」",
          "--release 8" in handover and "不要" in handover)

    print()
    print(f"{PASS} PASS / {FAIL} FAIL / {SKIP} SKIP")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
