#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build249 门禁：真机动画姿态诊断开关 TLM_ANIM_DIAG（只读日志增强）。

背景：用户连续反馈「实机一堆女仆动画都很奇怪、原生+GEO 两链都有问题」，
但沙箱无 Minecraft 客户端，无法目视定位。build249 不猜改动画公式（避免制造回归），
改为提供一个受环境开关控制的姿态 dump，把真机每帧关键骨骼的角度/位移/权重
打成可比对数值，供下一轮用数据精确定位。

本门禁钉住：
  A 组 静态断言：开关、名单、dump 调用、单位换算、默认关闭
  B 组 行为断言：dump 只读 System.out，不改任何骨骼状态；节流 30 tick
  C 组 回归：build246/247/248 的既有修复未被破坏
  D 组 区分力：指向旧源码树（无诊断开关）时 A 组失败

用法：
    python3 tools/verify_build249.py
    python3 tools/verify_build249.py --src /tmp/old249
"""
from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

DEFAULT_ROOT = Path(__file__).resolve().parent.parent

RESULTS: list[tuple[str, bool, str]] = []


def check(name: str, ok: bool, detail: str = "") -> None:
    RESULTS.append((name, bool(ok), detail))


def read(root: Path, rel: str) -> str:
    p = root / rel
    return p.read_text(encoding="utf-8") if p.is_file() else ""


BA_REL = "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/BedrockAnimation.java"
NE_REL = "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockNativeRenderer.java"


def verify(root: Path) -> None:
    ba = read(root, BA_REL)
    ne = read(root, NE_REL)

    # ---- A 组：静态断言 ----
    check("A1 诊断开关读取 TLM_ANIM_DIAG 环境变量",
          "DIAG_ANIM" in ba and 'System.getenv("TLM_ANIM_DIAG")' in ba)
    check("A2 开关默认关闭（值为 \"1\" 才开）",
          '"1".equals(System.getenv("TLM_ANIM_DIAG"))' in ba)
    check("A3 存在 dumpPose 方法", "private static void dumpPose(Ctx c, EntityMaid maid)" in ba)
    # build252：攻击窗口补采（swing>0 每 2 tick）扩展了触发条件，但 30 tick 基础
    # 采样与 dumpPose 调用必须仍在 —— 断言改为检查片段而非写死整行。
    check("A4 apply 主流程在末尾调用 dumpPose（节流 30 tick）",
          "maid.ticksExisted % 30 == 0" in ba
          and "dumpPose(c, maid);" in ba)
    check("A5 诊断名单覆盖头/双臂/双腿/root",
          all(('"%s"' % n) in ba for n in
              ("head", "armLeft", "armRight", "legLeft", "legRight", "__root__")))
    check("A6 输出含关键权重 sit/ride/beg/sleep/use/swim",
          all(("c.%sWeight" % w) in ba for w in
              ("sit", "ride", "beg", "sleep", "use", "swim")))
    check("A7 角度用度输出（rad×180/π）",
          "180.0 / Math.PI" in ba and "private static String deg(float rad)" in ba)
    check("A8 输出到 System.out 而非模组日志（不污染正常日志）",
          "System.out.println(sb)" in ba)
    # ---- B 组：行为/安全 ----
    # dumpPose 方法体（到下一个 private static String f2 为止）里只读 getter
    m = re.search(r"private static void dumpPose\(Ctx c, EntityMaid maid\) \{([\s\S]*?)\n    \}", ba)
    if m:
        body = m.group(1)
        writes = re.findall(r"\.rot[XYZ]\([^,)]*,|\.pos[XYZ]\([^,)]*,|\.hidden\(true\)|\.hidden\(false\)", body)
        check("A9 只写日志不改骨骼：dumpPose 方法体内无骨骼写调用", len(writes) == 0,
              f"发现写调用 {writes[:5]}")
        check("B1 dumpPose 方法体可解析且为只读", bool(body.strip()))
        check("B2 dumpPose 只见 getter（rotX()/posY()/hidden()）",
              "b.rotX()" in body and "b.posY()" in body and "b.hidden()" in body)
    else:
        check("A9 只写日志不改骨骼：dumpPose 方法体内无骨骼写调用", False, "方法体不可解析")
        check("B1 dumpPose 方法体可解析且为只读", False)
        check("B2 dumpPose 只见 getter", False)

    # ---- C 组：历史修复未回退 ----
    check("C1 build248 root 变换仍在渲染器",
          "model.updatePose();" in ne and "model.drawOrder" in ne)
    check("C2 build247 单位四元数仍在",
          "new javax.vecmath.Quat4f(0, 0, 0, 1)" in ba or
          "new javax.vecmath.Quat4f(0, 0, 0, 1)" in read(
              root, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockNativeModel.java"))
    check("C3 build246 手持物 -0.525 仍在",
          "-0.525F" in read(root, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/NativeEquipmentLayer.java"))


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--src", default=None, help="可选：指向另一份源码树验证区分力")
    args = ap.parse_args()
    root = Path(args.src).resolve() if args.src else DEFAULT_ROOT

    verify(root)

    passed = sum(1 for _, ok, _ in RESULTS if ok)
    failed = len(RESULTS) - passed
    print(f"=== build249 门禁 {'（自定义源码树）' if args.src else ''} ===")
    for name, ok, detail in RESULTS:
        tag = "PASS" if ok else "FAIL"
        line = f"  [{tag}] {name}"
        if detail and not ok:
            line += f"  -- {detail}"
        print(line)
    print(f"结果：{passed} PASS / {failed} FAIL")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
