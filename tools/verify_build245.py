#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""TLM build245 —— 以上游 26.1.2 为主事实源对照的行为级契约。

本轮修复 5 个「上游正确、我们错误/缺失」的实机缺陷，其中多个是从大佬版
抄来或改反的（用户明确警惕大佬版的错误）：

1. 死亡扣好感跨级掉级（P1）
   上游 Type.DEATH 走 FavorabilityManager.reduce()：下限=当前等级起点，不掉级。
   旧代码 Math.max(0, fav-2) 从大佬版抄来，192→190 跨级掉血/攻击/横扫档。
   修复：reduceFavorabilityOnDeath() 用 tier 下限 clamp + 冷却。

2. 剪毛顺序反了（P1）
   上游 MaidShearTask:57-69 先 onSheared 后 hurtAndBreak；旧代码先 damage
   再 onSheared，剪刀只剩 1 耐久时 fortune=0、第三方 IShearable 不掉物。
   修复：damageMainHand 移到掉落循环之后。

3. 从者之铃召回未关家模式/未下马（P1）
   上游 ItemServantBell:134-146 传送前 setHomeModeEnable(false) + stopRiding。
   旧代码 teleportNear 直接 setPosition，家模式女仆走回岗位、骑乘者位置被覆盖。
   修复：teleportNear 开头补两步。

4. 骑乘朝向只对玩家（中）
   上游 rideTick:222-231 对所有坐骑同步朝向；旧代码 instanceof EntityPlayer 门控，
   女仆骑船/矿车/椅子时朝向脱节。修复：对所有坐骑同步，仅玩家保留潜行下马。

5. 家园过滤缺失（中）
   上游 MaidMilkTask/MaidFeedAnimalTask/农场任务都有 isWithinHome；本项目
   Shear 有、Milk/FeedAnimal/Farm 无。修复：三处候选筛选补 withinHome。

用法：
    python3 tools/verify_build245.py
    python3 tools/verify_build245.py --src /workspace/tlm2/build216   # 旧代码应 FAIL
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(sys.argv[sys.argv.index("--src") + 1]) if "--src" in sys.argv else Path(__file__).resolve().parent.parent
BASE = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
MAID = BASE / "entity/EntityMaid.java"
SHEAR = BASE / "entity/task/ShearTaskExecutor.java"
BELL = BASE / "item/ItemServantBell.java"
MILK = BASE / "entity/task/MilkTaskExecutor.java"
FEED = BASE / "entity/task/FeedAnimalTaskExecutor.java"
FARM = BASE / "entity/task/FarmTaskExecutor.java"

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


def read(p: Path) -> str:
    try:
        return p.read_text(encoding="utf-8")
    except Exception:
        return ""


def compact(s: str) -> str:
    return "".join(s.split())


def main():
    maid = read(MAID)
    shear = read(SHEAR)
    bell = read(BELL)
    milk = read(MILK)
    feed = read(FEED)
    farm = read(FARM)

    print("1. 死亡扣好感不掉级（上游 reduce 语义）")
    check("onDeath 不再用 Math.max(0, fav-2)",
          "Math.max(0, getFavorability() - 2)" not in maid)
    check("onDeath 调 reduceFavorabilityOnDeath",
          "reduceFavorabilityOnDeath();" in maid)
    check("新增 reduceFavorabilityOnDeath 方法",
          "void reduceFavorabilityOnDeath()" in maid)
    check("方法用 tier 下限 clamp（tierFor().points）",
          "tierFor" in maid and ".points()" in maid)
    check("方法读取 Death type 与冷却",
          '"Death"' in maid and "cooldownMs" in maid)

    print("2. 剪毛顺序：先 onSheared 后 damage")
    cs = compact(shear)
    ish = cs.find(".onSheared(")
    dmg = cs.find("maid.damageMainHand(1)")
    check("onSheared 在 damageMainHand 之前",
          ish >= 0 and dmg >= 0 and ish < dmg,
          f"onSheared@{ish} damage@{dmg}")
    check("仍传 fortune 等级", "Enchantments.FORTUNE" in shear and ".onSheared(tool" in cs)

    print("3. 召回关家模式/下马")
    check("teleportNear 关家模式", "setHomeModeEnable(false)" in bell)
    check("teleportNear 下马", "dismountRidingEntity()" in bell)
    cbell = compact(bell)
    tp = cbell.find("privatestaticvoidteleportNear")
    home = cbell.find("setHomeModeEnable(false)", tp)
    pos = cbell.find("setPositionAndUpdate", tp)
    check("关家模式在 setPosition 之前",
          tp >= 0 and home >= 0 and pos >= 0 and home < pos,
          f"home@{home} pos@{pos}")

    print("4. 骑乘朝向对所有坐骑")
    check("updateRidden 不再 instanceof EntityPlayer 门控",
          "!(vehicle instanceof EntityPlayer player)) return" not in maid)
    check("朝向用 vehicle.rotationYaw",
          "this.rotationYaw = vehicle.rotationYaw" in maid)
    check("玩家潜行下马保留",
          "instanceof EntityPlayer player && player.isSneaking()" in maid)

    print("5. 家园过滤（Milk/FeedAnimal/Farm）")
    for name, src in (("Milk", milk), ("FeedAnimal", feed), ("Farm", farm)):
        check(f"{name} 候选筛选补 withinHome",
              "MaidPerception.withinHome" in src or "entity.ai.MaidPerception.withinHome" in src
              or ("Farm" == name and "MaidMovement.isWorkSearchTargetAllowed(maid, pos)" in src))

    print(f"\n汇总：PASS={PASS}  FAIL={FAIL}")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
