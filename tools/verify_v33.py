#!/usr/bin/env python3.11
# -*- coding: utf-8 -*-
"""v33 静态一致性校验：女仆收纳玩法闭环（相机/照片/胶片/祭坛/替身地藏）。

纯文件读取，不依赖 Gradle、网络或图形环境，可在任意时刻复跑：
    python3.11 tools/verify_v33.py

检查「参考上游 26.1 补齐」的整条链路是否都接上、且键名/数值不漂移：
  相机拍照 → 照片放出女仆；女仆死亡掉胶片 → 祭坛复活原女仆；替身地藏 → 无敌。
"""
from __future__ import annotations
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
JAVA = os.path.join(ROOT, "src/main/java/com/github/tartaricacid/touhoulittlemaid")
TEST = os.path.join(ROOT, "src/test/java/com/github/tartaricacid/touhoulittlemaid/domain")
RES = os.path.join(ROOT, "src/main/resources/assets/touhou_little_maid")

results: list[tuple[bool, str]] = []


def check(ok: bool, name: str) -> None:
    results.append((bool(ok), name))


def read(p: str) -> str:
    try:
        with open(p, encoding="utf-8") as f:
            return f.read()
    except OSError:
        return ""


def java(rel: str) -> str:
    return read(os.path.join(JAVA, rel))


def test(rel: str) -> str:
    return read(os.path.join(TEST, rel))


# ---------------------------------------------------------------- 规格单一来源
spec = java("playbook/MaidStoreSpec.java")
check('TAG_MAID_INFO = "MaidInfo"' in spec, "主收纳键 = MaidInfo（与祭坛/上游一致）")
check('TAG_LEGACY_STORED = "StoredMaid"' in spec, "老石板键 = StoredMaid（读兼容）")
check('TAG_MAID_NAME = "MaidName"' in spec, "显示名键 = MaidName")
check("STRIP_ON_FILM" in spec and "shouldStrip" in spec, "胶片 sanitize 剔除表 + 判定方法")
for key in ("Pos", "Motion", "HurtTime", "DeathTime", "UUIDMost", "UUIDLeast"):
    check(f'"{key}"' in spec, f"sanitize 表含临时状态键 {key}")
check("CAMERA_RANGE = 24" in spec and "CAMERA_MAX_DAMAGE = 50" in spec,
      "相机距离 24 / 耐久 50（对齐上游）")
check("DEFAULT_INVULNERABLE = false" in spec, "默认非无敌")

# ---------------------------------------------------------------- 统一助手
store = java("item/MaidStore.java")
check("class MaidStore" in store and "static NBTTagCompound capture" in store, "MaidStore.capture 存在")
check("MaidStoreSpec.TAG_MAID_INFO" in store and "MaidStoreSpec.TAG_LEGACY_STORED" in store,
      "助手写新键、读两键（不破坏老石板）")
check("static boolean hasMaid" in store and "static NBTTagCompound readStored" in store,
      "助手提供 hasMaid / readStored")
check("static boolean spawn" in store and "world.spawnEntity(maid)" in store, "助手 spawn 重建实体")
check("rayTraceMaid" in store and "calculateIntercept" in store, "相机射线找女仆")
check("guardDroppedItem" in store and "setNoDespawn" in store, "掉落物保护（永不消失/发光/无敌）")
check(set(["message.touhou_little_maid.photo.have_no_nbt_data",
           "tooltips.touhou_little_maid.smart_slab.not_your_maid"]).issubset(
           set(re.findall(r'"([\w.]+)"', store))), "助手用既有语言键提示")

# ---------------------------------------------------------------- 四个真实物品
camera = java("item/ItemCamera.java")
check("class ItemCamera extends Item" in camera, "相机是真实 Item 子类")
check("public boolean capture(" in camera and "MaidStore.create(MaidItems.PHOTO, maid, false)" in camera,
      "相机拍照产出 ItemPhoto（含完整 NBT）")
check("onItemRightClick" in camera and "rayTraceMaid" in camera, "相机 onItemRightClick 射线入口")
check("damageItem(1, player)" in camera and "setCooldown(this" in camera, "相机扣耐久 + 冷却")
check("maid.setDead()" in camera, "拍照后移除女仆（setDead 不触发 onDeath，不误掉胶片）")

base = java("item/AbstractStoreMaidItem.java")
check("class AbstractStoreMaidItem" in base and "MaidStore.spawn" in base, "收纳基类放出女仆")
check("onEntityItemUpdate" in base and "guardDroppedItem" in base, "掉落物保护接线")
check("stack.shrink(1)" in base, "放出后消耗 1 个载体")

photo = java("item/ItemPhoto.java")
film = java("item/ItemFilm.java")
jizo = java("item/ItemSubstituteJizo.java")
check("class ItemPhoto extends AbstractStoreMaidItem" in photo, "照片继承收纳基类")
check("class ItemFilm extends AbstractStoreMaidItem" in film and "maidToFilm" in film,
      "胶片继承基类 + maidToFilm")
check("MaidStore.create(MaidItems.FILM, maid, true)" in film, "胶片化 film=true（sanitize）")
check("alwaysFoil" in film, "胶片恒附魔光效（对齐上游 isFoil）")
check("class ItemSubstituteJizo extends Item" in jizo, "替身地藏是真实 Item 子类")
check("EnumRarity.EPIC" in jizo and "hasEffect" in jizo, "地藏 EPIC 稀有度 + 光效")
check("setMaidInvulnerable(true)" in jizo, "地藏设置女仆无敌")

# ---------------------------------------------------------------- 注册表接线
items = java("registry/MaidItems.java")
for const, cls in (("CAMERA", "ItemCamera"), ("PHOTO", "ItemPhoto"),
                   ("FILM", "ItemFilm"), ("SUBSTITUTE_JIZO", "ItemSubstituteJizo")):
    check(f"public static final Item {const} = configure(new {cls}()," in items,
          f"MaidItems 注册 {const} → new {cls}()")
for case, const in (("camera", "CAMERA"), ("photo", "PHOTO"),
                    ("film", "FILM"), ("substitute_jizo", "SUBSTITUTE_JIZO")):
    check(f'case "{case}" -> {const};' in items, f"build() 分派 {case} → {const}")
# 四个 id 不能残留在 default 分支（用类注释声明「行为待接」段落里已移除相机/胶卷/照片）
# v103：类注释措辞改过，「其余物品（卷轴、饰品」这句已不存在；
# 改用稳定的现行注释，语义仍是「四个 id 不再是 default -> new Item() 占位」。
check("现在全部接成真实物品" in items, "类注释已更新：相机/照片/胶片不再列为待接")

# ---------------------------------------------------------------- EntityMaid 无敌 + 分派 + 死亡掉落
maid = java("entity/EntityMaid.java")
check("DataParameter<Boolean> INVULNERABLE" in maid, "EntityMaid 新增 INVULNERABLE 数据参数")
check("this.dataManager.register(INVULNERABLE" in maid, "entityInit 注册无敌参数")
check("setBoolean(NBT_INVULNERABLE" in maid and "getBoolean(NBT_INVULNERABLE" in maid,
      "无敌状态 NBT 读写对称（持久化到存档/收纳）")
check("public boolean isMaidInvulnerable()" in maid and "public void setMaidInvulnerable(" in maid,
      "无敌 getter/setter")
check("if (this.isMaidInvulnerable() && source != DamageSource.OUT_OF_WORLD)" in maid,
      "attackEntityFrom 拦截无敌（虚空仍可清除）")
check("ItemCamera camera" in maid and "camera.capture(" in maid, "applyHeldItem 相机分派")
check("ItemSubstituteJizo jizo" in maid and "jizo.apply(" in maid, "applyHeldItem 地藏分派")
check("ItemFilm.maidToFilm(this)" in maid and "onDeath" in maid, "onDeath 掉含数据胶片")
check("this.isTamed()" in maid and "entityDropItem(film" in maid,
      "仅已驯服女仆掉胶片 + 用 entityDropItem")

# ---------------------------------------------------------------- 祭坛复活闭环
altar = java("event/MaidAltarEvents.java")
check("MaidStore.hasMaid" in altar and "MaidStore.spawn" in altar,
      "祭坛改用 MaidStore 读取/复活（胶片数据真正被消费）")
check("film 没接相机" not in altar, "祭坛过时注释（film 没接相机）已清除")
check("setTamedBy(player)" in altar and "setOwnerId" in altar, "祭坛保留无数据→新女仆降级")

# ---------------------------------------------------------------- 自测 + 语言键
selftest = test("MaidStoreSelfTest.java")
check("MaidStoreSpec.TAG_MAID_INFO" in selftest and "shouldStrip" in selftest,
      "MaidStoreSelfTest 覆盖键名与 sanitize")
domain = test("DomainSelfTest.java")
check("MaidStoreSelfTest.run()" in domain, "MaidStoreSelfTest 接入 DomainSelfTest.runAll")

for lang_file in ("zh_cn.lang", "en_us.lang"):
    lang = read(os.path.join(RES, "lang", lang_file))
    for key in ("tooltips.touhou_little_maid.camera.desc",
                "tooltips.touhou_little_maid.photo.no_data.desc",
                "tooltips.touhou_little_maid.photo.maid.desc",
                "tooltips.touhou_little_maid.film.no_data.desc",
                "tooltips.touhou_little_maid.substitute_jizo.desc",
                "message.touhou_little_maid.photo.have_no_nbt_data",
                "message.touhou_little_maid.photo.not_suitable_for_place_maid"):
        check(f"{key}=" in lang, f"{lang_file} 含语言键 {key}")

# ---------------------------------------------------------------- 汇总
passed = sum(1 for ok, _ in results if ok)
failed = [n for ok, n in results if not ok]
print(f"\n=== v33 静态校验：{passed}/{len(results)} 通过 ===")
for ok, n in results:
    print(("  PASS  " if ok else "  FAIL  ") + n)
if failed:
    print(f"\n失败 {len(failed)} 项：")
    for n in failed:
        print("  -", n)
    sys.exit(1)
print("\n全部通过。")
