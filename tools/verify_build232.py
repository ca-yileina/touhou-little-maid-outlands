#!/usr/bin/env python3
"""build232 契约门禁：原生引擎内修复「裙子白色三角撕裂」，对齐上游纯红裙。

根因：裙摆 [6,11,0]、白围裙 [2,11,0]、头发丝、睫毛都是「厚度为 0 的纯平面
cube」。厚度 0 时一个 cube 有两个顶点重合、UV 不同的面，一个透明、一个贴图。
cull BACK 只留朝相机的那一面，被剔的裙片消失 → 裙子出现白色三角撕裂、露内层
（用户 17562 图之前的反馈）。SauriaLib 权威做法：两面全画 + alpha test 剔除
透明面，只留贴图面 → 完整纯红裙。

修复：在 bakeCube 中把 thickness-0 平面也标记为 thin（isThin=true），
复用 drawQuads 已有的「关 cull 双面绘制 + alpha test」管线。保持纯原生引擎，
不引入 SauriaLib/GeckoLib。回退开关 TLM_NATIVE_PLANAR=0 仅供 A/B 取证。

取证证据：planar-ab-final：old thinQuads=128（撕裂）/ new thinQuads=710（纯红裙），
唯一变量 TLM_NATIVE_PLANAR，其余 GL 状态/几何/机位全同。
"""
import sys

MODEL = "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockNativeModel.java"
RENDER = "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockNativeRenderer.java"

m = open(MODEL, encoding="utf-8").read()
r = open(RENDER, encoding="utf-8").read()
r += open(RENDER.replace("bedrock/BedrockNativeRenderer.java", "MaidRenderState.java"), encoding="utf-8").read()

results = []
def ck(name, cond):
    results.append((name, bool(cond)))

# build233 起判定重构为 needsDoubleSided（语义等价），断言改为验证方法存在与调用。
# 1) 厚度 0 平面判定：DEGENERATE_THICKNESS 阈值 + 方法内命中
ck("232-1 厚度0平面判定存在", "DEGENERATE_THICKNESS" in m
   and "mn <= DEGENERATE_THICKNESS" in m)
# 2) 退化平面命中时双面（方法返回 true）
ck("232-2 planar 标记双面", "needsDoubleSided" in m and "PLANAR_DOUBLE_SIDED" in m
   and "return PLANAR_DOUBLE_SIDED;" in m)
# 3) 回退开关 TLM_NATIVE_PLANAR（仅 A/B 用，默认开启）
ck("232-3 PLANAR 回退开关", 'TLM_NATIVE_PLANAR' in m and '!"0".equals' in m)
# 4) 旋转环薄片原逻辑仍在（花环不被破坏）
ck("232-4 旋转环薄片逻辑保留", "RADIAL_MIN_ANGLE" in m and "boneRy" in m)
# 5) 薄片绘制管线：build234 从「关 cull 双面」改为独立 cull（默认 FRONT，
#    解决背面白面穿透）；语义不变：薄片单独一批、靠 alpha test 剔透明面。
#    双面态保留为 TLM_NATIVE_THIN_DOUBLE=1 回退，供 A/B 取证。
ck("232-5 薄片独立管线 + 双面回退保留", "wasCullOn && !thinDouble" in r
   and "GlStateManager.disableCull();" in r and "TLM_NATIVE_THIN_DOUBLE" in r
   and "GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1F)" in r)
# 6) 没有误加单面筛选（会导致白围裙/贴图面选错消失）
ck("232-6 无单面筛选副作用", "planarFace" not in m and "zeroDim" not in m)
# 7) 仍走纯原生渲染链：不引入 SauriaLib/GeckoLib 到原生渲染器
ck("232-7 原生链无 SauriaLib 依赖", "SauriaLib" not in r and "GeckoLib" not in r)
# 8) build231 身体消失修复仍在（不回退）
ck("232-8 身体消失修复未回退", "if (!hasThin)" in r and "emitQuads(quads, true);" in r
   and "emitQuads(quads, true);  // true=只画厚块" in r)

passed = sum(1 for _, ok in results if ok)
failed = len(results) - passed
for name, ok in results:
    print(f"[{'PASS' if ok else 'FAIL'}] {name}")
print(f"\nbuild232: {passed}/{len(results)} PASS")
print("VERDICT:", "ALL PASS" if failed == 0 else f"{failed} FAILED")
sys.exit(1 if failed else 0)
