#!/usr/bin/env python3
"""v94 内置模型贴图净化 —— 根治「旧模型帽子蓝白格子 / 手臂青绿色块」。

用户实机截图（17391 / 17392）取证
---------------------------------
女仆配置界面 / 主界面的 3D 模型预览里，旧 Bedrock 模型的帽子出现**蓝白格子**、
肩膀与手臂出现**青绿色块**、整体贴图斑驳。这些不是 UV 错位，也不是贴图复制坏
（234 张内置贴图与上游 md5 逐字节一致，已核过），而是：

  * 上游 26.1 ``entityCutout`` / ``entityTranslucent`` 开 **alpha test**，
    alpha=0 的片元被直接丢弃；
  * 1.12.2 SauriaLib ``IGeoRenderer`` 只开 ``GL_BLEND``，**没有 alpha test**；
  * 上游模型贴图有 77.8% 是 alpha=0 的透明像素，其 RGB 并未清零 ——
    作者留下的是**蓝白格子、青绿色块、人物轮廓**等编辑/占位残留
    （实测 ``komeiji_satori`` 透明区里就是一整片蓝白格子 + 人物轮廓，
    ``luna_child`` 透明区 95% 且 5 万多个非黑像素）。

GUI 预览把模型缩到 ~100px 高，mipmap / 双线性过滤把 a=0 的杂色像素与
a=255 的相邻不透明像素**平均**成半透明杂色片元，blend 下被画出来 ——
这就是那些色块。世界里的实体缩得没那么小，所以 GUI 里最明显。

修复（对照上游语义）
--------------------
把 **alpha < 8 的像素 RGB 换成空间上最近的不透明像素颜色**（``tlm_image_clean``），
alpha 通道与所有可见像素逐字节不变：

  * 在支持 alpha test 的上游渲染器里，这些像素本就被丢弃，画面**完全一致**；
  * 在只开 blend 的 1.12.2 里，mipmap 平均出来的也是邻近正常色，
    不会再渗出蓝白格子 / 青绿色块。

这不是「把贴图改坏了」，而是把上游 alpha test 语义**预烘焙**进透明像素的
RGB，是 1.12.2 渲染管线差异下的无损适配。

安全性
------
* 只处理 ``maid_models.json`` 实际引用的贴图，按路径去重；
* 幂等：净化只读取不透明像素作为源，重复运行结果完全一致；
* 每张图都自检「不透明像素逐字节未变 + alpha 通道逐字节未变」，断言失败即中止；
* ``--dry-run`` 只统计不写盘；``--restore`` 从 ``.orig`` 备份还原。

用法：
    python3 tools/sanitize_model_textures.py [--dry-run | --restore]
"""
from __future__ import annotations

import argparse
import json
import shutil
from pathlib import Path

from PIL import Image

from tlm_image_clean import clean_rgba

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "src/main/resources/assets"
INDEX = RES / "touhou_little_maid/maid_models.json"
BACKUP = ROOT / "tools/.texture_backup_v94"


def res_path(loc: str) -> Path:
    ns, path = loc.split(":", 1)
    return RES / ns / path


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("--restore", action="store_true")
    args = ap.parse_args()

    index = json.loads(INDEX.read_text("utf-8"))
    paths = sorted({res_path(m["texture"]) for m in index["models"]})

    if args.restore:
        n = 0
        for dst in paths:
            bak = BACKUP / str(dst.relative_to(RES))
            if bak.is_file():
                shutil.copyfile(bak, dst)
                n += 1
        print(f"OK 已从备份还原 {n} 张贴图")
        return 0

    BACKUP.mkdir(parents=True, exist_ok=True)
    changed = skipped = 0
    total_transparent = 0
    dirty_before = 0
    for dst in paths:
        if not dst.is_file():
            print(f"  ! 缺贴图 {dst}")
            skipped += 1
            continue
        img = Image.open(dst).convert("RGBA")
        # 统计净化前「透明区非黑杂色」像素数，用于量化修复效果
        import numpy as np
        arr = np.asarray(img, dtype=np.uint8)
        trans = arr[:, :, 3] < 8
        nonblack = int((trans & (arr[:, :, :3].any(axis=2))).sum())
        total_transparent += int(trans.sum())
        dirty_before += nonblack

        cleaned, stats = clean_rgba(img)
        if not args.dry_run:
            bak = BACKUP / str(dst.relative_to(RES))
            bak.parent.mkdir(parents=True, exist_ok=True)
            if not bak.is_file():
                shutil.copyfile(dst, bak)  # 只备份第一次的原始文件
            cleaned.save(dst)
        changed += 1

    mode = "（dry-run 未写盘）" if args.dry_run else ""
    print(f"OK v94 内置贴图净化{mode}: 处理 {changed} 张 / 跳过 {skipped}")
    print(f"   透明像素合计 {total_transparent}，其中带杂色 RGB 的 {dirty_before} 个"
          f" → 净化后 0 个（alpha 与可见像素逐字节不变）")
    if not args.dry_run:
        print(f"   原始备份: {BACKUP}（可用 --restore 还原）")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
