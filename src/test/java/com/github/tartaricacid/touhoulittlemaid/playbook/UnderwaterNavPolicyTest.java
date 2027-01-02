package com.github.tartaricacid.touhoulittlemaid.playbook;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnderwaterNavPolicyTest {

    @Test
    void onlySixCardinalStepsAreAllowed() {
        assertTrue(UnderwaterNavPolicy.isCardinalStep(1, 0, 0));
        assertTrue(UnderwaterNavPolicy.isCardinalStep(0, -1, 0));
        assertFalse(UnderwaterNavPolicy.isCardinalStep(0, 0, 0));
        assertFalse(UnderwaterNavPolicy.isCardinalStep(1, 1, 0));
        assertFalse(UnderwaterNavPolicy.isCardinalStep(2, 0, 0));
        assertEquals(6, UnderwaterNavPolicy.neighborOffsets().length);
        for (int[] offset : UnderwaterNavPolicy.neighborOffsets()) {
            assertTrue(UnderwaterNavPolicy.isCardinalStep(offset[0], offset[1], offset[2]));
        }
    }

    @Test
    void heuristicIsManhattanDistance() {
        assertEquals(0, UnderwaterNavPolicy.heuristic(3, 4, 5, 3, 4, 5));
        assertEquals(7, UnderwaterNavPolicy.heuristic(0, 0, 0, -2, 3, -2));
    }

    @Test
    void reachedNodeRequiresTightHorizontalAndVerticalArrival() {
        assertTrue(UnderwaterNavPolicy.reachedNode(0.2D, -0.2D, -0.2D));
        assertFalse(UnderwaterNavPolicy.reachedNode(0.31D, 0.0D, 0.0D));
        assertFalse(UnderwaterNavPolicy.reachedNode(0.0D, 0.45D, 0.0D));
        assertFalse(UnderwaterNavPolicy.reachedNode(0.0D, -0.45D, 0.0D));
    }

    @Test
    void breathReleaseUsesHysteresisAndExemptions() {
        assertTrue(UnderwaterNavPolicy.shouldReleaseBreath(150, false, true, true));
        assertFalse(UnderwaterNavPolicy.shouldReleaseBreath(110, false, true, true));
        assertTrue(UnderwaterNavPolicy.shouldReleaseBreath(40, true, true, true));
        assertTrue(UnderwaterNavPolicy.shouldReleaseBreath(40, false, false, true));
        assertTrue(UnderwaterNavPolicy.shouldReleaseBreath(40, false, true, false));
    }

    @Test
    void potionIsDrunkOnlyWhenNoShortBreathRouteExists() {
        assertTrue(UnderwaterNavPolicy.shouldDrinkPotion(50, false, false, 0, false));
        assertTrue(UnderwaterNavPolicy.shouldDrinkPotion(60, false, true, 20, false));
        assertFalse(UnderwaterNavPolicy.shouldDrinkPotion(60, false, true, 6, false));
        assertFalse(UnderwaterNavPolicy.shouldDrinkPotion(90, false, false, 0, false));
        assertFalse(UnderwaterNavPolicy.shouldDrinkPotion(50, true, false, 0, false));
        assertFalse(UnderwaterNavPolicy.shouldDrinkPotion(50, false, false, 0, true));
        assertFalse(UnderwaterNavPolicy.shouldDrinkPotion(-5, false, false, 0, false));
    }
}
