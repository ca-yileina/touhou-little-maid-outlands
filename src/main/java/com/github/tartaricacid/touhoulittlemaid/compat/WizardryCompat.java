package com.github.tartaricacid.touhoulittlemaid.compat;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.ModContainer;
import net.minecraftforge.fml.common.versioning.VersionParser;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Electroblob's Wizardry 法杖施法兼容层（build214）。
 *
 * <p>backport.5 用硬 import 十余个 Wizardry 类；当前工程 build.gradle 无外部 Mod
 * 依赖，照抄会编译失败。这里<b>全部反射化</b>：Mod 缺席 / 版本不符 / API 不兼容
 * 时 {@code isWand} 恒 false，女仆按原版弓箭逻辑行动，零硬依赖、零启动开销。
 *
 * <p>取其精华——保留大佬版 WizardrySpells.cast 的<b>核心链路</b>：仅
 * ATTACK/PROJECTILE 类型、非连续非蓄力法术；构造 SpellModifiers、扣蓝、设冷却、
 * {@code spell.cast} 实际施法。
 *
 * <p><b>build218 修复（对照大佬 Forge 版 WizardrySpells.java）</b>：
 * <ul>
 *   <li>{@code Class.getMethod} 对实体参数要求精确声明类型，Wizardry 的 cast
 *       第二参实际是 {@code EntityLiving}（非 EntityLivingBase），旧写法必然
 *       NoSuchMethodException → 施法 100% 失效。改为遍历 {@code getMethods()}
 *       按参数兼容性绑定。</li>
 *   <li>反射返回的原始类型（int/float）被包装为 Integer/Float，旧代码用
 *       {@code (int)/(float) invoke(...)} 强转会 ClassCastException（且 tryCast
 *       未捕获 CCE，会穿透实体 tick）。统一走 {@code Number} 转换。</li>
 *   <li>大佬版还有「法术是否在法杖/NPC 上下文启用、阶数不超过法杖、施法者能力」
 *       三项前置校验；本轮未引入（需额外反射枚举常量），如实记为未融合增强。</li>
 * </ul>
 */
public final class WizardryCompat {
    private WizardryCompat() {}

    private static final int RETRY_TICKS = 10;
    private static final String MOD_ID = "ebwizardry";

    private static Class<?> wandClass;
    private static Class<?> spellClass;
    private static Class<?> modifiersClass;
    private static Field spellIsContinuous;
    private static Method spellGetChargeup;
    private static Method spellGetType;
    private static Method spellGetCost;
    private static Method spellGetCooldown;
    private static Method spellCast;
    private static Constructor<?> modifiersCtor;
    private static Method wandCooldown;
    private static Method wandSpell;
    private static Method wandMana;
    private static Method wandConsumeMana;
    private static Method setCurrentCooldown;
    private static boolean resolved;
    private static boolean enabled;

    private static class Availability {
        private static final boolean SUPPORTED = supported();

        private static boolean supported() {
            ModContainer mod = Loader.instance().getIndexedModList().get(MOD_ID);
            return mod != null
                    && VersionParser.parseRange("[4.3.14,5)").containsVersion(mod.getProcessedVersion());
        }
    }

    public static boolean isWand(ItemStack stack) {
        return !stack.isEmpty() && Availability.SUPPORTED && resolve() && wandClass.isInstance(stack.getItem());
    }

    /** 施法；正数表示下一状态延迟 tick（保留旧签名兼容调用方）。 */
    public static int tryCast(EntityMaid maid, EntityLivingBase target) {
        return tryCastDetailed(maid, target).delayTicks();
    }

    /**
     * r40 细分施法结果：区分「法术冷却中」「缺蓝」「当前法术不支持自动施放」，让执行器决定
     * 是正常风筝等待冷却还是切近战兜底，不再把 10 tick 重试误当开过一次火。
     */
    public static com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.WandCastResult
            tryCastDetailed(EntityMaid maid, EntityLivingBase target) {
        if (maid.world.isRemote || !isWand(maid.getHeldItemMainhand())) {
            return new com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.WandCastResult(
                    com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.WAND_UNSUPPORTED, RETRY_TICKS);
        }
        if (!resolve()) {
            return new com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.WandCastResult(
                    com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.WAND_UNSUPPORTED, RETRY_TICKS);
        }
        try {
            return castDetailed(maid, target);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            // build218：反射兼容层任何异常都不能穿透实体 tick（否则客户端崩溃）。
            disable(e);
            return new com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.WandCastResult(
                    com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.WAND_UNSUPPORTED, RETRY_TICKS);
        }
    }

    /** 推进法杖的法术槽冷却（生物装备不会收到玩家背包 tick）。 */
    public static void tickHeldWand(EntityMaid maid) {
        var stack = maid.getHeldItemMainhand();
        if (isWand(stack)) {
            stack.getItem().onUpdate(stack, maid.world, maid, 0, true);
        }
    }

    private static com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.WandCastResult
            castDetailed(EntityMaid maid, EntityLivingBase target) throws ReflectiveOperationException {
        var stack = maid.getHeldItemMainhand();
        Object wand = stack.getItem();
        final int COOLDOWN = com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.WAND_COOLDOWN;
        final int NO_MANA = com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.WAND_NO_MANA;
        final int UNSUPPORTED = com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.WAND_UNSUPPORTED;

        int remaining = num(wandCooldown.invoke(wand, stack)).intValue();
        if (remaining > 0) return new com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.WandCastResult(COOLDOWN, remaining);

        Object spell = wandSpell.invoke(wand, stack);
        if (spell == null || spellIsContinuous.getBoolean(spell)
                || num(spellGetChargeup.invoke(spell)).intValue() > 0) {
            return new com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.WandCastResult(UNSUPPORTED, RETRY_TICKS);
        }
        String type = ((Enum<?>) spellGetType.invoke(spell)).name();
        if (!"ATTACK".equals(type) && !"PROJECTILE".equals(type)) {
            return new com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.WandCastResult(UNSUPPORTED, RETRY_TICKS);
        }

        Object modifiers = modifiersCtor.newInstance();
        int cost = Math.max(0, (int) (num(spellGetCost.invoke(spell)).floatValue() + 0.1F));
        float mana = num(wandMana.invoke(wand, stack)).floatValue();
        if (cost > mana) return new com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.WandCastResult(NO_MANA, RETRY_TICKS);
        boolean castOk = (Boolean) spellCast.invoke(spell, maid.world, maid,
                EnumHand.MAIN_HAND, 0, target, modifiers);
        if (!castOk) return new com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.WandCastResult(NO_MANA, RETRY_TICKS);

        int cooldown = Math.max(1, num(spellGetCooldown.invoke(spell)).intValue());
        wandConsumeMana.invoke(wand, stack, cost, maid);
        setCurrentCooldown.invoke(null, stack, cooldown);
        maid.getMaidEquipment().markDirty();
        maid.swingArm(EnumHand.MAIN_HAND);
        return new com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.WandCastResult(cooldown, cooldown);
    }

    /** 反射返回的装箱数值统一读取（兼容 Integer / Float / Double 等）。 */
    private static Number num(Object value) {
        if (value instanceof Number n) return n;
        // 极少数 API 可能返回字符串形式的数值，做一次兜底解析。
        return value == null ? 0 : Float.parseFloat(String.valueOf(value));
    }

    /**
     * 按锚点参数定位 {@code Spell.cast}：Wizardry 1.12.2 的实体参数声明类型在
     * 不同版本间可能是 {@code EntityLiving} 或 {@code EntityLivingBase}，写死精确
     * 类型会 NoSuchMethodException。这里只锁定稳定锚点：参数数 6、首参 World、
     * 第3参 EnumHand、第4参 int、末参 SpellModifiers、返回 boolean；两个实体参数
     * 只要求是 EntityLivingBase 的父/子类（能接受 EntityMaid 与 EntityLivingBase 目标）。
     */
    private static Method findCastMethod(Class<?> spellClass, Class<?> modifiersClass) {
        for (Method m : spellClass.getMethods()) {
            if (!m.getName().equals("cast") || m.getParameterCount() != 6) continue;
            if (m.getReturnType() != boolean.class) continue;
            Class<?>[] p = m.getParameterTypes();
            if (!p[0].isAssignableFrom(World.class)) continue;
            if (!p[2].isAssignableFrom(EnumHand.class)) continue;
            if (p[3] != int.class) continue;
            if (!p[5].isAssignableFrom(modifiersClass)) continue;
            // 施法者参数需能接受 EntityMaid；目标参数需能接受 EntityLivingBase。
            if (!p[1].isAssignableFrom(EntityMaid.class)) continue;
            if (!p[4].isAssignableFrom(EntityLivingBase.class)) continue;
            return m;
        }
        return null;
    }

    /** 定位 {@code ItemWand.consumeMana(ItemStack, int, <实体>)}，第三参类型不写死。 */
    private static Method findConsumeMana(Class<?> wandClass) {
        for (Method m : wandClass.getMethods()) {
            if (!m.getName().equals("consumeMana") || m.getParameterCount() != 3) continue;
            Class<?>[] p = m.getParameterTypes();
            if (!p[0].isAssignableFrom(ItemStack.class)) continue;
            if (p[1] != int.class) continue;
            if (!p[2].isAssignableFrom(EntityLivingBase.class)) continue;
            return m;
        }
        return null;
    }

    private static synchronized boolean resolve() {
        if (resolved) return enabled;
        resolved = true;
        if (!Availability.SUPPORTED) return false;
        try {
            wandClass = Class.forName("electroblob.wizardry.item.ItemWand");
            spellClass = Class.forName("electroblob.wizardry.spell.Spell");
            modifiersClass = Class.forName("electroblob.wizardry.util.SpellModifiers");

            spellIsContinuous = spellClass.getField("isContinuous");
            spellGetChargeup = spellClass.getMethod("getChargeup");
            spellGetType = spellClass.getMethod("getType");
            spellGetCost = spellClass.getMethod("getCost");
            spellGetCooldown = spellClass.getMethod("getCooldown");
            // build218：Wizardry 的 cast 第二参实际是 EntityLiving，旧代码用
            // getMethod(..., EntityLivingBase.class, ...) 精确匹配必然失败 → 施法整体失效。
            // 遍历 getMethods() 按「6 参 + 首参 World + 末参 SpellModifiers + 返回 boolean」
            // 兼容匹配，不写死实体参数的声明类型。
            spellCast = findCastMethod(spellClass, modifiersClass);
            if (spellCast == null) throw new NoSuchMethodException("Spell.cast(World, ?, EnumHand, int, ?, SpellModifiers)");
            modifiersCtor = modifiersClass.getConstructor();

            wandCooldown = wandClass.getMethod("getCurrentCooldown", ItemStack.class);
            wandSpell = wandClass.getMethod("getCurrentSpell", ItemStack.class);
            wandMana = wandClass.getMethod("getMana", ItemStack.class);
            // 同理，consumeMana 第三参写死 EntityLivingBase 也有精确匹配风险。
            wandConsumeMana = findConsumeMana(wandClass);
            if (wandConsumeMana == null) throw new NoSuchMethodException("ItemWand.consumeMana(ItemStack, int, ?)");
            var helper = Class.forName("electroblob.wizardry.util.WandHelper");
            setCurrentCooldown = helper.getMethod("setCurrentCooldown", ItemStack.class, int.class);

            enabled = true;
        } catch (ReflectiveOperationException | LinkageError | SecurityException e) {
            disable(e);
        }
        return enabled;
    }

    private static void disable(Throwable cause) {
        enabled = false;
        TouhouLittleMaid.LOGGER.warn("Incompatible Wizardry API; wand casting disabled", cause);
    }
}
