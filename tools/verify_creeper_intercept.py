#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r32 护主拦截门禁（源码锚定，非 Python 自证）。

背景：上游 26.1 只有「苦力怕躲女仆」，没有「女仆替主人挡引爆苦力怕」。
本工程按用户要求接受偏离上游：战斗女仆在死磕之外，把已点燃、逼近主人的苦力怕
朝「远离主人」方向击退，把爆炸点挪出主人脚下。默认开，TLM_CREEPER_INTERCEPT=0 关。

本门禁只断言 Java 源码里的真实接线/常量/契约，不重抄逻辑。行为等价仍需真机确认。
"""
import os, re, sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "src", "main", "java", "com", "github", "tartaricacid", "touhoulittlemaid")

PASS = 0
FAIL = 0


def read(*rel):
    with open(os.path.join(SRC, *rel), encoding="utf-8") as f:
        return f.read()


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}  {detail}")


def main():
    fuse = read("entity", "ai", "MaidCreeperFuse.java")
    sense = read("ai", "BlastSense.java")
    brain = read("entity", "MaidBrainAi.java")

    print("[1] 决策层 BlastSense（护主判据与自保共用）")
    check("interceptForOwner 存在且委托 mustDodge（共用 dangerRadius，防逻辑漂移）",
          "interceptForOwner" in sense and "mustDodge(ownerDistSq, swelling, powered)" in sense)
    check("pushClearsOwner 要求 newDistSq>current 且 isClear（更近不算达标）",
          "pushClearsOwner" in sense and "isClear(newDistSq, powered)" in sense
          and "newDistSq > currentDistSq" in sense)
    m = re.search(r"SHOVE_IMPULSE\s*=\s*([0-9.]+)D", fuse)
    check("SHOVE_IMPULSE 常量存在且 > 自保 DODGE_IMPULSE（一 tick 可见地把苦力怕推离）",
          m is not None and float(m.group(1)) > 0.3, m.group(1) if m else "未找到")

    print("[2] 动作层 MaidCreeperFuse（以主人为中心，非女仆自己）")
    check("ownerThreat 存在", "public static EntityCreeper ownerThreat(EntityMaid maid)" in fuse)
    check("ownerThreat 以 owner.getEntityBoundingBox 扫描（不是女仆自己）",
          "owner.getEntityBoundingBox().grow(reach)" in fuse)
    check("ownerThreat 取 getOwner() 并判空/判死",
          "maid.getOwner()" in fuse and "owner == null || !owner.isEntityAlive()" in fuse)
    check("ownerThreat 复用 mostUrgent + armed（只挑已点燃最紧迫的）",
          "BlastSense.mostUrgent" in fuse and "swelling[i] = armed(creeper)" in fuse)
    check("shoveAwayFrom 要求 armed（没点燃推了无意义）",
          "public static boolean shoveAwayFrom" in fuse and "!armed(creeper)) return false" in fuse)
    check("shoveAwayFrom 推离方向 = creeper - protectee（远离主人）",
          re.search(r"new Vec3d\(creeper\.posX - protectee\.posX", fuse) is not None)
    check("shoveAwayFrom 施加到 creeper.motion（推苦力怕，不是推女仆）",
          "creeper.motionX += away.x" in fuse and "creeper.motionZ += away.z" in fuse)
    check("重叠时退化到 maid→creeper 方向（零向量推不动的兜底）",
          "creeper.posX - maid.posX" in fuse)

    print("[3] 开关（默认开，可关）")
    check("INTERCEPT_ENABLED 默认开（=0 关）",
          re.search(r'INTERCEPT_ENABLED\s*=\s*!\s*"0"\.equals\(System\.getenv\("TLM_CREEPER_INTERCEPT"\)\)', fuse) is not None)
    check("ownerThreat 与 shoveAwayFrom 都受 INTERCEPT_ENABLED 门控",
          len(re.findall(r"if \(!INTERCEPT_ENABLED", fuse)) >= 2,
          "出现 %d 处守卫" % len(re.findall(r"if \(!INTERCEPT_ENABLED", fuse)))

    print("[4] 接线 MaidBrainAi（只在战斗分支，非战斗不新增风险）")
    # 取战斗分支体
    combat_idx = brain.find("isCombatTask(maid)")
    check("接线点位于 isCombatTask 战斗分支内", combat_idx != -1)
    seg = brain[combat_idx:combat_idx + 900] if combat_idx != -1 else ""
    check("战斗分支调用 ownerThreat + shoveAwayFrom",
          "MaidCreeperFuse.ownerThreat(maid)" in seg and "MaidCreeperFuse.shoveAwayFrom" in seg)
    check("shove 前二次判 owner!=null",
          "if (owner != null)" in seg)
    check("非战斗女仆未新增拦截调用（保持仅自保撤离）",
          brain.count("ownerThreat") == 1, "ownerThreat 出现 %d 次，应 1 次" % brain.count("ownerThreat"))

    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
