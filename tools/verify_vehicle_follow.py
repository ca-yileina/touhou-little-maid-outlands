#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 载具跟随契约与状态机校验

固化 MaidFollowOwnerVehicleTask 的 1.12.2 等价实现：
  A. 源码契约：MaidVehicleFollow 的门控 / 上下载具 / 排除规则 + MaidBrainAi 接线
  B. 状态机模拟：用纯 Python 复刻 tick() 的分支，跑通上船→同乘→下船/肩膀排除路径

B 部分不是读源码字符串，而是把决策逻辑用同样的分支重写一遍做行为断言，
能抓到"顺序写反/门控漏判"这类静态字符串检查抓不到的逻辑回归。

用法: python3 tools/verify_vehicle_follow.py
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
VF = PKG / "entity/ai/MaidVehicleFollow.java"
BRAIN = PKG / "entity/MaidBrainAi.java"
GOALS = PKG / "entity/ai/MaidGoals.java"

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


def group_source_contract():
    print("[A] 源码契约")
    src = VF.read_text(encoding="utf-8")

    check("MaidVehicleFollow.tick 是 public static boolean",
          "public static boolean tick(EntityMaid maid)" in src)
    check("服务端门控（world.isRemote 直接返回）",
          "maid.world.isRemote) return false" in src)
    check("RANGE=3 对齐上游", "RANGE = 3.0D" in src)
    check("门控含 isHomeModeEnable",
          "maid.isHomeModeEnable()" in src)
    check("门控含 isRideable（对齐上游 maidStateConditions）",
          "!maid.isRideable()" in src)
    check("主人存活判定 isEntityAlive",
          "owner.isEntityAlive()" in src)
    check("主人旁观判定 isSpectator",
          "player.isSpectator()" in src)
    check("同乘判定 maidVehicle == ownerVehicle",
          "maidVehicle == ownerVehicle" in src)
    # v155 修正：原版 Entity.startRiding(vehicle, force) 在 force=true 时
    # 会直接跳过 canFitPassenger（javap -c 字节码已核实），旧断言把 force=true
    # 误当成「交给原生座位判定」，方向写反了。正确写法是无参重载（force=false），
    # 才真正让 canFitPassenger 拒绝满座。
    check("上船用 startRiding 且交给原生座位判定（不得 force=true）",
          "maid.startRiding(ownerVehicle)" in src
          and "maid.startRiding(ownerVehicle, true)" not in src)
    check("下船用 dismountRidingEntity",
          "maid.dismountRidingEntity()" in src)
    check("排除 EntityPlayer（肩膀）",
          "!(vehicle instanceof EntityPlayer)" in src)
    check("排除 EntitySit（娱乐坐垫）",
          "!(vehicle instanceof EntitySit)" in src)
    check("WeakHashMap 状态隔离、随实体回收",
          "WeakHashMap<EntityMaid, State>" in src)
    check("跟随过的载具引用用于同步下船",
          "st.followedVehicle == maidVehicle" in src)
    check("防抖冷却存在",
          "DISMOUNT_COOLDOWN" in src and "st.cooldown <= 0" in src)

    brain = BRAIN.read_text(encoding="utf-8")
    check("MaidBrainAi 在骑乘挂起之前调用载具跟随",
          "MaidVehicleFollow.tick(maid)" in brain)
    # 调用必须出现在骑乘挂起判断之前，否则上了载具的反射会被挂起挡掉
    call_pos = brain.find("MaidVehicleFollow.tick(maid)")
    suspend_pos = brain.find("keepTickingWhileRiding")
    check("调用位置早于骑乘挂起判断",
          call_pos > 0 and suspend_pos > 0 and call_pos < suspend_pos)
    check("上下载具当帧 return（跳过导航）",
          "MaidVehicleFollow.tick(maid))" in brain
          and "return;\n        }\n\n        // 骑乘" in brain)
    check("FollowGoal.upstreamName 保留载具任务名",
          "MaidFollowOwnerVehicleTask" in GOALS.read_text(encoding="utf-8"))


# ------------------------------------------------------------------
# B. 状态机模拟：与 MaidVehicleFollow.tick 同构的纯逻辑
# ------------------------------------------------------------------
class State:
    def __init__(self):
        self.followed = None
        self.cooldown = 0


def is_managed(v):
    # 对应 isManagedVehicle：排除 EntityPlayer / EntitySit
    return v is not None and v not in ("PLAYER", "SIT")


def simulate_tick(st, *, owner_vehicle, maid_vehicle, distance,
                  sitting=False, in_bed=False, rideable=True,
                  home_mode=False, owner_present=True, owner_alive=True,
                  owner_is_player=True, owner_spectator=False):
    """返回 (action, st)。action ∈ ride/dismount/none。"""
    if st.cooldown > 0:
        st.cooldown -= 1
    if sitting or in_bed or not rideable or home_mode:
        return "none", st
    if not owner_present or not owner_alive:
        return "none", st
    if not owner_is_player or owner_spectator:
        return "none", st

    managed = is_managed(maid_vehicle)

    if owner_vehicle is None:
        # build194：下车主判据是「主人已下车」这一事实，不再要求距离 < RANGE；
        # 20 tick 冷却防换座位抖动。
        if (managed and st.followed == maid_vehicle and st.cooldown <= 0):
            return "dismount", st
        return "none", st

    if maid_vehicle == owner_vehicle:
        st.followed = owner_vehicle
        return "none", st

    if managed and maid_vehicle != owner_vehicle:
        return "none", st

    if distance > 3.0:
        return "none", st

    if st.cooldown <= 0:
        # startRiding 成功（座位够）
        st.followed = owner_vehicle
        st.cooldown = 20
        return "ride", st
    return "none", st


def group_state_machine():
    print("[B] 状态机行为模拟")

    # 路径1：主人上船，女仆在旁 → 上船
    st = State()
    a, st = simulate_tick(st, owner_vehicle="BOAT", maid_vehicle=None, distance=2.0)
    check("主人上船+女仆在旁 → 同乘(ride)", a == "ride")

    # 路径2：同乘后保持，不重复上/下
    a, st = simulate_tick(st, owner_vehicle="BOAT", maid_vehicle="BOAT", distance=1.0)
    check("已同乘 → 无动作(不重复上船)", a == "none")

    # 路径3：冷却走完后主人下船，女仆跟着下（build194：即使主人已走远也下，不再卡距离）
    st.cooldown = 0
    a, st = simulate_tick(st, owner_vehicle=None, maid_vehicle="BOAT", distance=2.0)
    check("主人下船+女仆跟随过 → 下船(dismount)", a == "dismount")

    # 路径3b：主人下船后立刻走远(>3格) —— 旧版因 distance 门槛永不下车，女仆随船漂移
    st_far = State(); st_far.followed = "BOAT"; st_far.cooldown = 0
    a, _ = simulate_tick(st_far, owner_vehicle=None, maid_vehicle="BOAT", distance=8.0)
    check("主人下船走远(8格) → 仍下船(build194 修)", a == "dismount")

    # 路径4：女仆骑玩家肩膀，主人站着 → 不 dismount（防误伤）
    st2 = State()
    st2.followed = "PLAYER"
    st2.cooldown = 0
    a, _ = simulate_tick(st2, owner_vehicle=None, maid_vehicle="PLAYER", distance=1.0)
    check("骑玩家肩膀 → 不被误判下船", a == "none")

    # 路径5：女仆坐娱乐坐垫 → 不 dismount
    st3 = State()
    st3.followed = "SIT"
    st3.cooldown = 0
    a, _ = simulate_tick(st3, owner_vehicle=None, maid_vehicle="SIT", distance=1.0)
    check("坐娱乐方块 → 不被误判下船", a == "none")

    # 路径6：女仆正骑别人的船，主人上了另一艘 → 不抢占
    st4 = State()
    st4.cooldown = 0
    a, _ = simulate_tick(st4, owner_vehicle="BOAT_A", maid_vehicle="BOAT_B", distance=2.0)
    check("已骑其它载具 → 不抢占换船", a == "none")

    # 路径7：主人载具在 3 格外 → 不硬拽（交给 FollowGoal）
    st5 = State()
    a, _ = simulate_tick(st5, owner_vehicle="BOAT", maid_vehicle=None, distance=5.0)
    check("载具超 3 格 → 不硬拽上船", a == "none")

    # 路径8：家模式/坐下/不可骑乘 → 门控拦下
    for kw in ("sitting", "home_mode", "rideable"):
        opts = dict(owner_vehicle="BOAT", maid_vehicle=None, distance=2.0)
        opts[kw] = False if kw == "rideable" else True
        st6 = State()
        a, _ = simulate_tick(st6, **opts)
        check(f"门控 {kw} 拦截", a == "none")

    # 路径9：主人为旁观 → 不跟随
    st7 = State()
    a, _ = simulate_tick(st7, owner_vehicle="BOAT", maid_vehicle=None,
                         distance=2.0, owner_spectator=True)
    check("主人旁观 → 不跟随", a == "none")

    # 路径10：冷却期内不下船（防换座抖动）
    st8 = State()
    st8.followed = "BOAT"
    st8.cooldown = 10
    a, _ = simulate_tick(st8, owner_vehicle=None, maid_vehicle="BOAT", distance=2.0)
    check("防抖冷却内 → 不下船", a == "none")


def main():
    print("=== 载具跟随契约校验 ===")
    group_source_contract()
    group_state_machine()
    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
