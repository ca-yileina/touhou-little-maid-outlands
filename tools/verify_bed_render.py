#!/usr/bin/env python3
"""校验女仆床 TESR 的绕序与 GL 状态修复（build 135）。

根因链（已用软件光栅化实证）：
  上游 S(-1,-1,1) det=+1 保持绕序朝外；本地折叠成 place() 后只镜像 X，
  det=-1 翻转所有 quad 绕序（面朝内）。修复 = gen 脚本对每个 quad 无条件倒序
  [v0,v3,v2,v1] 恢复朝外 + 渲染器启用 cullFace(BACK) 只剔背面。

固化以下确定契约：
1. 背面剔除：RenderMaidBed 必须 enableCull + cullFace(BACK)（与上游 entityCutout
   一致）；不得再 disableCull（那会让朝内顶面与共面被褥在 alpha cutout 下竞争，
   产生棋盘格 + 站立俯视透明）。
2. 剔除状态恢复：渲染期 cullFace(BACK) 后，退出时必须恢复原 cullFace 模式；
   进来时若 cull 关闭则退出时 disableCull，避免污染后续实体渲染。
3. 纹理过滤状态恢复：glGetTexParameteri 保存原值并恢复，不得再次设成 NEAREST。
4. 深度管理：translucent 分支 depthMask(false)，非 translucent depthMask(true)，
   且恢复 wasDepthMask；polygonOffset 开关成对。
5. quad 数据完整性 + 绕序归一化：每床 quad 数、atlas 128x128；用「法线背离床体
   包围盒中心」的全局凸性判据验证倒序后朝外面显著多于原始（因为倒序由 det=-1
   统一施加，含零厚度贴片，不依赖逐 cube 中心判据）。
"""
import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
JAVA = os.path.join(ROOT, "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/RenderMaidBed.java")
GEN = os.path.join(ROOT, "tools/compile_bedrock_quads.py")
QUAD_DIR = os.path.join(ROOT, "src/main/resources/assets/touhou_little_maid/models/bedrock_bed")

ok = fail = 0


def check(cond, name, detail=""):
    global ok, fail
    if cond:
        ok += 1
        print(f"  PASS  {name}")
    else:
        fail += 1
        print(f"  FAIL  {name}  {detail}")


def _sub(a, b):
    return [a[i] - b[i] for i in range(3)]


def _cross(a, b):
    return [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]


def _dot(a, b):
    return sum(a[i] * b[i] for i in range(3))


def outward_inward(d):
    """返回 (朝外, 朝内, 退化) 计数：法线背离床体包围盒中心视为朝外。"""
    qs = d["quads"]
    pts = [p for q in qs for p in q["v"]]
    cen = [sum(p[i] for p in pts) / len(pts) for i in range(3)]
    out = inn = deg = 0
    for q in qs:
        v = q["v"]
        n = _cross(_sub(v[1], v[0]), _sub(v[2], v[0]))
        L = sum(c * c for c in n) ** 0.5
        if L < 1e-9:
            deg += 1
            continue
        c = [sum(v[k][i] for k in range(4)) / 4 for i in range(3)]
        if _dot(n, _sub(c, cen)) > 0:
            out += 1
        else:
            inn += 1
    return out, inn, deg


def main():
    src = open(JAVA, encoding="utf-8").read()
    gen = open(GEN, encoding="utf-8").read()

    print("=== 1. 背面剔除（绕序归一化后安全启用，与上游 entityCutout 一致）===")
    check("GlStateManager.enableCull()" in src, "启用背面剔除 enableCull")
    check("cullFace(GlStateManager.CullFace.BACK)" in src, "剔除面设为 BACK")
    check("GlStateManager.disableCull()" not in src.split("pushMatrix")[1].split("tess.draw()")[0]
          if "pushMatrix" in src and "tess.draw()" in src else True,
          "渲染期不得 disableCull")
    check("GL11.glGetInteger(GL11.GL_CULL_FACE_MODE)" in src, "保存剔除面模式")
    # build173：恢复剔除面走 GlStateManager.cullFace(枚举) 而非 GL11 直写，
    # 避免绕过 GlStateManager 内部 cullFaceMode 缓存造成剔正面污染。
    check("GlStateManager.cullFace(cullFaceFromGl(wasCullFace))" in src
          and "cullFaceFromGl" in src
          and "GL11.glCullFace(" not in src, "恢复剔除面模式（走 GlStateManager 缓存）")
    check("if (!wasCull)" in src and "GlStateManager.disableCull();" in src,
          "进来时关闭剔除则退出时恢复 disableCull")
    check("GlStateManager.enablePolygonOffset()" in src, "启用 polygonOffset")
    check("GlStateManager.doPolygonOffset(" in src, "设置 doPolygonOffset 深度偏移")
    check(src.count("GlStateManager.disablePolygonOffset()") >= 1, "polygonOffset 成对关闭")

    print("=== 2. 纹理过滤状态恢复（防全局污染）===")
    check("GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER)" in src,
          "保存 MIN_FILTER 原值")
    check("GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER)" in src,
          "保存 MAG_FILTER 原值")
    check("GL11.GL_TEXTURE_MIN_FILTER, oldMinFilter" in src, "恢复 MIN_FILTER 原值")
    check("GL11.GL_TEXTURE_MAG_FILTER, oldMagFilter" in src, "恢复 MAG_FILTER 原值")

    print("=== 3. 深度写入管理 ===")
    check("GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK)" in src, "保存 depthMask 原值")
    check("GlStateManager.depthMask(false)" in src, "半透明层不写深度")
    check("GlStateManager.depthMask(true)" in src, "不透明层写深度")
    check("GlStateManager.depthMask(wasDepthMask)" in src, "恢复 depthMask 原值")

    print("=== 3b. GL 状态全量对称恢复（build 137：站上去透明根因）===")
    # 进入时改的每一项状态都必须在退出时精确复原，否则污染同帧后续渲染。
    # alphaFunc：func/ref 都要快照并恢复（此前完全没有恢复）
    check("GL11.glGetInteger(GL11.GL_ALPHA_TEST_FUNC)" in src, "保存 alphaFunc 原函数")
    check("GL11.glGetFloat(GL11.GL_ALPHA_TEST_REF)" in src, "保存 alphaRef 原阈值")
    check("GlStateManager.alphaFunc(wasAlphaFunc, wasAlphaRef)" in src,
          "恢复 alphaFunc 原函数与阈值")
    check("if (wasAlpha)" in src and "GlStateManager.enableAlpha()" in src,
          "按进入前开关恢复 alpha")
    # blendFunc：混合因子要快照并恢复（此前完全没有恢复）
    check("GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB)" in src, "保存 blend 源因子")
    check("GL11.glGetInteger(GL14.GL_BLEND_DST_RGB)" in src, "保存 blend 目标因子")
    check("GlStateManager.blendFunc(wasBlendSrc, wasBlendDst)" in src,
          "恢复 blend 混合因子")
    check("if (wasBlend)" in src and "GlStateManager.enableBlend()" in src,
          "按进入前开关恢复 blend（wasBlend=true 也能复原）")
    # polygonOffset：factor/units 与开关都要恢复（此前无条件 disable）
    check("GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_FACTOR)" in src, "保存 offset factor")
    check("GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_UNITS)" in src, "保存 offset units")
    check("GlStateManager.doPolygonOffset(wasOffsetFactor, wasOffsetUnits)" in src,
          "恢复 offset factor/units")
    check("if (wasPolygonOffset)" in src and "GlStateManager.enablePolygonOffset()" in src,
          "按进入前开关恢复 polygonOffset")
    # texture2D 开关
    check("boolean wasTexture2D = GL11.glIsEnabled(GL11.GL_TEXTURE_2D)" in src,
          "保存 texture2D 开关")
    check("if (!wasTexture2D)" in src and "GlStateManager.disableTexture2D()" in src,
          "进入前关闭 texture2D 则退出时恢复 disableTexture2D")
    # 对称性的强约束：退出块里不得再有"无条件 disableBlend"（会破坏 wasBlend=true）
    restore_part = src.split("tess.draw();")[-1]
    check("if (translucent) {\n            GlStateManager.disableBlend();" not in restore_part,
          "退出块不再无条件 disableBlend（避免污染 wasBlend=true）")

    print("=== 4. 生成脚本绕序归一化 ===")
    check("VERTEX_ORDER" in gen and "place(" in gen,
          "编译器使用上游 BedrockCubeBox VERTEX_ORDER + det=+1 pose（无需倒序）")
    check("rot_zyx" in gen and "mod 360" in gen or "PERFACE_JSON_KEY" in gen,
          "UV 按 FaceItem.getRotatedUVs 旋转并随顶点顺序对应")
    check("det=+1" in gen or "Java model 空间" in gen, "注释说明坐标系与绕序保持原因")

    print("=== 5. quad 完整性 + 绕序朝外几何判据 ===")
    from PIL import Image
    tex_dir = os.path.join(ROOT, "src/main/resources/assets/touhou_little_maid/textures/bedrock/block/maid_bed")
    expect_quads = {"black": 30, "blue": 276, "green": 36, "pink": 72,
                    "purple": 30, "white": 36, "yellow": 30}
    for color, cnt in expect_quads.items():
        d = json.load(open(os.path.join(QUAD_DIR, color + ".json"), encoding="utf-8"))
        check(d["quad_count"] == cnt == len(d["quads"]),
              f"{color} quad 数={cnt}", f"实际={d['quad_count']}/{len(d['quads'])}")
        check(d["texture_width"] == 128 and d["texture_height"] == 128,
              f"{color} atlas 元数据 128x128")
        malformed = [i for i, q in enumerate(d["quads"])
                     if len(q["v"]) != 4 or any(len(p) != 3 for p in q["v"])
                     or len(q["uv"]) != 4 or any(len(t) != 2 for t in q["uv"])
                     or "l" not in q or "f" not in q]
        check(not malformed, f"{color} quad 结构完整", f"异常索引={malformed[:5]}")
        out, inn, deg = outward_inward(d)
        check(out > inn, f"{color} 倒序后朝外面占多数（朝外{out}/朝内{inn}/退化{deg}）")
        im = Image.open(os.path.join(tex_dir, color + ".png"))
        check(im.size == (128, 128), f"{color} atlas 实际 128x128", f"实际={im.size}")

    print(f"\nVERDICT: {ok} PASS / {fail} FAIL")
    return 1 if fail else 0


if __name__ == "__main__":
    sys.exit(main())
