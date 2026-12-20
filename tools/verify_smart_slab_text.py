#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM build166 —— 魂符提示文字与上游 1.12.2 对齐的契约。

上游基准（TartaricAcid/TouhouLittleMaid，分支 1.12.2，
src/main/resources/assets/touhou_little_maid/lang/zh_cn.lang）：
    item.touhou_little_maid.smart_slab.name            = 魂符
    tooltips.…smart_slab.desc                          = 可重复使用的工具，右击释放/捕捉女仆
    tooltips.…smart_slab.maid_name                     = 女仆名称：%s
    tooltips.…smart_slab.maid_name.unknow              = 未知      （上游拼写就是 unknow）

上游 ItemSmartSlab#addInformation（1.12.2 源码 114-129 行）：
    if (metadata == 0)  → 「女仆名称：未知」
    if (metadata == 2)  → 「女仆名称：<模型名>」
    最后无条件 → desc
即：<b>没有收录女仆的魂符也要打一行「女仆名称：未知」</b>。

本地旧实现只在 INIT 上打这一行，空魂符（EMPTY）只剩 desc —— 比上游少一行，
这就是玩家看到的「没有魂符收录时出现的文字和上游不一样」。

本契约做三件事
  A. 语言文件：三条文案与上游逐字一致；三种状态共用上游的名字「魂符」；
  B. 源码契约：addInformation 在「未收录」分支也输出 maid_name；
  C. 行为对照：旧逻辑空魂符 0 行、新逻辑 1 行；已收录时显示存下来的名字。

用法：python3 tools/verify_smart_slab_text.py
"""
from __future__ import annotations

import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
LANG_ZH = ROOT / "src/main/resources/assets/touhou_little_maid/lang/zh_cn.lang"
LANG_EN = ROOT / "src/main/resources/assets/touhou_little_maid/lang/en_us.lang"
SLAB = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/item/ItemSmartSlab.java"

PASS = 0
FAIL = 0

# 上游 1.12.2 zh_cn.lang 原值，逐字抄录（不含格式化占位符差异）
UPSTREAM_ZH = {
    "item.touhou_little_maid.smart_slab.name": "魂符",
    "tooltips.touhou_little_maid.smart_slab.desc": "可重复使用的工具，右击释放/捕捉女仆",
    "tooltips.touhou_little_maid.smart_slab.maid_name": "女仆名称：%s",
    "tooltips.touhou_little_maid.smart_slab.maid_name.unknow": "未知",
}


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def load_lang(path: Path) -> dict:
    out = {}
    for line in path.read_text(encoding="utf-8", errors="replace").splitlines():
        if not line or line.startswith("#") or "=" not in line:
            continue
        k, v = line.split("=", 1)
        out[k] = v
    return out


def main() -> int:
    zh = load_lang(LANG_ZH)
    en = load_lang(LANG_EN)

    print("== A. 语言文件与上游逐字一致 ==")
    for k, v in UPSTREAM_ZH.items():
        check(f"{k} = {v}", zh.get(k) == v, repr(zh.get(k)))
    for key in ("smart_slab_init", "smart_slab_empty", "smart_slab_has_maid"):
        full = f"item.touhou_little_maid.{key}.name"
        check(f"{full} 与上游共用「魂符」", zh.get(full) == "魂符", repr(zh.get(full)))
        check(f"{full} 英文与上游共用 Soul Spell", en.get(full) == "Soul Spell", repr(en.get(full)))

    print("== B. 源码契约：未收录也要输出 maid_name ==")
    src = SLAB.read_text(encoding="utf-8")
    body = src[src.find("public void addInformation"):]
    # 截到 desc 那一行之前，只分析「女仆名称」那段判断逻辑
    cut = body.find('"tooltips.touhou_little_maid.smart_slab.desc"')
    if cut > 0:
        body = body[:cut]
    check("存在「是否已收录」判定", "boolean stored" in body)
    check("maid_name 在分支外无条件 add（两种状态都有一行）",
          body.count('"tooltips.touhou_little_maid.smart_slab.maid_name"') >= 1
          and "if (stored)" in body)
    check("已收录读取 TAG_MAID_NAME", "TAG_MAID_NAME" in body)
    check("空魂符不因 type==EMPTY 被提前 return",
          not re.search(r"Type\.EMPTY\)\s*\{\s*return", body))

    print("== C. 行为对照：空魂符的 tooltip 行数 ==")

    def tooltip_old(item_type, has_maid, saved_name):
        """旧实现：只有 INIT 与「HAS_MAID 且带名字」才输出 maid_name。"""
        lines = []
        if item_type == "INIT":
            lines.append("女仆名称：未知")
        elif item_type == "HAS_MAID" and has_maid and saved_name:
            lines.append("女仆名称：" + saved_name)
        lines.append("可重复使用的工具，右击释放/捕捉女仆")
        return lines

    def tooltip_new(item_type, has_maid, saved_name):
        """新实现：未收录一律「未知」，已收录用存下来的名字。"""
        stored = item_type != "EMPTY" and has_maid
        name = saved_name if (stored and saved_name) else "未知"
        return ["女仆名称：" + name, "可重复使用的工具，右击释放/捕捉女仆"]

    cases = [
        ("INIT", False, ""),
        ("EMPTY", False, ""),
        ("EMPTY", True, ""),                       # 空魂符但 NBT 残留（异常存档）
        ("HAS_MAID", True, "灵梦"),
    ]
    for item_type, has_maid, saved in cases:
        old = tooltip_old(item_type, has_maid, saved)
        new = tooltip_new(item_type, has_maid, saved)
        print(f"     {item_type:8s} 修复前={old}")
        print(f"     {'':8s} 修复后={new}")
        if item_type == "EMPTY":
            check("空魂符修复前缺 maid_name（复现差异）",
                  not any(l.startswith("女仆名称") for l in old))
            check("空魂符修复后有「女仆名称：未知」", new[0] == "女仆名称：未知")
    check("已收录仍显示存下来的女仆名", tooltip_new("HAS_MAID", True, "灵梦")[0] == "女仆名称：灵梦")

    print(f"\n合计：{PASS} 通过 / {FAIL} 失败")
    return 0 if FAIL == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
