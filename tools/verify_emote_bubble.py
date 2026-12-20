#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
表情气泡移植门禁 —— 对齐上游 RandomEmoji / KaomojiData / ChatBubbleManager。

验证三件事：
A. 数据层：颜文字五分类齐全（core/work/idle/sleep/hurt）、work/idle 并入 core、
   REST→sleep / IDLE→idle / WORK→work 的活动映射、空安全随机。
B. 触发层：UUID 错峰、检查率节流、气泡非空不叠加、到期清除、权重随机、
   受伤冒 hurt 且带冷却。
C. 接线：EntityMaid 有 EMOTE dataManager + get/setEmote；onLivingUpdate 接入 tick；
   attackEntityFrom 接入受伤；GeoRenderMaid 有气泡渲染；配置表有_enable/rate/weight。

旧代码（无 emote 包、无接线）全部 FAIL；移植完成后应全 PASS。
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
EMOTE_DIR = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/emote"
KAOMOJI = EMOTE_DIR / "MaidKaomoji.java"
EMOTE = EMOTE_DIR / "MaidEmote.java"
MAID = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/EntityMaid.java"
RENDER = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/GeoRenderMaid.java"
SPEC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/playbook/MaidGlobalConfigSpec.java"
MOD = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/TouhouLittleMaid.java"

passed = failed = 0


def check(name, cond, why=""):
    global passed, failed
    if cond:
        passed += 1
        print(f"  PASS  {name}")
    else:
        failed += 1
        print(f"  FAIL  {name}" + (f"  ← {why}" if why else ""))


def read(p):
    return p.read_text(encoding="utf-8") if p.exists() else ""


def method_body(src, header_regex, max_lines=90):
    m = re.search(header_regex, src, re.M)
    if not m:
        return ""
    brace = src.find("{", m.end() - 1)
    if brace < 0:
        return ""
    depth = 0
    for i in range(brace, min(len(src), brace + max_lines * 160)):
        if src[i] == "{":
            depth += 1
        elif src[i] == "}":
            depth -= 1
            if depth == 0:
                return src[brace:i + 1]
    return src[brace:]


print("A. 数据层（MaidKaomoji）")
k = read(KAOMOJI)
for g in ("CORE", "WORK", "IDLE", "SLEEP", "HURT"):
    check(f"颜文字分类 {g} 存在", bool(re.search(rf'\b{g}\b', k)))
check("work 并入 core（merge 语义）",
      "routine(WORK_LIST)" in k or "CORE_LIST" in k and "WORK" in k,
      "上游 merge() 把 core 并入 work/idle")
check("REST→sleep 映射", '"REST", "RIDE_REST" -> SLEEP_LIST' in k or ("REST" in k and "SLEEP_LIST" in k))
check("空列表随机安全", "isEmpty()" in k and 'return ""' in k)

print("B. 触发层（MaidEmote）")
e = read(EMOTE)
check("单字符串编码（DataParameter 同步）", "encode" in e and "decode" in e and "SEP" in e)
check("UUID 错峰", "getLeastSignificantBits" in e and "checkRate" in e)
check("检查率节流", "% checkRate" in e)
check("气泡非空不叠加", "return" in e and "decode" in e and ("不叠加" in e or "decoded != null" in e))
check("到期清除 expireTick", "expireTick" in e and ("setEmote(NONE)" in e or ">= decoded" in e))
check("权重随机两档", "kaomojiWeight" in e and "symbolWeight" in e and "nextInt(total)" in e)
check("按活动分组选颜文字", "activity()" in e and "forActivity" in e)
check("受伤冒 hurt + 冷却", "onHurt" in e and "MaidKaomoji.hurt()" in e and "expireTick" in e)

print("C. 接线")
maid = read(MAID)
check("EntityMaid 有 EMOTE dataManager", "EMOTE" in maid and "DataParameter<String>" in maid)
check("get/setEmote 存在", "getEmote" in maid and "setEmote" in maid)
check("onLivingUpdate 接入 emote tick", bool(re.search(r"MaidEmote\.tick\(", maid)))
check("attackEntityFrom 接入受伤表情", bool(re.search(r"MaidEmote\.onHurt\(", maid)))
render = read(RENDER)
check("GeoRenderMaid 有气泡渲染", "MaidEmote" in render or "EmoteRender" in render or "renderEmote" in render)
spec = read(SPEC)
check("配置表含 EnableEmoji", "EnableEmoji" in spec)
check("配置表含 EmojiCheckRate", "EmojiCheckRate" in spec)
check("配置表含 EmojiSymbolWeight", "EmojiSymbolWeight" in spec)
mod = read(MOD)
check("配置字段落点 ENABLE_EMOTE", "ENABLE_EMOTE" in mod)
check("配置字段落点 EMOJI_CHECK_RATE", "EMOJI_CHECK_RATE" in mod)
check("配置字段落点 EMOJI_SYMBOL_WEIGHT", "EMOJI_SYMBOL_WEIGHT" in mod)

print("=" * 60)
print(f"{passed} PASS / {failed} FAIL")
sys.exit(0 if failed == 0 else 1)
