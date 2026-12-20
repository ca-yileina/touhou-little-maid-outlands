#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""死亡掉落与胶片的一致性门禁（build149）。

背景：`EntityMaid.onDeath` 先 `maidToFilm(this)`（完整 writeToNBT，背包整个进胶片），
之后才 `super.onDeath(cause)`，而 `EntityLivingBase.onDeath` 会走
`dropLoot -> dropFewItems`。如果 `dropFewItems` 不区分驯服状态，背包就会
「胶片里一份 + 地上 一份」，复活后物品还在 —— 无限刷物品。

字节码证据（1.12.2 searge）：
  EntityLivingBase.onDeath:141   invokevirtual dropLoot:(ZI...)V
  EntityLivingBase.dropLoot:3    invokevirtual dropFewItems:(ZI)V

本脚本钉住四件事，任何一条被改回去都会立刻失败：
  A. dropFewItems 必须先判 isTamed() 并提前返回
  B. 胶片生成必须发生在 super.onDeath 之前（否则胶片里的背包已被清空）
  C. STRIP_ON_FILM 不得包含背包 / 装备 / 饰品键（财产必须在胶片里）
  D. 不得新增会遍历 equipmentInv 的 dropEquipment（装备会变成两处都有）
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src" / "main" / "java" / "com" / "github" / "tartaricacid" / "touhoulittlemaid"

MAID = SRC / "entity" / "EntityMaid.java"
SPEC = SRC / "playbook" / "MaidStoreSpec.java"

checks = []


def check(name, ok, detail=""):
    checks.append((name, bool(ok), detail))


def strip_comments(text: str) -> str:
    out, i, n = [], 0, len(text)
    while i < n:
        c = text[i]
        if c == "/" and i + 1 < n and text[i + 1] == "/":
            j = text.find("\n", i)
            i = n if j < 0 else j
        elif c == "/" and i + 1 < n and text[i + 1] == "*":
            j = text.find("*/", i + 2)
            i = n if j < 0 else j + 2
        elif c == '"':
            out.append(c)
            i += 1
            while i < n:
                out.append(text[i])
                if text[i] == "\\":
                    i += 2
                    continue
                if text[i] == '"':
                    i += 1
                    break
                i += 1
        else:
            out.append(c)
            i += 1
    return "".join(out)


def method_body(text: str, signature: str) -> str:
    """按签名找到方法体（花括号配对）。"""
    m = re.search(re.escape(signature) + r"[^{]*\{", text)
    if not m:
        return ""
    i = text.find("{", m.start())
    depth, j = 0, i
    while j < len(text):
        if text[j] == "{":
            depth += 1
        elif text[j] == "}":
            depth -= 1
            if depth == 0:
                return text[i + 1:j]
        j += 1
    return text[i + 1:]


def main():
    maid = strip_comments(MAID.read_text(encoding="utf-8", errors="replace"))
    spec = strip_comments(SPEC.read_text(encoding="utf-8", errors="replace"))

    # A. dropFewItems 的驯服分支
    body = method_body(maid, "protected void dropFewItems(boolean wasRecentlyHit, int lootingModifier)")
    check("A1 dropFewItems 存在", bool(body))
    guard = re.search(r"if\s*\(\s*this\.isTamed\(\)\s*\)\s*\{\s*return\s*;", body) if body else None
    check("A2 dropFewItems 对已驯服女仆提前返回", guard is not None,
          "缺少 isTamed() return → 背包会与胶片重复")
    if body and guard:
        drop_at = body.find("entityDropItem")
        check("A3 提前返回发生在掉落循环之前", 0 < guard.start() < drop_at,
              "判断写在掉落之后等于没写")

    # B. 胶片必须在 super.onDeath 之前
    death = method_body(maid, "public void onDeath(DamageSource cause)")
    check("B1 onDeath 存在", bool(death))
    if death:
        film_at = death.find("maidToFilm")
        super_at = death.find("super.onDeath")
        check("B2 胶片生成早于 super.onDeath", 0 <= film_at < super_at,
              "先调 super 再生成胶片 → 背包已被 dropFewItems 清空，胶片里没有财产")
        check("B3 胶片只对已驯服女仆掉落", "isTamed()" in death)

    # C. 胶片必须保留财产：剔除表不得含背包/装备/饰品键
    strip = re.search(r"STRIP_ON_FILM\s*=\s*\{(.*?)\}", spec, re.S)
    check("C1 STRIP_ON_FILM 存在", strip is not None)
    if strip:
        listed = set(re.findall(r'"([^"]+)"', strip.group(1)))
        for key, why in (
                ("MaidInventory", "背包"),
                ("MaidEquipment", "装备"),
                ("MaidBaubles", "饰品"),
                ("TLMData", "身份/好感/任务"),
        ):
            check(f"C2 剔除表不含{why}键 {key}", key not in listed,
                  "剔了它，复活后这一栏就空了")

    # D. 不得新增会遍历 equipmentInv 的 dropEquipment
    overrides_drop_equipment = re.search(
        r"protected void dropEquipment\s*\(", maid) is not None
    if overrides_drop_equipment:
        eq = method_body(maid, "protected void dropEquipment(boolean wasRecentlyHit, int lootingModifier)")
        check("D1 dropEquipment 不得遍历 equipmentInv",
              "equipmentInv" not in eq and "baubleInv" not in eq,
              "装备/饰品已在胶片里，再掉一次就是复制")
    else:
        check("D1 未覆写 dropEquipment（原版只遍历它自己的数组）", True)

    print("=" * 72)
    print("死亡掉落 / 胶片一致性门禁")
    print("=" * 72)
    failed = 0
    for name, ok, detail in checks:
        if ok:
            print(f"  PASS  {name}")
        else:
            failed += 1
            print(f"  FAIL  {name}" + (f"  —— {detail}" if detail else ""))
    print("-" * 72)
    print(f"{len(checks) - failed}/{len(checks)} 通过")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
