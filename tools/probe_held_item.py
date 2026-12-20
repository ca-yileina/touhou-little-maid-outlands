#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""手持物与坐姿下沉：把「渲染层到底基于什么坐标」钉死在字节码与模型数据上。

跑法（需要 dev jar 与 MC 的 searge jar）：
    export JAVA_HOME=/opt/env/jdk-25.0.5+8
    python3 tools/probe_held_item.py

分组：
  A. SauriaLib：GeoBone.parent 是否被赋值（决定能不能沿 parent 走链）
  B. 模型资源：内置模型里到底有没有名为 root / Root 的骨骼
  C. 本地源码：下沉与挂点分别依赖什么
  D. 上游：LayerMaidHeldItem 的变换顺序与 root 处理
  E. 产物字节码：Ctx 是否有 roots 字段、挂点是否只走单节

这里的每一条断言都对应一个「玩家能看见」的后果，不是纯代码洁癖：
  · 没有 root 骨骼 → offsetY("root") 静默失效 → 坐着/骑着的女仆整体悬空
  · parent 恒 null → 深层 locator 的相对 pivot 被当成绝对值 → 手持物飞出去
"""
import os
import re
import subprocess
import sys
import zipfile
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
DEV_JAR = ROOT / "build/libs/touhou_little_maid-2.0.0-outlands.jar"
SAURIA = ROOT / "libs/SauriaLib-3.2.0-outlands-test.jar"
UPSTREAM = ROOT.parent / "upstream-26.1.2-reference/src/main/java/com/github/tartaricacid/touhoulittlemaid"

PASS = 0
FAIL = 0
SKIP = 0


def check(name, ok, detail=""):
    global PASS, FAIL
    if ok:
        PASS += 1
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}")
        if detail:
            for line in str(detail).splitlines()[:6]:
                print(f"          {line}")


def skip(name, why):
    """缺前置产物时记 SKIP 而不是 FAIL：交付包里没有 build/ 是正常的，
    但要让跑的人一眼看到「这一组没验」，而不是误以为坏了。"""
    global SKIP
    SKIP += 1
    print(f"  SKIP  {name}  ({why})")


def javap(jar, cls, extra=("-p", "-c")):
    if not Path(jar).exists():
        return ""
    try:
        out = subprocess.run(
            ["javap", *extra, "-classpath", str(jar), cls],
            capture_output=True, text=True, timeout=120)
        return out.stdout
    except Exception:
        return ""


def strip_comments(s):
    s = re.sub(r"/\*.*?\*/", "", s, flags=re.S)
    s = re.sub(r"//[^\n]*", "", s)
    return s


def read(p):
    try:
        return p.read_text(encoding="utf-8")
    except Exception:
        return ""


# ----------------------------------------------------------------------------
# A. SauriaLib 的 GeoBone.parent
# ----------------------------------------------------------------------------
def group_sauria():
    print("\n[A] SauriaLib：GeoBone.parent 是否可用")
    if not SAURIA.exists():
        check("SauriaLib 存在", False, str(SAURIA))
        return

    bone = javap(SAURIA, "software.bernie.geckolib3.geo.render.built.GeoBone")
    check("GeoBone 有 parent 字段", "public software.bernie.geckolib3.geo.render.built.GeoBone parent;" in bone,
          bone[:300])
    # parent 是 public 字段，构造器里若不给值就是 null。要确认的是「有没有人写它」。
    # 做法：遍历 jar 内全部 class，找 putfield GeoBone.parent。
    writers = []
    with zipfile.ZipFile(SAURIA) as z:
        names = [n for n in z.namelist() if n.endswith(".class")]
    for n in names:
        cls = n[:-6].replace("/", ".")
        text = javap(SAURIA, cls, extra=("-p", "-c"))
        if not text:
            continue
        for line in text.splitlines():
            if "Field" in line and "GeoBone.parent" in line and "putfield" in line:
                writers.append(cls)
                break
    # GeoBuilder 会赋值 —— 这是「沿 parent 走链是有效的」的前提。
    # 反过来若没人赋值，parent 恒 null，链会退化成单节，深层 locator
    # （GECKO 的 RightHandLocator 挂在 LeftHand 之下）就会用相对坐标当绝对值。
    check("GeoBuilder 给 GeoBone.parent 赋值（父链可用）",
          any("GeoBuilder" in w for w in writers),
          "没有任何类写 parent，链会退化成单节")

    # 渲染递归：push/pop 必须包住子骨骼递归，否则父变换不会传给子
    igr = javap(SAURIA, "software.bernie.geckolib3.renderers.geo.IGeoRenderer")
    body = igr[igr.find("renderRecursively(net.minecraft.client.renderer.BufferBuilder, "
                        "software.bernie.geckolib3.geo.render.built.GeoBone, float, float, float, float, boolean);"):]
    check("renderRecursively 用全局 MATRIX_STACK", "Field MATRIX_STACK" in body)
    check("renderRecursively 先 push 后 pop", "MatrixStack.push" in body and "MatrixStack.pop" in body)
    check("子骨骼递归发生在 pop 之前（父变换会累积）",
          body.find("GeoBone.childBones") < body.rfind("MatrixStack.pop"))

    ms = javap(SAURIA, "software.bernie.geckolib3.util.MatrixStack")
    check("MatrixStack.translate 的 X 轴取负（Bedrock 左右手系差异）",
          "GeoBone.getPositionX:()F" in ms and "fneg" in ms)
    check("moveToPivot 读 rotationPointX", "GeoBone.rotationPointX:F" in ms)


# ----------------------------------------------------------------------------
# B. 模型资源里到底有没有 root 骨骼
# ----------------------------------------------------------------------------
def iter_bones(bones, parent=None):
    for b in bones or []:
        yield b, parent
        yield from iter_bones(b.get("children"), b.get("name"))


def group_models():
    print("\n[B] 模型资源：root 骨骼是否存在")
    res = ROOT / "src/main/resources/assets"
    groups = {
        "内置 BEDROCK": list(res.glob("touhou_little_maid/models/entity/*.json")),
        "GECKO": list(res.glob("geckolib/geo/*.json")),
    }
    for label, files in groups.items():
        named_root = 0
        named_Root = 0
        total = 0
        for p in files:
            try:
                d = json.loads(p.read_text(encoding="utf-8"))
            except Exception:
                continue
            total += 1
            geo = d.get("minecraft:geometry") or d.get("geometry") or []
            bones = []
            for g in (geo if isinstance(geo, list) else [geo]):
                bones += g.get("bones", [])
            names = {b.get("name") for b, _ in iter_bones(bones)}
            if "root" in names:
                named_root += 1
            if "Root" in names:
                named_Root += 1
        print(f"        {label}: {total} 个模型，含 root={named_root}，含 Root={named_Root}")
        if label == "内置 BEDROCK":
            check("内置模型没有任何小写 root（offsetY(\"root\") 必然落空）",
                  named_root == 0, f"{named_root}/{total} 个模型有 root")
        else:
            check("GECKO 模型的小写 root 同样不存在", named_root == 0,
                  f"{named_root}/{total} 个模型有 root")


# ----------------------------------------------------------------------------
# C. 本地源码依赖
# ----------------------------------------------------------------------------
def group_local():
    print("\n[C] 本地源码：下沉与挂点分别依赖什么")
    anim = strip_comments(read(PKG / "client/BedrockAnimation.java"))
    layer = strip_comments(read(PKG / "client/LayerMaidEquipment.java"))

    check("按名字找 root 的下沉已彻底消失",
          'offsetY("root"' not in anim,
          "仍然存在 offsetY(\"root\", ...)：内置模型没有该骨骼，必然静默失效")
    check("下沉改为 sinkAll（遍历 roots）",
          "void sinkAll(float dy)" in anim and "for (GeoBone b : this.roots)" in anim,
          "没有 sinkAll 或它没有遍历 roots")
    raw_anim = read(PKG / "client/BedrockAnimation.java")
    check("两处坐姿脚本都改用 sinkAll",
          raw_anim.count("c.sinkAll(") >= 2,
          f"只找到 {raw_anim.count('c.sinkAll(')} 处")

    # handPose 的链依赖 GeoBone.parent；SauriaLib 的 GeoBuilder 确实会赋值，
    # 所以这里断言「有防环 + 深度上限」，而不是要求绕开 parent。
    check("挂点链沿 GeoBone.parent 走",
          "b.parent" in layer, "没找到 parent 链")
    check("挂点链有深度上限（防自引用死循环）",
          "chain.size() > 64" in layer)
    check("背包跟随躯干位移（不再写死绝对坐标）",
          "trunkOffsetY(" in layer, "背包仍是固定坐标")
    check("副手用 LEFT_HAND 的 display 变换",
          "THIRD_PERSON_LEFT_HAND" in layer,
          "副手也套右手变换，镜像/位置会反")

    # GL 状态恢复：装备层会改 cull/blend/alpha/depth，popMatrix 不还原这些。
    # 漏掉就会泄漏到后续所有实体，整个世界不再剔除背面。
    for label, src in (("手持物", layer),):
        pushes = src.count("GlStateManager.pushAttrib()")
        pops = src.count("GlStateManager.popAttrib()")
        check(f"{label}层 pushAttrib/popAttrib 成对", pushes >= 1 and pushes == pops,
              f"push={pushes} pop={pops}")
    check("手持物层与背包层都做了状态包裹",
          layer.count("GlStateManager.pushAttrib()") >= 2,
          f"只找到 {layer.count('GlStateManager.pushAttrib()')} 处")

    # 显隐复位：build146 只复位了角度/位移
    check("resetBone 同时复位骨骼显隐",
          "setHidden(in[6]" in anim,
          "显隐没有复位，跨模型复用骨骼会串")


# ----------------------------------------------------------------------------
# D. 上游对照
# ----------------------------------------------------------------------------
def group_upstream():
    print("\n[D] 上游 26.1：手持层怎么处理 root")
    f = UPSTREAM / "client/renderer/entity/layer/LayerMaidHeldItem.java"
    if not f.exists():
        check("上游 LayerMaidHeldItem 存在", False, str(f))
        return
    src = read(f)
    check("上游先应用 root 的 translateAndRotate", "root() instanceof BedrockPart" in src
          and "translateAndRotate" in src)
    check("上游非定位骨骼分支用 (0.125, -0.525)",
          "0.125, -0.525" in src)
    check("上游定位骨骼分支用 (0.125, -0.0625)",
          "0.125, -0.0625" in src)

    g = UPSTREAM / "client/renderer/entity/gecko/layer/GeckoLayerMaidHeld.java"
    if g.exists():
        gsrc = read(g)
        check("上游 GECKO 用 locator group（含完整骨骼链）",
              "visitLocatorGroup" in gsrc)


# ----------------------------------------------------------------------------
# E. 产物字节码
# ----------------------------------------------------------------------------
def group_jar():
    print("\n[E] 产物字节码：Ctx 结构与挂点实现")
    if not DEV_JAR.exists():
        skip("产物字节码组（4 项）", "dev jar 未构建，先跑 gradle remapJar")
        return
    ctx = javap(DEV_JAR, "com.github.tartaricacid.touhoulittlemaid.client.BedrockAnimation$Ctx",
                extra=("-p",))
    check("Ctx 保留 roots 字段", "java.util.List<software.bernie.geckolib3.geo.render.built.GeoBone> roots" in ctx,
          ctx[:400])

    ctx2 = javap(DEV_JAR, "com.github.tartaricacid.touhoulittlemaid.client.BedrockAnimation$Ctx")
    check("产物 Ctx 提供 sinkAll", "void sinkAll(float)" in ctx2, ctx2[:400])

    layer = javap(DEV_JAR, "com.github.tartaricacid.touhoulittlemaid.client.LayerMaidEquipment")
    check("产物里保留 GeoBone.parent 链（GeoBuilder 会赋值，链是有效的）",
          "Field software/bernie/geckolib3/geo/render/built/GeoBone.parent" in layer)
    check("产物里背包有跟随位移的实现",
          "trunkOffsetY" in layer)


def main():
    print("=" * 74)
    print("手持物 / 坐姿下沉 证据链")
    print("=" * 74)
    group_sauria()
    group_models()
    group_local()
    group_upstream()
    group_jar()
    print("\n" + "-" * 74)
    tail = f" / {SKIP} SKIP" if SKIP else ""
    print(f"VERDICT: {PASS} PASS / {FAIL} FAIL{tail}")
    sys.exit(0 if FAIL == 0 else 1)


if __name__ == "__main__":
    main()
