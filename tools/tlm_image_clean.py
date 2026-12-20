#!/usr/bin/env python3
"""v94 共用的「透明像素 RGB 净化」工具。

对照上游 26.1 的渲染语义
------------------------
上游用 ``RenderTypes.entityCutout`` / ``entityTranslucent`` 渲染 Bedrock 模型，
底层开 **GL alpha test**（丢弃 alpha < 阈值 的片元）。而 1.12.2 的 SauriaLib
``IGeoRenderer`` 只开 ``GL_BLEND``（SRC_ALPHA / ONE_MINUS_SRC_ALPHA），**没有
alpha test**。上游模型贴图有 77.8% 的像素是 alpha=0 的透明区，这些像素的 RGB
并没有被清零 —— 作者留下的是蓝白格子、青绿色块、人物轮廓等「占位/编辑残留」。

当贴图在 GUI 里被缩小显示（女仆预览只有 ~100px 高）或实体远距离渲染时，
mipmap / 双线性过滤会把 a=0 的杂色像素与 a=255 的相邻不透明像素**平均**成一个
半透明杂色片元；blend 下这个片元会被画出来，就是用户截图里
「帽子蓝白格子、肩膀手臂青绿色块、整体斑驳」的直接来源。

本模块把 **alpha < 8 的像素 RGB 替换成空间上最近的不透明像素颜色，alpha 保持
不变**。于是：
  * 任何可见像素（alpha >= 8）一个字节都不改 —— 零视觉回归；
  * 在支持 alpha test 的渲染器（上游）里，这些像素本就被丢弃，画面完全一致；
  * 在只开 blend 的 1.12.2 里，mipmap 平均出来的也是邻近的正常颜色，
    不会再渗出蓝白格子 / 青绿色块。

实现用 numpy 做多轮 4 邻域传播，扩散不到的孤立透明区用「全图不透明像素平均色」
兜底。纯 numpy，不依赖 scipy，可在 CI 里稳定重跑。
"""
from __future__ import annotations

import numpy as np
from PIL import Image

ALPHA_THRESHOLD = 8
PROPAGATION_ROUNDS = 24


def clean_rgba(img: Image.Image, rounds: int = PROPAGATION_ROUNDS) -> tuple[Image.Image, dict]:
    """净化一张 RGBA 贴图的透明像素 RGB；返回 (新图, 统计信息)。

    不透明像素（含 alpha 通道）逐字节保持不变；只有 alpha < 8 的像素 RGB 被改。
    """
    rgba = np.asarray(img.convert("RGBA"), dtype=np.uint8)
    h, w = rgba.shape[:2]
    alpha = rgba[:, :, 3]
    opaque = alpha >= ALPHA_THRESHOLD

    total = h * w
    transparent = int((~opaque).sum())

    # 全图不透明像素平均色：孤立透明区的兜底
    if opaque.any():
        fallback = rgba[:, :, :3][opaque].mean(axis=0).astype(np.uint8)
    else:
        fallback = np.array([128, 128, 128], dtype=np.uint8)

    # sum/count 累加器：只对「尚未着色」的透明像素收集 4 邻域颜色
    src = rgba[:, :, :3].astype(np.int32)
    acc = np.zeros((h, w, 3), dtype=np.int32)
    cnt = np.zeros((h, w), dtype=np.int32)
    colored = opaque.copy()

    # 把不透明像素自身的颜色预置进累加器（它们不需要改）
    acc[opaque] = src[opaque]
    cnt[opaque] = 1

    shifts = ((1, 0), (-1, 0), (0, 1), (0, -1))
    for _ in range(rounds):
        todo = ~colored
        if not todo.any():
            break
        new_acc = np.zeros_like(acc)
        new_cnt = np.zeros_like(cnt)
        for dy, dx in shifts:
            # 与 Java TransparentTextureSanitizer 的逐像素 4 邻域扫描严格同构。
            # 这里刻意不用 np.roll：roll 会在上下/左右边界「环绕」，把贴图
            # 对边的颜色串进边缘透明像素；Java 版显式判界（x>0 / x+1<w /
            # y>0 / y+1<h），没有这个行为。两者只差在不可见的透明 RGB 上，
            # 但「内置包与下载包同一套算法」不该留这种隐蔽差异。
            # rolled[y, x] = acc[y - dy, x - dx]，故合法 y 区间为
            # [max(0, dy), min(h, h + dy))，x 同理。
            y0, y1 = max(0, dy), min(h, h + dy)
            x0, x1 = max(0, dx), min(w, w + dx)
            if y0 >= y1 or x0 >= x1:
                continue
            hh, ww = y1 - y0, x1 - x0
            sy, sx = y0 - dy, x0 - dx
            sub_todo = todo[y0:y1, x0:x1]
            sub_colored = colored[sy:sy + hh, sx:sx + ww]
            take = sub_todo & sub_colored
            if not take.any():
                continue
            tgt_a = new_acc[y0:y1, x0:x1]
            tgt_c = new_cnt[y0:y1, x0:x1]
            src_a = acc[sy:sy + hh, sx:sx + ww]
            src_c = cnt[sy:sy + hh, sx:sx + ww]
            tgt_a[take] += src_a[take]
            tgt_c[take] += src_c[take]
        filled = todo & (new_cnt > 0)
        if not filled.any():
            break
        acc[filled] = new_acc[filled]
        cnt[filled] = new_cnt[filled]
        colored |= filled

    out = rgba.copy()
    still = ~colored
    # 已扩散到的透明像素：取邻域均值；扩散不到的：全图平均色
    have = (~opaque) & colored
    if have.any():
        out[:, :, :3][have] = (acc[have] // cnt[have, None]).clip(0, 255).astype(np.uint8)
    if still.any():
        out[:, :, :3][still] = fallback
    # alpha 通道保持原值（out 由 rgba.copy 而来，未触碰 [:, :, 3]）

    # 自检：不透明像素必须逐字节一致
    changed_visible = int((out[:, :, :3][opaque] != rgba[:, :, :3][opaque]).any(axis=1).sum())
    assert changed_visible == 0, "净化改动了不透明像素，属于逻辑错误"
    assert np.array_equal(out[:, :, 3], alpha), "净化改动了 alpha 通道，属于逻辑错误"

    stats = {
        "size": (w, h),
        "transparent": transparent,
        "transparent_ratio": round(transparent / total, 4) if total else 0.0,
        "filled_by_diffusion": int(have.sum()),
        "filled_by_fallback": int(still.sum()),
        "fallback_rgb": tuple(int(v) for v in fallback),
    }
    return Image.fromarray(out, "RGBA"), stats
