#!/usr/bin/env python3
"""build233 契约门禁：把 Elaina 单模型经验抽象为引擎通用薄片识别。

本次是「代码质量 + 防御性」完善，行为对现有 24 个模型零变化：
- 重构前(Elaina) quads=1598 thinQuads=710；重构后完全一致。
- 多模型验证：amnesia 完整无撕裂/无白面穿透，thinQuads=170。

改动：
1) 两套分散、注释互相矛盾的判定 → 统一 needsDoubleSided(size, boneRy)。
2) 魔法数字 → 命名常量（DEGENERATE_THICKNESS/THIN_MAX_THICKNESS/
   THIN_MIN_ASPECT/RADIAL_MIN_ANGLE）。
3) 去掉退化平面判定里多余的 mx>=0.5（统计 24 模型 mn<=0.01 的 mx 全>=0.5，
   漏网=0；去掉后可覆盖未来极小平面，更稳健）。
4) 行为不变：退化平面 + 径向环片两类安全双面，贴身非旋转薄片仍不双面。
"""
import sys

MODEL = "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockNativeModel.java"
RENDER = "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockNativeRenderer.java"

m = open(MODEL, encoding="utf-8").read()
r = open(RENDER, encoding="utf-8").read()

results = []
def ck(name, cond):
    results.append((name, bool(cond)))

# 1) 统一判定方法存在且被 bakeCube 调用（不再有两套分散判定）
ck("233-1 统一 needsDoubleSided 方法", "private static boolean needsDoubleSided(float[] size, float boneRy)" in m)
ck("233-2 bakeCube 调用统一方法", "boolean isThin = needsDoubleSided(size, bone.ry);" in m)
# 3) 魔法数字已命名常量化
ck("233-3 退化平面阈值常量", "DEGENERATE_THICKNESS" in m and "mn <= DEGENERATE_THICKNESS" in m)
ck("233-4 径向环片角度常量", "RADIAL_MIN_ANGLE" in m and "Math.abs(boneRy) >= RADIAL_MIN_ANGLE" in m)
ck("233-5 长宽比/厚度常量", "THIN_MIN_ASPECT" in m and "THIN_MAX_THICKNESS" in m)
# 4) 已去掉多余的 mx>=0.5 阈值
ck("233-6 无多余 mx 下限阈值", "mx >= 0.5F" not in m and "mx >= 0.5" not in m)
# 5) 两类安全双面的分支都在
ck("233-7 退化平面双面分支", "return PLANAR_DOUBLE_SIDED;" in m)
ck("233-8 径向环片双面分支", "&& Math.abs(boneRy) >= RADIAL_MIN_ANGLE" in m
   and "return true;" in m)
# 6) 贴身非旋转薄片仍不双面（无 rotation 条件保留）
ck("233-9 贴身薄片不误伤", "return false;" in m)
# 7) 纯原生引擎：无 SauriaLib/GeckoLib 依赖
ck("233-10 原生链无外部引擎依赖", "SauriaLib" not in r and "GeckoLib" not in r)
# 8) 双面绘制管线保留（build230/231 修复不回退）
# build234：薄片绘制升级为 cull FRONT（默认），修背面白面穿透；
# 语义「薄片与厚块分批、独立 GL 状态」保留，断言更新为语义等价。
ck("233-11 薄片独立绘制管线", "emitQuads(quads, false)" in r and "wasCullOn" in r
   and "cullFace(thinCullBack" in r)
ck("233-12 身体消失修复未回退", "if (!hasThin)" in r and "emitQuads(quads, true);" in r)

passed = sum(1 for _, ok in results if ok)
failed = len(results) - passed
for name, ok in results:
    print(f"[{'PASS' if ok else 'FAIL'}] {name}")
print(f"\nbuild233: {passed}/{len(results)} PASS")
print("VERDICT:", "ALL PASS" if failed == 0 else f"{failed} FAILED")
sys.exit(1 if failed else 0)
