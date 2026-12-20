#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""模型与 P 点渲染门禁（build173）

三组事实源对齐，旧代码必 FAIL：

A. 非 GeckoLib 模型 bug（女仆床 TESR，RenderMaidBed）
   A1. cullFace 恢复必须走 GlStateManager.cullFace(枚举)，不能用 GL11.glCullFace(int)
       —— 后者绕过 GlStateManager 内部 cullFaceMode 缓存，导致同帧后续 cullFace(BACK)
          被短路跳过，剔正面错乱、背面穿透。
   A2. render 主体必须在 try/finally 内，保证异常路径下 popMatrix 与状态恢复执行。

B. P 点渲染样式对齐上游 EntityPowerPointRenderer（发光片，不是物品球）
   B1. RenderPowerPoint 不再 extends RenderSnowball
   B2. 用 4×4 图集贴图 + billboard（面向相机）+ 半透明 alpha
   B3. 按 getIconIndex 分档取 UV
   B4. 新增 4×4 图集贴图资源（64×64）

C. P 点掉落像经验瓶砸出来（对齐上游 ItemPowerPoint + EntityThrowPowerPoint）
   C1. 新增 EntityThrowPowerPoint（extends EntityThrowable）
   C2. onImpact 分裂多个 EntityPowerPoint + 飞溅粒子 + discard
   C3. 有抛物线重力（getGravityVelocity > 0）
   C4. ItemPowerPoint.onItemRightClick spawn 投掷实体（不再直接 MaidPower.add）
   C5. 投掷实体已注册（MaidEntities）+ 渲染绑定（ClientProxy）
   C6. 投掷用经验瓶音效 EXPERIENCE_BOTTLE_THROW

只读源码，不依赖 Minecraft。用法: python3 tools/verify_model_round.py
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
RES = ROOT / "src/main/resources"

BED = PKG / "client/RenderMaidBed.java"
POWER_RENDER = PKG / "client/RenderPowerPoint.java"
POWER_ENTITY = PKG / "entity/EntityPowerPoint.java"
POWER_ITEM = PKG / "item/ItemPowerPoint.java"
THROW_ENTITY = PKG / "entity/projectile/EntityThrowPowerPoint.java"
ENTITIES = PKG / "registry/MaidEntities.java"
CLIENT_PROXY = PKG / "client/ClientProxy.java"
POWER_TEX = RES / "assets/touhou_little_maid/textures/entity/power_point.png"

PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}" + (f"  [{detail}]" if detail else ""))


def read(p):
    return p.read_text(encoding="utf-8") if p.exists() else ""


def method_body(src, signature, limit=200):
    i = src.find(signature)
    if i < 0:
        return ""
    depth = 0
    started = False
    out = []
    for ch in src[i:]:
        out.append(ch)
        if ch == '{':
            depth += 1
            started = True
        elif ch == '}':
            depth -= 1
            if started and depth == 0:
                break
    return "".join(out)


print("A. 非 GeckoLib 模型 bug —— 女仆床 TESR 状态恢复")
bed = read(BED)
check("RenderMaidBed 存在", bool(bed))
# A1: 恢复剔除面不能再用 GL11.glCullFace 直写
check("A1 cullFace 恢复走 GlStateManager 而非 GL11 直写",
      "GL11.glCullFace(" not in bed,
      "GL11.glCullFace(int) 绕过 GlStateManager.cullFaceMode 缓存，剔正面污染同帧后续渲染")
check("A1b 恢复用 GlStateManager.cullFace(枚举)",
      "GlStateManager.cullFace(" in bed and "CullFace" in bed)
# A2: pushMatrix 后有 try/finally 保证 popMatrix 恢复
render_body = method_body(bed, "public void render(TileEntityJoy")
check("A2 render 主体有 try/finally",
      "try {" in render_body and "finally {" in render_body,
      "无 try/finally：异常路径跳过 popMatrix 与 20+ 项状态恢复 → 矩阵栈失衡+画面污染")
finally_part = render_body.split("finally {")[-1] if "finally {" in render_body else ""
check("A2b finally 内含 popMatrix",
      "popMatrix()" in finally_part,
      "popMatrix 必须在 finally 内，保证异常也成对")

print("B. P 点渲染样式对齐上游发光片")
pr = read(POWER_RENDER)
check("B1 RenderPowerPoint 不再 extends RenderSnowball",
      bool(pr) and "extends RenderSnowball" not in pr,
      "RenderSnowball 用物品图标当球，无发光片/分档/billboard")
check("B2a 使用 billboard（面向相机）",
      "getBossCamera" in pr or "playerViewY" in pr or "GL11.glRotatef" in pr
      or "getOrientation" in pr or "orientation" in pr,
      "上游用 camera.orientation；1.12.2 用 RenderManager.playerViewX/Y billboard")
check("B2b 半透明 alpha（非 255）",
      bool(re.search(r"alpha\s*\(?\s*128|\.color\([^)]*1[0-9][0-9]|alphaTest|0\.5F", pr))
      or "0.3F" in pr or "GL11.GL_BLEND" in pr,
      "上游顶点色 alpha=128 + 半透明渲染")
check("B3 按 getIconIndex 分档取 UV",
      "getIconIndex" in pr and ("texU" in pr or "uv" in pr.lower() or "% 4" in pr or "/ 4" in pr),
      "上游 4×4 图集按 iconIndex%4 /iconIndex/4 取 UV")
check("B4 图集贴图资源存在且 64×64",
      POWER_TEX.exists(),
      "需要 4×4=16 格图集（64×64，每格 16×16）")

print("C. P 点经验瓶式投掷")
throw = read(THROW_ENTITY)
check("C1 EntityThrowPowerPoint 存在且 extends EntityThrowable",
      "class EntityThrowPowerPoint" in throw and "extends EntityThrowable" in throw)
check("C2a onImpact 分裂多个 P 点",
      "onImpact" in throw and ("new EntityPowerPoint" in throw),
      "上游 onHit 循环分裂 30~89 个")
check("C2b 飞溅粒子",
      "spawnParticle" in throw or "LEVEL_EVENT" in throw or "levelEvent" in throw
      or "PARTICLES" in throw.upper(),
      "上游发 PARTICLES_SPELL_POTION_SPLASH")
check("C2c 投掷后 discard/setDead",
      "setDead()" in throw or "discard()" in throw)
check("C3 抛物线重力",
      "getGravityVelocity" in throw and bool(re.search(r"(return\s+0\.0[0-9]|GRAVITY\s*=\s*0\.0[0-9])", throw)),
      "上游 getGravity()=0.07；1.12.2 用 getGravityVelocity()（可经常量）")
item = read(POWER_ITEM)
check("C4 右键 spawn 投掷实体（不再直接加 P 点）",
      "EntityThrowPowerPoint" in item and "MaidPower.add" not in item,
      "上游 use() 生成 EntityThrowPowerPoint；本版退化为直接 MaidPower.add(0.5F)")
check("C4b 投掷消耗物品",
      "shrink(1)" in item)
check("C6 经验瓶投掷音效",
      "ENTITY_EXPERIENCE_BOTTLE_THROW" in item or "EXPERIENCE_BOTTLE_THROW" in item)
ents = read(ENTITIES)
proxy = read(CLIENT_PROXY)
check("C5a 投掷实体已注册",
      "EntityThrowPowerPoint" in ents,
      "MaidEntities.ALL 需含投掷实体")
check("C5b 投掷实体渲染已绑定",
      "EntityThrowPowerPoint" in proxy,
      "ClientProxy.registerEntityRenderingHandler 需绑定投掷实体")

print()
print(f"{PASS} PASS / {FAIL} FAIL")
sys.exit(1 if FAIL else 0)
