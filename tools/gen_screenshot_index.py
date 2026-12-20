#!/usr/bin/env python3
"""生成截图索引页 /workspace/TLM-Screenshots-Index.html。

扫描 /workspace/screenshots/ 下的 PNG（含 reference/ 子目录），
生成缩略图到 _thumbs/，并输出带分类、说明、文件大小的 HTML。
可重复运行；新增截图只要放进目录再跑一次即可。
"""
import html
import sys
from pathlib import Path
from PIL import Image

# 相对定位：默认扫描活跃工程 run/client/screenshots，可用 argv[1] 覆盖。
# 旧版硬编码 /workspace/screenshots（已归档的旧目录）导致脚本无法重跑。
ROOT = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).resolve().parents[1] / "run/client/screenshots"
OUT = Path(sys.argv[2]) if len(sys.argv) > 2 else ROOT / "index.html"
THUMBS = ROOT / "_thumbs"
THUMBS.mkdir(parents=True, exist_ok=True)

CAPTIONS = {
    "01-mainmenu-10mods.png": ("主菜单 · 10 mods", "10 mods loaded / 10 mods active；SauriaLib 与 TLM 均已加载，画面清晰"),
    "02-modslist-saurialib.png": ("Mods 列表 · SauriaLib 3", "SauriaLib 3 / 3.2.0 与 Touhou Little Maid / 2.0.0-outlands 同列，图标正常、无崩溃"),
    "03-creative-inventory.png": ("创造模式物品栏", "Building Blocks 页签；本 mod 66 个物品挂在独立页签，正常可浏览"),
    "04-skin-list-27models.png": ("★ /tlm skin list：27 个真实模型", "服务端注册表列出 [0]–[26] 共 27 个 geckolib:* 模型，换肤断点（原 0 个）已修复"),
    "05-skin-set-cmd.png": ("★ 序号换肤生效", "聊天回显「已为附近 1 只自己的女仆换肤: geckolib:foxmaid」——服务端校验→setModelId 链路打通"),
    "06-maid-foxmaid-realmodel.png": ("★★ 换肤后真实模型（foxmaid）", "第三人称：橙色狐娘、白色大尾巴、白和服红绑带、狐耳；上游 26.1.2 GeckoLib 骨骼模型真正渲染，尺寸按 0.65 缩放与玩家相当——「像团空气」未复现"),
    "07-maid-winefox-swapped.png": ("★★ 换肤前后对比（winefox）", "切到 geckolib:winefox 后变为金发金尾、红色和服、深蓝裙，与上一张橙色狐娘明显不同——不同 modelId 真的切换几何+贴图"),
    "08-maid-main-gui.png": ("★★ 女仆主界面（右键同链路）", "空手右键女仆打开的同一个 MaidGuiOpenPacket 链路：女仆 3D 预览、血量/饥饿/护甲、装备槽、WORK 任务切换、顶部标签与背包网格，布局对齐、无紫黑棋盘、文字无溢出"),
    "09-skin-page-27models.png": ("★★ UI 换肤页 · 27 个模型网格", "点主界面换肤按钮进入：标题 touhou_little_maid 1.0.0、页码 1/1、27 个真实女仆模型缩略图整齐排列、绿色选中框、滚动条与搜索按钮——「UI 里换皮肤」真机达成"),
    "10-skin-page-click.png": ("★ 换肤页点击格子", "鼠标点击换肤网格第一格；服务端日志「玩家 Developer 把女仆 #262 的皮肤设为 geckolib:foxmaid」——GUI→MaidSkinPacket→服务端校验→setModelId 全链路打通"),
    "11-gui-click-to-world-foxmaid.png": ("★★ GUI 换肤后世界实体同步", "关掉 GUI 回世界第三人称：女仆真的变成橙色狐娘（白尾、狐耳、白和服红绑带），完整清晰真实 3D 模型、与玩家比例正常——不是空气、不是空壳"),
    "12-maid-zhiban-fixed.png": ("★ 崩溃模型修复：zhiban", "修复前缺面最多的模型（2502 处缺面）曾让 SauriaLib renderCube 取到 null quad 触发 NPE 崩溃；补齐 6 面后换肤到它不再崩，粉发白红巫女服完整清晰"),
    "13-maid-winefox-wedding.png": ("★ 崩溃模型修复：winefox_wedding", "另一个曾缺面（65 处）的模型，补齐后正常渲染为白婚纱配金尾，无破面、无紫黑棋盘"),
    # reference 里的历史参考图
    "tlm-g4-third-person.png": ("上游真实 3D 骨骼模型（早期）", "SauriaLib 接入初版：winefox 狐狸耳朵、和服、深蓝裙，缩放未接前比玩家高"),
    "tlm-s13-maid-spawned.png": ("魂符生成女仆（旧方块模型）", "右键魂符后女仆可见，石板由附魔紫变棕色空石板"),
    "tlm-s15-maid-gui.png": ("换肤断点证据（修复前）", "/tlm skin 曾显示 0 个皮肤包 / 0 个可切换皮肤"),
    "tlm-sauria-missingmod-errorscreen.png": ("原始 jar 依赖错误屏", "未 patch 的 SauriaLib 要求 cleanroom 容器，FML MissingModsException"),
}

GROUPS = [
    ("本轮真机验收 · 核心证据", ROOT, lambda n: n[:2].isdigit() and n[2] == '-'),
    ("历史参考与修复前对比", ROOT / "reference", lambda n: True),
]


def thumb(p: Path) -> Path:
    t = THUMBS / (p.stem + ".png")
    if not t.exists() or t.stat().st_mtime < p.stat().st_mtime:
        im = Image.open(p).convert("RGB")
        im.thumbnail((360, 240))
        im.save(t)
    return t


def card(p: Path, rel: str):
    title, desc = CAPTIONS.get(p.name, (p.stem, "真实游戏截图"))
    size = p.stat().st_size // 1024
    t = thumb(p)
    return f"""    <div class="card">
      <a href="{html.escape(rel)}" target="_blank"><img src="{html.escape(str(t.relative_to(ROOT)))}" alt="{html.escape(title)}"></a>
      <div class="meta"><b>{html.escape(title)}</b><span>{size} KB</span></div>
      <div class="file">{html.escape(p.name)}</div>
      <p>{html.escape(desc)}</p>
    </div>"""


def main():
    parts = []
    total = 0
    for name, folder, pred in GROUPS:
        if not folder.exists():
            continue
        files = sorted(f for f in folder.glob("*.png") if pred(f.name))
        if not files:
            continue
        total += len(files)
        cards = "\n".join(card(f, str(f.relative_to(Path("/workspace")))) for f in files)
        parts.append(f"  <h2>{html.escape(name)} <span>{len(files)} 张</span></h2>\n  <div class=\"grid\">\n{cards}\n  </div>")

    doc = f"""<!DOCTYPE html>
<html lang="zh-CN"><head><meta charset="utf-8">
<title>TLM 截图索引</title>
<style>
 body{{font-family:-apple-system,"Microsoft YaHei",sans-serif;background:#f6f7f9;color:#1f2430;margin:0;padding:28px 32px}}
 h1{{font-size:24px;margin:0 0 6px}} .sub{{color:#667;margin:0 0 24px;font-size:14px}}
 h2{{font-size:17px;margin:26px 0 12px;border-left:4px solid #3b6;padding-left:10px}}
 h2 span{{color:#889;font-weight:400;font-size:13px}}
 .grid{{display:grid;grid-template-columns:repeat(auto-fill,minmax(290px,1fr));gap:16px}}
 .card{{background:#fff;border:1px solid #e3e6ec;border-radius:10px;overflow:hidden;box-shadow:0 1px 3px #0001}}
 .card img{{width:100%;height:190px;object-fit:contain;background:#20232b;display:block}}
 .meta{{display:flex;justify-content:space-between;padding:8px 12px 0;font-size:14px}}
 .meta span{{color:#99a;font-size:12px}}
 .file{{padding:2px 12px;color:#889;font-size:11px;font-family:monospace}}
 .card p{{margin:6px 12px 12px;font-size:12.5px;line-height:1.55;color:#556}}
 .foot{{margin-top:30px;color:#889;font-size:12px;border-top:1px solid #e3e6ec;padding-top:12px}}
</style></head><body>
<h1>东方小女仆 · 1.12.2 / Outlands 真机截图索引</h1>
<p class="sub">全部为 Xvfb + llvmpipe 真实运行的 1.12.2 客户端画面，非合成图。点击图片查看原图。共 {total} 张精选，早期/失败截图归档在 <code>archive/</code>。</p>
{''.join(parts)}
<div class="foot">生成：tools/gen_screenshot_index.py · 截图目录：{html.escape(str(ROOT))}</div>
</body></html>"""
    OUT.write_text(doc, encoding="utf-8")
    print(f"索引已生成: {OUT}  精选 {total} 张")


if __name__ == "__main__":
    main()
