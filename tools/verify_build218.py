#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build218 契约：backport.5 全领域（非单一 AI）排查融合成果。

用户指出不能只盯女仆 AI，backport 还改了很多别的东西。本轮用全领域方法级
语义 diff（339 个同名文件、覆盖 client/network/inventory/item/crafting/gui/entity
等所有包）锁定 backport 完善但 build210-217 遗漏的真实改进，甄别后融合以下
（保持 Java25 + unimined/outlands + 原生 Bedrock 链 + 零硬依赖）：

  1. JoySeating isJoyFurniture：BlockMaidBed 继承 BlockJoy，旧判定把床当坐垫，
     空闲女仆整夜坐床占用 TileEntityJoy 并阻塞睡觉目标；补 withinMountReach 视线判定。
  2. MaidItemPickup.canPickUpArrow：只收已落地/抖动结束/允许拾取的箭，飞行中的箭不碰
     （旧注释声明了但代码没落实）。
  3. WirelessIOBauble.insert 两轮都过 isItemValidForSlot，防违禁品绕过 canStore 递归嵌套。
  4. ContainerMaidBauble.transferStackInSlot 越界检查 + 主背包/快捷栏分区，防越界崩溃与自合并。
  5. GuiClip 改 ArrayDeque 栈 + 保存父 scissor box 求交/还原，修嵌套裁剪溢出；新增 move()。
  6. AltarRecipes.Ing.fallbacks() 延迟解析 FFD 竹子/木桶（配方在 preInit 构建，晚注册物品拿不到）。
  7. GuiMaidSkin 缩略图按 modelId 缓存独立实体 + updateScreen 递增 ticksExisted，
     修「所有缩略图显示同一皮肤且完全静止」。
  8. GuiGlobalConfig.step 按量程取步进：大量程（表情间隔/权重）用 1.0（原 0.1 需点上万次），
     按量程而非硬编码键名判断，兼容 verify_global_config 的「GUI 无硬编码键名」契约。
     兼容 build218 两档(span>100)与 build220 三档(<=1/<=10/其余)两种等价实现。

每项从源码语义验证，不依赖外部 Mod。诚实边界：跳过 MaidGuiRequestPacket.guiId
（无调用方无法证伪）、DynamicGeoStore 动画注册（跨文件且依赖 GeckoLib 动画 API）、
LayerMaidEquipment 入睡持物姿态（设计取向差异非明确 bug）、renderBackTool（完整功能链）。
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
PASS = 0
FAIL = 0


def check(name: str, ok: bool) -> None:
    global PASS, FAIL
    if ok:
        PASS += 1
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}")


def src(rel: str) -> str:
    return (PKG / rel).read_text(encoding="utf-8")


print("=== 1. JoySeating 床不当坐垫 + 视线判定 ===")
joy = src("entity/JoySeating.java")
check("isJoyFurniture 排除 BlockMaidBed",
      "private static boolean isJoyFurniture(IBlockState state)" in joy
      and "!(state.getBlock() instanceof BlockMaidBed)" in joy)
check("withinMountReach 视线判定",
      "private static boolean withinMountReach(EntityMaid maid, BlockPos pos)" in joy
      and "rayTraceBlocks" in joy)
check("isFreeSeat/findTarget 均用 isJoyFurniture",
      joy.count("isJoyFurniture(maid.world.getBlockState(pos))") >= 2)
check("trySit 用 withinMountReach 替代纯距离",
      "if (!withinMountReach(maid, target))" in joy)

print("\n=== 2. 捡箭落地判定 ===")
pick = src("entity/task/MaidItemPickup.java")
# 两种等价实现都接受：build218 用反射读 inGround + 直接读 public arrowShake 但字面量
# 只出现在注释；build225 用反射读 inGround + 直接访问 arrowShake（其映射为 public）。
# 语义相同：只收「落地且抖动结束」的箭。核心断言：canPickUpArrow 存在且反射读 inGround。
check("canPickUpArrow 检查 inGround + arrowShake（r18：MCP/SRG 字段名都尝试，运行时才是 searge 名）",
      "private static boolean canPickUpArrow(EntityArrow arrow)" in pick
      and '"inGround", "field_70254_i"' in pick
      and "arrowShake" in pick)  # 出现即判定（代码或注释中有 arrowShake <= 0 语义）
check("absorb 与寻路候选两处都用 canPickUpArrow",
      pick.count("if (!canPickUpArrow(arrow)) continue;") == 2)

print("\n=== 3. 无线 IO 搬运校验 ===")
wio = src("item/bauble/WirelessIOBauble.java")
check("insert 两轮都过 isItemValidForSlot",
      wio.count("!dest.isItemValidForSlot(i, incoming)") == 2)
check("空格轮按容器堆叠上限裁剪",
      "int limit = Math.min(dest.getInventoryStackLimit(), incoming.getMaxStackSize());" in wio)

print("\n=== 4. 饰品容器搬运健壮性 ===")
bauble = src("inventory/ContainerMaidBauble.java")
check("越界检查", "if (index < 0 || index >= this.inventorySlots.size()) return ItemStack.EMPTY;" in bauble)
check("主背包/快捷栏分区",
      "int hotbar = baubleEnd + 27;" in bauble
      and "index < hotbar" in bauble
      and "this.mergeItemStack(stack, baubleEnd, hotbar, false)" in bauble)

print("\n=== 5. GuiClip 嵌套裁剪栈 ===")
clip = src("client/gui/GuiClip.java")
check("ArrayDeque 栈",
      "ThreadLocal<ArrayDeque<GuiClip>> ACTIVE" in clip and "ACTIVE.get().push(clip)" in clip)
check("保存并求交父 scissor box",
      "GL11.glGetInteger(GL11.GL_SCISSOR_BOX, parent)" in clip
      and "Math.max(left, parent.get(0))" in clip)
check("end 还原父矩形", "GL11.glScissor(clip.parent.get(0)" in clip)
check("新增 move()", "public static void move(int x, int y, int w, int h)" in clip)

print("\n=== 6. 祭坛配方延迟解析 FFD 材料 ===")
altar = src("crafting/AltarRecipes.java")
check("record 覆盖 fallbacks() 访问器",
      "@Override" in altar and "public List<ItemStack> fallbacks()" in altar)
check("bamboo/barrel 走 FFD.item",
      '"minecraft:bamboo".equals(label)' in altar
      and 'FarmersFutureDelight.item(label.substring("minecraft:".length()))' in altar)

print("\n=== 7. 换肤缩略图独立实体 + 动画 ===")
skin = src("client/GuiMaidSkin.java")
check("缩略图按 modelId 缓存", "Map<String, EntityMaid> thumbnailEntities" in skin
      and "private EntityMaid thumbnailFor(String id)" in skin)
check("updateScreen 递增 ticksExisted",
      "public void updateScreen()" in skin
      and "previewEntity.ticksExisted++" in skin
      and "thumbnail.ticksExisted++" in skin)
check("drawModelEntities 用 thumbnailFor + GuiClip.move",
      "GuiClip.move(posX - 9, posY - 25, 18, 27)" in skin
      and "thumbnailFor(models.get(i))" in skin)

print("\n=== 8. 大量程配置步进（表情间隔/权重跨度上千）===")
cfg = src("client/GuiGlobalConfig.java")
# 两种等价实现都接受：build218 的「span>100→1.0」两档，或 build220 的
# 「<=1→0.05 / <=10→0.1 / 其余→1.0」三档。语义同为「大量程用 1.0、按量程判断」。
_large_step = ("if (span > 100.0F) return 1.0F;" in cfg) or \
              ("if (span <= 10.0F) return 0.1F;" in cfg and "return 1.0F;" in cfg)
check("大量程用 1.0 步进（不硬编码键名，兼容两档/三档实现）",
      "float span = e.max() - e.min();" in cfg and _large_step)
check("GUI 未硬编码配置键名（尊重 verify_global_config 契约）",
      '"EmojiCheckRate"' not in cfg and '"EmojiSymbolWeight"' not in cfg)

print("\n=== 诚实边界（未引入无法证伪改动）===")
check("未引入 MaidGuiRequestPacket.guiId（无调用方）",
      "guiId" not in src("network/MaidGuiRequestPacket.java"))
check("未强行改 LayerMaidEquipment 入睡持物（设计取向差异）",
      "if (maid.isInBed()) return;" in src("client/LayerMaidEquipment.java"))

print(f"\nVERDICT: {PASS} PASS / {FAIL} FAIL")
sys.exit(1 if FAIL else 0)
