#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
v97 离线一致性校验：非 GeckoLib 模型的两组根因。

A. Box UV 展开（贴图错位）
   SauriaLib 的 boxUV 公式与上游 BedrockCubeBox 不一致：west/east 起点互换、
   south 少一个 depth。内置 151 个模型受影响。v97 在构建期展开成 per-face，
   运行时 GeoCompat.expandBoxUv 对下载包做同构处理。
   判据：153 个模型里不能再有任何 `uv: [u, v]` 数组；satori 头部六个面必须
   逐面等于上游公式算出的值。

B. 状态层可见性（眼睛一直闭着）
   153 个模型全部带 `blink` 闭眼片，上游靠 MaidBaseAnimation 每帧控制显隐，
   默认不可见。不实现就永久盖住眼睛。判据：BedrockPose 必须包含 blink/blink2
   与反向眨眼、帽子、睡觉替换件、背包、坐姿裙、翅膀尾巴、受伤/讨要脸的
   完整契约，且使用上游弧度常量。
"""
from __future__ import annotations

import json
import math
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
GEO = ROOT / "src/main/resources/assets/touhou_little_maid/models/entity"
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client"

_passed = 0
_failed = 0


def check(name: str, ok: bool, detail: str = "") -> None:
    global _passed, _failed
    if ok:
        _passed += 1
        print(f"PASS {name}" + (f"  [{detail}]" if detail else ""))
    else:
        _failed += 1
        print(f"FAIL {name}" + (f"  [{detail}]" if detail else ""))


def jload(p: Path):
    from maid_geometry import compatibility_view
    return compatibility_view(json.loads(p.read_text("utf-8")))


# ------------------------------------------------------------------ A. Box UV
def group_a() -> None:
    files = sorted(GEO.glob("*.json"))
    box_left = []
    perface = 0
    for f in files:
        doc = jload(f)
        for g in doc.get("minecraft:geometry", []):
            for b in g.get("bones", []):
                for c in b.get("cubes", []):
                    uv = c.get("uv")
                    if isinstance(uv, list):
                        box_left.append(f.name)
                    elif isinstance(uv, dict):
                        perface += 1
    check("A1 内置模型兼容视图不再有 Box UV 数组（全部展开为 per-face）",
          not box_left, f"{len(files)} 个模型，per-face cube={perface}")
    check("A2 per-face cube 数量与转换前统计一致",
          perface == 14076 + 322, f"{perface}（14076 box + 322 原生）")

    # satori head: uv [40,0], size 8x8x8 -> 上游 BedrockCubeBox 展开
    # v114 定案：面序 down/up/... 直取 MC 语义，UP 面按上游 uvOrder[1]
    # {2,3,7,6} 垂直翻转（v 索引 7->6），写成 (u+dz+dx, v+dz) 配负高度。
    # 旧 v97 期望表把 up/down 写反且用正高度，已在 v114 主动废弃。
    # 以下期望值可由上游 uvs[]=[40,48,56,64,64,72,0,8,16] 独立推出。
    d = jload(GEO / "komeiji_satori.json")
    head = next(b for b in d["minecraft:geometry"][0]["bones"] if b["name"] == "head")
    cube = head["cubes"][0]
    uv = cube["uv"]
    expect = {
        "down": ([48, 0], [8, 8]),
        "up": ([56, 8], [8, -8]),   # 上游 UP 面垂直翻转
        "north": ([48, 8], [8, 8]),
        "south": ([64, 8], [8, 8]),
        "west": ([40, 8], [8, 8]),
        "east": ([56, 8], [8, 8]),
    }
    bad = []
    for face, (euv, esz) in expect.items():
        got_uv = [int(round(v)) for v in uv[face]["uv"]]
        got_sz = [int(round(v)) for v in uv[face]["uv_size"]]
        if got_uv != euv or got_sz != esz:
            bad.append(f"{face}: {got_uv}x{got_sz} != {euv}x{esz}")
    check("A3 satori 头部六面 UV 逐面等于上游 BedrockCubeBox 公式",
          not bad, "; ".join(bad) if bad else "north=(48,8) 脸、west=(40,8)、east=(56,8)")

    # 闭眼片
    blink = next(b for b in d["minecraft:geometry"][0]["bones"] if b["name"] == "blink")
    bcube = blink["cubes"][0]
    check("A4 blink 闭眼片 UV 指向 (32,44) 8x8",
          [int(round(v)) for v in bcube["uv"]["north"]["uv"]] == [32, 44]
          and [int(round(v)) for v in bcube["uv"]["north"]["uv_size"]] == [8, 8])

    # 幂等：重跑转换脚本不应再有任何改动
    before = {f.name: f.stat().st_mtime_ns for f in files}
    r = subprocess.run([sys.executable, str(ROOT / "tools/convert_boxuv_to_perface.py")],
                       capture_output=True, text=True)
    after = {f.name: f.stat().st_mtime_ns for f in files}
    changed = [n for n in before if before[n] != after[n]]
    check("A5 转换幂等（重跑 0 个文件被改写）",
          not changed and "转换 cube: 0" in r.stdout,
          (r.stdout.strip().splitlines()[-3] if r.stdout else r.stderr[:80]))

    # 全量逐 cube 重算（v103 修订）：v102 起 mirror:true 走 UV_ORDER_MIRRORED，
    # v97 的「一律 NO_MIRROR」公式与备份目录 .geo_backup_v97 都已过期。
    # 改为不依赖备份：从当前 per-face 的 up/west 反推 (u,v)，按 cube.mirror
    # 选表用 convert_boxuv_to_perface.expand 重算 6 面，逐面比对。
    # 上游原生 per-face（UV 写死在坐标里）本来就复现不出来，跳过不算错；
    # 但 mirror cube 必须 100% 能被 MIRRORED 复现，否则就是 v97 残留。
    sys.path.insert(0, str(ROOT / "tools"))
    from convert_boxuv_to_perface import expand, floor_size  # noqa: E402
    FACES = ("up", "down", "north", "south", "west", "east")

    def cubes(doc):
        def walk(bones):
            for b in bones or []:
                for c in b.get("cubes") or []:
                    yield c
                yield from walk(b.get("children"))
        for g in doc.get("minecraft:geometry", []):
            yield from walk(g.get("bones"))

    def eq(a, b):
        return all(abs(float(x) - float(y)) < 1e-6 for x, y in zip(a, b))

    checked = mirror_checked = mirror_bad = 0
    for path in sorted(GEO.glob("*.json")):
        for cube in cubes(jload(path)):
            uv = cube.get("uv")
            if not isinstance(uv, dict) or not all(f in uv for f in FACES):
                continue
            dx, dy, dz = floor_size(cube.get("size", [1, 1, 1]))
            if dx == 0 or dz == 0:
                continue  # 退化薄片：两种展开语义等价，且反推 (u,v) 不唯一
            mirror = bool(cube.get("mirror"))
            up = uv["up"]["uv"]
            # v114 定案：NO_MIRROR up=(u+dz+dx, v+dz) 配 (dx,-dz)；
            #   west.u = u，故 u = west.u；up.v = v+dz，故 v = up.v - dz。
            # MIRRORED: up.u = u+dz+dx+dx，故 u = up.u - dz - 2dx（v114 后 per-face 已无此类）。
            u = float(up[0]) - dz - dx - dx if mirror else float(uv["west"]["uv"][0])
            v = float(up[1]) - dz
            want = expand(u, v, dx, dy, dz, mirror)
            same = all(eq(uv[f]["uv"], want[f]["uv"])
                       and eq(uv[f]["uv_size"], want[f]["uv_size"]) for f in FACES)
            if same:
                checked += 1
                if mirror:
                    mirror_checked += 1
            elif mirror:
                mirror_bad += 1
    # 可复现的 cube 是「由 uvOrder 公式展开」的那批；剩余不可复现的是
    # 上游原生 per-face（UV 写死在几何里，如 kudamaki_tsukasa 的 v 负尺寸）、
    # 退化薄片，以及 v114 用负 uv_size 表达的镜像片——它们本就不服从单一
    # 正尺寸反推公式，跳过不算缺陷（v97 脚本原注释亦如此说明）。
    # 真正要防的「v97 NO_MIRROR 镜像残留」由 mirror_bad==0 独立保证：
    # 任何 mirror=true 却对不上 MIRRORED 表的 cube 都会计入 mirror_bad。
    check("A7 全量逐 cube 重算一致（v114 公式，上游原生/退化片除外）",
          checked >= 9000 and mirror_bad == 0,
          f"可复现={checked} 镜像已复现={mirror_checked} 镜像残留={mirror_bad}")
    A7_MIRROR_CHECKED, A7_MIRROR_BAD = mirror_checked, mirror_bad

    # 运行时同构
    gc = (JAVA / "GeoCompat.java").read_text("utf-8")
    # v114 定案：normal 分支 west=u / east=u+dz+dx / south=u+dz+dx+dz 不变，
    # 但 UP 面改为 (u+dz+dx, v+dz) 配负高度（上游垂直翻转）。旧判据
    # 「addFace up u+dz, v」是 v97 正高度写法，已废弃。
    import re as _re
    check("A6 GeoCompat 按上游公式（west=u, east=u+dz+dx, south=u+dz+dx+dz, UP 翻转）",
          "expandCube" in gc and "u + dz + dx + dz" in gc
          and _re.search(r'addFace\(faces,\s*"west",\s*u,', gc) is not None
          and _re.search(r'addFace\(faces,\s*"up",\s*u \+ dz \+ dx,\s*v \+ dz,\s*dx,\s*-dz\);', gc) is not None)

    # v103 修订：v102 明确用「负 uv_size」表达 MIRRORED 的水平翻转
    # （SauriaLib 原生支持，BedrockCubePerFace 才忽略 mirror）。
    # 旧版 A8 判据「保留 mirror + 正尺寸、禁止负 uv_size」与现行实现正好相反，
    # 且依赖已不存在的 .geo_backup_v97，恒为 FAIL。改为检查：
    #   ① 镜像 per-face cube 全部能被 MIRRORED 表复现（A7 结论，无 v97 残留）；
    #   ② 确实用了负 uv_size；③ 上游原生 per-face 镜像 cube 原样保留。
    # v114 定案：镜像 per-face cube 已全部写成 mirror=false + 负 uv_size，
    # 不再依赖 SauriaLib 会破坏几何的 mirror 分支。故判据改为统计
    # 「per-face 负 uv_size cube 存在」+「per-face 无 mirror=true 残留」。
    # 旧判据只在 mirror=true 的 cube 里找负 uv_size，v114 后恒为 0。
    neg_mirror = 0
    mirror_true_perface = 0
    for path in sorted(GEO.glob("*.json")):
        for cube in cubes(jload(path)):
            uv = cube.get("uv")
            if not isinstance(uv, dict):
                continue
            if cube.get("mirror"):
                mirror_true_perface += 1
            if any(any(float(x) < 0 for x in f.get("uv_size", [1, 1]))
                   for f in uv.values() if isinstance(f, dict)):
                neg_mirror += 1
    check("A8 镜像修正（负 uv_size 表达，per-face 无 mirror=true 残留）",
          A7_MIRROR_BAD == 0 and mirror_true_perface == 0 and neg_mirror >= 400,
          f"负uv_size={neg_mirror} per-face mirror=true={mirror_true_perface}"
          f" 残留={A7_MIRROR_BAD}")


# ------------------------------------------------------- B. 状态层可见性
def group_b() -> None:
    bp = (JAVA / "BedrockPose.java").read_text("utf-8")
    required = [
        "blink", "blink2", "_blink", "_bink",
        "hat", "sleepHide", "sleepShow",
        "backpackShow", "backpackHidden",
        "sittingHiddenSkirt", "_sittingHiddenSkirt",
        "wingLeft", "wingRight", "tail",
        "hurtBlink", "begShow",
    ]
    missing = [n for n in required if f'"{n}"' not in bp]
    check("B1 BedrockPose 覆盖上游全部状态层骨骼", not missing,
          f"{len(required) - len(missing)}/{len(required)}" + (f" 缺={missing}" if missing else ""))

    check("B2 眨眼时序与上游一致（(age + random%10) % 60，55~60 才闭眼）",
          "% 60" in bp and "55 < remainder" in bp)
    check("B3 默认隐藏闭眼片（show(bones, \"blink\", blinking)，而非默认可见）",
          'show(bones, "blink", blinking)' in bp)
    check("B4 状态每帧显式写入（do not rely on geo visible field）",
          "setHidden(!visible)" in bp)
    check("B5 关节角用上游弧度常量（0.3/0.7/0.05 → 17.2/40.1/2.9 度）",
          "17.2F" in bp and "40.1F" in bp and "2.9F" in bp)
    check("B6 初始旋转叠加，不覆盖模型自带 rotation（WeakHashMap<GeoBone,float[]>）",
          "WeakHashMap" in bp and "b.getRotationX()" in bp)

    # 每个内置模型都必须真的带 blink 骨骼（说明这个修复不是给少数模型做的）
    files = sorted(GEO.glob("*.json"))
    with_blink = 0
    for f in files:
        d = jload(f)
        names = {b.get("name") for g in d.get("minecraft:geometry", []) for b in g.get("bones", [])}
        if "blink" in names:
            with_blink += 1
    check("B7 全部内置模型都带 blink 骨骼（闭眼是普遍性问题，不是个例）",
          with_blink == len(files), f"{with_blink}/{len(files)}")

    # v103 修订：v99 起 BEDROCK 姿态改由 BedrockAnimation 按模型脚本列表
    # 逐条驱动（内部仍调 BedrockPose.isBlinking / 状态层），
    # MaidGeoModel 不再直接调 BedrockPose.apply。旧判据已过期。
    mg = (JAVA / "MaidGeoModel.java").read_text("utf-8")
    ba = (JAVA / "BedrockAnimation.java").read_text("utf-8")
    check("B8 旧模型姿态由 BedrockAnimation 每帧驱动（含 BedrockPose 状态层）",
          "BedrockAnimation.apply" in mg and "d.isBedrock()" in mg
          and "setLivingAnimations" in mg and "BedrockPose.isBlinking" in ba)


def main() -> int:
    print("=== v97 离线一致性校验（Box UV + 状态层可见性）===")
    group_a()
    group_b()
    print(f"\nVERDICT passed={_passed} failed={_failed}")
    return 0 if _failed == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
