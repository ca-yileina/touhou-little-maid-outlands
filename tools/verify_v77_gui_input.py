#!/usr/bin/env python3
"""v77 GUI 输入链路静态一致性检查（防止坐标双重换算回归）。

背景（v77 实机复现出的恶性 bug）：
    GuiMaidBase / GuiMaidMain / GuiMaidBackpack 为了让小窗口也放得下整套 UI，
    在 initGui() 里把 this.width/this.height 放大成「逻辑像素」，再用
    GlStateManager.scale(uiScale) 缩回去。

    但 1.12.2 两条鼠标输入链路取的基准不同：

      drawScreen(mouseX, mouseY)   ← Minecraft.runTick 用 ScaledResolution 换算
                                    → 给的是 scaled 坐标，需要 /uiScale
      mouseClicked/Released/Move  ← GuiScreen.handleMouseInput 用
                                    Mouse.getEventX() * currentScreen.width / displayWidth
                                    → currentScreen.width 已被放大成 scaledWidth/uiScale，
                                      所以给的【已经是逻辑坐标】

    旧代码在 mouse* 里也调了 uiX/uiY，等于把逻辑坐标又除一次 uiScale。
    uiScale==1（大窗口）时看不出来；uiScale<1（小窗口 / 大 GUI 缩放）时
    所有点击位置被放大 1/uiScale 倍 —— 按钮点不中（界面打不开）、槽位命中
    整体下移（看起来「只有快捷栏能用」）。v77 真机在 640x480 / uiScale=0.709
    下完整复现，1280x800 / uiScale=1.0 下则一切正常。

规则：
    R1  任何屏的 mouse* 里禁止出现 uiX()/uiY()                     → ERROR
    R2  自带 uiScale 的屏若重写 drawScreen，必须做 uiX/uiY 换算      → ERROR
    R3  继承 GuiMaidBase 的子类若在 super.initGui() 前算布局原点，
        必须先调 prepareUi()（否则 uiScale<1 时原点为负、面板出屏） → ERROR
    R5  自带 uiScale 的屏，initGui 必须以 baseW/baseH 或 prepareUi()
        为基准（否则重复 initGui 会二次放大、uiScale 漂回 1.0）     → ERROR
    R4  GL 矩阵 push/pop 成对                                      → WARN
"""
from __future__ import annotations

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CLIENT = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client"

SCREEN_BASES = ("GuiScreen", "GuiContainer", "GuiMaidBase", "GuiMaidConfigBase")
INHERITS_UI = ("extends GuiMaidBase", "extends GuiMaidConfigBase")
INPUT_METHODS = ("mouseClicked", "mouseReleased", "mouseClickMove")


def method_body(text: str, signature: str) -> str | None:
    """从方法声明处按花括号配对截取方法体（够用即可，不解析 Java 语法）。

    必须匹配「可见性 + 返回类型 + 方法名(」，否则会命中 Javadoc 里的
    {@link #initGui()} 这种文本，导致方法体截取错位、产生误报。
    """
    m = re.search(
        r"\b(?:public|protected|private)\s+[\w.<>\[\]]+\s+"
        + re.escape(signature) + r"\s*\(", text)
    if not m:
        return None
    start = text.find("{", m.end())
    if start < 0:
        return None
    depth = 0
    for i in range(start, len(text)):
        if text[i] == "{":
            depth += 1
        elif text[i] == "}":
            depth -= 1
            if depth == 0:
                return text[start + 1:i]
    return None


def check_file(path: Path) -> list[dict]:
    text = path.read_text(encoding="utf-8")
    name = path.name
    issues: list[dict] = []

    if not any(re.search(r"extends\s+" + b + r"\b", text) for b in SCREEN_BASES):
        return issues

    widens = "this.width = Math.max(" in text
    inherits = any(k in text for k in INHERITS_UI)
    if not (widens or inherits):
        return issues

    def add(rule: str, level: str, msg: str, method: str = "") -> None:
        entry = {"file": name, "rule": rule, "level": level, "msg": msg}
        if method:
            entry["method"] = method
        issues.append(entry)

    # R1：任何屏的 mouse* 都不能二次换算
    for sig in INPUT_METHODS:
        body = method_body(text, sig)
        if body is None:
            continue
        if "uiX(" in body or "uiY(" in body:
            add("R1", "ERROR", "mouse* 里出现二次 uiX/uiY 换算；输入管线给的已是逻辑坐标", sig)

    # R2：自带缩放且重写 drawScreen 的屏，渲染鼠标必须换算
    draw = method_body(text, "drawScreen")
    if widens and draw is not None and not ("uiX(" in draw and "uiY(" in draw):
        add("R2", "ERROR", "改写 width/height 但 drawScreen 未把 scaled 坐标换算成逻辑坐标",
            "drawScreen")

    init = method_body(text, "initGui")
    if init is not None:
        # R3：子类布局原点
        if inherits:
            super_pos = init.find("super.initGui()")
            before = init[:super_pos] if super_pos >= 0 else init
            layout = re.search(r"this\.(x|y|startX|startY|left|top)\s*=\s*", before)
            if layout and "prepareUi()" not in init:
                add("R3", "ERROR", "initGui 在 super 之前用未适配的 width 算布局原点，且未调 prepareUi()")
        # R5：缩放基准幂等
        if widens and "baseW" not in init and "prepareUi()" not in init:
            add("R5", "ERROR", "initGui 以 this.width 为缩放基准，重复调用会二次放大")

    pushes = text.count("GlStateManager.pushMatrix()")
    pops = text.count("GlStateManager.popMatrix()")
    if pushes != pops:
        add("R4", "WARN", f"GL 矩阵 push={pushes} pop={pops} 不成对")

    return issues


def main() -> int:
    if not CLIENT.is_dir():
        print(f"找不到目录 {CLIENT}", file=sys.stderr)
        return 2
    issues: list[dict] = []
    files = sorted(CLIENT.rglob("*.java"))
    for f in files:
        issues.extend(check_file(f))

    errors = [i for i in issues if i["level"] == "ERROR"]
    warns = [i for i in issues if i["level"] == "WARN"]
    report = {
        "scannedJavaFiles": len(files),
        "errors": len(errors),
        "warnings": len(warns),
        "findings": issues,
    }
    out = ROOT / "tools" / "v77_gui_input_check.json"
    out.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")

    print(f"扫描 Java 文件 {len(files)} 个")
    for i in issues:
        print(f"  [{i['level']:5}] {i['rule']} {i['file']}"
              + (f"#{i.get('method', '')}" if i.get("method") else "")
              + f" -> {i['msg']}")
    print(f"ERROR={len(errors)} WARN={len(warns)}  报告: {out}")
    return 1 if errors else 0


if __name__ == "__main__":
    raise SystemExit(main())
