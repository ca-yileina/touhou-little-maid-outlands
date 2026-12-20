package com.github.tartaricacid.touhoulittlemaid.item.bauble;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.item.ItemStack;
import net.minecraft.util.DamageSource;

/**
 * <b>魔法护符</b> —— 对齐 26.1 {@code item/bauble/MagicProtectBauble}。
 * 上游判定 {@code DamageTypeTags.WITCH_RESISTANT_TO}（魔法/凋零/末影龙吐息/荆棘等），
 * 1.12.2 {@link DamageSource#isMagicDamage()} 只覆盖 MAGIC / INDIRECT_MAGIC，
 * 因此这里补齐 WITHER、DRAGON_BREATH 与 thorns，再清除全部药水效果。
 *
 * @upstream 26.1 item/bauble/MagicProtectBauble
 * @parity EQUIVALENT —— 伤害标签按 1.12.2 可用伤害源补齐，清除药水语义一致
 */
public final class MagicProtectBauble extends AbstractBauble {

    /** 对应 1.21 {@code DamageTypeTags.WITCH_RESISTANT_TO} 在 1.12.2 可命中的伤害源。 */
    public static boolean isWitchResistant(DamageSource source) {
        return source != null
                && isWitchResistantType(source.isMagicDamage(), source.damageType);
    }

    /** 纯逻辑判定，供无 Minecraft 环境的单元测试复用。 */
    public static boolean isWitchResistantType(boolean magicDamage, String damageType) {
        return magicDamage
                || "wither".equals(damageType)
                || "dragonBreath".equals(damageType)
                || "thorns".equals(damageType);
    }

    @Override
    public boolean onInjured(EntityMaid maid, ItemStack bauble, DamageSource source, float damage) {
        if (!isWitchResistant(source)) return false;
        consume(maid, bauble);
        maid.clearActivePotions();
        return true;
    }
}
