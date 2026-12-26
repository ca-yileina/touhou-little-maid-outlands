package com.github.tartaricacid.touhoulittlemaid.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** r42 数据化食物 / 可偷吃标签纯策略测试（不依赖 Minecraft）。 */
class MaidFoodPolicyTest {

    @Test
    void builtinTemptationItemsCoverVanillaSweetFoods() {
        assertTrue(MaidFoodPolicy.isTemptation("minecraft:cake"));
        assertTrue(MaidFoodPolicy.isTemptation("minecraft:pumpkin_pie"));
        assertTrue(MaidFoodPolicy.isTemptation("minecraft:cookie"));
        assertTrue(MaidFoodPolicy.isTemptation("minecraft:apple"));
        assertTrue(MaidFoodPolicy.isTemptation("minecraft:golden_apple"));
        assertTrue(MaidFoodPolicy.isTemptation("minecraft:bread"));
        assertFalse(MaidFoodPolicy.isTemptation("minecraft:rotten_flesh"));
        assertFalse(MaidFoodPolicy.isTemptation(null));
    }

    @Test
    void builtinEdibleOresIncludeCakeAndMaidEdible() {
        assertTrue(MaidFoodPolicy.isEdibleOre("cake"));
        assertTrue(MaidFoodPolicy.isEdibleOre("maid_edible"));
        assertFalse(MaidFoodPolicy.isEdibleOre("stone"));
        assertFalse(MaidFoodPolicy.isEdibleOre(null));
    }

    @Test
    void registrationIsCaseInsensitiveAndIdempotent() {
        assertTrue(MaidFoodPolicy.registerTemptation("modded:berry_tart"));
        assertFalse(MaidFoodPolicy.registerTemptation("MODDED:BERRY_TART"));
        assertTrue(MaidFoodPolicy.isTemptation("Modded:Berry_Tart"));
        assertTrue(MaidFoodPolicy.registerEdibleOre("modded_pie"));
        assertFalse(MaidFoodPolicy.registerEdibleOre("MODDED_PIE"));
        assertTrue(MaidFoodPolicy.isEdibleOre("MODDED_PIE"));
        assertFalse(MaidFoodPolicy.registerTemptation(""));
        assertFalse(MaidFoodPolicy.registerEdibleOre(null));
    }

    @Test
    void accessorsReturnDefensiveCopies() {
        var temptations = MaidFoodPolicy.temptationItems();
        var ores = MaidFoodPolicy.edibleOres();
        assertThrows(UnsupportedOperationException.class, () -> temptations.add("x"));
        assertThrows(UnsupportedOperationException.class, () -> ores.add("x"));
    }
}
