#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r18 修复门禁（只读源码，不依赖 Minecraft / JDK）。

本轮两件事（都是 r17 之前就存在、玩家可感知的缺陷）：

  A. 捡箭反射字段名错误（r116 功能在正式环境实际是死的）。
     编译产物已 remap 到 SRG，但字符串反射不会 remap：Outlands 运行时
     EntityArrow 的 inGround 字段名是 field_70254_i、getArrowStack 方法是
     func_184550_j（MCP 名 inGround / getArrowStack 只在开发环境有效）。
     旧代码只写 MCP 名 → getDeclaredField 抛 NoSuchFieldException → 永远返回
     false/EMPTY → 女仆既不把落地箭当拾取目标，也捡不起来。
     修复：MCP 名与 SRG 名依次尝试。

  B. 交互语音不受 soundFreq 抑制（上游 MaidSoundFreqEvent 拦截所有
     MaidSoundInstance，按 per-maid 频率概率抑制）。本地只在环境音上用
     间隔倍率体现频率；受伤/死亡/驯服/拾取/替身地藏等仍照常出声。
     修复：MaidSoundCatalog.passesFrequency 纯判定 + MaidSoundPlayer.play
     对非环境音按 soundFreq 概率抑制；同时把 400ms 节流改成按事件键分开计时、
     只在确认播放时记账（旧实现 resolve 失败也会占用节流窗口）。

用法: python3 tools/verify_r18_fixes.py
"""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
UP = ROOT.parent / "参考-上游26.1.2/src/main/java/com/github/tartaricacid/touhoulittlemaid"
PASS = FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def strip(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def read(rel, base=PKG):
    p = base / rel
    return strip(p.read_text(encoding="utf-8")) if p.exists() else ""


def main():
    pick = read("entity/task/MaidItemPickup.java")
    player = read("client/MaidSoundPlayer.java")
    catalog = read("sound/MaidSoundCatalog.java")
    test = (ROOT / "src/test/java/com/github/tartaricacid/touhoulittlemaid/sound/SoundFreqTest.java").read_text(encoding="utf-8") \
        if (ROOT / "src/test/java/com/github/tartaricacid/touhoulittlemaid/sound/SoundFreqTest.java").exists() else ""

    print("== A. 捡箭反射同时尝试 MCP / SRG 名 ==")
    check("A1 inGround 字段两个名字都试（inGround / field_70254_i）",
          '"inGround", "field_70254_i"' in pick and "IN_GROUND_FIELDS" in pick)
    check("A2 getArrowStack 方法两个名字都试（getArrowStack / func_184550_j）",
          '"getArrowStack", "func_184550_j"' in pick and "ARROW_STACK_METHODS" in pick)
    check("A3 arrowInGround 遍历名字数组、仍保留 setAccessible 与 getBoolean",
          "for (String name : IN_GROUND_FIELDS)" in pick
          and "field.setAccessible(true)" in pick and "field.getBoolean(arrow)" in pick)
    check("A4 arrowStack 逐个名字沿类层级找 declare 方法",
          "for (String name : ARROW_STACK_METHODS)" in pick
          and "c.getDeclaredMethod(name)" in pick and "m.invoke(arrow)" in pick)
    check("A5 canPickUpArrow 语义未变（落地 + 不抖动 + ALLOWED）",
          "arrowInGround(arrow)" in pick and "arrow.arrowShake <= 0" in pick
          and "EntityArrow.PickupStatus.ALLOWED" in pick)

    print("== B. 语音频率抑制 ==")
    if UP.exists():
        up = read("client/event/MaidSoundFreqEvent.java", UP)
        check("B1 上游证据：MaidSoundFreqEvent 拦截全部 MaidSoundInstance 并按频率概率抑制",
              "instanceof MaidSoundInstance" in up and "getSoundFreq()" in up
              and "Math.random() > soundFrequency" in up)
    check("B2 纯判定 MaidSoundCatalog.passesFrequency（0% 恒不放 / 100% 恒放）",
          "public static boolean passesFrequency(int soundFreq, float roll)" in catalog
          and "if (soundFreq >= 100) return true;" in catalog
          and "if (soundFreq <= 0) return false;" in catalog
          and "roll * 100.0F < soundFreq" in catalog)
    check("B3 环境音判定 isAmbientEvent（maid.mode.* 已由间隔倍率体现频率，不重复抑制）",
          "public static boolean isAmbientEvent(String baseKey)" in catalog
          and 'baseKey.startsWith("maid.mode.")' in catalog)
    check("B4 MaidSoundPlayer.play 在 resolve 成功后按频率过滤",
          "MaidSoundCatalog.isAmbientEvent(baseKey)" in player
          and "maid.getConfigData().soundFreq()" in player
          and "MaidSoundCatalog.passesFrequency(freq, maid.getRNG().nextFloat())" in player)
    check("B5 play：先 resolve → 频率 → 节流 → 播放（被过滤/无资源都不占节流窗口）",
          0 <= player.find("MaidSounds.resolve(baseKey, maid.getSoundPackId())")
          < player.find("if (!passesSoundFrequency(maid, baseKey))")
          < player.find("if (isThrottled(maid, baseKey))"))
    check("B6 节流按事件键分开计时（同一事件 400ms 不重复；不同事件互不阻塞）",
          "Map<EntityMaid, Map<String, Long>> LAST_PLAY" in player
          and "private static boolean isThrottled(EntityMaid maid, String baseKey)" in player
          and "LAST_PLAY.computeIfAbsent(maid" in player)
    check("B7 试听 playPreview 不经过频率抑制（上游 isTestSound 同义）",
          "public static void playPreview(" in player
          and "passesSoundFrequency" not in player[player.find("public static void playPreview("):player.find("private static boolean maidsTooFar(")])
    check("B8 单测 SoundFreqTest 覆盖 0/100/50 与越界", "class SoundFreqTest" in test
          and "passesFrequency(0," in test and "passesFrequency(100," in test
          and "passesFrequency(50," in test)

    print("== D. AutoShot 创造模式页签反射同样兼容 MCP / SRG 名 ==")
    auto = read("client/AutoShot.java")
    check("D1 selectTab 同时尝试 setCurrentCreativeTab / func_147050_b",
          '"setCurrentCreativeTab", "func_147050_b"' in auto
          and "GuiContainerCreative.class.getDeclaredMethod(name, CreativeTabs.class)" in auto)
    check("D2 logTabContents 同时尝试 basicInventory / field_147060_v",
          '"basicInventory", "field_147060_v"' in auto
          and "GuiContainerCreative.class.getDeclaredField(name)" in auto)

    print("== C. 纯逻辑复算 ==")
    def passes(freq, roll):
        if freq >= 100:
            return True
        if freq <= 0:
            return False
        return roll * 100.0 < freq
    check("C1 50%：0.49 放、0.50 不放", passes(50, 0.49) and not passes(50, 0.5))
    check("C2 0% 全不放、100% 全放、越界按边界", (not passes(0, 0.0)) and passes(100, 0.99)
          and (not passes(-5, 0.0)) and passes(150, 0.99))
    check("C3 25% 千分位采样恰好 250 次通过",
          sum(1 for i in range(1000) if passes(25, i / 1000.0)) == 250)

    print(f"\n{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    raise SystemExit(main())
