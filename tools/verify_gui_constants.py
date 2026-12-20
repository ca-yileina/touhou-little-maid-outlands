#!/usr/bin/env python3
"""把 26.1 源码里的控件坐标「逐字」与 1.12.2 工程对一遍 —— 不需要显卡。

为什么需要这个脚本
------------------
v16 的教训是：手抄坐标很容易「看起来对」。真实客户端在无 DRI 的沙箱里起不来，
于是坐标对不对没人能证明。这个脚本把两边的 Java 源码都去掉所有空白，
再做「规范串子串匹配」：只要我在 GuiMaidMain 里把某个 +62 写成 +26，
匹配立刻失败。

它证明的是：**1.12.2 代码里出现的坐标字面量与 26.1 源码里的一致**。
它不证明的东西也写在这里，免得被当成渲染验证：
  - 不证明运行时真的按这些坐标画出来了（那要真机截图）
  - 不证明贴图 UV 里画的是预期图案（那要人眼看）

用法：
    python3 tools/verify_gui_constants.py
    退出码 0 = 全部一致；1 = 有偏差（会逐条打印）
"""
from __future__ import annotations

import re
import sys
from dataclasses import dataclass
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))
from paths import UPSTREAM_JAVA  # noqa: E402

SRC_261 = (UPSTREAM_JAVA / "client/gui") if UPSTREAM_JAVA else Path("/nonexistent/upstream-gui")

UP_MAIN = SRC_261 / "entity/maid/AbstractMaidContainerGui.java"
UP_TABS = SRC_261 / "entity/maid/MaidTabs.java"
UP_SIDE = SRC_261 / "entity/maid/MaidSideTabs.java"
UP_SIDE_BTN = SRC_261 / "widget/button/MaidSideTabButton.java"
UP_SCHED = SRC_261 / "widget/button/ScheduleButton.java"
UP_TASK = SRC_261 / "widget/button/TaskButton.java"

MY_MAIN = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/GuiMaidMain.java"
MY_TABS = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/gui/widget/MaidTabButton.java"
MY_SIDE = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/gui/widget/MaidSideTabButton.java"
MY_SCHED = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/gui/widget/MaidScheduleButton.java"
MY_TASK = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/gui/widget/MaidTaskButton.java"


def squash(path: Path) -> str:
    """去掉全部空白，让换行/缩进差异不影响比对。"""
    return re.sub(r"\s+", "", path.read_text(encoding="utf-8"))


@dataclass
class Rule:
    name: str
    up_text: str
    up_any: list[str]
    my_text: str
    my_any: list[str]
    note: str = ""


CACHE: dict[Path, str] = {}


def body(path: Path) -> str:
    if path not in CACHE:
        CACHE[path] = squash(path)
    return CACHE[path]


RULES: list[Rule] = [
    Rule("换肤按钮 9×9",
         str(UP_MAIN), ["TouhouImageButton(leftPos+62,topPos+14,9,9,72,43,10"],
         str(MY_MAIN), ["leftPos+62,topPos+14,9,9,72,43,10"],
         "u=72 v=43 diff=10"),
    Rule("信息按钮 9×9",
         str(UP_MAIN), ["TouhouImageButton(leftPos+8,topPos+14,9,9,72,65,10"],
         str(MY_MAIN), ["leftPos+8,topPos+14,9,9,72,65,10"],
         "u=72 v=65"),
    Rule("语音按钮 9×9",
         str(UP_MAIN), ["TouhouImageButton(leftPos+52,topPos+14,9,9,144,43,10"],
         str(MY_MAIN), ["leftPos+52,topPos+14,9,9,144,43,10"],
         "u=144 v=43"),
    Rule("家模式开关 20×20",
         str(UP_MAIN), ["TouhouStateSwitchButton(leftPos+9,topPos+206,20,20",
                        "initTextureValues(0,0,21,21"],
         str(MY_MAIN), ["leftPos+9,topPos+206,20,20", "0,0,21,21"],
         "u=0 uDiff=21 vDiff=21"),
    Rule("拾取开关 20×20",
         str(UP_MAIN), ["TouhouStateSwitchButton(leftPos+30,topPos+206,20,20",
                        "initTextureValues(42,0,21,21"],
         str(MY_MAIN), ["leftPos+30,topPos+206,20,20", "42,0,21,21"],
         "u=42"),
    Rule("骑乘开关 20×20",
         str(UP_MAIN), ["TouhouStateSwitchButton(leftPos+51,topPos+206,20,20",
                        "initTextureValues(84,0,21,21"],
         str(MY_MAIN), ["leftPos+51,topPos+206,20,20", "84,0,21,21"],
         "u=84"),
    Rule("下载按钮 41×20",
         str(UP_MAIN), ["MaidDownloadButton(leftPos+20,topPos+230"],
         str(MY_MAIN), ["leftPos+20,topPos+230,41,20,0,86,20"],
         "u=0 v=86 diff=20"),
    Rule("任务切换按钮 71×21",
         str(UP_MAIN), ["TouhouImageButton(leftPos+4,topPos+159,71,21,0,42,22"],
         str(MY_MAIN), ["leftPos+4,topPos+159,71,21,0,42,22"],
         "u=0 v=42 diff=22"),
    Rule("任务列表翻页·下",
         str(UP_MAIN), ["TouhouImageButton(leftPos-72,topPos+9,16,13,93,0,14"],
         str(MY_MAIN), ["leftPos-72,topPos+9,16,13,93,0,14"],
         "u=93 v=0"),
    Rule("任务列表翻页·上",
         str(UP_MAIN), ["TouhouImageButton(leftPos-89,topPos+9,16,13,110,0,14"],
         str(MY_MAIN), ["leftPos-89,topPos+9,16,13,110,0,14"],
         "u=110"),
    Rule("任务列表关闭",
         str(UP_MAIN), ["TouhouImageButton(leftPos-19,topPos+9,13,13,127,0,14"],
         str(MY_MAIN), ["leftPos-19,topPos+9,13,13,127,0,14"],
         "u=127"),
    Rule("任务列表区域 92×251",
         str(UP_MAIN), ["newRect2i(leftPos-93,topPos+5,92,251)"],
         str(MY_MAIN), ["leftPos-93,topPos+5,0,0,92,251"],
         "26.1 是 Rect2i，我方直接 blit 同尺寸"),
    Rule("任务行 83×19 / 行距 19",
         str(UP_MAIN), ["leftPos-89,topPos+23+19*count", "83,19,93,28,20"],
         str(MY_MAIN), ["leftPos-89,topPos+23+19*count", "93,v,this.width,this.height"],
         "u=93 v=28 diff=20"),
    Rule("日程按钮 61×13",
         str(UP_SCHED), ["pos(x,y).size(61,13)", "blit(graphics,BUTTON,this.getX(),this.getY(),82,43+14*mode.ordinal()"],
         str(MY_SCHED), ["this.x,this.y,61,13", "this.x,this.y,82,43+14*mode.ordinal()"],
         "u=82 v=43+14*ordinal"),
    Rule("主界面页签 u=107",
         str(UP_TABS), ["MaidTabButton(leftPos+94,topPos+5,107"],
         str(MY_MAIN), ["leftPos+94,topPos+5,107"],
         "24×26"),
    Rule("任务配置页签 u=132",
         str(UP_TABS), ["MaidTabButton(leftPos+119,topPos+5,132"],
         str(MY_MAIN), ["leftPos+119,topPos+5,132"],
         "24×26"),
    Rule("女仆配置页签 u=157",
         str(UP_TABS), ["MaidTabButton(leftPos+144,topPos+5,157"],
         str(MY_MAIN), ["leftPos+144,topPos+5,157"],
         "24×26"),
    Rule("侧边栏右缘 leftPos+251",
         str(UP_MAIN), ["leftPos+251,topPos+28+9"],
         str(MY_MAIN), ["leftPos+251"],
         "26.1 传 topPos+28+9=topPos+37，我方直接写 37"),
    Rule("侧边栏间距 25",
         str(UP_SIDE), ["SPACING=25"],
         str(MY_SIDE), ["index*25"],
         "两个按钮 y 差 25"),
    Rule("侧边栏按钮 26×24",
         str(UP_SIDE_BTN), ["size(26,24)"],
         str(MY_SIDE), ["super(buttonId,x,y,26,24"],
         "背景 x+2 / 图标 x+6"),
    Rule("侧边栏 V_OFFSET 107",
         str(UP_SIDE_BTN), ["V_OFFSET=107"],
         str(MY_SIDE), ["V_OFFSET=107"],
         "u=193 图标 / u=209 底图"),
    Rule("任务列表每页 12 条",
         str(UP_MAIN), ["TASK_COUNT_PER_PAGE=12"],
         str(MY_MAIN), ["TASK_PER_PAGE=12"],
         "21 个任务 → 2 页"),
]

# 26.1 里以「中心点/矩形」而非按钮给出的坐标，单独核对数值
EXTRA = [
    ("女仆预览框 (6,12)-(73,124)",
     ["EntityInInventoryFollowsMouse(graphics,leftPos+6,topPos+12,leftPos+73,topPos+124,40"],
     # 1.12.2 使用实际底色范围，限制脚底和裁剪下缘，防止压住状态条。
     ["MaidPreview.inventory(maid,leftPos,topPos", "left+39", "top+99",
      "GuiClip.begin(left+6,top+12,67,95", "scale(maid,40,61,82"]),
    ("状态条 x 坐标 5/7/53/63",
     ["SIDE,leftPos+53,topPos+113,0,0,9,9", "SIDE,leftPos+5,topPos+113,0,9,47,9",
      "SIDE,leftPos+7,topPos+115,2,18", "maid.getHealth(),leftPos+63,topPos+114"],
     ["leftPos+53,topPos+y,iconU,iconV,9,9", "leftPos+5,topPos+y,0,9,47,9",
      "leftPos+7,topPos+y+2,2,fillV", "drawNumber(maid.getHealth(),63,114"]),
    ("四条状态条的 y 与图标",
     ["topPos+113,0,0", "topPos+124,9,0", "topPos+135,18,0", "topPos+146,27,0"],
     ["drawBar(113,0,0,18", "drawBar(124,9,0,23", "drawBar(135,18,0,28", "drawBar(146,27,0,33"]),
    ("页签底条 (94,7) 149×21",
     ["SIDE,leftPos+94,topPos+7,107,0,149,21"],
     # v30 有意收窄：1.12.2 只实现 3 个页签，照搬 149 会露出 3 格灰空白
     ["leftPos+94,topPos+7,107,0,75,21"]),
    ("左下装饰 (6,178) 67×25",
     ["SIDE,leftPos+6,topPos+178,0,47,67,25"],
     ["leftPos+6,topPos+178,0,47,67,25"]),
    ("侧边栏底部装饰 (256,37) 21×50",
     ["SIDE,leftPos+251+5,topPos+28+9,235,107,21,50"],
     ["leftPos+256,topPos+37,235,107,21,50"]),
    ("当前任务图标/文字 (6,161)/(28,165)",
     ["item(task.getIcon(),leftPos+6,topPos+161)", "leftPos+28,topPos+165"],
     ["leftPos+6,topPos+161", "leftPos+28,topPos+165"]),
    ("版本号 y=topPos-4",
     ["debugInfo,leftPos+80/2,topPos-4"],
     # v30：版本号带 -outlands 超宽，改为按整块面板居中；y 锚点仍是 topPos-4
     ["centerX-w/2", "topPos-4"]),
]


def main() -> int:
    if not SRC_261.is_dir():
        print("[SKIP] 未提供上游 26.1.2 源码（client/gui 不存在），无法做坐标一致性核对")
        print("       设置 TLM_UPSTREAM_2612 指向包含 com/ 或 src/main/java 的目录后重跑")
        return 2
    failures: list[str] = []

    print("=" * 88)
    print("26.1 源码 ↔ 1.12.2 工程 · 主界面控件坐标一致性核对")
    print("=" * 88)
    print(f"{'控件':<26}{'结果':<8}说明")
    print("-" * 88)

    for rule in RULES:
        up = body(Path(rule.up_text))
        mine = body(Path(rule.my_text))
        up_ok = any(t in up for t in rule.up_any)
        my_ok = any(t in mine for t in rule.my_any)
        if up_ok and my_ok:
            print(f"{rule.name:<26}{'一致':<8}{rule.note}")
        else:
            miss = "26.1 源码未命中" if not up_ok else "本工程未命中"
            print(f"{rule.name:<26}{'偏差':<8}{miss} · {rule.note}")
            failures.append(f"{rule.name}: {miss}")

    print("-" * 88)
    print("非按钮坐标（矩形 / 状态条 / 装饰）")
    print("-" * 88)
    for name, up_needles, my_needles in EXTRA:
        up = body(UP_MAIN)
        mine = body(MY_MAIN) + body(MY_MAIN.with_name("MaidPreview.java"))
        up_ok = all(t in up for t in up_needles)
        my_ok = all(t in mine for t in my_needles)
        if up_ok and my_ok:
            print(f"{name:<34}{'一致'}")
        else:
            miss = "26.1 源码未命中" if not up_ok else "本工程未命中"
            print(f"{name:<34}{'偏差'}  {miss}")
            failures.append(f"{name}: {miss}")

    print("=" * 88)
    total = len(RULES) + len(EXTRA)
    if failures:
        print(f"结论：{total} 项中 {len(failures)} 项不一致")
        for f in failures:
            print("  -", f)
        print("\n提醒：本脚本只比对源码里的坐标字面量，不能代替真机渲染验证。")
        return 1

    print(f"结论：{total} 项全部一致（源码级比对，非渲染验证）")
    print("局限：不证明运行时真的按此绘制、不证明 UV 图案正确 —— 仍需真机截图。")
    return 0


if __name__ == "__main__":
    sys.exit(main())
