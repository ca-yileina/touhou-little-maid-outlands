#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r31：御币手持模型 + 祭坛空 base 模型 + blockstate 落地校验。"""
from pathlib import Path
import json
ROOT = Path(__file__).resolve().parents[1]
A = ROOT / "src/main/resources/assets/touhou_little_maid"
PASS = FAIL = 0
def check(n, c):
    global PASS, FAIL
    print(("  PASS  " if c else "  FAIL  ") + n)
    if c: PASS += 1
    else: FAIL += 1
# altar 空 base
emp = A / "models/block/altar_tesr_empty.json"
check("altar_tesr_empty.json 存在", emp.exists())
if emp.exists():
    j = json.loads(emp.read_text(encoding="utf-8"))
    check("elements 为空数组（TESR 全权负责本体绘制）", j.get("elements") == [])
    check("有 particle 贴图引用（避免缺失粒子）", bool(j.get("textures", {}).get("particle")))
bs = A / "blockstates/altar.json"
check("blockstates/altar.json 存在（否则方块渲染为紫黑缺失）", bs.exists())
if bs.exists():
    j = json.loads(bs.read_text(encoding="utf-8"))
    v = j.get("variants", {})
    check("variants 至少一个映射且指向 altar_tesr_empty",
          len(v) >= 1 and any("altar_tesr_empty" in (x.get("model","")) for x in v.values()))
# gohei → handheld
for g in ("hakurei_gohei","sanae_gohei"):
    m = A / f"models/item/{g}.json"
    check(f"{g}.json 存在", m.exists())
    if m.exists():
        j = json.loads(m.read_text(encoding="utf-8"))
        check(f"{g} parent=item/handheld（ItemSword 子类应挂手持模型，非 generated 平面）",
              j.get("parent") == "item/handheld")
        check(f"{g} layer0 指向本包贴图", "touhou_little_maid:item/"+g in j.get("textures",{}).get("layer0",""))
# 御币 ItemSword 判定（防有人把基类改掉）
ig = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/item/ItemGohei.java").read_text(encoding="utf-8")
check("ItemGohei extends ItemSword", "extends ItemSword" in ig)
print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
raise SystemExit(1 if FAIL else 0)
