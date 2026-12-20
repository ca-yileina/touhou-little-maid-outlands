#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
build228 回归契约：原生 Bedrock 引擎真机图形正确性关键设置。

背景：用户实机（真机 GPU）反馈原生引擎渲染出现「纯白躯干 / 白斜条手臂 /
部件撕裂」的严重图形错误，而 Xvfb+llvmpipe 软渲染沙箱不复现。经对照
上游 26.1.2 entityCutout 与本项目已真机验证的 RenderMaidBed，锁定两类
真机 GPU 特有的状态差异并修复：
  1) 背面剔除：上游 entityCutout cull=BACK；原生引擎此前 disableCull，
     真机上内部白色面覆盖外表面。绕序已验证朝外（开 cull 模型完整）。
  2) NEAREST 纹理过滤：Bedrock atlas 透明像素多、UV 贴边；真机 GPU 默认
     LINEAR+mipmap 会把透明/相邻像素混进可见区造成白渗色/杂色块。

本契约锁住这些设置，防止后续被改回导致真机回归。不降级、不 suppress。
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
RENDERER = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/MaidRenderState.java"
NATIVE = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/RenderMaidNative.java"

passed = failed = 0


def check(name, cond, detail=""):
    global passed, failed
    if cond:
        passed += 1
        print(f"  [PASS] {name}")
    else:
        failed += 1
        print(f"  [FAIL] {name} {detail}")


def main():
    src = RENDERER.read_text(encoding="utf-8")

    # 1) 默认启用背面剔除（cull=BACK），对齐上游 entityCutout
    check("默认启用背面剔除",
          "GlStateManager.enableCull()" in src and
          "GlStateManager.cullFace(GlStateManager.CullFace.BACK)" in src,
          "缺少 enableCull/cullFace(BACK)")

    # 2) 保留 A/B 回退开关，默认开启（只有 ==0 才关闭）
    check("cull 默认开启且可 A/B 回退",
          '"0".equals(System.getenv("TLM_NATIVE_CULL"))' in src)

    # 3) 纹理过滤快照 + NEAREST 设置 + 精确复原
    check("快照纹理过滤", src.count("GL_TEXTURE_MIN_FILTER") >= 2 and
          src.count("GL_TEXTURE_MAG_FILTER") >= 2)
    check("强制 NEAREST 采样",
          "GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST" in src and
          "GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST" in src)
    check("endCutout 精确复原过滤",
          "GL11.GL_TEXTURE_MIN_FILTER, wasMinFilter" in src and
          "GL11.GL_TEXTURE_MAG_FILTER, wasMagFilter" in src)

    # 4) 原生引擎仍接动画（用户强调动画重要），不能退化成静态雕像
    native = NATIVE.read_text(encoding="utf-8")
    check("原生路径仍驱动 BedrockAnimation",
          "BedrockAnimation.apply" in native and "scripts" in native,
          "原生引擎不得退化为无动画静态渲染")

    # 5) 关闭 GL 光照（真机/软渲染都必须，避免无 normal quad 被乘黑）
    check("关闭 GL 光照", "GlStateManager.disableLighting()" in src)

    # 6) alpha cutout 阈值（对齐 entityCutout alphaFunc(GREATER,0.1)）
    check("alpha cutout 阈值", "GL11.GL_GREATER, 0.1F" in src)

    print(f"\n结果：{passed} PASS / {failed} FAIL")
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
