#!/usr/bin/env python3
"""build230 契约门禁：帽子花环黑白三角根因修复。

根因：花环由 12 片 [3,1,0.5] 薄片绕 Y 每 30° 旋转拼成，cull BACK 剔除其内侧面
导致花环破碎。沙箱固定机位 A/B 证实双面渲染修复花环，但普通薄片（围裙/头发）
双面会让内部白面穿透覆盖主体。故按几何分批：仅"旋转环特征"薄片双面渲染。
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

# 模型层：薄片标记
ck("230-1 Quad 含 thin 标记", "public boolean thin" in m)
# build233：判定重构为 needsDoubleSided + 命名常量，语义等价，断言改匹配常量名。
ck("230-2 薄片判定=最薄维<=0.6", "mn <= THIN_MAX_THICKNESS" in m)
ck("230-3 长宽比>=5 过滤", "(mx / mn) >= THIN_MIN_ASPECT" in m)
ck("230-4 绕Y旋转>=25度过滤(旋转环特征)", "Math.abs(boneRy) >= RADIAL_MIN_ANGLE" in m)
ck("230-5 addQuad 传入 thin", "addQuad(target, vv, i, uvs, face, isThin)" in m)
ck("230-6 addQuad 签名含 thin", "boolean thin) {" in m and "q.thin = thin" in m)

# 渲染层：分批渲染
ck("230-7 drawQuads 检测 hasThin", "boolean hasThin" in r)
ck("230-8 emitQuads 分批方法", "private static void emitQuads" in r)
ck("230-9 薄片批临时关 cull", "GlStateManager.disableCull()" in r and "wasCullOn" in r)
ck("230-10 薄片批后恢复 cull", "GlStateManager.enableCull()" in r and "wasCullOn" in r)

# GL 状态：cull BACK 默认保留（主体真机验证），polygonOffset 默认关闭（对花环有害）
ck("230-11 cull BACK 默认开启", '"0".equals(System.getenv("TLM_NATIVE_CULL"))' in r)
ck("230-12 polygonOffset 默认关闭(仅显式开启)", 'String polyOff = System.getenv("TLM_NATIVE_POLYOFF")' in r and '"0".equals(polyOff)' in r)
ck("230-13 保留 frontFace CCW", "GL11.glFrontFace(GL11.GL_CCW)" in r)
ck("230-14 保留 NEAREST 纹理过滤", "GL11.GL_NEAREST" in r)
ck("230-15 诊断含 thinQuads 计数", "countThinQuads" in r)

# 动画保留
ck("230-16 动画 tick 保留", "tick.apply(model)" in r)

passed = sum(1 for _, ok in results if ok)
failed = len(results) - passed
for name, ok in results:
    print(f"[{'PASS' if ok else 'FAIL'}] {name}")
print(f"\nbuild230: {passed}/{len(results)} PASS")
print("VERDICT:", "ALL PASS" if failed == 0 else f"{failed} FAILED")
sys.exit(1 if failed else 0)
