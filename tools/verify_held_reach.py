#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""手持物「真实落点」门禁：直接跑 SauriaLib 的 MatrixStack 算物品原点。

为什么要这个脚本
----------------
``LayerMaidEquipment`` 的手持链路有三层容易出错的地方：

1. ``moveToPivot`` / ``moveBackFromPivot`` 必须只对**祖先**骨骼成对调用，
   最后一根要停在 pivot。若照抄 ``renderRecursively`` 全成对，矩阵平移恒为 0，
   物品会画到模型原点（脚底）。
2. SauriaLib 是 y-up，上游 26.1 是 y-down，``HELD_ARM_Z`` 的符号必须相反。
3. 定位骨骼（``*PositioningBone`` / ``*Locator`` / ``*Hand``）的 pivot 就是手心，
   普通手臂骨骼（``armRight``）的 pivot 是肩关节，两者偏移量不同。

这三条都**无法从源码字面判断对错**（历史上 v117 / v151 各错过一次），
所以这里用真实 ``MatrixStack`` + 真实 geo 骨骼链算一遍落点，按几何断言。

依赖
----
需要 SauriaLib、vecmath、含 LWJGL2 Quaternion 的 outlands jar，以及 JDK 25。
任一缺失就打印 SKIP 并以 0 退出 —— 这是本地门禁，不该因为环境缺件阻断 CI。
"""
from __future__ import annotations

import json
import os
import re
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LAYER = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/LayerMaidEquipment.java"
WINE_FOX = ROOT / "src/main/resources/assets/geckolib/geo/winefox.json"
SAURIA = ROOT / "libs/SauriaLib-3.2.0-outlands-test.jar"

# 落点容差（格）。区间取「手心附近」，允许 ±0.1 格给不同模型的 pivot 差异。
EXPECT = {
    "GECKO RightHand": (0.85, 1.12),
    "BEDROCK armRight": (0.42, 0.72),
    "BEDROCK 定位骨骼": (0.52, 0.82),
}


def find_jdk() -> str | None:
    """找能读 class major 69 的 JDK。

    注意不能直接信 ``JAVA_HOME``：本机它可能指向 JDK17，而 SauriaLib 是
    Java25 产物（major 69），旧 javac 会报 ``wrong version 69.0, should be 64.0``。
    所以先扫 ``/opt/env/jdk-25*``，再退回 JAVA_HOME，并校验版本。
    """
    cands: list[Path] = []
    if Path("/opt/env").is_dir():
        cands += sorted(Path("/opt/env").glob("jdk-2[5-9]*"))
    if os.environ.get("JAVA_HOME"):
        cands.append(Path(os.environ["JAVA_HOME"]))
    for c in cands:
        javac = c / "bin/javac"
        if not javac.is_file():
            continue
        try:
            r = subprocess.run([str(javac), "-version"], capture_output=True, text=True, timeout=30)
            blob = (r.stdout or "") + (r.stderr or "")
            m = re.search(r"javac\s+(\d+)", blob)
            if m and int(m.group(1)) >= 25:
                return str(c)
        except Exception:
            continue
    return None


def find_jar(patterns: list[str], roots: list[Path]) -> Path | None:
    for root in roots:
        if not root.is_dir():
            continue
        for pat in patterns:
            hits = sorted(root.rglob(pat))
            if hits:
                return hits[0]
    return None


def locate_deps() -> tuple[Path, Path] | None:
    """返回 (vecmath, outlands)。outlands 需含 org/lwjgl/util/vector/Quaternion。"""
    if not SAURIA.is_file():
        return None
    roots = [Path("/opt/env/gradle-home"), Path.home() / ".gradle"]
    vec = find_jar(["vecmath-*.jar"], roots)
    if vec is None:
        return None
    out = None
    for root in roots:
        if not root.is_dir():
            continue
        for jar in root.rglob("outlands-*-srg.jar"):
            try:
                with __import__("zipfile").ZipFile(jar) as z:
                    if "org/lwjgl/util/vector/Quaternion.class" in z.namelist():
                        out = jar
                        break
            except Exception:
                continue
        if out:
            break
    if out is None:
        return None
    return vec, out


def hand_chain() -> list[tuple[str, list[float]]]:
    """从 winefox.json 取 RightHand → 根的骨骼链（含 name + pivot）。"""
    d = json.loads(WINE_FOX.read_text("utf-8"))
    bones: dict[str, dict] = {}

    def walk(bs):
        for b in bs:
            bones[b.get("name")] = b
            walk(b.get("children", []))

    for g in d["minecraft:geometry"]:
        walk(g.get("bones", []))
    cur = bones.get("RightHand")
    if cur is None:
        return []
    chain = []
    seen = set()
    while cur is not None and cur.get("name") not in seen:
        seen.add(cur.get("name"))
        chain.insert(0, (cur["name"], list(cur.get("pivot", [0, 0, 0]))))
        cur = bones.get(cur.get("parent")) if cur.get("parent") else None
    return chain


JAVA_SRC = r"""
import software.bernie.geckolib3.geo.render.built.GeoBone;
import software.bernie.geckolib3.util.MatrixStack;
import javax.vecmath.Matrix4f;

public class HeldReach {
    static GeoBone bone(String n, double px, double py, double pz) {
        GeoBone b = new GeoBone(); b.setModelRendererName(n);
        // GeoBuilder.constructBone: rotationPoint = (-pivot.x, +pivot.y, +pivot.z)
        b.rotationPointX = (float) -px; b.rotationPointY = (float) py; b.rotationPointZ = (float) pz;
        return b;
    }
    /** 产品 handFrame 的算法：祖先骨骼回退，最后一根停在 pivot。 */
    static Matrix4f frame(GeoBone[] ch) {
        MatrixStack ms = new MatrixStack();
        for (int i = 0; i < ch.length; i++) {
            GeoBone b = ch[i];
            ms.translate(b); ms.moveToPivot(b); ms.rotate(b); ms.scale(b);
            if (i < ch.length - 1) ms.moveBackFromPivot(b);
        }
        return new Matrix4f(ms.getModelMatrix());
    }
    static Matrix4f tr(float x, float y, float z) {
        Matrix4f m = new Matrix4f(); m.setIdentity(); m.m03 = x; m.m13 = y; m.m23 = z; return m;
    }
    static void out(String tag, Matrix4f base, Matrix4f local) {
        Matrix4f f = new Matrix4f(base); f.mul(local);
        System.out.printf("RESULT|%s|%.5f|%.5f|%.5f%n", tag, f.m03, f.m13, f.m23);
    }
    public static void main(String[] a) {
        // 1) GECKO：真实 winefox RightHand 链 + 上游 (0,-0.0625,-0.1) + Rx(-90)
        GeoBone[] gecko = new GeoBone[]{
__GECKO_CHAIN__
        };
        Matrix4f g = new Matrix4f(); g.setIdentity();
        g.mul(tr(0f, -0.0625f, -0.1f));
        Matrix4f gx = new Matrix4f(); gx.rotX((float) Math.toRadians(-90)); g.mul(gx);
        out("GECKO RightHand", frame(gecko), g);

        // 2) BEDROCK 普通手臂：armRight pivot 17.5px（145/204 个模型的主流值）
        GeoBone[] arm = new GeoBone[]{
            bone("Root",0,0,0), bone("AllBody",0,25,0), bone("UpBody",0,19.7,0),
            bone("UpperBody",0,23.9644,0), bone("armRight",-3,17.5,0)
        };
        Matrix4f l1 = new Matrix4f(); l1.setIdentity();
        Matrix4f rx = new Matrix4f(); rx.rotX((float) Math.toRadians(-90)); l1.mul(rx);
        Matrix4f ry = new Matrix4f(); ry.rotY((float) Math.toRadians(180)); l1.mul(ry);
        l1.mul(tr(1f/16f, 0.125f, 0.525f));   // ← 符号是产品契约，见 HELD_ARM_Z
        out("BEDROCK armRight", frame(arm), l1);

        // 3) BEDROCK 定位骨骼：pivot 就是手心（9.5px）
        GeoBone[] pos = new GeoBone[]{
            bone("Root",0,0,0), bone("AllBody",0,25,0), bone("UpBody",0,19.7,0),
            bone("UpperBody",0,23.9644,0), bone("armRight",-3,17.5,0),
            bone("armRightPositioningBone",-3,9.5,0)
        };
        Matrix4f l2 = new Matrix4f(); l2.setIdentity();
        Matrix4f rx2 = new Matrix4f(); rx2.rotX((float) Math.toRadians(-90)); l2.mul(rx2);
        Matrix4f ry2 = new Matrix4f(); ry2.rotY((float) Math.toRadians(180)); l2.mul(ry2);
        l2.mul(tr(0f, 0.125f, -0.0625f));
        out("BEDROCK 定位骨骼", frame(pos), l2);
    }
}
"""


def main() -> int:
    print("=== 手持物真实落点门禁（SauriaLib MatrixStack）===\n")

    layer = LAYER.read_text("utf-8") if LAYER.is_file() else ""
    if "if (i < chain.size() - 1)" not in layer:
        print("  FAIL 祖先骨骼才回退 moveBackFromPivot（矩阵平移会归零）")
        return 1
    m = re.search(r"HELD_ARM_Z\s*=\s*(-?[\d.]+)F", layer)
    if not m:
        print("  FAIL 找不到 HELD_ARM_Z 常量")
        return 1
    arm_z = float(m.group(1))
    if abs(arm_z - 0.525) > 1e-6:
        print(f"  FAIL HELD_ARM_Z={arm_z}，y-up 空间应为 +0.525（上游 -0.525 是 y-down）")
        return 1
    print("  OK   LayerMaidEquipment 契约：最后一根停在 pivot，HELD_ARM_Z=+0.525")

    jdk = find_jdk()
    deps = locate_deps()
    if jdk is None or deps is None:
        print("  SKIP 缺少 JDK25 / vecmath / outlands-srg，跳过真实落点实测")
        print("\n=== 合计 1 通过 / 0 失败 / 1 SKIP ===")
        return 0
    vec, out = deps
    cp = os.pathsep.join([str(SAURIA), str(vec), str(out)])

    chain = hand_chain()
    if not chain:
        print("  FAIL winefox.json 里找不到 RightHand 骨骼链")
        return 1
    lines = ",\n".join(
        '            bone("%s",%sf,%sf,%sf)' % (n, f"{p[0]:.5f}", f"{p[1]:.5f}", f"{p[2]:.5f}")
        for n, p in chain
    )
    src = JAVA_SRC.replace("__GECKO_CHAIN__", lines)

    with tempfile.TemporaryDirectory() as td:
        tdp = Path(td)
        (tdp / "HeldReach.java").write_text(src, "utf-8")
        r = subprocess.run([f"{jdk}/bin/javac", "-nowarn", "-cp", cp, "-d", str(tdp / "out"),
                            str(tdp / "HeldReach.java")],
                           capture_output=True, text=True, timeout=120)
        if r.returncode != 0:
            print("  FAIL 探针编译失败（classpath 变更？）")
            print((r.stderr or "").strip()[:400])
            return 1
        r = subprocess.run([f"{jdk}/bin/java", "-cp", f"{cp}{os.pathsep}{tdp / 'out'}", "HeldReach"],
                           capture_output=True, text=True, timeout=120)
        if r.returncode != 0:
            print("  FAIL 探针运行失败")
            print((r.stderr or "").strip()[:400])
            return 1

    passed = 1
    failed = 0
    for line in r.stdout.splitlines():
        if not line.startswith("RESULT|"):
            continue
        _, tag, x, y, z = line.split("|")
        x, y, z = float(x), float(y), float(z)
        lo, hi = EXPECT[tag]
        ok = lo <= y <= hi and abs(x) < 0.45 and abs(z) < 0.35
        mark = "OK  " if ok else "FAIL"
        if ok:
            passed += 1
        else:
            failed += 1
        exp = f"期望 y∈[{lo},{hi}]"
        print(f"  {mark} {tag} 落点=({x:.3f}, {y:.3f}, {z:.3f})  {exp}")

    print(f"\n=== 合计 {passed} 通过 / {failed} 失败 ===")
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
