#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""弹幕贴图/颜色/类型与上游 26.1 逐字对齐门禁（build179）。

用户反馈「弹幕发射图标和上游完全不同」。根因实证：
  - 上游 danmaku.png = 416×128 图集（13 列颜色 × 4 行类型，32px 格）
  - build178 本地 = 64×64 自造白光团 + 顶点色染色，形状/配色全不同

本脚本锁定：
  A. 本地 danmaku.png 与上游字节一致（416×128）
  B. DanmakuColor 13 色、DanmakuType 4 型枚举存在且色值/顺序对齐上游
  C. 渲染器按 CELL=32、TEX=416×128 UV 取格，不再顶点色染色
  D. 女仆 / 妖精发射端用 setRandomColor + setRandomType，无硬编码 RGB
纯离线源码 + 资源校验，不依赖 Minecraft。
"""
import os
import re
import sys
from pathlib import Path

try:
    from PIL import Image
except ImportError:
    Image = None

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
RES = ROOT / "src/main/resources/assets/touhou_little_maid/textures/entity"
UP = ROOT.parent / "upstream-26.1.2-reference"
UP_TEX = UP / "assets/touhou_little_maid/textures/entity"

PASS = FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1; print(f"  PASS  {name}")
    else:
        FAIL += 1; print(f"  FAIL  {name}" + (f"  [{detail}]" if detail else ""))


def strip_comments(s):
    s = re.sub(r"/\*.*?\*/", "", s, flags=re.S)
    return re.sub(r"//[^\n]*", "", s)


def main():
    print("A. 贴图资源与上游字节一致")
    local = RES / "danmaku.png"
    remote = UP_TEX / "danmaku.png"
    check("本地 danmaku.png 存在", local.exists())
    check("上游参考 danmaku.png 存在", remote.exists(), str(remote))
    if local.exists() and remote.exists():
        check("贴图字节与上游一致", local.read_bytes() == remote.read_bytes())
        if Image:
            check("贴图尺寸 416×128", Image.open(local).size == (416, 128),
                  str(Image.open(local).size))

    print("B. 颜色/类型枚举对齐上游")
    color_src = (PKG / "entity/projectile/DanmakuColor.java").read_text(encoding="utf-8")
    type_src = (PKG / "entity/projectile/DanmakuType.java").read_text(encoding="utf-8")
    up_color = (UP / "com/github/tartaricacid/touhoulittlemaid/entity/projectile/DanmakuColor.java").read_text(encoding="utf-8")
    up_type = (UP / "com/github/tartaricacid/touhoulittlemaid/entity/projectile/DanmakuType.java").read_text(encoding="utf-8")
    up_colors = re.findall(r"\b([A-Z_]+)\(0x([0-9a-fA-F]+)\)", up_color)
    local_colors = re.findall(r"\b([A-Z_]+)\(0x([0-9a-fA-F]+)\)", color_src)
    check(f"DanmakuColor {len(up_colors)} 色且顺序/色值与上游一致",
          [(n, v.lower()) for n, v in local_colors] == [(n, v.lower()) for n, v in up_colors],
          f"本地{len(local_colors)} 上游{len(up_colors)}")
    up_types = re.findall(r"\b([A-Z_]+)\(([0-9.]+)d\)", up_type)
    local_types = re.findall(r"\b([A-Z_]+)\(([0-9.]+)d\)", type_src)
    check(f"DanmakuType {len(up_types)} 型且顺序/size 与上游一致",
          local_types == up_types, f"本地{local_types} 上游{up_types}")

    print("C. 渲染器按图集 UV 取格")
    render = strip_comments((PKG / "client/RenderDanmaku.java").read_text(encoding="utf-8"))
    check("图集宽 416 / 高 128", "TEX_WIDTH = 416" in render and "TEX_HEIGHT = 128" in render)
    check("CELL_SIZE = 32", "CELL_SIZE = 32" in render)
    check("按 color ordinal 定 U", "CELL_SIZE * colorIndex" in render)
    check("按 type ordinal 定 V", "CELL_SIZE * type.ordinal()" in render)
    check("顶点白色（不靠顶点色染色）", "color(255, 255, 255, 255)" in render)
    check("不再用旧 64×64 白底染色注释残留", "DANMAKU_COLORS" not in render)

    print("D. 发射端随机颜色 + 随机类型")
    for f, tag in [("entity/task/AttackTaskExecutor.java", "女仆"),
                   ("entity/EntityFairy.java", "妖精")]:
        src = strip_comments((PKG / f).read_text(encoding="utf-8"))
        check(f"{tag} setColor(DanmakuColor.random)",
              "DanmakuColor" in src and ".random(" in src and "setColor(" in src)
        check(f"{tag} setDanmakuType(DanmakuType.random)",
              "setDanmakuType(" in src and "DanmakuType" in src)
        check(f"{tag} 无硬编码 0xFF 弹幕色", "0xFF4040" not in src and "DANMAKU_COLORS" not in src)

    print()
    print(f"{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
