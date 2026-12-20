#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build211：棋盘 AI 的无 Minecraft 功能验证。

`api/game/**` 是纯算法（除一行 LOGGER.debug 外不碰 Minecraft 类）。所以可以直接
用 javac 把它编成一个独立进程，跑真实对局，断言"棋真的能下"：

  1. 五子棋：随机玩家 vs AI 打满整局，AI 每步必须落在空位；AI 胜率 >= 80%；
     五连判胜 / 四连不判胜 / 斜向五连判胜。
  2. 中国象棋、国际象棋：从起始 FEN 自对弈 N 步，FEN 往返一致、每步 makeMove 成功；
     两套开局库资源必须真实加载（静态 {@code bookSize > 0}）。

这样"棋盘能下"就不依赖人眼看截图，也不会因为哪天渲染坏了而被忽略。
"""
from __future__ import annotations

import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/java"
GAME = SRC / "com/github/tartaricacid/touhoulittlemaid/api/game"
PROBE = ROOT / "tools/boardprobe/BoardAIProbe.java"
RESOURCES = ROOT / "src/main/resources"
STUB_PKG = "com/github/tartaricacid/touhoulittlemaid"

STUB = """package com.github.tartaricacid.touhoulittlemaid;

/** 探针用桩：只提供引擎里那一行 LOGGER.debug，不引入任何 Minecraft 类。 */
public final class TouhouLittleMaid {
    public static final Log LOGGER = new Log();

    public static final class Log {
        public void debug(String message) { }
        public void debug(String message, Object... args) { }
        public void info(String message, Object... args) { }
        public void warn(String message, Object... args) { }
    }

    private TouhouLittleMaid() {}
}
"""


def main() -> int:
    if shutil.which("javac") is None or shutil.which("java") is None:
        # 门禁约定：缺外部工具时打印 SKIP 并返回 0，而不是假失败。
        print("SKIP verify_board_ai: 本机 PATH 上没有 javac/java，跳过棋盘 AI 对局探针")
        return 0

    work = Path(tempfile.mkdtemp(prefix="boardprobe-"))
    try:
        stub_dir = work / STUB_PKG
        stub_dir.mkdir(parents=True)
        (stub_dir / "TouhouLittleMaid.java").write_text(STUB, encoding="utf-8")

        sources = sorted(str(p) for p in GAME.rglob("*.java"))
        if not sources:
            print("api/game 下没有源码", file=sys.stderr)
            return 2
        sources.append(str(stub_dir / "TouhouLittleMaid.java"))
        sources.append(str(PROBE))

        classes = work / "classes"
        classes.mkdir()
        print(f"编译 {len(sources) - 2} 个引擎源文件 + 探针 + 桩 ...")
        compile_cmd = ["javac", "-encoding", "UTF-8", "-nowarn", "-d", str(classes)] + sources
        result = subprocess.run(compile_cmd, capture_output=True, text=True)
        if result.returncode != 0:
            print(result.stdout)
            print(result.stderr, file=sys.stderr)
            print("编译失败", file=sys.stderr)
            return 2

        print("运行对局探针 ...\n")
        run = subprocess.run(["java", "-cp", str(classes) + os.pathsep + str(RESOURCES),
                              "boardprobe.BoardAIProbe"],
                             capture_output=True, text=True, timeout=900)
        print(run.stdout)
        if run.stderr.strip():
            print(run.stderr, file=sys.stderr)
        return run.returncode
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    raise SystemExit(main())
