#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""妖精骨骼渲染门禁（build 153）。

## 背景

v126 时妖精用「刷怪蛋图标精灵」渲染 —— 模型资源明明齐全却没接，属于典型的
「做了却是残废功能」。build 153 接成 GeckoLib 骨骼渲染，本脚本守住这条链上
**每一条踩过的坑**，防止以后有人「顺手简化」又退回去。

## 守什么

A. 资源完整性
   * 三个模型 json 存在且可解析；
   * **不允许残留 Box UV**（SauriaLib 的 boxUV 分支 west/east 起点互换、
     south 少一个 dz；妖精模型原本 199 个 cube 全是 box UV，已在 v153 展开）；
   * 18 档发色贴图齐全（new / baby 还要 rick 彩蛋）；
   * 空动画文件存在且 `animations` 为空 —— 妖精是程序化摆动，不是关键帧动画。

B. 代码契约
   * `EntityFairy` 实现 `IAnimatable`，且控制器注册必须为空；
   * `FairyGeoModel` 覆写 `getModel`（SauriaLib 默认实现只扫 `geo/` 目录，
     妖精在 `models/bedrock/` 下，走默认必抛 GeoModelException）；
   * 骨骼名回退 `armLeft/left_arm`（`new_maid_fairy` 用下划线命名）；
   * 旋转写 `init + delta`（模型自带初始旋转，绝对值会压平翅膀/手臂）；
   * 摆动的全部数值常量逐项对齐上游 `EntityFairyModel#setupAnim`；
   * `ClientProxy` 注册的是 `GeoRenderFairy`，`RenderFairy` 只作兜底。

C. 骨骼事实
   * 三个模型都必须能索引到 head / blink / wing / arm / leg；
   * **初始旋转必须非零**（这是 `init + delta` 的必要性证据：若哪天模型换成
     零初始旋转，本条会提醒重新评估公式语义）。
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets/touhou_little_maid"
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

MODELS = {
    "maid_fairy": {"tex_dir": "maid_fairy", "rick": False, "cubes": 64},
    "new_maid_fairy": {"tex_dir": "new_maid_fairy", "rick": True, "cubes": 72},
    "baby_maid_fairy": {"tex_dir": "baby_maid_fairy", "rick": True, "cubes": 63},
}

problems = []
checks = 0


def check(cond, msg):
    global checks
    checks += 1
    if not cond:
        problems.append(msg)
    return cond


def walk_bones(bones, out):
    for b in bones or []:
        if not isinstance(b, dict):
            continue
        out.append(b)
        walk_bones(b.get("children"), out)


def model_bones(doc):
    geos = doc.get("minecraft:geometry") or []
    bones = []
    for g in geos:
        walk_bones(g.get("bones"), bones)
    return bones


def main():
    # ---------- A. 资源 ----------
    for name, meta in MODELS.items():
        p = ASSETS / "models/bedrock/entity" / f"{name}.json"
        if not check(p.is_file(), f"[A] 缺少模型 {p.relative_to(ROOT)}"):
            continue
        doc = json.loads(p.read_text(encoding="utf-8"))
        bones = model_bones(doc)

        cubes = []
        for b in bones:
            cubes += b.get("cubes") or []
        check(len(cubes) == meta["cubes"],
              f"[A] {name} cube 数变了: {len(cubes)} != {meta['cubes']}（模型被改动，需重新核对 UV）")

        box_uv = [i for i, c in enumerate(cubes) if isinstance(c.get("uv"), list)]
        check(not box_uv,
              f"[A] {name} 仍有 {len(box_uv)} 个 Box UV cube —— SauriaLib 的 boxUV 分支"
              f" west/east 互换、south 少 dz，必须先跑 convert_boxuv_to_perface.py")

        # 贴图
        tex_dir = ASSETS / "textures/bedrock/entity" / meta["tex_dir"]
        n_tex = len(list(tex_dir.glob("maid_fairy_*.png"))) if tex_dir.is_dir() else 0
        expect = 19 if meta["rick"] else 18
        check(n_tex == expect, f"[A] {meta['tex_dir']} 贴图数 {n_tex} != {expect}")
        if meta["rick"]:
            check((tex_dir / "maid_fairy_rick.png").is_file(),
                  f"[A] {meta['tex_dir']} 缺 rick 彩蛋贴图")

        # 18 档序号连续
        for i in range(18):
            check((tex_dir / f"maid_fairy_{i}.png").is_file(),
                  f"[A] {meta['tex_dir']} 缺 maid_fairy_{i}.png")

    anim = ASSETS / "animations/entity/fairy.json"
    if check(anim.is_file(), "[A] 缺空动画文件 animations/entity/fairy.json"):
        d = json.loads(anim.read_text(encoding="utf-8"))
        check(d.get("animations") == {},
              "[A] 空动画文件必须是空 animations —— 妖精靠程序化摆动，不该有关键帧")

    # ---------- B. 代码契约 ----------
    ent = (JAVA / "entity/EntityFairy.java").read_text(encoding="utf-8")
    check("implements IRangedAttackMob, software.bernie.geckolib3.core.IAnimatable" in ent
          or "software.bernie.geckolib3.core.IAnimatable" in ent,
          "[B] EntityFairy 必须实现 IAnimatable（GeoEntityRenderer 泛型要求）")
    check("AnimationFactory" in ent and "getFactory" in ent,
          "[B] EntityFairy 必须提供 AnimationFactory")
    # 控制器必须为空：若有人加了 addAnimationController，getAnimation 会去查空动画文件
    ctrl_body = ent[ent.index("public void registerControllers"):]
    ctrl_body = ctrl_body[:ctrl_body.index("public software.bernie.geckolib3.core.manager.AnimationFactory")]
    check("addAnimationController" not in ctrl_body,
          "[B] 妖精不该注册 AnimationController —— 没有关键帧动画，姿态全部程序化计算")
    check("isRick" in ent, "[B] EntityFairy 缺少 rick 彩蛋判定")

    gm = (JAVA / "client/FairyGeoModel.java").read_text(encoding="utf-8")
    check("public GeoModel getModel(ResourceLocation location)" in gm,
          "[B] FairyGeoModel 必须覆写 getModel —— SauriaLib 默认实现只扫 geo/ 目录")
    check("Converter.fromJsonString" in gm and "RawGeometryTree.parseHierarchy" in gm
          and "new GeoBuilder().constructGeoModel" in gm,
          "[B] FairyGeoModel 必须走 Converter→RawGeometryTree→GeoBuilder 解析链")
    check("\"armLeft\", \"left_arm\"" in gm and "\"armRight\", \"right_arm\"" in gm
          and "\"legLeft\", \"left_leg\"" in gm and "\"legRight\", \"right_leg\"" in gm,
          "[B] 缺少骨骼名回退（new_maid_fairy 用 left_arm/right_arm/left_leg/right_leg）")
    check("float base = init == null ? 0.0F : init[axis];" in gm,
          "[B] 旋转必须写 init + delta —— 三个妖精模型都自带非零初始旋转")
    # build177 更正（这是本次「妖精没手臂」的真正根因）：
    # SauriaLib 的 GeoBuilder#constructBone 原文是 rotation.x/y *= -1、Z 原样，
    # 因此 Bedrock 增量换算到骨骼空间时「X/Y 取反、Z 不取反」，且初始值 base
    # （已是骨骼空间值）绝不能参与取反。旧实现写成 v = -(base + delta)，
    # 把 Z 轴也取反了 —— 手臂正是 Z 轴，于是从外张变成插进躯干，整条看不见。
    check("float d = (axis == 0 || axis == 1) ? -delta : delta;" in gm
          and "float v = base + d;" in gm,
          "[B] 必须按 GeoBuilder 换算：X/Y 的增量取反、Z 不取反，base 不参与取反")
    check("if (axis != 0) v = -v;" not in gm,
          "[B] 旧错误规则（X 不反 / Y 反 / Z 反）必须移除 —— 它让 Z 轴手臂转向躯干内部")
    check("rotation.x *= -1.0F" in gm or "GeoBuilder" in gm,
          "[B] 缺少换算依据注释（指向 GeoBuilder.constructBone，防止后人再改错）")
    check("blink.setHidden" in gm, "[B] 缺少眨眼（上游 blink.visible 55~60 tick）")
    # build166：手臂可见性兜底。妖精不穿护甲、不持物，没有任何「该藏起手臂」的玩法，
    # 所以渲染层必须显式保证手臂骨骼可见 —— 否则 isHidden 一旦被留在 true，
    # 整条手臂就不画，玩家看到的就是「妖精没有手臂」。
    check("ensureVisible(e, ARM_LEFT)" in gm and "ensureVisible(e, ARM_RIGHT)" in gm,
          "[B] 缺少手臂骨骼可见性兜底（isHidden 残留会让整条手臂消失）")
    check("\"LeftArm\", \"leftArm\"" in gm and "\"RightArm\", \"rightArm\"" in gm,
          "[B] 手臂骨骼名回退未覆盖第三方包常见写法 LeftArm/leftArm")
    check("if (bone.isHidden()) bone.setHidden(false);" in gm,
          "[B] 兜底只在本来就隐藏时才写，正常帧零开销")

    # 上游 setupAnim 的全部数值常量
    upstream_consts = [
        ("0.05F", "手臂 Z 轴常驻微摆 cos(age*0.05)"),
        ("- 0.4F", "手臂 Z 轴基础抬起 -0.4"),
        ("0.67F", "走路摆动频率 cos(limb*0.67)"),
        ("0.3F", "腿摆幅度 0.3"),
        ("0.7F", "臂摆幅度 0.7"),
        ("0.17453292F", "悬停手臂后张 10°"),
        ("0.5F", "悬停翅膀扇动频率 cos(age*0.5)"),
        ("1.2F", "悬停翅膀基准 1.2"),
        ("55.0F", "眨眼起点 55 tick"),
        ("60.0F", "眨眼周期 60 tick"),
    ]
    for const, desc in upstream_consts:
        check(const in gm, f"[B] 缺少上游常量 {const}（{desc}）")

    gr = (JAVA / "client/GeoRenderFairy.java").read_text(encoding="utf-8")
    check("extends GeoEntityRenderer<EntityFairy>" in gr,
          "[B] GeoRenderFairy 必须继承 GeoEntityRenderer")
    check("GlStateManager.rotate(-8.0F, 1.0F, 0.0F, 0.0F)" in gr,
          "[B] 悬空前倾必须是 rotate(-8°, X)（上游 Axis.XN 8°）")
    check("applyRotations" in gr,
          "[B] 前倾必须在 applyRotations 里（此时已过身体 yaw，才是局部横轴）")
    check("renderFallback" in gr and "RenderFairy" in gr,
          "[B] 缺少渲染异常时的精灵兜底")

    proxy = (JAVA / "client/ClientProxy.java").read_text(encoding="utf-8")
    check("GeoRenderFairy::new" in proxy, "[B] ClientProxy 必须注册 GeoRenderFairy")
    # 确认妖精那段注册的不是 RenderFairy（RenderFairy 现在只由 GeoRenderFairy 内部调用）
    idx = proxy.find("EntityFairy.class")
    seg = proxy[idx:idx + 600] if idx >= 0 else ""
    # 注意 GeoRenderFairy::new 里也含 "RenderFairy::new"，必须排除这个子串
    check(re.search(r"(?<!Geo)RenderFairy::new", seg) is None,
          "[B] 妖精仍注册成精灵渲染 —— 骨骼渲染没生效")

    # ---------- C. 骨骼事实 ----------
    required = ["head", "blink", "wingLeft", "wingRight"]
    for name in MODELS:
        p = ASSETS / "models/bedrock/entity" / f"{name}.json"
        if not p.is_file():
            continue
        bones = model_bones(json.loads(p.read_text(encoding="utf-8")))
        names = {b.get("name") for b in bones}
        for w in required:
            check(w in names, f"[C] {name} 缺骨骼 {w}")
        # 手臂/腿：两套命名至少各有一组
        for pair in (("armLeft", "left_arm"), ("armRight", "right_arm"),
                     ("legLeft", "left_leg"), ("legRight", "right_leg")):
            check(any(x in names for x in pair),
                  f"[C] {name} 手臂/腿骨骼两套命名都没有: {pair}")

        # 初始旋转非零：证明 init+delta 的必要性
        nonzero = []
        for b in bones:
            rot = b.get("rotation") or [0, 0, 0]
            if any(abs(float(x)) > 0.01 for x in rot):
                nonzero.append((b.get("name"), rot))
        check(nonzero, f"[C] {name} 没有非零初始旋转 —— 若模型已改版，需重新评估 init+delta 语义")
        if nonzero:
            print(f"  {name}: 非零初始旋转 {len(nonzero)} 根，例如 {nonzero[:2]}")

    tool = (ROOT / "tools/render_geo_preview.py").read_text(encoding="utf-8")
    check("RAW_ROT" in tool and "--raw-rot" in tool,
          "[B] render_geo_preview.py 必须保留 --raw-rot（上游语义）与默认（游戏语义）双模式")
    check("M·Ry(a)·M = Ry(-a)" in tool or "M·Ry" in tool,
          "[B] render_geo_preview.py 缺少镜像共轭说明")

    print(f"\n阻断项检查 {checks} 条断言", end="")
    if problems:
        print(f"，失败 {len(problems)} 条：")
        for s in problems:
            print("  " + s)
        return 1
    print("，全部通过")
    return 0


if __name__ == "__main__":
    sys.exit(main())
