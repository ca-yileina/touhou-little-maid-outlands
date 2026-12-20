package com.github.tartaricacid.touhoulittlemaid.event;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidCombatLogic;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * 女仆攻击友伤兜底：箭矢 / 弹幕 / 横扫在发射后仍可能命中原目标以外的实体，
 * 这里按上游 EntityDanmaku 的 Player / same owner / isAlliedTo 规则拦截，
 * 避免远程女仆误伤主人、同队玩家、同伴女仆或自家宠物。
 */
public final class MaidCombatEvents {

    @SubscribeEvent
    public void onLivingAttack(LivingAttackEvent event) {
        EntityLivingBase victim = event.getEntityLiving();
        if (victim == null || victim.world == null || victim.world.isRemote) return;
        Entity trueSource = event.getSource().getTrueSource();
        if (!(trueSource instanceof EntityMaid maid)) return;
        if (MaidCombatLogic.isFriendlyFire(maid, victim)) {
            event.setCanceled(true);
        }
    }
}
