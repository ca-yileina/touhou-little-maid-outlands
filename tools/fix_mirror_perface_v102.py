#!/usr/bin/env python3
"""v102 · 修复 v97 把 mirror Box UV 按 NO_MIRROR 布局错误固化的问题。

背景
----
v97 的 ``convert_boxuv_to_perface.py`` 把内置 Bedrock 模型的 Box UV
（``uv`` 为 ``[u,v]`` 数组）展开成 per-face（``uv`` 为 6 面对象），但
**没有读取 cube 的 ``mirror`` 标记**，一律按 ``UV_ORDER_NO_MIRROR`` 展开。
结果 ``assets/touhou_little_maid/models/entity/`` 下 1030 个 ``mirror:true``
立方体的 UV 被固化成错误布局 —— 正是灵梦、魔理沙等最常用皮肤「贴图有一点
错位」一直修不掉的根因。

上游 26.1.2 ``BedrockCubeBox`` 对 ``mirror:true`` 使用 ``UV_ORDER_MIRRORED``。
本脚本把这些立方体反推回 (u, v, dx, dy, dz)，再用
``convert_boxuv_to_perface.expand(..., mirror=True)`` 重新生成 6 面 UV。

为什么必须改资源、而不是靠运行期
--------------------------------
运行期 ``GeoCompat.expandBoxUv`` 只处理 ``uv`` 仍为数组的 Box UV；这批 uv
已经是对象，会被直接跳过。数据在构建期就是错的，就该在构建期改对。
下载包等仍是 Box UV 的模型由运行期 ``GeoCompat.expandCube`` 的 mirror 分支
覆盖，两条路径职责互补。

安全性 / 幂等
--------------
* 只处理「严格等于 v97 NO_MIRROR 展开产物」的立方体（6 面 uv 与 uv_size
  逐值比对），绝不误伤上游原生 per-face 模型；
* 修正后 uv_size 为负（镜像靠负宽度表达水平翻转，SauriaLib 原生支持，
  现有资源已有 21313 个负 uv_size 面），重跑时不再匹配 NO_MIRROR，
  ``fixed`` 归零；
* 只改 ``uv``，其余字段（size / origin / mirror / pivot ...）逐字保留；
* 原始文件备份到 ``tools/.geo_backup_v102``，``--restore`` 可还原。

用法（工作目录 tlm-maid/）：
    python3 tools/fix_mirror_perface_v102.py --dry-run
    python3 tools/fix_mirror_perface_v102.py
    python3 tools/fix_mirror_perface_v102.py --restore
"""
from __future__ import annotations

import json
import shutil
import sys
from pathlib import Path

from convert_boxuv_to_perface import expand, floor_size

ROOT = Path(__file__).resolve().parent.parent
GEO_DIR = ROOT / "src/main/resources/assets/touhou_little_maid/models/entity"
BACKUP = ROOT / "tools/.geo_backup_v102"
FACES = ("up", "down", "north", "south", "west", "east")


def same(a, b) -> bool:
    return len(a) == len(b) and all(abs(float(x) - float(y)) <= 1e-6 for x, y in zip(a, b))


def recover_no_mirror(cube: dict):
    """若 cube 是 v97 的 NO_MIRROR 展开产物，返回 (u, v, dx, dy, dz)，否则 None。"""
    uv = cube.get("uv")
    if not isinstance(uv, dict) or not cube.get("mirror"):
        return None
    size = cube.get("size")
    if not isinstance(size, list) or len(size) < 3:
        return None
    dx, dy, dz = floor_size(size)
    # dx=dz=0 的薄片（如幽幽子的伞）：6 面里 4 个宽度为 0，
    # MIRRORED 与 NO_MIRROR 展开逐字相同，镜像没有几何意义。
    # 它们永远匹配 NO_MIRROR，若不跳过会让幂等统计永远多出 8 个。
    if dx == 0 and dz == 0:
        return None
    up, west = uv.get("up"), uv.get("west")
    if not (isinstance(up, dict) and isinstance(west, dict)
            and "uv" in up and "uv" in west):
        return None
    # NO_MIRROR: west.uv = [u, v+dz], up.uv = [u+dz, v]
    u, v = float(west["uv"][0]), float(up["uv"][1])
    want = expand(u, v, dx, dy, dz, False)
    for face in FACES:
        a, b = uv.get(face), want[face]
        if not isinstance(a, dict) or "uv" not in a or "uv_size" not in a:
            return None
        if not same(a["uv"], b["uv"]) or not same(a["uv_size"], b["uv_size"]):
            return None
    return u, v, dx, dy, dz


def main() -> int:
    dry = "--dry-run" in sys.argv
    restore = "--restore" in sys.argv
    files = sorted(GEO_DIR.glob("*.json"))

    if restore:
        n = 0
        for dst in files:
            bak = BACKUP / dst.name
            if bak.is_file():
                shutil.copy2(bak, dst)
                n += 1
        print(f"OK 已从备份还原 {n} 个 geo 文件")
        return 0

    if not dry:
        BACKUP.mkdir(parents=True, exist_ok=True)
    fixed_cubes = fixed_files = skipped_native = 0
    for path in files:
        doc = json.loads(path.read_text("utf-8"))
        changed = False
        for geo in doc.get("minecraft:geometry", []):
            if not isinstance(geo, dict):
                continue

            def walk(bones):
                nonlocal changed, fixed_cubes, skipped_native
                for bone in bones:
                    for cube in bone.get("cubes") or []:
                        if not cube.get("mirror"):
                            continue
                        if not isinstance(cube.get("uv"), dict):
                            continue  # 仍是 Box UV，交给运行期 expandBoxUv
                        r = recover_no_mirror(cube)
                        if r is None:
                            skipped_native += 1  # 已修正 / 上游原生 per-face
                            continue
                        u, v, dx, dy, dz = r
                        cube["uv"] = expand(u, v, dx, dy, dz, True)  # MIRRORED
                        fixed_cubes += 1
                        changed = True
                    walk(bone.get("children") or [])

            walk(geo.get("bones") or [])
        if changed:
            fixed_files += 1
            if not dry:
                bak = BACKUP / path.name
                if not bak.exists():
                    shutil.copy2(path, bak)
                path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), "utf-8")

    print(f"OK v102 镜像 per-face 修正{'（dry-run 未写盘）' if dry else ''}: "
          f"{fixed_cubes} 个立方体 / {fixed_files} 个 geo 文件")
    print(f"   跳过（已修正或上游原生 per-face）: {skipped_native}")
    if not dry:
        print(f"   原始备份: {BACKUP}（--restore 可还原）")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
