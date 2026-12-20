#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
v120 战斗 / 物品空壳 / 寻路加固 离线契约校验 —— 对齐 26.1.2 源码。

上游参照：
  entity/passive/MaidCombatManager.java  hurtServer(友军减免/投射物举盾) + doSweepHurt(横扫)
  entity/favorability/FavorabilityManager.java  getSweepRange(1/2/3/4)
  entity/passive/MaidTeleportManager.java  canTeleportTo(碰撞检查)
  item/ItemOwnerConversionTool  主人转换；item/ItemKappaCompass  岗位坐标

本脚本静态核对源码结构契约，防止后续改动把这些「做了才生效」的接线回退掉。
"""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

passed = failed = 0


def check(name, cond, detail=""):
    global passed, failed
    if cond:
        passed += 1
        print("  PASS  " + name)
    else:
        failed += 1
        print("  FAIL  " + name + ("  <- " + detail if detail else ""))


def read(rel):
    p = SRC / rel
    return p.read_text(encoding="utf-8") if p.exists() else ""


def strip_comments(s):
    s = re.sub(r"/\*[\s\S]*?\*/", "", s)
    s = re.sub(r"//[^\n]*", "", s)
    return s


def method_body(src, signature):
    m = re.search(re.escape(signature) + r"\s*\{", src)
    if not m:
        return ""
    i = m.end() - 1
    depth = 0
    out = []
    for j in range(i, len(src)):
        out.append(src[j])
        if src[j] == "{":
            depth += 1
        elif src[j] == "}":
            depth -= 1
            if depth == 0:
                break
    return "".join(out)


def main():
    maid = strip_comments(read("entity/EntityMaid.java"))
    combat = strip_comments(read("entity/ai/MaidCombatLogic.java"))
    movement = strip_comments(read("entity/ai/MaidMovement.java"))
    tiers = strip_comments(read("playbook/FavorabilityTiers26.java"))
    compass = strip_comments(read("item/ItemKappaCompass.java"))
    convtool = strip_comments(read("item/ItemOwnerConversionTool.java"))

    print("== 1) 战斗 · 友军伤害减免（上游 hurtServer）==")
    atk = method_body(maid, "public boolean attackEntityFrom(DamageSource source, float amount)")
    check("attackEntityFrom 取攻击源实体", "getImmediateSource()" in atk)
    check("主人/同队判定", "isOwner(attacker)" in atk and "isOnSameTeam(attacker)" in atk)
    check("伤害削减 clamp(/5,0,2)", re.search(r"amount\s*/\s*5\.0F", atk) is not None
          and "clamp" in atk)
    check("创造模式免伤", "isCreativeMode" in atk)

    print("== 2) 战斗 · 投射物被动举盾（上游 hurtServer）==")
    check("投射物判定 source.isProjectile", "isProjectile()" in atk)
    check("设置 passiveShieldTicks=100", re.search(r"passiveShieldTicks\s*=\s*100", atk) is not None)
    shield = method_body(maid, "public void updateShieldBlock()")
    check("updateShieldBlock 递减 passiveShieldTicks", "passiveShieldTicks--" in shield)
    check("passiveShieldTicks 纳入 shouldBlock", "passiveShieldTicks > 0" in shield)

    print("== 3) 战斗 · 近战击退 + 横扫（上游 doSweepHurt）==")
    melee = method_body(combat, "public static boolean meleeTick(EntityMaid maid, EntityLivingBase target)")
    check("meleeTick 调 applyMeleeKnockback", "applyMeleeKnockback" in melee)
    check("meleeTick 调 sweepAttack", "sweepAttack(maid, target, dealt)" in melee)
    check("击退含冲击附魔 KNOCKBACK", "KNOCKBACK" in combat)
    check("knockBack 用本 Forge 版 4 参数签名", re.search(r"\.knockBack\(maid,", combat) is not None)
    sweep = method_body(combat, "private static void sweepAttack(EntityMaid maid, EntityLivingBase mainTarget, float mainDamage)")
    check("横扫只针对 ItemSword", "ItemSword" in sweep)
    check("横扫用 sweepRangeFor（好感度档位）", "sweepRangeFor" in sweep)
    check("横扫取周围实体 AABB", "getEntitiesWithinAABB" in sweep)
    check("横扫播挥击音效", "ENTITY_PLAYER_ATTACK_SWEEP" in sweep)
    check("FavorabilityTiers26 暴露 sweepRangeFor", "double sweepRangeFor" in tiers)

    print("== 4) 物品空壳 · 主人转换工具绕过 isOwnedBy 门控 ==")
    proc = method_body(maid, "public boolean processInteract(EntityPlayer player, EnumHand hand)")
    # 转换分支必须出现在 applyHeldItem 门控之前
    i_conv = proc.find("ItemOwnerConversionTool")
    i_gate = proc.find("applyHeldItem(player, held, hand)")
    check("processInteract 有 owner-conversion 分支", i_conv >= 0)
    check("转换分支在 applyHeldItem 门控之前（可转无主/他主）",
          i_conv >= 0 and i_gate >= 0 and i_conv < i_gate,
          "conv@%d gate@%d" % (i_conv, i_gate))
    # 无主女仆(!hasOwner)应能转换：hasOwner 拒绝只在 hasOwner 为真时触发，且保留给创造模式
    check("convert 对无主女仆放行（hasOwner 才拒绝）", "hasOwner && !player.capabilities.isCreativeMode" in convtool)
    check("convert 改写 OwnerUUID", "setOwnerId" in convtool)

    print("== 5) 物品空壳 · 河童罗盘 applyTo 接线 ==")
    check("ItemKappaCompass 有 applyTo 供实体调用", "boolean applyTo(EntityMaid maid" in compass)
    check("applyTo 设岗位中心 setRestrictCenter", "setRestrictCenter" in compass)
    applyheld = method_body(maid, "private boolean applyHeldItem(EntityPlayer player, ItemStack held, EnumHand hand)")
    check("applyHeldItem 转调 compass.applyTo", "compass.applyTo" in applyheld)

    print("== 6) 寻路 · 传送加固（上游 canTeleportTo）==")
    tele = method_body(movement, "public static boolean teleportToOwner(EntityMaid maid)")
    check("传送用 canOccupy 做碰撞检查", "canOccupy" in tele)
    check("传送清攻击/复仇目标", "setAttackTarget(null)" in tele and "setRevengeTarget(null)" in tele)
    occupy = method_body(movement, "private static boolean canOccupy(EntityMaid maid, BlockPos pos)")
    check("canOccupy 用 getCollisionBoxes", "getCollisionBoxes" in occupy)
    check("canOccupy 判空 collisions", "isEmpty()" in occupy)

    print()
    print("=" * 50)
    print("RESULT: %d PASS / %d FAIL" % (passed, failed))
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
