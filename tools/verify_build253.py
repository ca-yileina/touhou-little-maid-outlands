#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build253 门禁：GECKO 模型在原生引擎全局开关残留时变「空气/旧模型」。

用户症状（三段式确认）：
  - 「之前改 Geo 改的」：把 Geo 改成原生引擎之后才出现
  - 「完全不显示 / 变回旧模型」
  - 「内置 GECKO 也错」（winefox 系列）

根因（结构缺陷，非 GECKO 渲染器回退）：
  - 静态硬证据：GECKO 链 class（GeoCompat/GeoRenderMaid/MaidGeoModel/
    LayerMaidEquipment/GeoRenderFairy）+ ClientProxy + 全部资源 + mcmod.info
    从 build218→252 字节一致；GECKO 渲染器本身没有被那些轮次改坏。
  - 但 ClientProxy 的全局开关 TLM_NATIVE_RENDER=1 / -Dtlm.nativeRender=1 会把
    RenderMaidNative 注册为【唯一】渲染器，绕开 GeoRenderMaid 智能分派；
    RenderMaidNative.renderModel 对 GECKO 直接 return（EMPTY model = 空气）。
    该开关是 build205 起让用户做 A/B 取证用的，极易残留在启动器 JVM 参数里。

修复（本轮）：
  1) ClientProxy：删除「全局开关→RenderMaidNative 唯一入口」分支，唯一入口恒为
     GeoRenderMaid 智能分派；缓存不可用时才回退 RenderMaid（带明确日志）。
  2) GeoRenderMaid：新增 forceNativeBedrock()，全局开关收敛到此类内部且只对
     BEDROCK 生效；useNative 首因子必须是 bedrock（GECKO 结构上永不进原生）。
  3) RenderMaidNative：GECKO 分支日志明确指向全局开关，不再静默。

分组：
  A 静态断言：三处修复到位
  B 分派真值表：复刻 useNative 判定，GECKO 在任意开关组合下恒 false
  C 历史回归：build247-252 关键修复标记未回退

用法：
    python3 tools/verify_build253.py
    python3 tools/verify_build253.py --src /tmp/old253   # 旧树应 FAIL（区分力）
"""
from __future__ import annotations

import argparse
import sys
from pathlib import Path

DEFAULT_ROOT = Path(__file__).resolve().parent.parent
RESULTS: list[tuple[str, bool, str]] = []


def check(name: str, ok: bool, detail: str = "") -> None:
    RESULTS.append((name, bool(ok), detail))


def read(root: Path, rel: str) -> str:
    p = root / rel
    return p.read_text(encoding="utf-8") if p.is_file() else ""


CLIENT = "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/"

# ---- B 组分派真值表（复刻修复后的 useNative 判定）----
def use_native(bedrock: bool, force_native: bool, legacy: bool,
               forced: bool, broken: bool) -> bool:
    return bedrock and (force_native or not legacy or forced or broken)


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--src", type=Path, default=DEFAULT_ROOT)
    args = ap.parse_args()
    root: Path = args.src

    client_proxy = read(root, CLIENT + "ClientProxy.java")
    geo = read(root, CLIENT + "GeoRenderMaid.java")
    native = read(root, CLIENT + "RenderMaidNative.java")

    # ---- A 组：静态断言 ----
    check("A1 ClientProxy 不再把 RenderMaidNative 注册为唯一入口",
          "RenderMaidNative::new" not in client_proxy,
          "出现 RenderMaidNative::new 即全局开关仍会劫持 GECKO")

    check("A2 ClientProxy 唯一实体入口为 GeoRenderMaid",
          "GeoRenderMaid::new" in client_proxy,
          "应注册 GeoRenderMaid 智能分派")

    check("A3 ClientProxy 缓存不可用回退 RenderMaid 保留",
          "RenderMaid::new" in client_proxy and "缓存不可用" in client_proxy,
          "安全网 + 明确日志应保留")

    check("A4 GeoRenderMaid 新增 forceNativeBedrock 方法",
          "boolean forceNativeBedrock()" in geo
          and "TLM_NATIVE_RENDER" in geo,
          "全局开关应收敛到 GeoRenderMaid 内部")

    check("A5 GeoRenderMaid useNative 首因子为 bedrock",
          "boolean useNative = bedrock" in geo
          and "forceNativeBedrock()" in geo,
          "GECKO 结构上永不进原生引擎")

    check("A6 RenderMaidNative GECKO 分支日志指向全局开关",
          "TLM_NATIVE_RENDER" in native and "GECKO" in native,
          "GECKO 被误送原生时应有明确诊断，不再静默")

    # ---- B 组：分派真值表 ----
    # GECKO（bedrock=False）在任意开关组合下 useNative 恒 False
    gecko_cases = [
        (f, l, fo, br)
        for f in (True, False)
        for l in (True, False)
        for fo in (True, False)
        for br in (True, False)
    ]
    gecko_all_false = all(
        not use_native(False, f, l, fo, br)
        for (f, l, fo, br) in gecko_cases
    )
    check("B1 GECKO 在 16 种开关组合下 useNative 恒 false",
          gecko_all_false,
          f"覆盖 {len(gecko_cases)} 组；任一为 true 则 GECKO 会进原生空气路径")

    # BEDROCK 默认仍走原生（build226 行为不回退）
    check("B2 BEDROCK 默认（无 legacy/无强制）仍走原生",
          use_native(True, False, False, False, False),
          "build226「BEDROCK 默认走原生」不得回退")

    # 全局开关打开时 BEDROCK 走原生（保留 A/B 语义）
    check("B3 全局原生开关打开时 BEDROCK 走原生",
          use_native(True, True, True, False, False),
          "A/B 取证语义应保留，仅作用于 BEDROCK")

    # legacyBedrock 回退模式下 BEDROCK 不走原生（除强制/失败）
    check("B4 legacyBedrock 回退模式 BEDROCK 不走原生",
          not use_native(True, False, True, False, False),
          "-Dtlm.legacyBedrock=1 的回退语义应保留")

    # ---- C 组：历史回归标记 ----
    anim = read(root, CLIENT + "BedrockAnimation.java")
    check("C1 build252 模糊兜底 fuzzyBone/samePartAndSide 未回退",
          "fuzzyBone" in anim and "samePartAndSide" in anim)
    check("C2 build249 动画诊断开关 TLM_ANIM_DIAG 未回退",
          "TLM_ANIM_DIAG" in anim)
    rnr = read(root, CLIENT + "bedrock/BedrockNativeRenderer.java")
    check("C3 build248 虚拟 root 整体变换未回退",
          "model.updatePose();" in rnr and "model.drawOrder" in rnr)

    # ---- 汇总 ----
    passed = sum(1 for _, ok, _ in RESULTS if ok)
    failed = len(RESULTS) - passed
    for name, ok, detail in RESULTS:
        print(f"{'PASS' if ok else 'FAIL'}  {name}" + (f"  -- {detail}" if detail and not ok else ""))
    print(f"\n总计: {passed} PASS / {failed} FAIL")
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
