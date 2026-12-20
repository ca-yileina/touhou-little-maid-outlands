#!/usr/bin/env python3
"""build242：原生装备层审查回归门禁。

锁定本轮审查发现的两个确证 bug（build241 引入）：
  B1. renderBackpack 用 model.root.children.get(0) 应用 attachMatrix —— root 是空容器，
      children.get(0) 实测是 head(pivot y=18)，会给背包加错误的 Y 偏移。
       上游 LayerMaidBackpack 对真正的 root(恒等) translateAndRotate，是空操作。
       修复：删除这段 rootChild 矩阵。
  B2. 缺少坐下时 body.oy 下沉补偿 —— GEO 层 backpack 用 trunkOffsetY，
       原生层漏了，坐下时背包浮空。修复：读 body.posY() 相对初值的 delta 补偿。
"""
import sys
from pathlib import Path

ROOT = Path(sys.argv[sys.argv.index("--src") + 1]) if "--src" in sys.argv else Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/NativeEquipmentLayer.java"

results = []
def check(name, ok, detail):
    results.append((name, ok, detail))
    print(("  PASS " if ok else "  FAIL ") + name + ((" — " + detail) if detail else ""))

def strip_comments(s):
    import re
    s = re.sub(r"/\*.*?\*/", "", s, flags=re.S)
    s = re.sub(r"//[^\n]*", "", s)
    return s

print("=== build242 原生装备层审查回归门禁 ===")
if not SRC.exists():
    check("0. 原生装备层类存在", False, "类不存在")
else:
    raw = SRC.read_text(encoding="utf-8")
    code = strip_comments(raw)

    # B1: 不得把 rootChild(=root.children.get(0), 实测 head) 传给 attachMatrix
    # 作为背包根变换。注意 B2 的坐下补偿里允许 children.get(0) 作为 body 回退
    # （与 GEO 版 trunkOffsetY 一致），故只精确锁定 attachMatrix(rootChild 模式。
    bad_root = ("attachMatrix(rootChild" in code) or ("Matrix4f rm = model.attachMatrix" in code)
    check("B1. 背包不拿 root.children.get(0) 当根骨骼矩阵", not bad_root,
          "仍把 rootChild(head) 传给 attachMatrix 做背包根变换" if bad_root else "已移除错误的 rootChild 矩阵")

    # B2: 必须有坐下补偿（读 body 的 posY / trunkOffset / oy）
    has_comp = ("posY()" in code or "posY(" in code) and ("body" in code.lower())
    check("B2. 背包有坐下 body 位移补偿", has_comp,
          "未读到 body 位移，坐下背包会浮空" if not has_comp else "已读 body 位移补偿坐下姿态")

    # 保持：手持物骨骼矩阵、零 GEO 依赖
    check("C1. 手持物复用本帧骨骼挂点", "model.posedAttachment(name)" in code and "renderHeldItem" in code, "")
    geo_dep = "software.bernie" in code or "GeoBone" in code
    check("C2. 零 GEO 依赖", not geo_dep, "出现 GEO 依赖" if geo_dep else "")

passed = sum(1 for _, ok, _ in results if ok)
total = len(results)
print(f"\n汇总：{passed}/{total} PASS")
sys.exit(0 if passed == total else 1)
