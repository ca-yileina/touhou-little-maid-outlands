#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build215 契约：把 backport.5 剩余「试玩反馈 bug 修复」融合进 Java25 工程。

覆盖 9 项真实修复：
  1. 玻璃瓶换附魔之瓶（12 经验/瓶，潜行批量，掉在玩家身边）
  2. 主面板四条状态悬停提示 + 4 个语言键
  3. 全局设置面板随窗口高度自适应（小窗口不越界）
  4. 盾牌任务门控（近战才举盾，持盾弓手能拉弓）+ 被动举盾 !isHandActive 门控
  5. 睡姿 SLEEPING 与坐垫状态双向同步（读档后能进睡姿）
  6. Bedrock arm/swing.js 用 swingingArms（近战挥砍不再被覆盖）+ 法杖单手前伸
  7. 女仆背包 canStore 守卫（潜影盒/相片/装女仆石板不可嵌套）
  8. 装备槽用 isValidArmor + canStore（支持第三方护甲、拒绝嵌套物品）
  9. 匿名下载头版本串动态取 VERSION

每项都从源码语义验证，不依赖外部 Mod。
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
LANG = ROOT / "src/main/resources/assets/touhou_little_maid/lang"
PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def read(rel):
    return (PKG / rel).read_text(encoding="utf-8")


def strip_comments(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    text = re.sub(r"//.*", "", text)
    return text


maid = read("entity/EntityMaid.java")
maid_code = strip_comments(maid)

print("=== 1. 玻璃瓶换附魔之瓶 ===")
check("12 经验/瓶常量存在", "experiencePerBottle = 12" in maid_code)
check("玻璃瓶交互判定", "Items.GLASS_BOTTLE" in maid_code and "getMaidExperience() >= experiencePerBottle" in maid_code)
check("潜行批量兑换", "player.isSneaking()" in maid_code and "getMaidExperience() / experiencePerBottle" in maid_code)
check("产物为 EXPERIENCE_BOTTLE", "Items.EXPERIENCE_BOTTLE, bottles" in maid_code)
check("掉落玩家身边",
      "InventoryHelper.spawnItemStack(this.world" in maid_code
      and "player.posX, player.posY, player.posZ" in maid_code)
check("触发 TAKE_MAID_XP 成就", "MaidAchievements.TAKE_MAID_XP" in maid_code)

print("\n=== 2. 主面板状态悬停提示 ===")
main = read("client/GuiMaidMain.java")
main_code = strip_comments(main)
check("drawTooltips 内计算 statY", "statY = mouseY - topPos - 113" in main_code)
check("四条状态键前缀", 'key = "gui.touhou_little_maid.stat."' in main_code)
check("生命/护甲/经验/好感度四分支",
      all(k in main_code for k in ('key + "health"', 'key + "armor"', 'key + "experience"', 'key + "favorability"')))
zh = (LANG / "zh_cn.lang").read_text(encoding="utf-8")
en = (LANG / "en_us.lang").read_text(encoding="utf-8")
for k in ("health", "armor", "experience", "favorability"):
    check(f"中文语言键 stat.{k}", f"gui.touhou_little_maid.stat.{k}=" in zh)
    check(f"英文语言键 stat.{k}", f"gui.touhou_little_maid.stat.{k}=" in en)

print("\n=== 3. 全局设置面板高度自适应 ===")
gc = read("client/GuiGlobalConfig.java")
gc_code = strip_comments(gc)
check("按窗口高度算行距", "(available - HEADER - FOOTER) / Math.max(1, entries)" in gc_code)
check("面板高度随行数计算", "panelHeight = HEADER + entries * rowH + FOOTER" in gc_code)
check("顶边钳制非负", "this.top = Math.max(0, (this.height - panelHeight) / 2)" in gc_code)
check("绘制用 panelHeight 而非固定 PANEL_H", "top + panelHeight" in gc_code)
check("行命中用 rowH", "mouseY >= y + rowH" in gc_code)

print("\n=== 4. 盾牌任务门控 ===")
check("近战举盾限定 attack 任务", '"attack".equals(this.getTaskId())' in maid_code)
check("无盾清被动计时", "if (!hasShield) this.passiveShieldTicks = 0" in maid_code)
check("放下盾判断 activeHand == OFF_HAND", "getActiveHand() == net.minecraft.util.EnumHand.OFF_HAND" in maid_code)
check("被动举盾加 !isHandActive 门控", "source.isProjectile() && !this.isHandActive()" in maid_code)
check("近战格挡判定用距离平方（限定冷却窗口与贴身范围）", "this.getDistanceSq(target) < 4.5D * 4.5D" in maid_code and "this.meleeCooldown > 3" in maid_code)

print("\n=== 5. 睡姿双向同步 ===")
check("ridingBed 双向赋值", "boolean ridingBed =" in maid_code and "if (isInBed() != ridingBed)" in maid_code)
check("setInBed(ridingBed) 双向", "setInBed(ridingBed)" in maid_code)

print("\n=== 6. Bedrock arm/swing.js 修复 ===")
bed = read("client/BedrockAnimation.java")
bed_code = strip_comments(bed)
check("Ctx 增加 swingingArms 字段", "swingingArms" in bed_code)
check("swingingArms 由 isRangedTask 计算", "this.swingingArms = isRangedTask(this.taskId) && this.swinging" in bed_code)
check("isRangedTask 覆盖四类远程任务",
      all(x in bed_code for x in ("ranged_attack", "crossbow_attack", "danmaku_attack", "trident_attack")))
check("swing.js 用 swingingArms 而非 swinging", "if (!c.mainHandEmpty && c.swingingArms)" in bed_code)
check("法杖单手前伸分支", "WizardryCompat.isWand(" in bed_code and "c.rot(\"armRight\", Ctx.X, 75 * DEG)" in bed_code)

print("\n=== 7. 背包 canStore 守卫 ===")
inv = read("inventory/MaidInventory.java")
inv_code = strip_comments(inv)
check("canStore 方法存在", "public static boolean canStore(ItemStack stack)" in inv_code)
check("拒绝潜影盒", "BlockShulkerBox" in inv_code)
check("拒绝相片", "item.ItemPhoto" in inv_code)
check("拒绝装女仆石板", "ItemSmartSlab.Type.HAS_MAID" in inv_code)
check("isItemValidForSlot 调用 canStore", "index < stacks.size() && canStore(stack)" in inv_code)
check("absorb 守卫 canStore", "if (!canStore(incoming)) return incoming.getCount()" in inv_code)

print("\n=== 8. 装备槽 isValidArmor + canStore ===")
equip = read("inventory/MaidEquipmentInventory.java")
equip_code = strip_comments(equip)
check("isValidArmor 判定（支持第三方护甲）", "stack.getItem().isValidArmor(stack, armor, owner)" in equip_code)
check("装备槽加 canStore 守卫", "!MaidInventory.canStore(stack)" in equip_code)

print("\n=== 9. 匿名下载头动态版本 ===")
headers = read("skin/SkinDownloadHeaders.java")
headers_code = strip_comments(headers)
check("匿名头取 VERSION 常量", "TouhouLittleMaid.VERSION" in headers_code)
check("不再硬编码旧版本串", '"2.0.0-outlands"' not in headers_code)

print("\n=== 10. 未融合项诚实标注（不应出现不一致实现）===")
check("未引入 Forge Capability 孤岛", "getCapability" not in maid_code)
check("棋盘主人限制保持刻意硬编码", "maid.isOwnedBy(player)" in strip_comments(read("block/BlockBoardSurface.java")))

print(f"\nVERDICT: {PASS} PASS / {FAIL} FAIL")
sys.exit(1 if FAIL else 0)
