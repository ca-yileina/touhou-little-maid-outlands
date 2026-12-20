#!/usr/bin/env python3
"""按 1.12.2 GUI 代码里的真实坐标，用 26.1 官方贴图合成布局核对图。

这不是游戏截图：沙箱 Xvfb 没有 DRI3，Mesa 的 EGL-X11 建不了 GL context，
真实客户端起不来。本脚本用 PIL 把「贴图 + 坐标 + UV」逐项摆出来，
用于核对布局是否与 26.1 源码一致；实体/文字渲染区用标注框代替。

坐标全部来自：
  GuiMaidMain     : AbstractMaidContainerGui 的 leftPos/topPos 常量
  GuiMaidSkin     : AbstractModelGui 的 middleX/middleY 常量
  GuiMaidDownload : ModelDownloadGui 的 x=(w-420)/2, y=(h-240)/2
"""
from __future__ import annotations

from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]

from PIL import Image, ImageDraw, ImageFont

GUI = ROOT / "src/main/resources/assets/touhou_little_maid/textures/gui"
OUT = Path("/workspace/tlm-gui-layout-2612-preview.png")
W, H = 1280, 800

FONT = None
for candidate in (
    "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc",
    "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
    "/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf",
):
    if Path(candidate).exists():
        try:
            FONT = ImageFont.truetype(candidate, 13, index=0)
        except OSError:
            FONT = ImageFont.truetype(candidate, 13)
        break
if FONT is None:
    FONT = ImageFont.load_default()

FONT_SMALL = FONT
# 框内小字用 9px：Minecraft 原版字体行高 9，用 13px 画会顶出 19px 高的按钮，
# 造成"文字被裁一半"的假象。
FONT_TINY = None
for candidate in (
    "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc",
):
    if Path(candidate).exists():
        try:
            FONT_TINY = ImageFont.truetype(candidate, 9, index=0)
        except OSError:
            FONT_TINY = ImageFont.truetype(candidate, 9)
        break
if FONT_TINY is None:
    FONT_TINY = FONT_SMALL


def tex(name: str) -> Image.Image:
    return Image.open(GUI / name).convert("RGBA")


ATLAS = {
    "main": tex("maid_gui_main.png"),
    "button": tex("maid_gui_button.png"),
    "side": tex("maid_gui_side.png"),
    "skin": tex("skin_select.png"),
    "skin_side": tex("skin_select_side.png"),
    "download": tex("download_background.png"),
    "backpack": tex("maid_gui_backpack.png"),
}


def blit(base: Image.Image, atlas: Image.Image, x: int, y: int,
         u: int, v: int, w: int, h: int) -> None:
    tile = atlas.crop((u, v, u + w, v + h))
    base.alpha_composite(tile, (x, y))


def world_background() -> Image.Image:
    """模拟游戏世界：上方天空渐变 + 下方草地，用来衬托半透明 GUI。"""
    img = Image.new("RGBA", (W, H), (0, 0, 0, 255))
    d = ImageDraw.Draw(img)
    for y in range(H):
        t = y / H
        r = int(110 + 30 * t)
        g = int(160 + 40 * t)
        b = int(220 - 30 * t)
        d.line([(0, y), (W, y)], fill=(r, g, b, 255))
    d.rectangle([0, int(H * 0.62), W, H], fill=(86, 140, 66, 255))
    return img


def label(d: ImageDraw.ImageDraw, x: int, y: int, text: str, color=(255, 240, 120)) -> None:
    d.text((x, y), text, font=FONT_SMALL, fill=color)


# ---------------------------------------------------------------- 主界面
TASK_ATLAS = None


def atlas(name: str) -> Image.Image:
    global TASK_ATLAS
    if TASK_ATLAS is None:
        TASK_ATLAS = tex("maid_gui_task.png")
    return {"task": TASK_ATLAS}[name]


def draw_main(task_list_open: bool = False) -> Image.Image:
    """v17：按 AbstractMaidContainerGui 全部控件（含 4 条状态条 / 页签条 / 侧边栏 / 任务列表）重绘。"""
    img = world_background()
    d = ImageDraw.Draw(img)
    left, top = (W - 256) // 2, (H - 256) // 2
    side, button = ATLAS["side"], ATLAS["button"]

    blit(img, ATLAS["main"], left, top, 0, 0, 256, 256)

    # (6,12)-(73,124) 实体绘制区：真实游戏在这里画女仆（scale 40），
    # 核对图不再往里写标注，避免"标注压住控件"被误读成文字越界。

    # 换肤 / 信息 / 语音 9x9
    blit(img, button, left + 62, top + 14, 72, 43, 9, 9)
    blit(img, button, left + 8, top + 14, 72, 65, 9, 9)
    blit(img, button, left + 52, top + 14, 144, 43, 9, 9)

    # 四条状态：血 / 护甲 / 经验 / 好感，图标 u=0/9/18/27，填充 v=18/23/28/33
    for i, (y, icon_u, fill_v, ratio) in enumerate((
            (113, 0, 18, 0.75), (124, 9, 23, 0.35), (135, 18, 28, 0.55), (146, 27, 33, 1.0))):
        blit(img, side, left + 53, top + y, icon_u, 0, 9, 9)
        blit(img, side, left + 5, top + y, 0, 9, 47, 9)
        blit(img, side, left + 7, top + y + 2, 2, fill_v, max(1, int(43 * ratio)), 5)

    # 页签底条 + 左下装饰
    blit(img, side, left + 94, top + 7, 107, 0, 149, 21)
    blit(img, side, left + 6, top + 178, 0, 47, 67, 25)

    # 三个页签（主界面为选中态：画 (u,21) 底图）
    for i, u in enumerate((107, 132, 157)):
        if i == 0:
            blit(img, side, left + 94 + i * 25, top + 5, u, 21, 24, 26)
        blit(img, side, left + 98 + i * 25, top + 11, u, 47, 16, 16)

    # 家 / 拾取 / 骑乘
    for i, u in enumerate((0, 42, 84)):
        blit(img, button, left + 9 + i * 21, top + 206, u, 0, 20, 20)

    # 任务切换 + 当前任务图标/名称 + 日程
    blit(img, button, left + 4, top + 159, 0, 42, 71, 21)
    # 任务图标 16x16（真实游戏由 renderItemAndEffectIntoGUI 画物品图标）+ 名称
    # （上游 trimStringToWidth 42px，1.12.2 中文字宽 9px，约 4 字）
    d.rectangle([left + 6, top + 161, left + 21, top + 177], fill=(186, 186, 186, 110))
    d.text((left + 28, top + 164), "农作物", font=FONT_TINY, fill=(51, 51, 51))
    blit(img, button, left + 9, top + 187, 82, 43, 61, 13)

    # 下载
    blit(img, button, left + 20, top + 230, 0, 86, 41, 20)

    # 右侧边栏：两个 26x24 按钮 + 底部装饰 21x50
    for i in range(2):
        blit(img, side, left + 251 + 2, top + 37 + i * 25, 209, 107 + i * 25, 26, 24)
        blit(img, side, left + 251 + 6, top + 41 + i * 25, 193, 111 + i * 25, 16, 16)
    blit(img, side, left + 256, top + 37, 235, 107, 21, 50)

    # 版本号：代码里 w>80 时改以整块面板居中（上游锚点 leftPos+40 会探出左缘）
    ver = "1.12.2-2.0.0-outlands"
    d.text((left + 128 - d.textlength(ver, font=FONT_SMALL) / 2, top - 14),
           ver, font=FONT_SMALL, fill=(170, 170, 170))

    if task_list_open:
        # 任务列表背景 92x251 + 12 行 83x19 + 三个翻页钮
        tl = atlas("task")
        blit(img, tl, left - 93, top + 5, 0, 0, 92, 251)
        for i in range(12):
            row_y = top + 23 + 19 * i
            blit(img, tl, left - 89, row_y, 93, 28, 83, 19)
            d.rectangle([left - 87, row_y + 2, left - 72, row_y + 17], outline=(90, 90, 90))
            d.text((left - 66, row_y + 5), "农作物", font=FONT_TINY, fill=(51, 51, 51))
        blit(img, tl, left - 89, top + 9, 110, 0, 16, 13)
        blit(img, tl, left - 72, top + 9, 93, 0, 16, 13)
        blit(img, tl, left - 19, top + 9, 127, 0, 13, 13)

    title = ("GuiMaidMain · 任务列表展开（92×251，每页 12 行）" if task_list_open
             else "GuiMaidMain · 256×256 · 主界面（控件 id/坐标全部对齐 26.1）")
    label(d, left - (100 if task_list_open else 0), top + 268, title)
    label(d, left - (100 if task_list_open else 0), top + 284,
          "预览区 6,12→73,124 · 状态条 y=113/124/135/146 · 页签 94/119/144 · "
          "侧栏 251,37+25i · 任务键 4,159 71×21", color=(150, 160, 175))
    return img


# ---------------------------------------------------------------- 换肤页
def draw_skin() -> Image.Image:
    img = world_background()
    d = ImageDraw.Draw(img)
    sx, sy = W // 2 + 50, H // 2

    blit(img, ATLAS["skin"], sx - 128, sy - 80, 0, 0, 256, 180)
    blit(img, ATLAS["skin_side"], sx + 122, sy - 80, 0, 0, 24, 180)

    # 7 个包页签
    for i in range(7):
        if i == 0:
            blit(img, ATLAS["skin"], sx - 98 + i * 28, sy - 108, 116, 224, 28, 31)
        else:
            blit(img, ATLAS["skin"], sx - 98 + i * 28, sy - 105, 116, 194, 28, 25)

    # 关闭 / 翻页 / 滚动 / 搜索页签
    blit(img, ATLAS["skin"], sx + 122, sy - 97, 58, 201, 21, 17)
    blit(img, ATLAS["skin"], sx + 125, sy - 73, 24, 15, 14, 10)
    blit(img, ATLAS["skin"], sx + 125, sy + 83, 38, 15, 14, 10)
    blit(img, ATLAS["skin"], sx - 121, sy + 100, 145, 220, 24, 21)

    # 55 个模型格 + 实体缩略占位
    for i in range(55):
        col, row = i % 11, i // 11
        x = sx - 108 + col * 20
        y = sy - 61 + row * 30
        blit(img, ATLAS["skin"], x, y, 41, 201, 15, 24)
        # 真实游戏在这里画 12 倍缩放的实体；核对图只画一个不越界的剪影占位
        d.rectangle([x + 4, y + 5, x + 10, y + 8], fill=(150, 200, 235, 200))
        d.rectangle([x + 3, y + 9, x + 11, y + 18], fill=(150, 200, 235, 200))

    # 搜索框（GuiTextField，仅在搜索模式下可见）
    d.rectangle([sx - 96, sy + 101, sx + 120, sy + 119], fill=(0, 0, 0, 150), outline=(140, 140, 140))
    d.text((sx - 92, sy + 103), "search...", font=FONT_TINY, fill=(190, 190, 190))

    # 面板内文字（drawPageInfo）：包名在左、页码在右、模型 id 在底部
    d.text((sx - 96, sy - 76), "tlm_custom_pack", font=FONT_TINY, fill=(170, 170, 170))
    pg = "1/3"
    d.text((sx + 118 - d.textlength(pg, font=FONT_TINY), sy - 76), pg,
           font=FONT_TINY, fill=(243, 239, 224))
    d.text((sx - 96, sy + 86), "当前: hakurei_reimu", font=FONT_TINY, fill=(128, 255, 128))

    d.text((sx - 128, sy + 128), "GuiMaidSkin · middle=(w/2+50, h/2) · 11×5 网格",
           font=FONT_SMALL, fill=(255, 240, 120))
    return img


# ---------------------------------------------------------------- 下载页
def draw_download() -> Image.Image:
    img = world_background()
    d = ImageDraw.Draw(img)
    x, y = (W - 420) // 2, (H - 240) // 2

    overlay = Image.new("RGBA", (W, H), (0, 0, 0, 226))
    img.alpha_composite(overlay)
    d.rectangle([x + 270, y + 26, x + 420, y + 72], fill=(35, 34, 33, 255))
    d.rectangle([x + 270, y + 74, x + 420, y + 216], fill=(35, 34, 33, 255))

    # 5 个分类：52px 宽，Java 侧用 trimStringToWidth 截断后居中
    names = ["ALL", "MAID", "CHAIR", "SOUND", "UPDATE"]
    for i, raw in enumerate(names):
        bx = x + 54 * i
        d.rectangle([bx, y + 3, bx + 52, y + 23], fill=(30, 144, 255) if i == 0 else (67, 66, 66))
        n = raw
        while n and d.textlength(n, font=FONT_TINY) > 48:
            n = n[:-1]
        d.text((bx + 26 - d.textlength(n, font=FONT_TINY) / 2, y + 8), n,
               font=FONT_TINY, fill=(243, 239, 224))

    # 关闭
    d.rectangle([x + 400, y + 2, x + 420, y + 22], fill=(67, 66, 66))
    d.text((x + 406, y + 5), "x", font=FONT_TINY, fill=(243, 239, 224))

    # 4 条列表：版本号紧跟包名后 5px（与 Java 的动态定位一致，不再写死 +108）
    for i in range(4):
        ly = y + 26 + i * 48
        d.rectangle([x, ly, x + 268, ly + 46], fill=(67, 66, 66) if i else (30, 144, 255))
        blit(img, ATLAS["download"], x + 7, ly + 7, 0, 32, 32, 32)
        name = f"Touhou Maid Pack {i + 1}"
        nw = d.textlength(name, font=FONT_TINY)
        d.text((x + 50, ly + 4), name, font=FONT_TINY, fill=(255, 255, 255))
        d.text((x + 50 + nw + 5, ly + 4), "v1.0.0", font=FONT_TINY, fill=(85, 255, 85))
        d.text((x + 50, ly + 14), "12.4 MB", font=FONT_TINY, fill=(255, 170, 0))
        d.text((x + 50, ly + 24), "Author", font=FONT_TINY, fill=(85, 255, 255))
        d.text((x + 50, ly + 34), "2026-11-07 12:00:00", font=FONT_TINY, fill=(170, 170, 170))
        if i == 2:
            blit(img, ATLAS["download"], x + 240, ly + 15, 48, 16, 16, 16)

    # 选中项操作按钮
    d.rectangle([x + 272, y + 50, x + 292, y + 70], fill=(67, 66, 66))
    d.text((x + 278, y + 55), "o", font=FONT_TINY, fill=(243, 239, 224))
    d.rectangle([x + 294, y + 50, x + 396, y + 70], fill=(67, 66, 66))
    d.text((x + 345 - d.textlength("DOWNLOAD", font=FONT_TINY) / 2, y + 55), "DOWNLOAD",
           font=FONT_TINY, fill=(243, 239, 224))
    d.rectangle([x + 398, y + 50, x + 418, y + 70], fill=(67, 66, 66))
    d.text((x + 404, y + 55), "x", font=FONT_TINY, fill=(243, 239, 224))

    # 搜索框（GuiTextField，216×18 之类）
    d.rectangle([x + 273, y + 78, x + 417, y + 94], fill=(0, 0, 0, 150), outline=(140, 140, 140))
    d.text((x + 277, y + 82), "keyword", font=FONT_TINY, fill=(190, 190, 190))

    # 翻页 / 打开文件夹
    d.rectangle([x, y + 218, x + 40, y + 238], fill=(67, 66, 66))
    d.text((x + 17, y + 223), "<", font=FONT_TINY, fill=(243, 239, 224))
    d.rectangle([x + 228, y + 218, x + 268, y + 238], fill=(67, 66, 66))
    d.text((x + 245, y + 223), ">", font=FONT_TINY, fill=(243, 239, 224))
    d.rectangle([x + 270, y + 218, x + 420, y + 238], fill=(67, 66, 66))
    d.text((x + 345 - d.textlength("OPEN FOLDER", font=FONT_TINY) / 2, y + 223),
           "OPEN FOLDER", font=FONT_TINY, fill=(243, 239, 224))
    d.text((x + 134 - d.textlength("1/3", font=FONT_TINY) / 2, y + 223), "1/3",
           font=FONT_TINY, fill=(243, 239, 224))

    d.text((x, y - 22), "GuiMaidDownload · 420×240 · x=(w-420)/2", font=FONT_SMALL, fill=(255, 240, 120))
    return img


# ---------------------------------------------------------------- 背包页
def draw_backpack() -> Image.Image:
    """v18：Container 屏 —— 主界面底图 + 右侧 165×128 背包扩展 + 32 个槽位。"""
    img = world_background()
    d = ImageDraw.Draw(img)
    left, top = (W - 256) // 2, (H - 256) // 2

    blit(img, ATLAS["main"], left, top, 0, 0, 256, 256)
    blit(img, ATLAS["backpack"], left + 85, top + 36, 0, 0, 165, 128)

    # 女仆背包 6 格：143 + 18*i, 59
    for i in range(6):
        cx, cy = left + 143 + 18 * i, top + 59
        d.rectangle([cx, cy, cx + 16, cy + 16], outline=(120, 220, 255, 110))
        d.text((cx + 5, cy + 4), str(i + 1), font=FONT_TINY, fill=(160, 220, 255))

    # 玩家主背包 9×3：88 + 18c, 174 + 18r
    for row in range(3):
        for col in range(9):
            cx, cy = left + 88 + 18 * col, top + 174 + 18 * row
            d.rectangle([cx, cy, cx + 16, cy + 16], outline=(255, 255, 255, 55))
    # 快捷栏：88 + 18c, 232
    for col in range(9):
        cx, cy = left + 88 + 18 * col, top + 232
        d.rectangle([cx, cy, cx + 16, cy + 16], outline=(255, 255, 255, 55))

    label(d, left, top + 268, "GuiMaidBackpack · 256×256 · 6 格女仆背包 + 玩家 36 格（唯一 Container 屏）")
    label(d, left, top + 284, "女仆 143+18i,59 · 玩家 88+18c,174+18r · 快捷栏 y=232",
          color=(150, 160, 175))
    return img


def main() -> None:
    shots = [
        ("GuiMaidMain", draw_main(False)),
        ("GuiMaidMain+TaskList", draw_main(True)),
        ("GuiMaidSkin", draw_skin()),
        ("GuiMaidDownload", draw_download()),
        ("GuiMaidBackpack", draw_backpack()),
    ]
    head = 34
    out = Image.new("RGB", (W, head + len(shots) * (H + 8)), (24, 26, 30))
    d = ImageDraw.Draw(out)
    d.text((12, 8), "26.1 GUI 复刻布局核对图 v18（官方贴图 + 1.12.2 代码坐标；非游戏截图）",
           font=FONT, fill=(255, 255, 255))
    y = head
    for _, shot in shots:
        out.paste(shot.convert("RGB"), (0, y))
        y += H + 8
    out.save(OUT)
    print(f"saved {OUT} size={out.size}")


if __name__ == "__main__":
    main()
