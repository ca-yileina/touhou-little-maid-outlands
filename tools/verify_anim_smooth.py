#!/usr/bin/env python3
"""动画平滑性门禁（build 146）。

「女仆动画僵硬」不是一个主观抱怨，它对应两条可静态验证的机制缺陷：

  A. 骨骼不复位
     SauriaLib 的 `AnimationProcessor.preAnimationSetup` 只做
     `setMolangQueries`，**不复位骨骼**（javap 实证，见
     `tools/probe_anim_reset.py`）。BEDROCK 模型的 GeckoLib 控制器全部
     返回 STOP，于是没有任何东西会清掉上一帧写进去的角度：
       - 条件性脚本（只有坐着才写裙摆、只有乞食才歪头）在条件消失后
         永久残留；
       - `MaidGeoModel.MODEL_CACHE` 是 static，同 modelId 的女仆共享
         同一批 `GeoBone`，B 会继承 A 的姿态。
     → 每帧必须先把骨骼复位到几何初始值。

  B. 状态阶跃
     坐/骑/乞食/睡觉/举物都是布尔量直接切角度（-1.134 rad 一步到位），
     20 tick/s 下就是"啪"地换姿势。
     → 布尔量升级成 0..1 权重，按 `partialTicks` 插值后驱动角度。

只读源码，不依赖 Minecraft。用法: python3 tools/verify_anim_smooth.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
ANIM = PKG / "client/BedrockAnimation.java"
MAID = PKG / "entity/EntityMaid.java"
FLOAT_JS = PKG / "client/BedrockAnimation.java"

PASS = 0
FAIL = 0


def strip_comments(src: str) -> str:
    """去掉 // 与 /* */ 注释，避免注释里的字样骗过断言。"""
    # 一次扫描，防止行注释里的 base/rotation/* 被误当成跨行注释开头。
    src = re.sub(r"//[^\n]*|/\*.*?\*/", "", src, flags=re.S)
    return src


def check(name: str, cond: bool, detail: str = "") -> None:
    global PASS, FAIL
    if cond:
        PASS += 1
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}" + (f"  [{detail}]" if detail else ""))


def block(code: str, header: str, end_markers=("\n    private static void reg",
                                             "\n    private static ")) -> str:
    """粗粒度截取一个方法/区块。"""
    i = code.find(header)
    if i < 0:
        return ""
    j = len(code)
    for m in end_markers:
        k = code.find(m, i + len(header))
        if 0 <= k < j:
            j = k
    return code[i:j]


def group_reset():
    print("[A] 每帧复位（消除残留与跨实体污染）")
    code = strip_comments(ANIM.read_text(encoding="utf-8"))

    check("apply 里调用复位", "resetToInitial(sk)" in code)
    # build210：apply 拆成「GeoModel/BedrockNativeModel 两个入口 + 一个 Skeleton 内核」，
    # 复位与脚本循环都在内核里，两条渲染链共用。
    apply_body = block(code, "private static void apply(Skeleton sk")
    i_reset = apply_body.find("resetToInitial(sk)")
    i_loop = apply_body.find("for (String key : list)")
    check("复位在脚本循环之前", 0 <= i_reset < i_loop, f"reset={i_reset} loop={i_loop}")

    head_body = block(code, "private static void resetToInitial(",
                      end_markers=("\n    private static void resetBone",))
    check("resetToInitial 遍历全量骨骼", "sk.all" in head_body and "resetBone(bone)" in head_body)
    bone_body = block(code, "private static void resetBone(")
    check("复位覆写三轴旋转", all(f"rot{a}(in[{i}])" in bone_body
                                  for i, a in enumerate("XYZ")))
    check("复位覆写三轴位移", all(f"pos{a}(in[{i}])" in bone_body
                                  for i, a in enumerate("XYZ", start=3)))
    # build210：Skeleton 在构建时已把整棵树摊平进 sk.all（含子骨骼），
    # 复位遍历它就是遍历整棵子树 —— 递归覆盖由此保证。
    check("复位覆盖子骨骼（sk.all 摊平整棵树）",
          "all.add(bone)" in code and "for (AnimBone child : bone.children()) collect(child" in code)

    # 反向：不能有"复位被条件拦住"的写法
    check("复位无条件执行", "if (reset" not in apply_body and "resetOnly" not in code)


def group_weights():
    print("[B] 状态权重（布尔 → 0..1 连续量）")
    code = strip_comments(MAID.read_text(encoding="utf-8"))

    for field in ("animSit", "animRide", "animBeg", "animSleep", "animUse"):
        cap = field[0].upper() + field[1:]
        check(f"字段 {field} 存在", f"private float {field}," in code or f"private float {field};" in code)
        check(f"字段 prev{cap} 存在", f"private float {field}, prev{cap};" in code)

    check("有 tickAnimWeights", "private void tickAnimWeights()" in code)
    check("客户端每 tick 调用", "tickAnimWeights();" in code)
    # 调用必须落在 world.isRemote 分支内
    i_remote = code.find("if (this.world.isRemote) {")
    i_call = code.find("tickAnimWeights();")
    check("调用在客户端分支内", 0 <= i_remote < i_call)

    # v146 起实现收敛到 playbook.AnimWeights（纯函数可单测），
    # 这里断言"委托 + 单一真源"，数学本身由 AnimWeightsTest 覆盖。
    approach_body = block(code, "private static float approach(")
    check("approach 委托 playbook.AnimWeights",
          "AnimWeights" in approach_body and ".approach(" in approach_body)
    weights = strip_comments(
        (PKG / "playbook/AnimWeights.java").read_text(encoding="utf-8"))
    check("真源有步长上限", "step" in weights)
    check("真源用 signum 定向", "Math.signum(delta)" in weights)
    check("真源不越过目标", "Math.abs(delta) <= step" in weights)

    # 权重必须能被渲染层按 partialTicks 取到
    for getter in ("animSitWeight", "animRideWeight", "animBegWeight",
                   "animSleepWeight", "animUseWeight"):
        check(f"getter {getter}(float partial) 存在", f"public float {getter}(" in code)
    lerp_body = block(code, "private static float lerpWeight(")
    check("getter 委托 lerp 真源",
          "AnimWeights" in lerp_body and ".lerp(" in lerp_body)
    check("真源做 prev→当前 插值",
          re.search(r"prev\s*\+\s*\(\s*cur\s*-\s*prev\s*\)\s*\*\s*t", weights) is not None)


def group_scripts():
    print("[C] 脚本按权重插值（不再一步到位）")
    code = strip_comments(ANIM.read_text(encoding="utf-8"))

    ctx = block(code, "private static final class Ctx")
    for w in ("sitWeight", "rideWeight", "begWeight", "sleepWeight", "useWeight"):
        check(f"Ctx 读取 {w}", f"this.{w} = maid." in ctx)
    check("Ctx 提供 lerp 辅助", "static float lerp(" in ctx)

    # 坐/骑：接受权重参数
    check("ridingPosture 接受权重",
          re.search(r"void ridingPosture\(float\s+\w+\)", ctx) is not None)
    check("sittingPosture 接受两个权重",
          re.search(r"void sittingPosture\(float\s+\w+,\s*float\s+\w+\)", ctx) is not None)
    # 反向：无参版本不得残留（会被当成"硬切"继续用）
    check("无参 ridingPosture 已删除",
          re.search(r"void ridingPosture\(\s*\)", ctx) is None)
    check("无参 sittingPosture 已删除",
          re.search(r"void sittingPosture\(\s*\)", ctx) is None)

    # 关键脚本
    check("beg 头歪乘权重", 'pose("head", Ctx.Z, 0.139F, c.begWeight)' in code)
    check("beg 显隐按权重过半切换", "c.begWeight > 0.5F" in code)
    check("sleep 俯角插值", "c.sleepWeight" in code and "15.0F" in code)
    check("睡姿摇头归零按权重", "1.0F - c.sleepWeight" in code or "1 - c.sleepWeight" in code)
    check("裙摆旋转乘权重", "-0.567F, c.sitLegWeight()" in code and "-0.567F, w)" in code)
    check("裙摆摇摆与坐姿互补", "(1.0F - " in code or "(1 - " in code)
    # v147：下沉不再按名字找 "root"（内置 153 个模型都没有这根骨骼，
    # offsetY("root") 恒静默失效），改为 sinkAll 遍历全部顶层骨骼。
    check("下沉走 sinkAll 且乘腿权重",
          "sinkAll(0.3F * c.sitLegWeight())" in code and "void sinkAll(float dy)" in code)
    check("反向：按名字找 root 的下沉已消失", 'offsetY("root"' not in code)

    # 反向：旧的条件硬切
    check("反向：sit/default 不再条件硬切",
          "if (c.riding) {\n                c.ridingPosture();" not in code
          and "c.sittingPosture();" not in code)
    check("反向：no_leg 不再条件硬切", "else if (c.sitting) c.sittingArmsOnly();" not in code)


def group_state():
    print("[D] 权重来源与状态一致")
    maid = strip_comments(MAID.read_text(encoding="utf-8"))
    body = block(maid, "private void tickAnimWeights()")
    check("坐 = isSitting 或 REST 姿态",
          'isSitting() || "REST".equals(getRenderPose())' in body)
    check("骑 = isRiding", "isRiding()" in body)
    check("乞食 = isBegging", "isBegging()" in body)
    check("睡 = isInBed", "isInBed()" in body)
    check("举物 = isHandActive", "isHandActive()" in body)
    living = block(maid, "public void onLivingUpdate()")
    check("驯养生物在两端每 tick 推进一次原版挥臂计时",
          living.count("updateArmSwingProgress();") == 1
          and living.index("updateArmSwingProgress();") < living.index("super.onLivingUpdate();"))
    check("主副手各自按使用状态抬起与放下",
          all(k in body for k in ("getActiveHand() == EnumHand.MAIN_HAND", "getActiveHand() == EnumHand.OFF_HAND",
                                  "prevAnimOffUse = animOffUse;", "animOffUse = approach(animOffUse, targetOffUse,")))
    scripts = strip_comments(ANIM.read_text(encoding="utf-8"))
    check("三类手臂脚本独立混合左右手姿势",
          scripts.count("c.useArms(") == 3 and "rotBlend(left, X, -80 * DEG, offUse)" in scripts
          and "rotBlend(right, X, -80 * DEG, mainUse)" in scripts)
    # 每个权重都要先把当前值存进 prev，否则插值会跳
    for f in ("animSit", "animRide", "animBeg", "animSleep", "animUse"):
        cap = f[0].upper() + f[1:]
        check(f"prev{cap} 在更新前赋值",
              f"prev{cap} = {f};" in body)


def main():
    print("=== 动画平滑性契约校验 (build 146) ===")
    group_reset()
    group_weights()
    group_scripts()
    group_state()
    print("")
    print(f"VERDICT  PASS={PASS} FAIL={FAIL}")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
