#!/usr/bin/env python3
"""骨骼复位与姿态过渡的字节码实证（build 146）。

「动画僵硬」这次不是调参，是两条机制缺陷。两条都必须用字节码钉死，
否则很容易被后续重构悄悄改回去：

  A. SauriaLib **不复位骨骼**
     `AnimatedGeoModel#setLivingAnimations` 每帧依次调用
     `preAnimationSetup` → `tickAnimation`。前者名字听起来像"复位"，
     实际只做 `setMolangQueries`（molang 变量准备），一根骨骼都不碰。
     BEDROCK 模型的控制器全返回 STOP，于是没有任何东西会清掉上一帧
     写进 `GeoBone` 的角度。
     → 本项目必须自己在 `BedrockAnimation.apply` 开头复位。

  B. 同一 tick 只 tick 一次
     `AnimationProcessor#tickAnimation` 用 `animatedEntities` 去重：
     同一 tickValue 下同一实体只处理一次。所以"多渲染一遍就会复位"
     也不成立。

用法: python3 tools/probe_anim_reset.py（需要 libs/SauriaLib + 已构建 jar）
"""
from __future__ import annotations

import os
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SAURIA = ROOT / "libs" / "SauriaLib-3.2.0-outlands-test.jar"
DEV_JAR = ROOT / "build" / "libs" / "touhou_little_maid-2.0.0-outlands-dev.jar"

PKG = "com.github.tartaricacid.touhoulittlemaid"
ANIM = f"{PKG}.client.BedrockAnimation"
MAID = f"{PKG}.entity.EntityMaid"

PASS = 0
FAIL = 0


def java_home() -> Path:
    home = os.environ.get("JAVA_HOME")
    if home and (Path(home) / "bin" / "javap").is_file():
        return Path(home)
    for cand in ("/opt/env/jdk-25.0.5+8", "/opt/env/jdk-21", "/opt/env/jdk-17"):
        if (Path(cand) / "bin" / "javap").is_file():
            return Path(cand)
    raise SystemExit("找不到 javap，请设置 JAVA_HOME")


JAVAP = java_home() / "bin" / "javap"


def check(name: str, cond: bool, detail: str = "") -> None:
    global PASS, FAIL
    if cond:
        PASS += 1
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}" + (f"  [{detail}]" if detail else ""))


def javap(jar: Path, cls: str) -> str:
    proc = subprocess.run([str(JAVAP), "-p", "-c", "-classpath", str(jar), cls],
                          capture_output=True, text=True)
    return proc.stdout


def method_body(text: str, signature: str) -> str:
    idx = text.find(signature)
    if idx < 0:
        return ""
    rest = text[idx + len(signature):]
    m = re.search(r"\n  (?:public|protected|private|static|final|abstract)\b", rest)
    end = idx + len(signature) + (m.start() if m else len(rest))
    return text[idx:end]


def main() -> int:
    print("=== 骨骼复位 / 姿态过渡 字节码实证 (build 146) ===")
    if not SAURIA.is_file():
        print(f"  SKIP  缺少 {SAURIA}")
        return 2

    print("[A] SauriaLib：preAnimationSetup 不复位骨骼")
    proc = javap(SAURIA, "software.bernie.geckolib3.core.processor.AnimationProcessor")
    pre = method_body(proc, "public void preAnimationSetup(")
    check("preAnimationSetup 存在", bool(pre))
    check("它只做 setMolangQueries", "setMolangQueries" in pre)
    check("它不写旋转", "setRotation" not in pre)
    check("它不写位移", "setPosition" not in pre)

    print("[B] SauriaLib：tickAnimation 同 tick 去重")
    tick = method_body(proc, "public void tickAnimation(")
    check("tickAnimation 存在", bool(tick))
    check("按 lastTickValue 判新 tick", "lastTickValue" in tick)
    check("按 animatedEntities 去重", "animatedEntities" in tick)
    check("重复调用直接 return", re.search(r"invokeinterface.*Set\.contains.*\n.*ifeq", tick) is not None
          or "Set.contains" in tick)

    print("[C] SauriaLib：setLivingAnimations 的调用顺序")
    model = javap(SAURIA, "software.bernie.geckolib3.model.AnimatedGeoModel")
    living = method_body(model, "public void setLivingAnimations(")
    i_pre = living.find("preAnimationSetup")
    i_tick = living.find("tickAnimation")
    check("调 preAnimationSetup", i_pre > 0)
    check("调 tickAnimation", i_tick > 0)
    check("先 preAnimationSetup 再 tickAnimation", 0 < i_pre < i_tick)
    # SauriaLib 是 remap 产物，源码名已是 searge：func_184121_ak = getRenderPartialTicks
    check("seekTime 含渲染 partialTicks",
          "func_184121_ak" in living or "getRenderPartialTicks" in living)

    print("[D] 本项目：apply 里先复位再跑脚本")
    if not DEV_JAR.is_file():
        print("  SKIP  未构建 dev jar（先跑 gradle remapJar）")
    else:
        anim = javap(DEV_JAR, ANIM)
        check("提供 resetToInitial", "private static void resetToInitial(" in anim)
        check("提供 resetBone", "private static void resetBone(" in anim)
        # Ctx 是内部类，方法不在外层类上
        ctx = javap(DEV_JAR, ANIM + "$Ctx")
        check("Ctx 提供 rotBlend", "void rotBlend(" in ctx)
        check("Ctx 提供 lerp", "static float lerp(float" in ctx)
        check("Ctx 提供 sitLegWeight", "float sitLegWeight()" in ctx)

        apply = method_body(anim, "public static void apply(")
        i_reset = apply.find("resetToInitial")
        i_reg = apply.find("BedrockAnimation$Script.run") if "BedrockAnimation$Script.run" in apply else apply.find("REGISTRY")
        check("apply 调 resetToInitial", i_reset > 0)
        check("复位在取脚本之前", 0 <= i_reset < i_reg, f"reset={i_reset} reg={i_reg}")

        maid = javap(DEV_JAR, MAID)
        for g in ("animSitWeight", "animRideWeight", "animBegWeight",
                  "animSleepWeight", "animUseWeight"):
            check(f"EntityMaid 提供 {g}", f"public float {g}(float)" in maid)
        check("EntityMaid 提供 tickAnimWeights", "private void tickAnimWeights()" in maid)

    print("")
    print(f"VERDICT  PASS={PASS} FAIL={FAIL}")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
