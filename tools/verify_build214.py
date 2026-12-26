#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build214 融合契约：FFD 弩/三叉戟、SlashBlade、Patchouli、Wizardry、Java 8→25 重构。

覆盖四条「可选 Mod 兼容层」的零硬依赖约束、接线完整性，以及 Java 8→25
现代化重构的真实性（不能回退到 Collections.emptyXxx 降级写法）。
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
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


def read(rel):
    return (PKG / rel).read_text(encoding="utf-8")


def strip_comments(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    text = re.sub(r"//.*", "", text)
    return text


print("=== 1. FFD 弩/三叉戟（纯反射，零硬依赖）===")
ffd = read("compat/FfdRangedWeapons.java")
ffd_code = strip_comments(ffd)
check("FfdRangedWeapons 存在", bool(ffd))
check("零硬依赖：不 import 任何 FFD 外部类",
      not re.search(r"^import\s+xy177\.|^import\s+farmersfuture", ffd_code, re.M))
check("用 FarmersFutureDelight bridge 取物品",
      "FarmersFutureDelight.item(\"crossbow\")" in ffd and "FarmersFutureDelight.item(\"trident\")" in ffd)
check("MethodHandle 反射核心（isCharged/chargeDuration/loadProjectile/fireLoaded）",
      all(f'"{n}"' in ffd for n in ("isCharged", "getChargeDuration", "loadProjectileForMob", "fireLoadedProjectiles")))
check("三叉戟反射构造 EntityTrident",
      'Class.forName("xy177.farmersfuturedelight.common.entity.EntityTrident")' in ffd)
check("API 不兼容安全降级（disable 不抛）",
      "disableCrossbow(e)" in ffd and "disableTrident(e)" in ffd)
check("忠诚附魔只从投掷物副本移除", '"loyalty".equals(' in ffd and "held.copy()" in ffd)
check("弹药来自副手/背包（ItemArrow / 烟花）",
      "getHeldItemOffhand()" in ffd and "instanceof ItemArrow" in ffd and "Items.FIREWORKS" in ffd)

print("\n=== 2. AttackTaskExecutor 武器分派 ===")
atk = strip_comments(read("entity/task/AttackTaskExecutor.java"))
check("usesWeapon 统一判定", "private boolean usesWeapon(" in atk and "usesWeapon(maid.getHeldItemMainhand())" in atk)
check("FFD 缺席退化为弓（isCrossbowAvailable 守卫）",
      "FfdRangedWeapons.isCrossbowAvailable()" in atk and "FfdRangedWeapons.isTridentAvailable()" in atk)
check("fire 调 FfdRangedWeapons.useCrossbow", ".useCrossbow(maid, target)" in atk)
check("fire 调 FfdRangedWeapons.useTrident", ".useTrident(maid, target)" in atk)
check("FFD/Wizardry 自设冷却不覆盖（ffdSelfCooldown）",
      "ffdSelfCooldown" in atk and atk.count("this.ffdSelfCooldown = true") >= 2)
check("build213 弓箭回退保留（MaidBowAttack.createArrow）", "MaidBowAttack.createArrow" in atk)

print("\n=== 3. SlashBlade（纯 RegistryName + 反射渲染）===")
sb = strip_comments(read("compat/SlashBladeCompat.java"))
check("SlashBladeCompat 存在", bool(sb))
check("零硬依赖：不 import 任何 SlashBlade 类",
      not re.search(r"^import\s+mods\.flammpfeil", sb, re.M))
check("RegistryName 判定 namespace=flammpfeil.slashblade",
      '"flammpfeil.slashblade".equals(id.getNamespace())' in sb)
check("鞘偏移 NBT 三轴写入",
      all(f'"adjust{a}"' in sb for a in ("X", "Y", "Z")))
check("潜行木棍触发", "Items.STICK" in sb and "isSneaking()" in sb)

sbr = strip_comments(read("client/SlashBladeModelRenderer.java"))
check("SlashBladeModelRenderer 存在", bool(sbr))
check("渲染类零硬依赖",
      not re.search(r"^import\s+mods\.flammpfeil", sbr, re.M))
check("反射 BladeModelManager / renderPart",
      '"mods.flammpfeil.slashblade."' in sbr
      and '"client.model.BladeModelManager"' in sbr and '"renderPart"' in sbr)
check("Mod 缺席 accepts 恒 false", "API != null && API.blade.isInstance" in sbr)
check("发光部件混合渲染（blend/lightmap 复位）",
      "GL11.GL_LIGHTING" in sbr and "setLightmapTextureCoords" in sbr)

combat = strip_comments(read("entity/ai/MaidCombatLogic.java"))
check("combat 接入拔刀剑 hitEntity 自记账",
      "SlashBladeCompat.isBlade(weapon)" in combat and ".hitEntity(weapon, target, maid)" in combat)
check("拔刀剑不重复 damageWeapon（else 分支）",
      re.search(r"isBlade\(weapon\)\).*?hitEntity.*?else\s*\{?\s*damageWeapon", combat, re.S) is not None)

layer = strip_comments(read("client/LayerMaidEquipment.java"))
check("渲染层接入 SlashBladeModelRenderer.render",
      "SlashBladeModelRenderer.accepts(stack)" in layer and "SlashBladeModelRenderer.render(" in layer)
check("palm/waist 双回调（掌心 + 腰间骨骼）",
      "BLADE_WAIST_BONES" in layer and "handFrame(maid, BLADE_WAIST_BONES)" in layer)
held = layer[layer.index("private void renderHeldItem"):layer.index("private void renderBackpack")]
check("命中后及异常时通过 finally 配对恢复矩阵和属性",
      re.search(r"try\s*\{.*?SlashBladeModelRenderer\.render\(.*?return;.*?finally\s*\{\s*"
                r"GlStateManager\.popMatrix\(\);.*?GlStateManager\.popAttrib\(\);", held, re.S) is not None)

maid = strip_comments(read("entity/EntityMaid.java"))
check("processInteract 接入鞘调整", "SlashBladeCompat.adjustSheaths" in maid)

print("\n=== 4. Patchouli 赠书（零硬依赖）===")
book = strip_comments(read("compat/patchouli/GuideBookGift.java"))
check("GuideBookGift 存在", bool(book))
check("零硬依赖：getByNameOrId 按名取书", 'Item.getByNameOrId("patchouli:guide_book")' in book)
check("Mod 门控 Loader.isModLoaded", 'Loader.isModLoaded("patchouli")' in book)
check("持久化 NBT 防重复", "PERSISTED_NBT_TAG" in book and "getBoolean(RECEIVED)" in book)
check("背包去重", "getString(\"patchouli:book\")" in book)
check("事件注册入口 register()", "public static void register()" in book and "EVENT_BUS.register(INSTANCE)" in book)
main = strip_comments(read("TouhouLittleMaid.java"))
check("主类 onInit 注册赠书", "GuideBookGift.register()" in main)
# 图鉴资源配套（赠出的书必须能打开且有内容）
RESROOT = ROOT / "src/main/resources/assets/touhou_little_maid"
bookjson = RESROOT / "patchouli_books/memorizable_gensokyo/book.json"
check("图鉴 book.json 存在且与赠书 id 一致",
      bookjson.exists() and '"model": "touhou_little_maid:memorizable_gensokyo"' in bookjson.read_text(encoding="utf-8"))
bookfiles = list((RESROOT / "patchouli_books").rglob("*.json")) if (RESROOT / "patchouli_books").exists() else []
check("图鉴条目资源齐全（>=100 json，含中英）", len(bookfiles) >= 100)
check("图鉴物品模型与贴图齐全",
      (RESROOT / "models/item/memorizable_gensokyo.json").exists()
      and (RESROOT / "textures/items/memorizable_gensokyo.png").exists())
lang = (RESROOT / "lang/zh_cn.lang").read_text(encoding="utf-8")
check("图鉴语言键齐全（>=100）", lang.count("patchouli.touhou_little_maid.book.") >= 100)
check("SlashBlade 提示语本地化存在", "slashblade.position=" in lang)

print("\n=== 5. Wizardry 法杖施法（反射，零硬依赖）===")
wiz = strip_comments(read("compat/WizardryCompat.java"))
check("WizardryCompat 存在", bool(wiz))
check("零硬依赖：不 import electroblob.wizardry",
      not re.search(r"^import\s+electroblob", wiz, re.M))
check("版本检测 [4.3.14,5)", 'parseRange("[4.3.14,5)")' in wiz)
check("反射 Class.forName 核心类",
      all(f'"{n}"' in wiz for n in ("electroblob.wizardry.item.ItemWand", "electroblob.wizardry.spell.Spell",
                                     "electroblob.wizardry.util.SpellModifiers")))
check("仅 ATTACK/PROJECTILE 法术", '"ATTACK".equals(type)' in wiz and '"PROJECTILE".equals(type)' in wiz)
check("非连续非蓄力守卫", "spellIsContinuous.getBoolean(spell)" in wiz and "getChargeup" in wiz)
check("扣蓝 + 冷却 + cast 核心链路",
      "wandConsumeMana.invoke" in wiz and "setCurrentCooldown.invoke" in wiz and "spellCast.invoke" in wiz)
check("API 不兼容安全降级", "disable(e)" in wiz and "compatible Wizardry API" in wiz)
check("无 placeholder/NPE 痕迹", "placeholder" not in wiz and "== null ? null" not in wiz)
check("attack 接入 Wizardry 施法（细分结果与近战兜底）", ".tryCastDetailed(maid, target)" in atk and "WizardryCompat.isWand(held)" in atk)
check("EntityMaid tick 推进法杖冷却", "WizardryCompat.tickHeldWand(this)" in maid)

print("\n=== 6. Java 8→25 现代化重构 ===")
check("项目未引入 Java8Compat 降级 shim", not (PKG / "util/Java8Compat.java").exists())
block_altar = strip_comments(read("block/BlockMaidAltar.java"))
check("BlockMaidAltar 用 List.of()", "List.of()" in block_altar and "Collections.emptyList" not in block_altar)
bauble = strip_comments(read("client/gui/widget/MaidBaubleBoxButton.java"))
check("MaidBaubleBoxButton 用 List.of()", "List.of(I18n.format" in bauble and "Collections.singletonList" not in bauble)
proxy = strip_comments(read("client/ClientProxy.java"))
check("ClientProxy 用 Map.of()", "Map.of()" in proxy and "Collections.emptyMap" not in proxy)
gomoku = strip_comments(read("api/game/gomoku/ZhiZhangAIService.java"))
check("gomoku 用 List.of(point) 且保留 shuffle",
      "List.of(point)" in gomoku and "Collections.shuffle" in gomoku)

print("\n=== 7. 编译产物存在 ===")
jar = ROOT / "build/libs/touhou_little_maid-2.0.0-outlands.jar"
check("构建产物存在", jar.exists(), str(jar))

print(f"\nVERDICT: {PASS} PASS / {FAIL} FAIL")
sys.exit(1 if FAIL else 0)
