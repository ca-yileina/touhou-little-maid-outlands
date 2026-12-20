#!/usr/bin/env python3.11
# -*- coding: utf-8 -*-
"""
v99 动画/旧模型修复的离线校验（不依赖 MC 客户端，纯静态 + JSON 比对）。

检查项
------
1. maid_models.json：234 个模型都有 animations 字段；27 个 GECKO 为空；
   207 个 BEDROCK 非空，其中 37 个与上游 maid_model.json 的显式列表一致、
   170 个等于上游 MaidModelInfo 的 15 条默认脚本。
2. BedrockAnimation.java：上游 81 个 INNER_ANIMATION key 全部有实现
   （静态 reg("...") + task()/festival()/rotation 循环动态生成的 key）。
3. 清单里出现的每个脚本 key 都有实现。
4. DEFAULT_SCRIPTS 与上游 MaidModelInfo 第 170~186 行逐条一致。
5. MaidGeoModel：确实复现了 SauriaLib 的骨骼注册
   （clearModelRendererList + registerBone + captureInitial + getModel(null) 缓存）。
6. MaidModelCatalog / MaidGeoModel / EntityMaid / ClientProxy 的接线齐全。
7. GECKO 动画名集合：poseController 新增状态名在 27 个动画文件里的覆盖率。

用法：python3.11 tools/verify_animation.py [--upstream <上游根目录>]
"""

from __future__ import annotations

import argparse
import glob
import json
import os
import re
import sys
from pathlib import Path

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CLIENT = os.path.join(ROOT, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client")
ENTITY = os.path.join(ROOT, "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity")
INDEX = os.path.join(ROOT, "src/main/resources/assets/touhou_little_maid/maid_models.json")
ANIMS = os.path.join(ROOT, "src/main/resources/assets/geckolib/animations")

PASS, FAIL = [], []


def check(name: str, ok: bool, detail: str = "") -> None:
    (PASS if ok else FAIL).append(name)
    print(f"[{'OK' if ok else 'FAIL'}] {name}" + (f" — {detail}" if detail else ""))


def upstream_keys(base: str) -> tuple[set[str], list[str]]:
    """从上游 java 包目录（.../touhoulittlemaid）抽取 81 个 key 与 15 条默认脚本。"""
    base = os.path.join(base, "client")
    keys: set[str] = set()
    for path in glob.glob(os.path.join(base, "animation/inner/*.java")):
        text = open(path, encoding="utf-8").read()
        keys.update(re.findall(r'INNER_ANIMATION\.put\(\s*Identifier\.parse\(\s*"([^"]+)"', text))
    info = os.path.join(base, "resource/pojo/MaidModelInfo.java")
    defaults: list[str] = []
    if os.path.isfile(info):
        text = open(info, encoding="utf-8").read()
        m = re.search(r"Lists\.newArrayList\((.*?)\);", text, re.S)
        if m:
            defaults = re.findall(r'modLoc\("([^"]+)"\)', m.group(1))
            defaults = ["touhou_little_maid:" + d for d in defaults]
    return keys, defaults


def implemented_keys() -> set[str]:
    """从 BedrockAnimation.java 推导已注册的 key（含动态生成的）。"""
    path = os.path.join(CLIENT, "BedrockAnimation.java")
    text = open(path, encoding="utf-8").read()
    keys = set(re.findall(r'\breg\(\s*"([^"]+)"', text))
    # task("id", ...) -> .../task/id.js
    for tid in re.findall(r'\btask\(\s*"([^"]+)"', text):
        keys.add(f"touhou_little_maid:animation/maid/default/task/{tid}.js")
    # festival("name", ...) -> .../festival/name.js
    for name in re.findall(r'\bfestival\(\s*"([^"]+)"', text):
        keys.add(f"touhou_little_maid:animation/base/festival/{name}.js")
    # 9 个 rotation：源码里用 ax/sp 双重循环拼接
    if '"_speed.js"' in text and "String[] axes" in text:
        for ax in ("x", "y", "z"):
            for sp in ("high", "normal", "low"):
                keys.add(f"touhou_little_maid:animation/base/rotation/{ax}_{sp}_speed.js")
    return keys


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--upstream", default=None,
                    help="上游 java 包目录（.../touhoulittlemaid）；默认自动探测")
    args = ap.parse_args()

    sys.path.insert(0, str(Path(__file__).resolve().parent))
    from paths import UPSTREAM_JAVA  # noqa: E402

    upstream_java = Path(args.upstream) if args.upstream else UPSTREAM_JAVA
    if upstream_java is None:
        print("[SKIP] 未提供上游 26.1.2 源码，跳过上游抽取类断言")
        print("       设置 TLM_UPSTREAM_2612 或 --upstream <.../touhoulittlemaid> 后重跑")
        return 2

    up_keys, up_defaults = upstream_keys(str(upstream_java))
    check("上游 INNER_ANIMATION key 提取", len(up_keys) >= 80, f"{len(up_keys)} 个")
    check("上游 MaidModelInfo 默认 15 条提取", len(up_defaults) == 15, f"{len(up_defaults)} 条")

    impl = implemented_keys()
    missing_up = sorted(k for k in up_keys if k not in impl)
    check("上游 81 个内置脚本全部有 1.12.2 实现",
          not missing_up, f"已实现 {len(impl)} 个，缺 {len(missing_up)} 个"
          + (f": {missing_up[:5]}" if missing_up else ""))

    index = json.load(open(INDEX, encoding="utf-8"))
    models = index["models"]
    check("模型索引含 234 个模型", len(models) == 234, f"{len(models)} 个")

    gecko = [m for m in models if m.get("kind") == "GECKO"]
    bedrock = [m for m in models if m.get("kind") != "GECKO"]
    check("GECKO / BEDROCK 分布", len(gecko) == 27 and len(bedrock) == 207,
          f"GECKO={len(gecko)} BEDROCK={len(bedrock)}")

    no_field = [m["model_id"] for m in models if "animations" not in m]
    check("所有模型都有 animations 字段", not no_field, f"缺 {len(no_field)} 个")

    bad_gecko = [m["model_id"] for m in gecko if m.get("animations")]
    check("GECKO 模型不走脚本引擎", not bad_gecko, f"{len(bad_gecko)} 个异常")

    empty_bedrock = [m["model_id"] for m in bedrock if not m.get("animations")]
    check("207 个 BEDROCK 模型都有脚本列表", not empty_bedrock, f"{len(empty_bedrock)} 个空")

    used = set()
    for m in bedrock:
        used.update(m.get("animations", []))
    unknown = sorted(k for k in used if k not in impl)
    check("清单里每个脚本 key 都有实现",
          not unknown, f"{len(used)} 种 key，未知 {len(unknown)} 个"
          + (f": {unknown[:5]}" if unknown else ""))

    # 默认 15 条
    java_defaults = re.findall(r'"(touhou_little_maid:[^"]+\.js)"',
                               open(os.path.join(CLIENT, "BedrockAnimation.java"), encoding="utf-8").read()
                               .split("public static final List<String> DEFAULT_SCRIPTS")[1]
                               .split(");")[0])
    check("DEFAULT_SCRIPTS 与上游 MaidModelInfo 逐条一致",
          java_defaults == up_defaults, f"Java {len(java_defaults)} 条 / 上游 {len(up_defaults)} 条")

    default_models = [m for m in bedrock if m.get("animations") == up_defaults]
    explicit_models = [m for m in bedrock if m.get("animations") != up_defaults]
    check("未配置模型注入上游 15 条默认脚本", len(default_models) == 170, f"{len(default_models)} 个")
    check("显式脚本模型数", len(explicit_models) == 37, f"{len(explicit_models)} 个")

    # 与上游 maid_model.json 逐模型比对（需要上游 assets；交接包未带，缺则 SKIP）
    base = os.path.join(str(upstream_java), "../../../resources/assets/touhou_little_maid/",
                        "tlm_custom_pack/touhou_little_maid-1.0.0/assets/*/maid_model.json")
    upstream_lists: dict[str, list[str]] = {}
    for p in glob.glob(base):
        for e in json.load(open(p, encoding="utf-8")).get("model_list", []):
            a = e.get("animation")
            if isinstance(a, list) and a:
                upstream_lists[e["model_id"]] = [str(s) for s in a]
    if not upstream_lists:
        print("[SKIP] 37 个显式列表逐字比对：上游 assets/maid_model.json 不在本包内")
    else:
        diff = [m["model_id"] for m in explicit_models
                if upstream_lists.get(m["model_id"]) != m["animations"]]
        check("37 个显式列表与上游逐字一致", not diff, f"{len(diff)} 个不一致")

    # 骨骼注册根因修复
    geo = open(os.path.join(CLIENT, "MaidGeoModel.java"), encoding="utf-8").read()
    check("getModel 复现 SauriaLib 骨骼注册",
          all(s in geo for s in ("clearModelRendererList()", "registerBone(bone)",
                                 "getAnimationProcessor()", "BedrockAnimation.captureInitial(model)")))
    check("getModel(null) 走缓存", "nullModelFallback" in geo and geo.count("builtinGeoModel(null)") == 1)
    check("setLivingAnimations 改由脚本引擎驱动",
          "BedrockAnimation.apply(geo, maid, partial, MaidModelCatalog.get().scriptsFor(d))" in geo
          and "BedrockPose.apply(geo, maid, partial)" not in geo)

    catalog = open(os.path.join(CLIENT, "MaidModelCatalog.java"), encoding="utf-8").read()
    check("目录层加载 animations 并提供脚本/动画名查询",
          all(s in catalog for s in ('getAsJsonArray("animations")', "scriptsFor(Def",
                                     "hasAnimation(String modelId", "loadAnimationNames()")))

    proxy = open(os.path.join(CLIENT, "ClientProxy.java"), encoding="utf-8").read()
    check("ClientProxy 注入动画名校验", "GECKO_ANIMATION_CHECK = MaidModelCatalog.get()::hasAnimation" in proxy)

    entity = open(os.path.join(ENTITY, "EntityMaid.java"), encoding="utf-8").read()
    states = ["sleep", "beg", "ladder_up", "ladder_down", "ladder_stillness",
              "swim_stand", "jump", "run", "chair", "picnic", "swing_offhand", "use_mainhand", "use_offhand"]
    ride = open(os.path.join(ENTITY, "RidePose.java"), encoding="utf-8").read() if "RidePose.select(" in entity else ""
    lack = [s for s in states if f'"{s}"' not in entity + ride]
    check("pose/use/swing 覆盖 13 类状态", not lack, f"缺 {lack}")
    factory_path = os.path.join(ENTITY, "MaidAnimationFactory.java")
    factory = open(factory_path, encoding="utf-8").read() if os.path.isfile(factory_path) else ""
    check("动画控制器固定顺序且换模型重建",
          "class MaidAnimationFactory" in factory
          and "LinkedHashMap<String, AnimationController>" in factory
          and "selectDefinition" in factory and "instances.clear()" in factory)
    check("公共动画层与 Molang 上下文已接入",
          "animations/maid_common.json" in geo and "updateMolangContext" in geo)
    bed_pose_path = os.path.join(CLIENT, "MaidBedPose.java")
    bed_pose = open(bed_pose_path, encoding="utf-8").read() if os.path.isfile(bed_pose_path) else ""
    check("睡姿与床边途中坐姿分离",
          "boolean awake = !isInBed()" in entity and "static boolean apply(EntityMaid maid" in bed_pose)

    # 动画名覆盖率
    anim_counts: dict[str, int] = {}
    for p in glob.glob(os.path.join(ANIMS, "*.json")):
        for k in json.load(open(p, encoding="utf-8")).get("animations", {}):
            anim_counts[k] = anim_counts.get(k, 0) + 1
    total = len(glob.glob(os.path.join(ANIMS, "*.json")))
    coverage = {s: anim_counts.get(s, 0) for s in states}
    print("     动画名覆盖率（/27 文件）: " + ", ".join(f"{k}={v}" for k, v in coverage.items()))
    check("GECKO 动画文件齐全", total == 27, f"{total} 个")

    common_path = os.path.join(ROOT, "src/main/resources/assets/touhou_little_maid/animations/maid_common.json")
    try:
        common = json.load(open(common_path, encoding="utf-8")).get("animations", {})
        common_ok = bool(common)
        common_names = set(common)
    except (OSError, ValueError):
        common, common_ok, common_names = {}, False, set()
    check("公共动画库存在且可解析", common_ok, f"{len(common_names)} 个片段")
    required_common = {f"pre_parallel{i}" for i in range(8)} | {f"parallel{i}" for i in range(8)}
    required_common |= {"hold_mainhand:empty", "hold_offhand:empty", "use_mainhand:eat", "use_offhand:eat"}
    check("公共动画覆盖 pre/post 并行层与主副手使用/持物",
          required_common <= common_names,
          f"缺 {sorted(required_common - common_names)[:8]}")
    check("公共动画覆盖梯子三态与副手挥击",
          {"ladder_up", "ladder_down", "ladder_stillness", "swing_offhand"} <= common_names)
    all_anim_names = set(anim_counts) | common_names
    missing_states = [s for s in states if s not in all_anim_names]
    check("模型+公共动画覆盖全部新增状态", not missing_states, f"缺 {missing_states}")

    malformed = []
    empty_objects = []
    for p in glob.glob(os.path.join(ANIMS, "*.json")):
        try:
            animations = json.load(open(p, encoding="utf-8")).get("animations", {})
            if not animations:
                empty_objects.append(os.path.basename(p))
            for name, clip in animations.items():
                if not isinstance(clip, dict) or not any(k in clip for k in
                        ("bones", "sound_effects", "particle_effects", "animation_length", "loop", "timeline")):
                    malformed.append(f"{os.path.basename(p)}:{name}")
        except (OSError, ValueError):
            malformed.append(os.path.basename(p))
    check("27 份模型动画均可反序列化且片段结构有效", not malformed, f"异常 {malformed[:5]}")
    check("模型动画文件不是空壳", not empty_objects, f"空文件 {empty_objects}")

    print(f"\n结果: {len(PASS)} 通过 / {len(FAIL)} 失败")
    if FAIL:
        print("失败项: " + ", ".join(FAIL))
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
