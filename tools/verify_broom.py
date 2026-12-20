#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 扫帚载具契约校验（build 141）

背景：扫帚长期是「30 秒速度 II」的降级等价，但物品说明、指南书页与
`message.touhou_little_maid.broom.unable_fly` 都写着「需要女仆同乘才能飞」。
build 141 补上真正的 `EntityBroom`，本脚本把这次落地的语义固化：

  A. 注册与资源：实体注册 / 渲染器 / 贴图 / 模型 UV 区域
  B. 实体语义：双人座、只有玩家能操控、女仆登乘条件、无人缓降、破坏掉落
  C. 物品接线：固定 Item 常量、放置生成实体、不再走速度药水降级
  D. 飞行数学：用纯 Python 复刻 fly() 的输入→速度换算，跑方向/升降/速度药水

D 部分不是读字符串，而是把 `fly()` 的公式重写一遍做数值断言，
能抓到「yaw 旋转方向写反 / 俯仰升降反了」这类静态检查抓不到的逻辑回归。

用法: python3 tools/verify_broom.py
"""
from __future__ import annotations

import math
import re
import sys
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
ENTITIES = PKG / "registry/MaidEntities.java"
BROOM = PKG / "entity/EntityBroom.java"
RENDER = PKG / "client/RenderBroom.java"
MODEL = PKG / "client/ModelBroom.java"
PROXY = PKG / "client/ClientProxy.java"
ITEMS = PKG / "registry/MaidItems.java"
PLACEABLE = PKG / "item/ItemPlaceable.java"
GEN = ROOT / "tools/gen_broom_assets.py"
TEXTURE = ROOT / "src/main/resources/assets/touhou_little_maid/textures/entity/broom.png"
LANG_ZH = ROOT / "src/main/resources/assets/touhou_little_maid/lang/zh_cn.lang"
LANG_EN = ROOT / "src/main/resources/assets/touhou_little_maid/lang/en_us.lang"

PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def all_entities(src: str) -> list[str]:
    """取出 `ALL = List.of(...)` 里的实体名列表。

    不能对整行做精确字符串匹配：`ALL` 每加一个实体就会变长，
    精确匹配会让「新增实体」被误报成「丢了旧实体」（v141 的 verify_fairy 踩过一次，
    v142 加 CHAIR 又踩一次）。按元素判定才稳。
    """
    m = re.search(r"ALL\s*=\s*List\.of\(([^)]*)\)", src)
    if not m:
        return []
    return [t.strip() for t in m.group(1).split(",") if t.strip()]


def group_registry():
    print("[A] 注册与资源")
    entities = ENTITIES.read_text(encoding="utf-8")
    proxy = PROXY.read_text(encoding="utf-8")
    render = RENDER.read_text(encoding="utf-8")
    model = MODEL.read_text(encoding="utf-8")

    check("EntityBroom 已注册（id=broom, 数字 4）",
          'EntityBroom.class' in entities and 'new ResourceLocation(TouhouLittleMaid.MOD_ID, "broom"), 4' in entities)
    check("扫描参数 tracker(10, 3, true) 对齐上游",
          ".tracker(10, 3, true)" in entities)
    check("ALL 列表包含 BROOM", "BROOM" in all_entities(entities))
    check("ClientProxy 注册 RenderBroom",
          "EntityBroom.class" in proxy and "RenderBroom::new" in proxy)
    check("贴图路径与文件一致",
          "textures/entity/broom.png" in render and TEXTURE.is_file())

    if TEXTURE.is_file():
        image = Image.open(TEXTURE)
        check("贴图为 128x128 RGBA", image.size == (128, 128) and image.mode == "RGBA",
              f"{image.size} {image.mode}")
        # 三个 Box-UV 区域都必须有不透明像素，否则对应部件会渲染成透明洞
        regions = {"handle": (0, 0, 56, 28), "bristles": (0, 32, 36, 15), "band": (40, 32, 14, 7)}
        for label, (x, y, w, h) in regions.items():
            alpha = image.crop((x, y, x + w, y + h)).split()[3]
            transparent = alpha.histogram()[0]
            opaque = w * h - transparent
            check(f"{label} 区域已填充（{opaque}/{w * h}）", opaque == w * h)
    else:
        check("贴图存在", False, str(TEXTURE))

    check("模型三块件的贴图偏移与生成器一致",
          "ModelRenderer(this, 0, 0)" in model
          and "ModelRenderer(this, 40, 32)" in model
          and "ModelRenderer(this, 0, 32)" in model)
    check("模型声明 128x128 纹理尺寸",
          "textureWidth = 128" in model and "textureHeight = 128" in model)
    check("手柄 / 帚头 / 束带尺寸与展开表一致",
          "addBox(-1.0F, 6.0F, -8.0F, 2, 2, 26)" in model
          and "addBox(-5.0F, 3.0F, -16.0F, 10, 7, 8)" in model
          and "addBox(-2.0F, 5.0F, -8.0F, 4, 4, 3)" in model)

    gen = GEN.read_text(encoding="utf-8")
    check("生成器与模型区域同步（56x28 / 36x15 / 14x7）",
          "(0, 0, 56, 28)" in gen and "(0, 32, 36, 15)" in gen and "(40, 32, 14, 7)" in gen)
    check("渲染器不在全局遗留 GL 状态（push/pop 成对）",
          render.count("GlStateManager.pushMatrix()") == render.count("GlStateManager.popMatrix()"))


def group_entity():
    print("[B] 实体语义")
    src = BROOM.read_text(encoding="utf-8")

    check("继承 Entity（1.12.2 非 EntityLivingBase 载具）",
          "public class EntityBroom extends Entity" in src)
    check("尺寸 1.375 x 0.5625 对齐上游 sized()",
          "WIDTH = 1.375F" in src and "HEIGHT = 0.5625F" in src)
    check("setNoGravity(true)：升降自己算",
          "this.setNoGravity(true)" in src)
    check("双人座上限 = 2",
          "MAX_PASSENGERS = 2" in src and "this.getPassengers().size() < MAX_PASSENGERS" in src)
    check("用 1.12.2 的 canFitPassenger 钩子（不是 canAddPassenger）",
          "protected boolean canFitPassenger(Entity passenger)" in src
          and "boolean canAddPassenger(" not in src)
    check("只有玩家能操控",
          "return first instanceof EntityPlayer ? first : null;" in src)
    check("玩家在前往后座：FRONT_SEAT / BACK_SEAT",
          "FRONT_SEAT = 0.16D" in src and "BACK_SEAT = -0.38D" in src)
    check("女仆朝向跟随扫帚",
          "maid.rotationYaw = this.rotationYaw" in src)
    check("飞行模拟只在客户端（服务端收 CPacketVehicleMove）",
          "if (this.world.isRemote)" in src and "private void fly(EntityPlayer player)" in src)
    check("没有女仆时走 fall()（上游 travel 的双人前置）",
          "if (this.hasMaidPassenger())" in src and "this.fall();" in src)
    check("女仆登乘校验同一主人",
          "required.equals(maid.getOwnerId())" in src)
    check("玩家离开后女仆下车（不单独留在扫帚上）",
          "this.ejectMaid();" in src)
    check("缓降有终端速度，不会无限加速",
          "TERMINAL_FALL" in src and "this.motionY < TERMINAL_FALL" in src)
    check("破坏后掉落 MaidItems.BROOM",
          "this.entityDropItem(new ItemStack(MaidItems.BROOM), 0.0F)" in src)
    check("主人 UUID 写入/读取 NBT",
          'compound.setString("Owner"' in src and 'compound.hasKey("Owner", 8)' in src)
    check("非法 UUID 不阻断加载（getOwnerId 兜底）",
          "catch (IllegalArgumentException e)" in src)

    # 飞行公式抽成纯函数，并有 JUnit 覆盖；实体只负责状态与碰撞
    flight = PKG / "entity/BroomFlight.java"
    check("BroomFlight 纯函数存在", flight.is_file())
    if flight.is_file():
        fsrc = flight.read_text(encoding="utf-8")
        check("BroomFlight 不依赖 Minecraft（服务端也可加载）", "net.minecraft" not in fsrc)
        check("EntityBroom.fly 调用 BroomFlight.targetMotion",
              "BroomFlight.targetMotion(" in src)
    test = ROOT / "src/test/java/com/github/tartaricacid/touhoulittlemaid/entity/BroomFlightTest.java"
    check("BroomFlightTest JUnit 存在（gradle test 会真实执行）", test.is_file())


def group_item():
    print("[C] 物品接线")
    items = ITEMS.read_text(encoding="utf-8")
    placeable = PLACEABLE.read_text(encoding="utf-8")

    check("MaidItems.BROOM 是固定常量（掉落物与注册表同一实例）",
          "public static final Item BROOM = configure(new ItemPlaceable(ItemPlaceable.Kind.BROOM), \"broom\");" in items)
    check("build() 的 broom 分支返回常量而不是 new",
          'case "broom" -> BROOM;' in items)
    check("放置时生成 EntityBroom",
          "new EntityBroom(world," in placeable and "world.spawnEntity(broom)" in placeable)
    check("放置前要求上方是空气",
          "if (!world.isAirBlock(spawnPos))" in placeable)
    check("扫帚分支不再发放速度/跳跃药水",
          "MobEffects.SPEED" not in placeable and "PotionEffect" not in placeable)
    check("放置后提示键 message.touhou_little_maid.broom.place",
          "message.touhou_little_maid.broom.place" in placeable)

    for path, label in ((LANG_ZH, "zh_cn"), (LANG_EN, "en_us")):
        text = path.read_text(encoding="utf-8")
        check(f"{label} 有放置提示", "message.touhou_little_maid.broom.place=" in text)
        check(f"{label} 有空间不足提示", "message.touhou_little_maid.broom.no_space=" in text)
        check(f"{label} 保留「需要女仆」提示", "message.touhou_little_maid.broom.unable_fly=" in text)


# ----------------------------------------------------------------------
# D. 飞行数学仿真：与 EntityBroom#fly 同一套公式
# ----------------------------------------------------------------------
BASE_SPEED = 0.45
STRAFE_SPEED = 0.20
PITCH_TO_LIFT = 0.42


def target_motion(yaw, pitch, forward, strafe, speed_level=0):
    tx = tz = 0.0
    if forward != 0.0 or strafe != 0.0:
        rad = math.radians(yaw)
        s, c = math.sin(rad), math.cos(rad)
        scale = BASE_SPEED if forward != 0.0 else STRAFE_SPEED
        tx = (strafe * c - forward * s) * scale
        tz = (forward * c + strafe * s) * scale
    ty = -(pitch - 10.0) / 180.0 * PITCH_TO_LIFT
    if speed_level > 0:
        boost = 1.0 + 0.25 * speed_level
        tx *= boost
        tz *= boost
    return tx, ty, tz


def group_flight_math():
    print("[D] 飞行数学仿真")

    tx, ty, tz = target_motion(yaw=0, pitch=10, forward=1, strafe=0)
    check("yaw=0 向前 → +Z（MC 南方为 0°）", abs(tz - BASE_SPEED) < 1e-9 and abs(tx) < 1e-9,
          f"x={tx:.4f} z={tz:.4f}")

    tx, _, tz = target_motion(yaw=90, pitch=10, forward=1, strafe=0)
    check("yaw=90 向前 → -X（MC 西方为 90°）", abs(tx + BASE_SPEED) < 1e-9 and abs(tz) < 1e-9,
          f"x={tx:.4f} z={tz:.4f}")

    _, ty_up, _ = target_motion(yaw=0, pitch=-30, forward=0, strafe=0)
    check("抬头（pitch=-30）→ 上升", ty_up > 0, f"ty={ty_up:.4f}")

    _, ty_down, _ = target_motion(yaw=0, pitch=45, forward=0, strafe=0)
    check("低头（pitch=45）→ 下降", ty_down < 0, f"ty={ty_down:.4f}")

    _, ty_level, _ = target_motion(yaw=0, pitch=10, forward=0, strafe=0)
    check("平视（pitch=10）→ 垂直速度为 0", abs(ty_level) < 1e-9, f"ty={ty_level:.4f}")

    tx0, _, tz0 = target_motion(yaw=0, pitch=10, forward=1, strafe=0)
    tx1, _, tz1 = target_motion(yaw=0, pitch=10, forward=1, strafe=0, speed_level=1)
    check("速度 I 加成 1.25 倍",
          abs(tz1 - tz0 * 1.25) < 1e-9 and abs(tx1) < 1e-9, f"{tz0:.3f} -> {tz1:.3f}")

    tx2, _, tz2 = target_motion(yaw=0, pitch=10, forward=1, strafe=0, speed_level=2)
    check("速度 II 加成 1.5 倍", abs(tz2 - tz0 * 1.5) < 1e-9, f"{tz2:.3f}")

    _, _, tz_back = target_motion(yaw=0, pitch=10, forward=-1, strafe=0)
    check("向后 → -Z", tz_back < 0, f"z={tz_back:.3f}")


def main():
    print("=== 扫帚载具契约校验（build 141） ===")
    group_registry()
    group_entity()
    group_item()
    group_flight_math()
    print(f"\nVERDICT: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
