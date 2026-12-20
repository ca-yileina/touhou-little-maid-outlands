#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 图片表情包气泡移植契约 (build178)

用户反馈「气泡功能移植不完善，没有上游的表情包」。上游 EmojiChatBubbleData
从 textures/chat_bubble/maid_emoji/ 随机取一张 emoji 画在气泡框里。
build177 只有 Unicode 符号 + 颜文字纯文字气泡，无任何 emoji 贴图。

本契约验证四项：
  1. 资源：20 张 emoji_01..20 + 气泡背景框 type1/type2 已随源码落地；
  2. 数据层：MaidEmote 支持 I 类型（图片）+ encodeImage/imageIndex；
  3. 触发层：MaidEmote.tick 的 imageWeight 分支发图片表情（encodeImage）；
  4. 渲染层：MaidEmoteRenderer 对 isImage 分支绑定贴图并画纹理 quad。

用法: python3 tools/verify_emoji_pack.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
EMOTE = PKG / "emote/MaidEmote.java"
RENDER = PKG / "client/MaidEmoteRenderer.java"
EMOJI_DIR = ROOT / "src/main/resources/assets/touhou_little_maid/textures/chat_bubble/maid_emoji"
BG_DIR = ROOT / "src/main/resources/assets/touhou_little_maid/textures/chat_bubble/entity_chat_bubble"

passed = failed = 0


def check(name, cond, why=""):
    global passed, failed
    if cond:
        passed += 1
        print("  PASS  " + name)
    else:
        failed += 1
        print("  FAIL  " + name + (("  <- " + why) if why else ""))


def main():
    print("== 资源契约 ==")
    emojis = sorted(EMOJI_DIR.glob("emoji_*.png")) if EMOJI_DIR.exists() else []
    check("R1 上游 20 张表情包贴图齐全", len(emojis) >= 20, f"实际 {len(emojis)} 张")
    expected = {f"emoji_{i:02d}.png" for i in range(1, 21)}
    actual = {f.name for f in emojis}
    check("R2 贴图命名 emoji_01..emoji_20 正确", expected <= actual,
          f"缺失 {expected - actual}")
    check("R3 气泡背景框 type1/type2 存在",
          BG_DIR.exists() and (BG_DIR / "type1.png").exists() and (BG_DIR / "type2.png").exists())

    print("\n== 数据层契约 ==")
    e = EMOTE.read_text(encoding="utf-8")
    check("D1 定义图片类型 TYPE_IMAGE", '"I"' in e and "TYPE_IMAGE" in e)
    check("D2 定义 EMOJI_COUNT=20", "EMOJI_COUNT = 20" in e)
    check("D3 提供 encodeImage 编码", "encodeImage" in e)
    check("D4 Decoded 提供 isImage/imageIndex", "isImage()" in e and "imageIndex()" in e)

    print("\n== 触发层契约 ==")
    # imageWeight 分支（roll < weight）必须发图片表情而非旧 Unicode 符号
    m = re.search(r"if \(roll < Math\.max\(1, symbolWeight\)\) \{(.*?)\} else", e, re.S)
    branch = m.group(1) if m else ""
    check("T1 imageWeight 分支调用 encodeImage（发图片表情包）", "encodeImage" in branch, branch[:200])
    check("T2 图片序号取 EMOJI_COUNT 随机", "nextInt(EMOJI_COUNT)" in branch, branch[:200])

    print("\n== 渲染层契约 ==")
    r = RENDER.read_text(encoding="utf-8")
    check("V1 渲染器识别 isImage 分支", "emote.isImage()" in r or "isImage()" in r)
    check("V2 图片分支绑定 maid_emoji 贴图", "maid_emoji/" in r)
    check("V3 图片分支绑定气泡背景框", "entity_chat_bubble/" in r and "type2" in r)
    check("V4 使用纹理 quad（POSITION_TEX_COLOR）", "POSITION_TEX_COLOR" in r)
    check("V5 emoji 序号 +1 映射 emoji_01..20", "imageIndex() + 1" in r)

    print(f"\n结果: {passed} PASS / {failed} FAIL")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
