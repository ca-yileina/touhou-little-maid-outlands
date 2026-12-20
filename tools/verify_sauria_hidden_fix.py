#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build200 门禁：证明「第三方皮肤 hidden 字段导致整模型解析失败」根因存在且已修。

## 背景（真机 + 反编译双重证据）
用户反馈「其他皮肤的根本性问题没解决」。排查发现：
  - SauriaLib 3.2.0 的 Converter 用 shaded Jackson，ObjectMapper 未关闭
    FAIL_ON_UNKNOWN_PROPERTIES（默认 true）；
  - 它的 Bone POJO 有 neverRender、没有 hidden；
  - 因此任何带 "hidden" 字段的第三方模型 JSON 在 Converter.fromJsonString 时
    抛 UnrecognizedPropertyException → 整份几何解析失败 → 回落内置模型，
    玩家看到缺手臂/缺下半身/贴图错位。上游 26.1 用 Gson 静默忽略 hidden，
    所以同一个包在上游正常。

## 本门禁验证三件事
  1. 运行时（Java 探针）：原始带 hidden 的 JSON 在 SauriaLib 解析必须 FAIL；
     删除 hidden 后必须 OK（证明根因与修复方向）。
  2. 源码契约：GeoCompat.stripUnsupported 必须显式 remove("hidden")。
  3. 全加载路径：MaidGeoModel / DynamicGeoStore 都经过 GeoCompat.adapt。

退出码：0 = 全过；1 = 有断言失败。
"""
from __future__ import annotations

import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
JAR = ROOT / "libs" / "SauriaLib-3.2.0-outlands-test.jar"
PROBE_SRC = ROOT / "tools" / "SauriaHiddenProbe.java"

_pass = 0
_fail = 0


def check(name: str, cond: bool, detail: str = "") -> None:
    global _pass, _fail
    if cond:
        _pass += 1
        print(f"  PASS  {name}" + (f"  {detail}" if detail else ""))
    else:
        _fail += 1
        print(f"  FAIL  {name}" + (f"  {detail}" if detail else ""))


def java_probe() -> dict[str, str]:
    """在临时目录编译并运行探针，避免工作目录里残留 class 干扰。"""
    with tempfile.TemporaryDirectory() as td:
        td_path = Path(td)
        shutil.copy(PROBE_SRC, td_path / "SauriaHiddenProbe.java")
        javac = subprocess.run(
            ["javac", "-cp", str(JAR), "-d", str(td_path),
             str(td_path / "SauriaHiddenProbe.java")],
            capture_output=True, text=True, cwd=td)
        if javac.returncode != 0:
            print("  [javac stderr]", javac.stderr[:500])
            return {}
        run = subprocess.run(
            ["java", "-cp", f"{JAR}:{td_path}", "SauriaHiddenProbe"],
            capture_output=True, text=True, cwd=td)
        out: dict[str, str] = {}
        for line in run.stdout.splitlines():
            if "=" in line:
                k, v = line.split("=", 1)
                out[k.strip()] = v.strip()
        return out


def main() -> int:
    print("=== build200 门禁：SauriaLib hidden 根因与修复 ===")

    check("SauriaLib jar 存在", JAR.exists())

    res = java_probe()
    check("探针成功运行（拿到解析结果）", bool(res), str(res))
    check("根因成立：带 hidden 的 JSON 在 SauriaLib 解析 FAIL",
          res.get("RAW_WITH_HIDDEN") == "FAIL",
          f"实际={res.get('RAW_WITH_HIDDEN')}")
    check("修复有效：删除 hidden 后 JSON 解析 OK",
          res.get("STRIPPED_NO_HIDDEN") == "OK",
          f"实际={res.get('STRIPPED_NO_HIDDEN')}")

    # 源码契约
    geo = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/GeoCompat.java").read_text(encoding="utf-8")
    check("GeoCompat.stripUnsupported 删除 hidden",
          'obj.remove("hidden")' in geo)
    check("GeoCompat.stripUnsupported 仍删除 uv_rotation",
          'obj.remove("uv_rotation")' in geo)
    check("stripUnsupported 在 adapt 主流程被调用",
          "stripUnsupported(root)" in geo)

    # 全加载路径
    mm = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/MaidGeoModel.java").read_text(encoding="utf-8")
    ds = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/DynamicGeoStore.java").read_text(encoding="utf-8")
    check("MaidGeoModel 经 GeoCompat.adapt", "GeoCompat.adapt" in mm)
    check("DynamicGeoStore 经 GeoCompat.adapt", "GeoCompat.adapt" in ds)

    # 取证相机朝向修复契约
    au = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/AutoShot.java").read_text(encoding="utf-8")
    check("取证相机 camYaw=yaw（不再 +180）",
          "camYaw = yaw;" in au)
    check("女仆面朝相机 rotationYaw=yaw+180",
          "m.rotationYaw = yaw + 180.0F;" in au)
    check("女仆每 tick 钳制渲染朝向", "pinShowcaseMaids" in au)
    check("家具移到女仆后方避免遮挡", "fx * 3.2D" in au and "fx * 6.0D" in au)

    total = _pass + _fail
    print(f"\n结果：{_pass}/{total} PASS, {_fail} FAIL")
    return 1 if _fail else 0


if __name__ == "__main__":
    sys.exit(main())
