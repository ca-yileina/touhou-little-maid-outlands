package com.github.tartaricacid.touhoulittlemaid.playbook;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 远程射程 / 弓蓄力 / 弹幕弹道数值契约（纯逻辑，不启动 Minecraft）。
 */
class CombatRange26Test {
    @Test
    void approachUntilVisibleAndInsideMeleeReach() {
        assertTrue(CombatRange26.needsApproach(2, 2, false, true));
        assertFalse(CombatRange26.needsApproach(1.99, 2, false, true));
        assertTrue(CombatRange26.needsApproach(1, 2, false, false));
        assertFalse(CombatRange26.needsApproach(48, 48, true, true));
        assertTrue(CombatRange26.needsApproach(48, 48, true, false));
    }


    @Test
    void rangedTasksUseUpstreamDefaultSearchRanges() {
        double melee = CombatRange26.MELEE_SEARCH;
        assertEquals(48.0D, CombatRange26.searchRadius("ranged_attack", WorkRange26.DEFAULT, melee));
        assertEquals(64.0D, CombatRange26.searchRadius("crossbow_attack", WorkRange26.DEFAULT, melee));
        assertEquals(64.0D, CombatRange26.searchRadius("danmaku_attack", WorkRange26.DEFAULT, melee));
        assertEquals(48.0D, CombatRange26.searchRadius("trident_attack", WorkRange26.DEFAULT, melee));
        assertEquals(16.0D, CombatRange26.searchRadius("attack", WorkRange26.DEFAULT, melee));
        assertEquals(24.0D, CombatRange26.searchRadius("attack", 24, 24.0D),
                "近战任务改过工作半径后按玩家配置值");
        assertEquals(48.0D, CombatRange26.searchRadius("ranged_attack", 24, 24.0D),
                "远程任务固定按上游武器射程，不随工作半径缩放");
        assertTrue(CombatRange26.isRangedTask("ranged_attack"));
        assertFalse(CombatRange26.isRangedTask("attack"));
        assertFalse(CombatRange26.isRangedTask(null));
    }

    @Test
    void strafeRangesMatchUpstreamProjectileRanges() {
        assertEquals(15.0D, CombatRange26.strafeRange("ranged_attack"));
        assertEquals(8.0D, CombatRange26.strafeRange("crossbow_attack"));
        assertEquals(15.0D, CombatRange26.strafeRange("danmaku_attack"));
        assertEquals(8.0D, CombatRange26.strafeRange("trident_attack"));
    }

    @Test
    void bowDrawTicksMatchQuickChargeFormula() {
        assertEquals(20, CombatRange26.bowDrawTicks(0));
        assertEquals(15, CombatRange26.bowDrawTicks(1));
        assertEquals(10, CombatRange26.bowDrawTicks(2));
        assertEquals(0, CombatRange26.bowDrawTicks(4));
        assertEquals(0, CombatRange26.bowDrawTicks(5));
        assertEquals(20, CombatRange26.bowDrawTicks(-3));
    }

    @Test
    void danmakuDamageMatchesUpstreamTierMultipliers() {
        assertEquals(8.0F, CombatRange26.danmakuDamage(4.0F, 1, false), 0.001F);
        assertEquals(8.8F, CombatRange26.danmakuDamage(4.0F, 1, true), 0.001F);
        assertEquals(8.8F, CombatRange26.danmakuDamage(4.0F, 5, false), 0.001F);
        assertEquals(10.0F, CombatRange26.danmakuDamage(4.0F, 6, false), 0.001F);
    }

    @Test
    void danmakuSpeedAddsDistanceBoostAndSpeedyLevel() {
        assertEquals(0.6F, CombatRange26.danmakuSpeed(0, 0.0D), 0.001F);
        assertEquals(0.6F, CombatRange26.danmakuSpeed(0, 16.0D), 0.001F);
        assertEquals(1.0F, CombatRange26.danmakuSpeed(0, 32.0D), 0.001F);
        assertEquals(1.2F, CombatRange26.danmakuSpeed(1, 0.0D), 0.001F);
        assertEquals(3.0F, CombatRange26.danmakuSpeed(0, 200.0D), 0.001F);
        assertEquals(1.3F, CombatRange26.danmakuSpeedLevel(2, 20.0D), 0.001F);
    }

    @Test
    void inaccuracyAndArrowSpeedMatchUpstreamClamps() {
        assertEquals(0.2F, CombatRange26.danmakuInaccuracy(0.0D), 0.001F);
        assertEquals(0.1F, CombatRange26.danmakuInaccuracy(50.0D), 0.001F);
        assertEquals(0.04F, CombatRange26.danmakuInaccuracy(200.0D), 0.001F);
        assertEquals(1.0F, CombatRange26.bowInaccuracy(0.0D), 0.001F);
        assertEquals(0.55F, CombatRange26.bowInaccuracy(45.0D), 0.001F);
        assertEquals(0.1F, CombatRange26.bowInaccuracy(200.0D), 0.001F);
        assertEquals(1.6F, CombatRange26.bowArrowSpeed(5.0D), 0.001F);
        assertEquals(2.0F, CombatRange26.bowArrowSpeed(20.0D), 0.001F);
        assertEquals(3.2F, CombatRange26.bowArrowSpeed(50.0D), 0.001F);
    }
}
