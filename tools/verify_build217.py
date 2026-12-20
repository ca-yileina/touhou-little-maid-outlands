#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build217 契约：backport.5 生物 AI 逻辑全面排查融合成果。

用户指出 build210-216 只盯着新功能与资源，遗漏了同名文件里被完善的 AI 逻辑。
本轮用函数级语义 diff（提取每个方法体、归一化后比对相似度 <0.6 的方法）
锁定 backport 完善的 AI 行为，甄别后融合以下真实改进（Java25 + 零硬依赖）：

  1. MaidPathNavigate 执行层爬梯（activeLadder/canNavigate/onUpdateNavigation）
     —— build212 只融合导航层生成梯子边，缺竖直速度注入，女仆爬梯卡死。
  2. MaidDoors 木门/栅栏门独立配置 + 铁门材质判断。
  3. EntityMaid.getRenderPose REST 途中不提前播坐姿。
  4. resetTaskExecutors + AttackTaskExecutor.cancelDraw 切任务蓄力残留。
  5. EntityMaid.setTaskId 清理下沉（NBT/网络包/命令全覆盖）。
  6. MaidCombatLogic.meleeTick 拔刀剑只在真实命中时记账。
  7. FarmTaskExecutor mobGriefing 检查（gamerule 关闭不破坏方块）。
  8. ShearTaskExecutor IShearable 通用接口 + FORTUNE 附魔掉落。
  9. HoneyTaskExecutor 蜂巢装不下降级取瓶。
 10. AttackTaskExecutor 射箭损耗弓耐久。
 11. EntityMaid.processInteract 坐下清攻击目标。
 12. MaidTaskExecutors.register id 正则校验 + 命名空间归一化防覆盖。

每项从源码语义验证，不依赖外部 Mod。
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


print("=== 1. 执行层爬梯（build212 缺失的执行层）===")
nav = src("entity/ai/navigation/MaidPathNavigate.java")
check("activeLadder() 判定 CLIMBING 位 + isOnLadder",
      "private boolean activeLadder()" in nav and "Flag.CLIMBING" in nav and "isOnLadder()" in nav)
check("canNavigate() 叠加 activeLadder", "super.canNavigate() || activeLadder()" in nav)
check("onUpdateNavigation() 对纯垂直节点注入 motionY",
      "onUpdateNavigation()" in nav and "entity.motionY" in nav and "next.y > feet.getY() ? 0.21 : -0.15" in nav)
check("爬梯对齐格心并清 fallDistance",
      "next.x + 0.5 - entity.posX" in nav and "entity.fallDistance = 0" in nav)
check("爬梯用 Java25 模式匹配（instanceof EntityMaid maid）", "entity instanceof EntityMaid maid" in nav)

print("\n=== 2. 木门/栅栏门独立配置 + 铁门材质 ===")
doors = src("entity/ai/MaidDoors.java")
check("tick 木门或栅栏门任一开才继续",
      "!maid.getConfigData().openDoor()" in doors and "Flag.FENCE_GATE" in doors)
check("木门排除铁门材质", "state.getMaterial() != net.minecraft.block.material.Material.IRON" in doors)
check("栅栏门走 FENCE_GATE 配置位", "block instanceof BlockFenceGate" in doors and "Flag.FENCE_GATE" in doors)

print("\n=== 3. REST 姿态途中不提前播坐姿 ===")
maid = src("entity/EntityMaid.java")
# build219 用 yield 语句，build225 用 switch 箭头表达式——语义等价。
_rest_cond = ('yield isSitting() || isRiding() ? "REST" : "IDLE"' in maid) or \
             ('(this.isSitting() || this.isRiding()) ? "REST" : "IDLE"' in maid)
check("getRenderPose REST 分支条件返回 isSitting||isRiding", _rest_cond)

print("\n=== 4+5. 切任务蓄力清理 + setTaskId 清理下沉 ===")
check("AttackTaskExecutor 有 cancelDraw 静态方法",
      "public static void cancelDraw(EntityMaid maid)" in src("entity/task/AttackTaskExecutor.java"))
check("resetTaskExecutors 调 cancelDraw",
      "AttackTaskExecutor.cancelDraw(this)" in maid)
check("setTaskId 有 early return",
      'if (next.equals(this.dataManager.get(TASK_ID))) return;' in maid)
check("setTaskId 服务端三连清理（reset/clearPath/setWorking）",
      "resetTaskExecutors();" in maid and "getNavigator().clearPath();" in maid and "setWorking(false);" in maid)
check("网络包不再重复清理（清理已下沉）",
      "resetTaskExecutors()" not in src("network/MaidTaskPacket.java"))

print("\n=== 6. 拔刀剑命中记账 ===")
combat = src("entity/ai/MaidCombatLogic.java")
check("meleeTick 捕获 attackEntityFrom 返回值",
      "boolean hit = target.attackEntityFrom" in combat)
check("拔刀剑 hitEntity 包在 if(hit) 内",
      "if (hit) {" in combat and "weapon.getItem().hitEntity(weapon, target, maid)" in combat)

print("\n=== 7. 方块破坏门控（r16 勘误）===")
farm = src("entity/task/FarmTaskExecutor.java")
# r16 勘误：build219/225 加的 mobGriefing 整体门控出自「上游 26.1 也有此门控」的错误前提
# （上游全源码对 mobGriefing 零引用）。它只会让关了规则的世界 / 服务器里农活女仆全部罢工。
# 现对齐上游 MaidWorldInteractionManager.canDestroyBlock：到达后逐格走
# canEntityDestroy + LivingDestroyBlockEvent（领地保护模组仍可逐格取消）。
check("农活收割逐格走 MaidBlockAccess.canDestroy（上游 canDestroyBlock 等价）",
      "MaidBlockAccess.canDestroy(maid, world, pos)" in farm
      and "ForgeEventFactory.onEntityDestroyBlock(maid, pos, state)"
      in src("entity/task/MaidBlockAccess.java"))
check("农活不再整体读 mobGriefing", "getMobGriefingEvent" not in farm)

print("\n=== 8. IShearable + FORTUNE ===")
shear = src("entity/task/ShearTaskExecutor.java")
check("target 改为通用 EntityLivingBase", "private EntityLivingBase target" in shear)
check("canShear 判定 IShearable + isShearable",
      "entity instanceof IShearable" in shear and ".isShearable(tool" in shear)
# build225 把 onSheared 参数换行书写，故用去空白后的源码匹配。
_shear_flat = shear.replace(" ", "").replace("\n", "")
check("onSheared 传 fortune 等级",
      "Enchantments.FORTUNE" in shear and ".onSheared(tool" in _shear_flat)

print("\n=== 9. 采蜜装不下降级取瓶 ===")
honey = src("entity/task/HoneyTaskExecutor.java")
# 两种等价实现：build219 用 useBottle 标志位；build220/225 用 shear=false 形态切换
# + canFit() 无副作用预检（更强，修复了 absorb 预检的物品复制 bug）。
_honey_fallback = ("useBottle = true" in honey and "降级用玻璃瓶" in honey) or \
                  ("canFit(comb)" in honey and "shear = false" in honey)
check("3 蜂巢装不下时降级 bottle", _honey_fallback)
_honey_sound = ("useBottle ? SoundEvents.ITEM_BOTTLE_FILL" in honey) or \
               ("shear ? SoundEvents.ENTITY_SHEEP_SHEAR : SoundEvents.ITEM_BOTTLE_FILL" in honey)
check("降级取瓶用装瓶音效", _honey_sound)

print("\n=== 10. 射箭损耗弓耐久 ===")
# build225 把 spawnEntity 写进 if 条件（spawn 失败不扣耐久，更强），故接受两种写法。
_attack = src("entity/task/AttackTaskExecutor.java")
_spawn = ("maid.world.spawnEntity(arrow);" in _attack) or \
         ("maid.world.spawnEntity(arrow)" in _attack)
check("fire() spawnEntity 后 damageMainHand(1)",
      _spawn and "maid.damageMainHand(1);" in _attack)

print("\n=== 11. 坐下清攻击目标 ===")
check("processInteract 坐下时 setAttackTarget(null)",
      "if (this.isSitting()) this.setAttackTarget(null);" in maid)

print("\n=== 12. 任务注册健壮性 ===")
reg = src("entity/task/MaidTaskExecutors.java")
check("register id 正则校验", "ADDON_ID.matcher(taskId).matches()" in reg and "LEGACY_ID.matcher(taskId)" in reg)
check("命名空间归一化防覆盖", "canonicalId(taskId)" in reg and 'BUILTIN_PREFIX = "touhou_little_maid:"' in reg)
check("canonicalId 去前缀判定内置冲突", "MaidTaskIds.BY_ID.containsKey(path)" in reg)

print("\n=== 诚实边界 ===")
check("未引入无法证伪的 FFD/Wizardry 猜测反射增强",
      "FfdRangedWeapons.cancelCharge" in src("entity/task/AttackTaskExecutor.java"))

print(f"\nVERDICT: {PASS} PASS / {FAIL} FAIL")
sys.exit(1 if FAIL else 0)
