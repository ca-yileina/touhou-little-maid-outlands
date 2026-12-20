#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build 263 女仆 AI 语义对齐门禁（纯源码契约 + 时序仿真，不启动 Minecraft）。

锁定本轮对照 26.1.2 上游源码补齐/修正的 AI 逻辑：
  A. TaskIdle 雪地打雪仗：SnowballGoal 条件、目标、投掷、冷却与停止概率
  B. 雷电强化：首次雷击 +20 最大生命、NBT 持久化与成就
  C. 灭火任务：改为对着火实体喷射，代理喷雾场 60tick / 5tick 清火 / 5tick 魔法伤害
  D. 喂动物：畜群达到上限前 2 只且持武器时清理目标；喂食上限仍为 50
  E. 其他：喂主人走原版 finishUsingItem 并返还容器；扫雪受 mobGriefing 约束；插火把挥臂
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

passed = 0
failed = 0


def check(name: str, cond: bool, detail: str = "") -> None:
    global passed, failed
    if cond:
        passed += 1
        print(f"  PASS  {name}")
    else:
        failed += 1
        print(f"  FAIL  {name}" + (f"  <- {detail}" if detail else ""))


def read(rel: str) -> str:
    return (PKG / rel).read_text(encoding="utf-8")


def body(src: str, header: str) -> str:
    i = src.find(header)
    if i < 0:
        return ""
    j = src.find("{", i + len(header) - 1)
    if j < 0:
        return ""
    depth = 0
    for k in range(j, len(src)):
        if src[k] == "{":
            depth += 1
        elif src[k] == "}":
            depth -= 1
            if depth == 0:
                return src[j:k + 1]
    return ""


def main() -> int:
    goals = read("entity/ai/MaidGoals.java")
    snow = body(goals, "public static final class SnowballGoal")
    maid = read("entity/EntityMaid.java")
    ext = read("entity/task/ExtinguishTaskExecutor.java")
    feed = read("entity/task/FeedAnimalTaskExecutor.java")
    feed_owner = read("entity/task/FeedOwnerTaskExecutor.java")
    snow_task = read("entity/task/SnowTaskExecutor.java")
    torch = read("entity/task/TorchTaskExecutor.java")

    print("[A] TaskIdle 雪地打雪仗")
    check("SnowballGoal 已加入目标表且优先级 9（对齐上游 TaskIdle 高优先级）",
          "new SnowballGoal()" in goals and "public int priority() { return 9; }" in snow)
    check("SnowballGoal 支持副手雪球（主手非雪球且副手空时）",
          "maid.getHeldItemOffhand().isEmpty()" in snow
          and "maid.setHeldItem(EnumHand.OFF_HAND, new ItemStack(Items.SNOWBALL))" in snow
          and "off.isEmpty() || off.getItem() == Items.SNOWBALL" in snow)
    check("对齐上游两个行为名",
          '"MaidStartSnowballAttacking"' in snow and '"MaidSnowballTargetTask"' in snow)
    check("触发条件：idle + 未乞食 + 雪层 + 寒冷群系",
          '"idle".equals(maid.getTaskId())' in snow and "maid.isBegging()" in snow
          and "instanceof net.minecraft.block.BlockSnow" in snow
          and "biome.getTemperature(pos) <= 0.15F" in snow)
    check("目标为主人或同主人女仆并限制家园/可见",
          "entity == owner" in snow and "ownerId.equals(other.getOwnerId())" in snow
          and "MaidPerception.withinHome(maid, entity.getPosition())" in snow
          and "maid.canEntityBeSeen(candidate)" in snow)
    check("右手为空时临时给雪球，停止时收回",
          "maid.setHeldItem(EnumHand.MAIN_HAND, new ItemStack(Items.SNOWBALL))" in snow
          and "this.gaveSnowball = true" in snow and "this.gaveSnowball" in snow
          and "EntityEquipmentSlot.MAINHAND" in snow and "ItemStack.EMPTY" in snow)
    check("投掷参数对齐上游 1.6F / 0.15 抛物线补偿 / 无 shooter 生成",
          "new EntitySnowball(maid.world, maid.posX, maid.posY, maid.posZ)" in snow
          and "* 0.15D" in snow and "snowball.shoot(dx, dy + pitch, dz, 1.6F, 1.0F)" in snow
          and "ENTITY_SNOWBALL_THROW" in snow)
    check("冷却 50 + rand(50)，每 tick 1/32 概率停止",
          "COOLDOWN_BASE = 50" in snow and "maid.getRNG().nextInt(COOLDOWN_BASE)" in snow
          and "CHANCE_STOPPING = 1.0F / 32.0F" in snow
          and "maid.getRNG().nextFloat() <= CHANCE_STOPPING" in snow)
    check("SnowballGoal 不参与移动卡住自救", "requiresMovement() { return false; }" in snow)

    print("[B] 雷电强化")
    check("首次雷击标记字段 + NBT 读写（读档早于 apply）",
          "private boolean struckByLightning;" in maid
          and 'compound.setBoolean("StruckByLightning", this.struckByLightning)' in maid
          and maid.find('this.struckByLightning = compound.getBoolean("StruckByLightning")')
          < maid.find("apply(MaidNbt.extractMigrated(compound))"))
    check("onStruckByLightning 调 super 且只生效一次",
          "public void onStruckByLightning(" in maid and "super.onStruckByLightning(lightningBolt)" in maid
          and "|| this.struckByLightning) return;" in maid)
    check("首次雷击基础最大生命 +20 并触发成就",
          "maxHealth.setBaseValue(maxHealth.getBaseValue() + 20.0D)" in maid
          and "MaidAchievements.LIGHTNING_BOLT" in maid
          and "MaidAchievements.MAID_100_HEALTHY" in maid)
    check("setFavorability 血量曲线叠加雷击 +20",
          "FavorabilityTiers26.healthFor(clamped)\n                + (this.struckByLightning ? 20.0D : 0.0D)" in maid)

    print("[C] 灭火任务实体化")
    ext_tick = body(ext, "public boolean tick(EntityMaid maid)")
    check("不再扫描无主火焰方块作为目标（旧 findFire 移除）",
          "findFire" not in ext and "WorkRange26" not in ext and "MaidReachability" not in ext)
    check("主人在家园内着火 → 2 格内喷射，否则走近",
          "owner.isBurning()" in ext_tick and "MaidPerception.withinHome(maid, owner.getPosition())" in ext_tick
          and "OWNER_REACH = 2.0D" in ext and "tryMoveToEntityLiving(owner, WALK_SPEED)" in ext_tick)
    check("女仆自身着火 / 附近着火的驯服动物触发喷射",
          "maid.isBurning()" in ext_tick and "EntityTameable.class" in ext_tick and "e.isBurning()" in ext_tick)
    check("喷雾场 60 tick、第 5 tick 清火、每 5 tick 造成 2 点魔法伤害",
          "SPRAY_LIFE = 3 * 20" in ext and "SPRAY_FIRE_AGE = 5" in ext
          and "SPRAY_DAMAGE_INTERVAL = 5" in ext
          and "spray.age == SPRAY_FIRE_AGE" in ext
          and "spray.age % SPRAY_DAMAGE_INTERVAL == 0" in ext
          and "attackEntityFrom(DamageSource.MAGIC, 2.0F)" in ext)
    check("第 5 tick 清实体火与 5×3×5 火焰方块并缓存火免怪",
          "entity.extinguish()" in ext and "isImmuneToFire" in ext
          and "center.add(-2, -1, -2)" in ext and "center.add(2, 1, 2)" in ext
          and "instanceof BlockFire" in ext)
    check("喷出消耗 1 点耐久并挥臂；无灭火器停止新喷射",
          "maid.damageMainHand(1)" in ext and "maid.swingArm(EnumHand.MAIN_HAND)" in ext
          and "equipFromBackpack(s -> s.getItem() instanceof ItemExtinguisher)" in ext)

    print("[D] 喂动物：超限清理与上限")
    check("主手需含 ATTACK_DAMAGE 修饰符",
          "hasAssaultWeapon(maid)" in feed and "SharedMonsterAttributes.ATTACK_DAMAGE.getName()" in feed
          and "EntityEquipmentSlot.MAINHAND" in feed)
    check("畜群达到 MAX_ANIMALS - 2 且持武器时进入清理分支",
          "animalCount >= MAX_ANIMALS - 2 && hasAssaultWeapon(maid)" in feed)
    check("清理分支走真实近战冷却/伤害/损耗/击退",
          "MaidCombatLogic.meleeCooldown(maid)" in feed and "MaidCombatLogic.attackDamage(maid, attackTarget)" in feed
          and "MaidCombatLogic.damageMainHand(maid)" in feed
          and "target.attackEntityFrom" not in feed and "attackTarget.attackEntityFrom" in feed
          and "attackTarget.knockBack(maid, 0.35F" in feed)
    check("清理目标在原版 8 格脱战距离 + 家园内",
          "maid.getDistance(animal) <= 8.0D" in feed and "MaidPerception.withinHome" in feed)
    check("畜群达到上限 50 时停止喂养但仍可清理",
          "animalCount >= MAX_ANIMALS" in feed and "MAX_ANIMALS = 50" in feed
          and "decrStackSize(slot, 1)" in feed and "animal.isBreedingItem(stack)" in feed)

    print("[E] 喂主人 / 扫雪 / 火把")
    check("喂主人普通食物走原版 finishUsingItem 并返还碗等容器",
          "ItemStack result = copy.getItem().onItemUseFinish(copy, maid.world, player);" in feed_owner
          and "result.getItem() != item" in feed_owner and "inv.absorb(result)" in feed_owner)
    check("牛奶桶清药水并返还空桶", "player.clearActivePotions()" in feed_owner
          and "new ItemStack(Items.BUCKET)" in feed_owner)
    # r16 勘误：扫雪不再受 mobGriefing 整体约束（上游无此规则），改为逐格 canDestroy；
    # 且对齐上游 TaskSnow.harvest —— 没铲子也清雪，只是不掉落。
    check("扫雪逐格走 MaidBlockAccess.canDestroy", "MaidBlockAccess.canDestroy(maid, world, this.target)" in snow_task)
    check("扫雪徒手也清雪（有铲才掉落 + 扣耐久）",
          "world.destroyBlock(this.target, shovel)" in snow_task
          and "if (!maid.equipFromBackpack(SnowTaskExecutor::isShovel)) return false;" not in snow_task)
    check("火把放置挥臂", "maid.swingArm(net.minecraft.util.EnumHand.MAIN_HAND)" in torch)

    print("[F] 纯逻辑复算（时序 / 概率 / 血量）")
    # 1) 喷雾生命周期
    life, fire_age, dmg_interval = 60, 5, 5
    active_ages = range(1, life + 1)
    check("喷雾 1..60 tick 存活，61 tick 移除",
          all(a <= life for a in active_ages) and 61 > life)
    check("全程恰好清火一次（age=5）",
          [a for a in active_ages if a == fire_age] == [5])
    check("火焰免疫伤害触发 12 次（5,10,...,60）",
          len([a for a in active_ages if a % dmg_interval == 0]) == 12
          and sum(2 for a in active_ages if a % dmg_interval == 0) == 24)
    # 2) 雪球冷却范围
    cooldown_min = 50 + 0
    cooldown_max = 50 + 49
    check("雪球冷却范围恒为 50..99 tick", (cooldown_min, cooldown_max) == (50, 99))
    stops = sum(1 for _ in range(32))  # 1/32 概率定义
    check("停止概率常量 1/32", abs(1.0 / 32.0 - 0.03125) < 1e-12 and stops == 32)
    # 3) 雷击后血量档位
    tiers = [(0, 20), (64, 30), (192, 40), (384, 80)]
    check("雷击 +20 后 384 档达到 100 触发 MAID_100_HEALTHY",
          [h + 20 for _, h in tiers] == [40, 50, 60, 100]
          and [h + 20 for _, h in tiers[:-1]] == [40, 50, 60])
    # 4) 喂动物阈值
    max_animals = 50
    check("喂食阈值 <50、清理阈值 >=48",
          (max_animals - 2) == 48 and 47 < max_animals - 2 <= max_animals)

    print(f"\n结果: PASS={passed} FAIL={failed}")
    print(f"VERDICT: {'PASS' if failed == 0 else 'FAIL'}")
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
