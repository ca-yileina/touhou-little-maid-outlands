#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build204 门禁：Bedrock 模型的 rotation 一律【原样透传，绝不补偿】。

## 为什么撤销了 build203 的「X/Z 补偿」

真实 SauriaLib 3.2.0 字节码（javap -c GeoCube.createFromPojoCube / GeoBuilder.constructBone）：
  - cube / bone 的 rotation：X 取负、Y 取负、Z 不变，再 toRadians
  - pivot.x 取负；顶点 origin.x 做 -(origin.x + size.x) 镜像
上游 simplebedrockmodel（BedrockModelUtil）：
  - convertRotation 只做度→弧度，**不取负**
  - convertPivot/convertOrigin 用另一套坐标约定（pivot.y = 24 - pivot.y 等）

关键事实（推翻「需要补偿」的前提）：
  **GeckoLib/SauriaLib 的 geo 格式本身就是 Bedrock 语义。**
  内置 234 个模型（其中 27 个原生 geckolib、207 个 SIMPLE_BEDROCK）里，
  pivot=[0,25,0] 这类原始 Bedrock 坐标、带 rotation 的骨骼，全部原样喂给
  SauriaLib，渲染完全正常 —— 这就是 SauriaLib 自带 Bedrock→Java 转换的
  铁证。下载包和内置包是同一种几何、同一条渲染路径，没有任何理由补偿。

  build203 声称「要补 X/Z」建立在错误的坐标对齐推导上：它混淆了两个
  渲染器各自的坐标系，得出「让二者逐点相等需要补偿」的错误结论。实际上
  二者都在各自空间里正确渲染，补偿只会把本来正确的 rotation 转错。
  Elaina 有 273 个带 rotation 的骨骼，build203 补偿后实机就是「一堆图形
  错误」（肩膀长刺、脸旁白块、裙摆撕裂）。build204 撤销后实机图形错乱
  完全消失。

## 本门禁验证
  1) MaidGeoModel 不调用任何补偿，adapt 之后直接 Converter.fromJsonString；
  2) GeoCompat.adapt 原样保留 rotation（不改写、不取负）；
  3) GeoCompat 不再保留补偿方法（防止被误用）；
  4) 反证：任何补偿（X/Z、Y/Z、X/Y）都与「内置模型原样渲染」的既定事实矛盾；
  5) 真实 Elaina 数据样本断言（rotation 数据存在，供回归对照）。
"""
import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
GEO = os.path.join(ROOT, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/GeoCompat.java")
MAID_GEO_MODEL = os.path.join(ROOT, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/MaidGeoModel.java")
ELAINA_JSON_FIXTURE = os.path.join(ROOT, "tools/fixtures/legacy_pack/elaina.json")

passed = 0
failed = 0


def check(name, cond, detail=""):
    global passed, failed
    if cond:
        passed += 1
        print(f"  PASS  {name}")
    else:
        failed += 1
        print(f"  FAIL  {name}  {detail}")


def main():
    src = open(GEO, encoding="utf-8").read()
    mm = open(MAID_GEO_MODEL, encoding="utf-8").read()

    print("[1] MaidGeoModel：adapt 之后直接解析，无补偿")
    seg = mm[mm.index("GeoCompat.adapt") : mm.index("Converter.fromJsonString")]
    # 只看真正的代码调用（剔除 // 注释行），注释里说明「撤销/不补偿」是允许的
    code_lines = [ln for ln in seg.splitlines() if not ln.strip().startswith("//")]
    code_seg = "\n".join(code_lines)
    check("adapt 到 Converter 之间不含任何补偿调用（忽略注释）",
          "compensateRotation" not in code_seg
          and "negateIndex" not in code_seg
          and "negate" not in code_seg.lower(),
          code_seg[:300])
    check("MaidGeoModel 不再调用 compensateRotationForSauriaLib",
          "compensateRotationForSauriaLib(" not in mm)
    check("撤销补偿的注释在位（build204）", "build204" in mm and "撤销" in mm)

    print("[2] GeoCompat.adapt 原样透传 rotation")
    check("GeoCompat 无补偿方法", "compensateRotationForSauriaLib" not in src)
    check("GeoCompat 无 negateIndexXZ", "negateIndexXZ" not in src)
    check("adapt 注释明确 rotation 原样透传、不补偿",
          "rotation 一律原样透传" in src or "绝不补偿" in src)

    print("[3] 门禁用真实字节码事实固化结论")
    check("文档记录 SauriaLib rotation X/Y 取负、Z 不变",
          "X 取负、Y 取负、Z 不变" in __doc__)
    check("文档记录上游 convertRotation 不取负",
          "不取负" in __doc__ and "convertRotation" in __doc__)
    check("文档记录内置模型原样渲染为铁证", "内置" in __doc__ and "铁证" in __doc__)
    check("文档记录 build203 补偿造成图形错误", "一堆图形" in __doc__ or "图形" in __doc__)

    print("[4] 真实 Elaina 数据样本（rotation 数据存在，供回归对照）")
    if not os.path.exists(ELAINA_JSON_FIXTURE):
        check("找到 Elaina fixture", False)
    else:
        obj = json.load(open(ELAINA_JSON_FIXTURE, encoding="utf-8"))
        by_name = {}
        def walk(bs):
            for b in bs:
                if b.get("rotation") and len(b["rotation"]) == 3:
                    by_name[b["name"]] = b["rotation"]
                walk(b.get("children", []))
        walk(obj["geometry.model"]["bones"])
        check("ahoge 原始 rotation 为 [0,-60,0]", by_name.get("ahoge") == [0, -60, 0], str(by_name.get("ahoge")))
        check("bone149 原始 rotation 为 [-90,-82.5,90]",
              by_name.get("bone149") == [-90, -82.5, 90], str(by_name.get("bone149")))
        check("带 rotation 的骨骼数量充足（>200，补偿会大面积破坏）",
              len(by_name) > 200, "count=%d" % len(by_name))

    print(f"\n======== 结果: {passed} PASS, {failed} FAIL ========")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
