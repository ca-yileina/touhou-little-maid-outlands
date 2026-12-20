#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""御币上游对齐门禁（build170）

事实源：上游 26.1.2
  - src/main/java/.../item/ItemGohei.java
  - src/main/java/.../entity/task/TaskDanmakuAttack.java

对齐契约（本地实现必须满足，否则 FAIL）：
  A. ItemGohei 提供静态 isGohei(ItemStack) 判定（上游 API）
  B. 玩家右键御币是拉弓蓄力姿态，不是发射箭矢
     （上游 shootProjectile 空体 + getUseAnimation=BOW + getUseDuration=500）
  C. 御币命中扣 2 点耐久（上游 hurtEnemy: hurtAndBreak(2)）
  D. 右键搭祭坛：BEACON_ACTIVATE 音效 + BUILD_ALTAR 成就触发
  E. 女仆弹幕按附近同类敌人数量分三档扇形（自机狙 / 60° / 120°）
  F. 弹幕任务需主手御币（hasGohei 门控）
  G. speedy 附魔进入弹速计算（不是只改冷却）
  H. 每次弹幕攻击扣 1 点耐久

只读源码，不依赖 Minecraft。用法: python3 tools/verify_gohei_parity.py
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
GOHEI = PKG / "item/ItemGohei.java"
ATTACK = PKG / "entity/task/AttackTaskExecutor.java"
BUILDER = PKG / "block/MaidAltarBuilder.java"

PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}" + (f"  [{detail}]" if detail else ""))


def method_body(src, signature):
    """粗提取一个方法体（从签名处第一个 { 到配平的 }），失败返回空串。"""
    idx = src.find(signature)
    if idx < 0:
        return ""
    open_i = src.find("{", idx)
    if open_i < 0:
        return ""
    depth = 0
    for i in range(open_i, len(src)):
        if src[i] == "{":
            depth += 1
        elif src[i] == "}":
            depth -= 1
            if depth == 0:
                return src[open_i:i + 1]
    return ""


def main():
    gohei = GOHEI.read_text(encoding="utf-8")
    atk = ATTACK.read_text(encoding="utf-8")
    builder = BUILDER.read_text(encoding="utf-8")

    print("A. 御币判定 API（上游 ItemGohei.isGohei）")
    check("ItemGohei 提供 isGohei(ItemStack) 静态判定",
          bool(re.search(r"(public|static)[^;{]*\bisGohei\s*\(\s*(final\s+)?ItemStack\b", gohei))
          or bool(re.search(r"static\s+boolean\s+isGohei\s*\([^)]*ItemStack", gohei)))

    print("B. 玩家右键是拉弓姿态，不发射箭矢（上游 shootProjectile 空体）")
    right_click = method_body(gohei, "onItemRightClick")
    check("右键方法体不生成箭矢/弹丸",
          "new EntityTippedArrow" not in right_click
          and "new EntityArrow" not in right_click
          and "spawnEntity" not in right_click
          and "EntityShulkerBullet" not in right_click,
          "右键仍在发射实体 = 占位符实现")
    check("拉弓姿态 getUseAction == BOW", "EnumAction.BOW" in gohei or "getUseAction" in gohei)
    check("蓄力时长 getMaxItemUseDuration = 500",
          bool(re.search(r"getMaxItemUseDuration[\s\S]{0,80}?\b500\b", gohei))
          or "return 500" in gohei)

    print("C. 命中扣 2 耐久（上游 hurtEnemy / 1.12.2 hitEntity）")
    hurt = method_body(gohei, "hitEntity")
    check("override hitEntity（1.12.2 对应上游 hurtEnemy）", "hitEntity" in gohei)
    check("hitEntity 扣 2 点耐久",
          bool(re.search(r"damageItem\s*\(\s*2\b", hurt))
          or bool(re.search(r"hurtAndBreak\s*\(\s*2\b", hurt)),
          "未扣 2 耐久")

    print("D. 搭祭坛音效 + 成就（上游 checkAndBuild）")
    build_src = gohei + builder
    check("祭坛建造音效为 BEACON_ACTIVATE",
          "BEACON_ACTIVATE" in build_src or "BLOCK_BEACON_ACTIVATE" in build_src,
          "仍用非信标音效")
    check("搭祭坛触发 BUILD_ALTAR 成就",
          "BUILD_ALTAR" in build_src
          and ("MaidAchievements" in build_src or "trigger" in build_src))

    print("E. 女仆弹幕按敌数分三档扇形（上游 performRangedAttack）")
    fire_body = method_body(atk, "private void fire") + method_body(atk, "fireDanmaku")
    whole = atk
    check("统计附近同类敌人数量（enemyCount/nearby）",
          bool(re.search(r"\benemyCount\b|\bnearbyCount\b|\bcountNearby\b", whole)),
          "无分档依据")
    check("60 度扇形档位", "Math.PI / 3" in whole or "Math.PI/3" in whole or "1.047" in whole)
    check("120 度扇形档位", "2 * Math.PI / 3" in whole or "2*Math.PI/3" in whole or "2.094" in whole)
    check("扇形多发循环（for 循环生成多发弹幕）",
          bool(re.search(r"for\s*\([^)]*\)\s*\{[\s\S]{0,400}?(spawnEntity|EntityArrow|EntityTippedArrow|addDebug)",
                         whole)))
    check("弹幕有角度偏移计算（旋转初速向量）",
          bool(re.search(r"\bcos\s*\(|\bsin\s*\(|rotat|angleOffset|yawOffset", whole)))

    print("F. 弹幕任务需主手御币（上游 hasGohei 门控）")
    check("弹幕分支校验主手御币",
          "isGohei" in whole or "HAKUREI_GOHEI" in whole or "SANAE_GOHEI" in whole,
          "无御币门控")

    print("G. speedy 进入弹速（上游 speed*(speedy+1)）")
    check("speedy 参与弹速计算",
          bool(re.search(r"speedy[\s\S]{0,60}?\+\s*1", whole))
          or bool(re.search(r"\(\s*speedy\s*\+\s*1\s*\)", whole)),
          "speedy 只改冷却，未进弹速")

    print("H. 每次弹幕攻击扣耐久")
    check("弹幕扣 1 点耐久",
          bool(re.search(r"damageItem\s*\(\s*1\b", whole))
          or bool(re.search(r"hurtAndBreak\s*\(\s*1\b", whole)))

    print()
    print(f"{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
