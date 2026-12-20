#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build239 大规模排查修复门禁 —— 锁定 5 项真问题 + 饥饿扣血移除契约。

本轮按用户「去掉饥饿扣血 + 大规模排查修复」的要求，4 维度深挖后修复：
  G1 EntityMaid.tickBiology: 移除 v75 自建「饥饿归零 → STARVE 掉血」惩罚（对齐上游）
  G2 JoyType: 娱乐/睡觉/赢棋好感冷却把 tick 当毫秒（快 50 倍）→ 统一 ×50
  G3 BedrockAnimation.offsetY: 位移「格」写进像素字段（1/16）→ ×16 换算 + A/B 回退
  G4 EntityMaid.eatFromBackpack: 工作餐冷却中白耗食物 → 加 canApplyJoy 门控
  G5 SkinTextureBinder: 畸形 PNG 的 OOM 未捕获 + createPackIcon 同类 → 尺寸预检 + Throwable
  G6 MaidEmoteRenderer: catch 无条件 popMatrix → pushed 标志 + 补齐状态复原

纯源码契约 + 数值真值表，不依赖 MC/JDK，CI 秒级可跑。
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

results: list[tuple[str, bool, str]] = []


def ck(name: str, ok: bool, detail: str = "") -> None:
    results.append((name, bool(ok), detail))


def text(rel: str) -> str:
    p = SRC / rel
    return p.read_text("utf-8") if p.exists() else ""


def strip_comments(s: str) -> str:
    s = re.sub(r"/\*[\s\S]*?\*/", "", s)
    s = re.sub(r"//[^\n]*", "", s)
    return s


maid = text("entity/EntityMaid.java")
joy = text("entity/JoyType.java")
anim = text("client/BedrockAnimation.java")
binder = text("client/SkinTextureBinder.java")
emote = text("client/MaidEmoteRenderer.java")
maid_code = strip_comments(maid)

# ---- G1 饥饿扣血移除 --------------------------------------------------
ck("G1 EntityMaid 无 DamageSource.STARVE 调用", "DamageSource.STARVE" not in maid_code)
bio_seg = maid_code[maid_code.find("private void tickBiology()"):]
bio_body = bio_seg[:bio_seg.find("\n    }")]
ck("G1 tickBiology 无 attackEntityFrom", "attackEntityFrom" not in bio_body)
ck("G1 tickBiology 保留饥饿消耗驱动", "setHunger(hunger - 1)" in bio_body)
ck("G1 tickBiology 保留吃饱回血", "this.heal(1.0F)" in bio_body)

# ---- G2 好感度冷却 tick→ms 换算 --------------------------------------
joy_code = strip_comments(joy)
# 娱乐类（上游 24000 tick）= 1,200,000 ms
# 枚举每项形如 NAME("TypeName", point, cooldown)
for name in ["BOOKSHELF", "COMPUTER", "KEYBOARD", "GOMOKU", "CCHESS", "WCHESS", "SLEEP"]:
    ck("G2 %s 冷却 1_200_000ms(=24000tick×50)" % name,
       re.search(re.escape(name) + r'\("[^"]+"\s*,\s*2\s*,\s*1_200_000\)', joy_code) is not None)
# 赢棋类
ck("G2 GOMOKU_WIN 600_000ms(=12000tick×50)",
   re.search(r'GOMOKU_WIN\("[^"]+"\s*,\s*8\s*,\s*600_000\)', joy_code) is not None)
ck("G2 CCHESS_WIN 900_000ms(=18000tick×50)",
   re.search(r'CCHESS_WIN\("[^"]+"\s*,\s*4\s*,\s*900_000\)', joy_code) is not None)
ck("G2 WCHESS_WIN 900_000ms(=18000tick×50)",
   re.search(r'WCHESS_WIN\("[^"]+"\s*,\s*4\s*,\s*900_000\)', joy_code) is not None)
# 真值表：不允许残留把 tick 数直接当毫秒的旧值
ck("G2 无残留 24_000/12_000/18_000ms 旧错值",
   not re.search(r',\s*\d+\s*,\s*(24_000|12_000|18_000)\b', joy_code))
ck("G2 WORK_MEAL/HOME_MEAL 换算未被误改",
   "180_000" in joy_code and "60_000" in joy_code and "1_200_000" in joy_code)

# ---- G3 动画位移单位 --------------------------------------------------
anim_code = strip_comments(anim)
ck("G3 定义 OFFSET_TO_PX 换算常量", "OFFSET_TO_PX" in anim_code)
ck("G3 默认倍率 16.0F 对齐上游", "return 16.0F" in anim_code)
ck("G3 支持 TLM_NATIVE_ANIM_OFFSET_SCALE 回退",
   "TLM_NATIVE_ANIM_OFFSET_SCALE" in anim_code)
# offsetY 写入必须乘倍率
ck("G3 offsetY 写入 posY 时乘 OFFSET_TO_PX",
   re.search(r'posY\(init\(b\)\[4\]\s*\+\s*delta\s*\*\s*OFFSET_TO_PX\)', anim_code) is not None)

# ---- G4 工作餐门控 ----------------------------------------------------
seg = maid_code[maid_code.find("public boolean eatFromBackpack()"):]
eat_body = seg[:seg.find("\n    }")]
ck("G4 eatFromBackpack 加 canApplyJoy(WorkMeal) 门控",
   'canApplyJoy("WorkMeal")' in eat_body)
pos_gate = eat_body.find('canApplyJoy("WorkMeal")')
pos_shrink = eat_body.find("stack.shrink(1)")
ck("G4 门控在消耗食物之前", 0 <= pos_gate < pos_shrink)

# ---- G5 PNG OOM 防护 --------------------------------------------------
binder_code = strip_comments(binder)
ck("G5 定义 MAX_TEXTURE_DIM 上限", "MAX_TEXTURE_DIM" in binder_code)
ck("G5 定义 pngSizeSafe 预检", "boolean pngSizeSafe" in binder_code)
ck("G5 create 调用 pngSizeSafe", "if (!pngSizeSafe(png)) return null" in binder_code)
# 两处 catch 都必须是 Throwable（create + createPackIcon）
ck("G5 create/createPackIcon catch Throwable 兜底 OOM",
   binder_code.count("catch (Throwable") >= 2 and "catch (Exception" not in binder_code)

# ---- G6 Emote popMatrix 栈保护 ---------------------------------------
emote_code = strip_comments(emote)
ck("G6 定义 pushed 标志", "boolean pushed" in emote_code)
ck("G6 push 后置位", "pushed = true" in emote_code)
ck("G6 catch 中条件 pop", "if (pushed) GlStateManager.popMatrix()" in emote_code)
ck("G6 catch 补齐 blend/lighting 复原",
   "GlStateManager.disableBlend()" in emote_code and "GlStateManager.enableLighting()" in emote_code)

print("=" * 56)
fail = 0
for name, ok, detail in results:
    print(("  PASS  " if ok else "  FAIL  ") + name + (("  <- " + detail) if detail and not ok else ""))
    if not ok:
        fail += 1
print("=" * 56)
print("RESULT: %d PASS / %d FAIL" % (len(results) - fail, fail))
sys.exit(1 if fail else 0)
