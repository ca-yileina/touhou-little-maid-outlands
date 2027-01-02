#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r38 门禁：神龛共面闪烁 / 魂符创造栏数量 / 空手不执行攻击任务。

A. 神龛部分像素闪烁 = 同向共面面片 z-fighting：
   models/block/shrine.json 里 Bedrock 原样的若干立方体在 y=3、y=6/15、z=0/16 上
   完全共面且同向（[2,3,2] 底 vs [0,3,0] 底；[4,6,4] 内芯顶/底 vs [3,6,3] 外壳顶/底；
   两片屋顶坡与屋脊块的 z 端面）。修复给后画的一方 1~2/1000 格缩进；
   门禁按 Java 模型旋转公式重算旋转后的端面，断言不再存在同向共面重叠，
   且生成器 gen_v90_block_fix.py 同步带 _Z_NUDGE（重跑不回归）。
B. 魂符：上游 InitCreativeTabs.displayItems 只收录 SMART_SLAB_EMPTY / SMART_SLAB_INIT；
   SMART_SLAB_HAS_MAID 仍注册但不进创造栏（MaidItems.configure 跳过 setCreativeTab）。
C. 空手不执行攻击任务：对齐上游 TaskAttack.hasAssaultWeapon 前置 ——
   AttackTaskExecutor.isTaskWeapon / ensureTaskWeapon 门控 + 索敌入口
   (MaidCombatLogic.refreshAttackTarget / findAttackTarget, EntityMaid.tryRefreshAttackTarget,
   MaidCreeperDefense.canFinish, MaidBrainAi 苦力怕护主) 全部要求适用武器；
   自检新增 case 53 empty_hand_no_attack 并给近战用例配铁剑。
"""
from __future__ import annotations

import itertools
import json
import math
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "src/main/resources/assets/touhou_little_maid"
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
UP = ROOT.parent / "参考-上游26.1.2"
PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  — " + detail) if detail else ""))


def read(p):
    p = Path(p)
    return p.read_text(encoding="utf-8") if p.is_file() else ""


def main() -> int:
    print("[A] 神龛：无同向共面重叠（z-fighting / 像素闪烁）")
    model = json.loads((RES / "models/block/shrine.json").read_text("utf-8"))
    els = model["elements"]

    def faces_of(el):
        f, t = el["from"], el["to"]
        x0, y0, z0 = f
        x1, y1, z1 = t
        out = {
            "north": ((0, 0, -1), z0, (x0, y0, x1, y1)),
            "south": ((0, 0, 1), z1, (x0, y0, x1, y1)),
            "west": ((-1, 0, 0), x0, (z0, y0, z1, y1)),
            "east": ((1, 0, 0), x1, (z0, y0, z1, y1)),
            "down": ((0, -1, 0), y0, (x0, z0, x1, z1)),
            "up": ((0, 1, 0), y1, (x0, z0, x1, z1)),
        }
        rot = el.get("rotation")
        if rot and rot.get("axis") == "z":
            # 绕 z 轴旋转：位置会变，只有 z 端面（法向 ±Z、平面 z=const）仍可判定共面
            return {k: out[k] for k in ("north", "south")}
        if rot:
            return {}
        return out

    def overlap(a, b, eps=1e-6):
        ax, ay, bx, by = a
        cx, cy, dx, dy = b
        return min(bx, dx) - max(ax, cx) > eps and min(by, dy) - max(ay, cy) > eps

    conflicts = []
    for i, j in itertools.combinations(range(len(els)), 2):
        fi, fj = faces_of(els[i]), faces_of(els[j])
        for fn, (na, pa, ra) in fi.items():
            for gm, (nb, pb, rb) in fj.items():
                if na == nb and abs(pa - pb) < 1e-6 and overlap(ra, rb):
                    conflicts.append((i, j, fn, gm, pa))
    check("shrine.json 不存在同向共面重叠面片", not conflicts, str(conflicts[:4]))

    # 旋转后的屋顶斜坡端面（z=const）仍有完整 4 角点；确认没有两片坡在同一 z 平面
    roof = [(e["from"], e["to"]) for e in els if e.get("rotation")]
    check("神龛屋顶两片斜坡 + 屋脊共 3 个旋转/上部件且 z 端面已错开",
          len(roof) == 2 and len({round(e["from"][2], 3) for e in els
                                 if e["from"][2] in (0.0, 0.001, 0.002)}) == 3,
          str([r[0] for r in roof]))
    gen = read(ROOT / "tools/gen_v90_block_fix.py")
    check("gen_v90 带 _Z_NUDGE（重跑不会把共面缩进写丢）",
          "_Z_NUDGE" in gen and "0.001" in gen and "0.002" in gen)
    # 屋顶仍是山形（r37 契约不被 r38 破坏）
    bad_roof = 0
    for el in els:
        rot = el.get("rotation")
        if not (rot and rot.get("axis") == "z"):
            continue
        ox, oy = rot["origin"][0], rot["origin"][1]
        a = math.radians(rot["angle"])
        c, sn = math.cos(a), math.sin(a)
        ys = []
        for x in (el["from"][0], el["to"][0]):
            for y in (el["from"][1], el["to"][1]):
                dx, dy = x - ox, y - oy
                ys.append((abs((ox + dx * c - dy * sn) / 16.0 - 0.5),
                           (oy + dx * sn + dy * c) / 16.0))
        ys.sort()
        if not (ys[0][1] > ys[-1][1] + 0.15):
            bad_roof += 1
    check("神龛屋顶仍为山形（屋脊高于檐口，r37 未回退）", bad_roof == 0, f"bad={bad_roof}")

    print("[B] 魂符：创造栏只应有 2 种（上游只收录 EMPTY + INIT）")
    up_creative = read(UP / "com/github/tartaricacid/touhoulittlemaid/init/InitCreativeTabs.java")
    check("上游 InitCreativeTabs 只 accept SMART_SLAB_EMPTY 与 SMART_SLAB_INIT",
          "output.accept(SMART_SLAB_EMPTY.get())" in up_creative
          and "output.accept(SMART_SLAB_INIT.get())" in up_creative
          and "SMART_SLAB_HAS_MAID" not in up_creative)
    items = read(JAVA / "registry/MaidItems.java")
    cfg_start = items.find("private static Item configure(Item item, String name)")
    cfg_body = items[cfg_start:cfg_start + 6000]
    check("MaidItems.configure 对 smart_slab_has_maid 跳过 setCreativeTab",
          '"smart_slab_has_maid".equals(name)' in cfg_body
          and 0 <= cfg_body.find('"smart_slab_has_maid".equals(name)') < cfg_body.find("item.setCreativeTab("))
    check("smart_slab_has_maid 仍注册（运行时状态物品不能删）",
          '"smart_slab_has_maid"' in items and "SMART_SLAB_HAS_MAID" in items)

    print("[C] 空手不执行攻击任务（对齐上游 TaskAttack.hasAssaultWeapon 前置）")
    up_attack = read(UP / "com/github/tartaricacid/touhoulittlemaid/entity/task/TaskAttack.java")
    check("上游 TaskAttack：StartAttacking / StopAttacking 以 hasAssaultWeapon 为前置",
          "hasAssaultWeapon(e)" in up_attack and "!hasAssaultWeapon(maid)" in up_attack
          and "private boolean hasAssaultWeapon(EntityMaid maid)" in up_attack)
    up_iattack = read(UP / "com/github/tartaricacid/touhoulittlemaid/api/task/IAttackTask.java")
    check("上游 IAttackTask.findFirstValidAttackTarget 先看 isWeapon",
          "isWeapon(maid, maid.getMainHandItem())" in up_iattack)

    exe = read(JAVA / "entity/task/AttackTaskExecutor.java")
    check("AttackTaskExecutor.isTaskWeapon 静态分派（attack→isAssaultWeapon；danmaku→御币；远程→弓/弩/三叉戟/法杖）",
          "public static boolean isTaskWeapon(String taskId" in exe
          and 'case "attack":' in exe and "return MaidCombatLogic.isAssaultWeapon(stack);" in exe
          and 'case "danmaku_attack":' in exe and "ItemGohei.isGohei(stack)" in exe
          and 'case "ranged_attack":' in exe and "== Items.BOW" in exe)
    tick_pos = exe.find("public boolean tick(EntityMaid maid)")
    tick_body = exe[tick_pos:tick_pos + 1600]
    gate = tick_body.find("ensureTaskWeapon(maid)")
    check("AttackTaskExecutor.tick 开头门控：无适用武器则放弃目标并返回 false",
          gate >= 0 and tick_body.find("if (!MaidCombatLogic.ensureTaskWeapon(maid))") >= 0
          and "return false;" in tick_body[gate:gate + 220]
          and "setAttackTarget(null)" in tick_body[gate:gate + 220]
          and gate < tick_body.find("isValidTarget(maid, target)"))
    check("旧的无条件背包补武器块已并入 ensureTaskWeapon（不重复）",
          "equipFromBackpack" not in exe)

    logic = read(JAVA / "entity/ai/MaidCombatLogic.java")
    check("MaidCombatLogic.ensureTaskWeapon：主手判定 + 背包补武器 + 返回结果",
          "public static boolean ensureTaskWeapon(EntityMaid maid)" in logic
          and "maid.equipFromBackpack(" in logic
          and "public static boolean hasTaskWeapon(EntityMaid maid)" in logic)
    ref_pos = logic.find("public static void refreshAttackTarget(EntityMaid maid)")
    ref_body = logic[ref_pos:ref_pos + 1200]
    check("MaidCombatLogic.refreshAttackTarget 先过 ensureTaskWeapon 门控",
          "ensureTaskWeapon(maid)" in ref_body and "setAttackTarget(null)" in ref_body)
    fa_pos = logic.find("public static EntityLivingBase findAttackTarget(EntityMaid maid)")
    check("MaidCombatLogic.findAttackTarget 无适用武器直接返回 null",
          "if (!ensureTaskWeapon(maid)) return null;" in logic[fa_pos:fa_pos + 400])

    maid = read(JAVA / "entity/EntityMaid.java")
    tr_pos = maid.find("public boolean tryRefreshAttackTarget()")
    tr_body = maid[tr_pos:tr_pos + 1800]
    check("EntityMaid.tryRefreshAttackTarget 入口同样门控（空手不索敌）",
          "ensureTaskWeapon(this)" in tr_body and "return false;" in tr_body
          and 0 <= tr_body.find("ensureTaskWeapon(this)") < tr_body.find("findAttackTarget"))

    cdef = read(JAVA / "entity/ai/MaidCreeperDefense.java")
    cf_pos = cdef.find("public static boolean canFinish(EntityMaid maid, EntityCreeper creeper)")
    check("MaidCreeperDefense.canFinish 只要还能还手就补刀（r39 修 r38 过严；真才空手才不补刀）",
          "MaidCombatLogic.canEngage(maid)" in cdef[cf_pos:cf_pos + 700])
    brain = read(JAVA / "entity/MaidBrainAi.java")
    ot = brain.find("MaidCreeperDefense.ownerThreat(maid)")
    check("MaidBrainAi 苦力怕护主锁定只要还能还手（r39 canEngage）",
          "MaidCombatLogic.canEngage(maid)" in brain[ot:ot + 420])

    st = read(ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/runtime/MaidAiSelfTest.java")
    check("自检新增 case 53 empty_hand_no_attack（前 60 tick 空手不索敌/不掉血，背包放剑后开打）",
          '"empty_hand_no_attack"' in st and "setupEmptyHandNoAttack()" in st
          and "empty-hand 非法锁定目标" in st and "empty-hand 仍造成伤害" in st
          and "zombieNear.getHealth() < baseline" in st and "caseIndex > lastCase" in st)
    check("自检近战用例补铁剑（setupCombatPriority / setupMelee / setupAttackHomeOffset / setupCombatRegression / 27,36）",
          "giveTestSword()" in st and st.count("giveTestSword()") >= 6)
    check("自检暴露 isCompleted，AutoShot 等自检真正结束再截图/关服（固定 1900 tick 会切掉新 case 53）",
          "public static boolean isCompleted()" in st and "completed = true;" in st
          and "MaidAiSelfTest.isCompleted()" in read(
              JAVA / "client/AutoShot.java"))
    check("case 0 允许铁剑在 40 tick 内先杀死先动手的远处僵尸（sawFarFirst + farDead）",
          "sawFarFirst" in st and "farDead" in st)
    check("自检稳定性修正：竞技场最低 y=5（防区块未就绪 getHeight=0 → y=1 时挖穿世界底）",
          "Math.max(topBlockY + 2, 5)" in st)
    check("自检稳定性修正：follow_teleport 主人距离 20 格（>=18 触发传送且女仆仍在服务端 tick 范围）",
          "center.add(20, 0, 0)" in st and "center.add(30, 0, 0)" not in st.split("setupFollowTeleport")[1][:400])
    check("自检稳定性修正：case 37 落点 x+0.25 避开方块边界浮点舍入",
          "center.getX() + 0.25D" in st and "safeFlat" in st)

    print(f"\nRESULT: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
