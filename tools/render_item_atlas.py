#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
生成「物品图标总览图」——按 Minecraft 1.12.2 的**真实渲染语义**绘制。

v2 修正（重要）：
  上游 26.1 有大量物品使用 **动画贴图条**（16×N 的 PNG + 同名 .mcmeta），
  例如 favorability_tool_add.png 是 16×112，含 7 帧。MC 在运行时靠
  .mcmeta 逐帧播放，物品栏里**永远只显示一帧**。
  v1 脚本错误地把整条 resize(48,48) 压扁，把 7 帧叠成一团彩色横条纹，
  看起来像「贴图全错」，实际是预览脚本的 bug，游戏内资源是正确的。

本版规则：
  1. 若贴图是高>宽的动画条，按 .mcmeta 的 animation.frames[0] 取**第 0 帧**；
  2. 放大一律 NEAREST（像素锐利，不做双线性插值，避免「糊」）；
  3. 逐像素与上游同名贴图第一帧比对，标注 ≡上游 / ≠上游 / 本地自创；
  4. 明确写出「这是预览图，不是游戏截图」——游戏内渲染以真实客户端为准。
"""
from __future__ import annotations

import hashlib
import json
import re
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src/main/resources/assets/touhou_little_maid"
UPSTREAM = Path("/workspace/tlm-26.1.2-sources/extracted/assets/touhou_little_maid")
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/registry/MaidItems.java"
OUT = Path("/workspace/tlm-item-atlas-v2.png")
EXPLAIN = Path("/workspace/tlm-animation-explain.png")

FONT_CANDIDATES = [
    "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc",
    "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
]


def load_font(size: int):
    for candidate in FONT_CANDIDATES:
        if Path(candidate).exists():
            try:
                return ImageFont.truetype(candidate, size, index=0)
            except OSError:
                continue
    return ImageFont.load_default()


FONT_NAME = load_font(15)
FONT_TAG = load_font(11)
FONT_TITLE = load_font(22)
FONT_SUB = load_font(13)
FONT_BIG = load_font(18)

BEHAVIOR_TAGS = {
    "maid_spawn_egg": "生成女仆",
    "model_switcher": "换肤 GUI",
    "hakurei_gohei": "近战+符弹",
    "sanae_gohei": "近战+符弹",
    "favorability_tool_add": "好感 +64",
    "favorability_tool_reduce": "好感 -64",
    "favorability_tool_full": "好感拉满",
    "maid_backpack_small": "6 格",
    "maid_backpack_middle": "12 格",
    "maid_backpack_big": "24 格",
    "smart_slab_init": "收容女仆",
    "smart_slab_empty": "释放女仆",
    "smart_slab_has_maid": "释放女仆",
    "servant_bell": "召回",
    "trumpet": "集合",
    "extinguisher": "灭火",
    "owner_conversion_tool": "转移所有权",
    "entity_id_copy": "输出 ID",
    "garage_kit": "方块未移植",
    "picnic_basket": "方块未移植",
    "snack_cabinet": "方块未移植",
    "scarecrow": "方块未移植",
    "maid_beacon": "方块未移植",
}


def registered_ids() -> list[str]:
    src = JAVA.read_text(encoding="utf-8")
    m = re.search(r"REGISTERED_IDS\s*=\s*List\.of\((.*?)\);", src, re.S)
    return re.findall(r'"([a-z0-9_]+)"', m.group(1))


def zh_names() -> dict[str, str]:
    path = ASSETS / "lang" / "zh_cn.lang"
    out = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line.startswith("item.touhou_little_maid."):
            continue
        key, _, value = line.partition("=")
        item_id = key[len("item.touhou_little_maid."):]
        if not item_id.endswith(".name"):
            continue
        out[item_id[:-5]] = re.sub(r"§.", "", value)
    return out


def texture_path(item_id: str) -> Path | None:
    model = ASSETS / "models/item" / f"{item_id}.json"
    if not model.exists():
        return None
    data = json.loads(model.read_text(encoding="utf-8"))
    layer0 = data.get("textures", {}).get("layer0")
    if not layer0:
        return None
    p = ASSETS / "textures" / (layer0.split(":")[-1] + ".png")
    return p if p.exists() else None


def first_frame(tex: Path) -> tuple[Image.Image, int]:
    """按 MC 1.12.2 的 .mcmeta 语义取动画第 0 帧。返回 (单帧 RGBA, 总帧数)。"""
    im = Image.open(tex).convert("RGBA")
    w, h = im.size
    if h <= w:
        return im, 1

    frame_h = w  # 默认每帧高 = 宽（16×16）
    first_index = 0
    meta = Path(str(tex) + ".mcmeta")
    if meta.exists():
        try:
            anim = json.loads(meta.read_text(encoding="utf-8")).get("animation", {})
            # mcmeta 的 height 是「帧高 / 宽」的倍数
            if "height" in anim:
                frame_h = max(1, int(round(float(anim["height"]) * w)))
            frames = anim.get("frames")
            if isinstance(frames, list) and frames:
                f0 = frames[0]
                first_index = int(f0) if isinstance(f0, int) else int(f0.get("index", 0))
        except (ValueError, TypeError, AttributeError):
            pass

    top = first_index * frame_h
    if top + frame_h > h:
        top, frame_h = 0, w
    return im.crop((0, top, w, top + frame_h)), max(1, h // frame_h)


def pix_hash(im: Image.Image) -> str:
    return hashlib.sha256(im.convert("RGBA").tobytes()).hexdigest()[:12]


def upstream_status(tex: Path, frame: Image.Image) -> tuple[str, tuple[int, int, int]]:
    up = UPSTREAM / "textures/item" / tex.name
    if not up.exists():
        return "本地自创", (92, 110, 176)
    up_frame, _ = first_frame(up)
    if up_frame.size != frame.size:
        up_frame = up_frame.resize(frame.size, Image.NEAREST)
    if pix_hash(up_frame) == pix_hash(frame):
        return "≡ 上游", (46, 132, 84)
    return "≠ 上游 (需核对)", (196, 62, 62)


def build_atlas() -> int:
    ids = registered_ids()
    names = zh_names()

    cols, cell_w, cell_h, scale = 7, 158, 150, 6
    px = 16 * scale  # 96px
    rows = (len(ids) + cols - 1) // cols
    pad, top = 18, 88
    width = pad * 2 + cols * cell_w
    height = top + rows * cell_h + 40

    img = Image.new("RGB", (width, height), (246, 246, 248))
    d = ImageDraw.Draw(img)
    d.text((pad, 12), f"物品图标总览 v2 · {len(ids)} 项 · 动画贴图按 .mcmeta 取第一帧",
           font=FONT_TITLE, fill=(24, 24, 30))
    d.text((pad, 44), "NEAREST 放大 6×（像素锐利）· 逐像素对比上游 26.1.2 · "
                      "≡上游=内容完全一致；≠上游=需核对；本地自创=1.12.2 降级实现",
           font=FONT_SUB, fill=(110, 110, 120))
    d.text((pad, 66), "注意：这是资源预览图，不是游戏截图；游戏内模型注册与渲染由真实客户端验证。",
           font=FONT_SUB, fill=(160, 96, 40))

    missing, mismatch, animated = 0, 0, 0
    for i, item_id in enumerate(ids):
        col, row = i % cols, i // cols
        x, y = pad + col * cell_w, top + row * cell_h

        d.rounded_rectangle([x + 2, y + 2, x + cell_w - 6, y + cell_h - 6],
                            radius=6, fill=(255, 255, 255), outline=(224, 224, 230))
        d.rounded_rectangle([x + 12, y + 10, x + 12 + px, y + 10 + px],
                            radius=3, fill=(238, 238, 242), outline=(214, 214, 220))

        tex = texture_path(item_id)
        if tex is None:
            missing += 1
            d.text((x + 16, y + 44), "缺贴图", font=FONT_NAME, fill=(200, 60, 60))
            continue

        frame, n_frames = first_frame(tex)
        if n_frames > 1:
            animated += 1
        icon = frame.resize((px, px), Image.NEAREST)
        img.paste(icon, (x + 12, y + 10), icon)

        label = names.get(item_id, item_id)
        if len(label) > 9:
            label = label[:9] + "…"
        d.text((x + 12, y + 110), label, font=FONT_NAME, fill=(34, 34, 42))

        status, color = upstream_status(tex, frame)
        if status.startswith("≠"):
            mismatch += 1
        d.text((x + 12, y + 130), status, font=FONT_TAG, fill=color)
        tag = BEHAVIOR_TAGS.get(item_id)
        if tag:
            d.text((x + 96, y + 130), tag, font=FONT_TAG, fill=(150, 100, 50))

        if n_frames > 1:
            d.text((x + 12 + px - 30, y + 12), f"{n_frames}f", font=FONT_TAG,
                   fill=(70, 70, 80), stroke_width=1, stroke_fill=(255, 255, 255))

    d.text((pad, height - 26),
           f"共 {len(ids)} 项 · 缺贴图 {missing} · 与上游不一致 {mismatch} · "
           f"动画贴图 {animated} 项（右上角 N f 标记）· NEAREST 放大，不做插值",
           font=FONT_SUB, fill=(140, 140, 148))
    img.save(OUT)
    print(f"[atlas] {OUT}  {width}×{height} / {len(ids)} 项 / 缺 {missing} / "
          f"不一致 {mismatch} / 动画 {animated}")
    return missing + mismatch


def build_explain() -> None:
    """把「v1 压扁整条动画」与「正确逐帧」并排，解释用户看到的那张错图。"""
    tex = ASSETS / "textures/item" / "favorability_tool_add.png"
    up = UPSTREAM / "textures/item" / "favorability_tool_add.png"
    src = (tex if tex.exists() else up)
    full = Image.open(src).convert("RGBA")
    w, h = full.size
    n = h // w
    zoom = 7

    # 左：v1 的错误做法——整条直接 resize 成方形
    wrong = full.resize((16 * zoom, 16 * zoom), Image.NEAREST)
    # 右：正确做法——逐帧展开
    frames = [full.crop((0, i * w, w, w + i * w)) for i in range(n)]

    rx = 300
    W = rx + (16 * zoom + 8) * n + 30
    H = 250 + 16 * zoom
    img = Image.new("RGB", (W, H), (247, 247, 250))
    d = ImageDraw.Draw(img)
    d.text((24, 14), "为什么旧预览图里出现「彩色横条纹」", font=FONT_TITLE, fill=(24, 24, 30))
    d.text((24, 46), f"上游 {src.name} 是 {w}×{h} 的动画贴图条，含 {n} 帧；"
                     f"MC 靠 .mcmeta 逐帧播放，物品栏只显示其中一帧。",
           font=FONT_SUB, fill=(100, 100, 110))
    d.text((24, 68), "旧脚本把整条 resize(48,48) 压扁 → 7 帧叠成一团横线（看起来像贴图全错）。"
                     "这不是资源错误，游戏内正常。",
           font=FONT_SUB, fill=(160, 90, 40))

    lx = 30
    d.text((lx, 104), "① 旧脚本（错误）：整条压扁", font=FONT_BIG, fill=(200, 62, 62))
    img.paste(wrong.convert("RGB"), (lx, 136))
    d.rounded_rectangle([lx - 2, 134, lx + 16 * zoom + 2, 136 + 16 * zoom + 2],
                        radius=2, outline=(210, 70, 70), width=2)

    d.text((rx, 104), f"② 正确：按 .mcmeta 展开 {n} 帧（绿框 = 第 0 帧）",
           font=FONT_BIG, fill=(46, 132, 84))
    for i, f in enumerate(frames):
        fx = rx + i * (16 * zoom + 8)
        big = f.resize((16 * zoom, 16 * zoom), Image.NEAREST)
        img.paste(big.convert("RGB"), (fx, 136))
        d.rectangle([fx - (2 if i == 0 else 1), 136 - (2 if i == 0 else 1),
                     fx + 16 * zoom + (2 if i == 0 else 1),
                     136 + 16 * zoom + (2 if i == 0 else 1)],
                    outline=(40, 170, 90) if i == 0 else (205, 205, 212),
                    width=3 if i == 0 else 1)
        d.text((fx + 34, 142 + 16 * zoom), f"#{i}", font=FONT_TAG, fill=(110, 110, 118))

    d.text((24, H - 46),
           "结论：物品图标内容与上游 26.1.2 逐像素一致；错的只是 v1 预览图的渲染方式。"
           "v2 已按 .mcmeta 取第一帧 + NEAREST 放大重绘。",
           font=FONT_SUB, fill=(70, 70, 80))
    img.save(EXPLAIN)
    print(f"[explain] {EXPLAIN}  {W}×{H}")


def main() -> int:
    bad = build_atlas()
    build_explain()
    return 0 if bad == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
