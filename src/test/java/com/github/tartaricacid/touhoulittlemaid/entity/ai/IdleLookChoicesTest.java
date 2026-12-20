package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import java.util.Random;
import org.junit.jupiter.api.Test;

import static com.github.tartaricacid.touhoulittlemaid.entity.ai.IdleLookChoices.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

class IdleLookChoicesTest {
    private static Random draw(int expectedBound, int result) {
        return new Random() {
            @Override public int nextInt(int bound) {
                assertEquals(expectedBound, bound);
                return result;
            }
        };
    }

    @Test void respectsSphericalRange() {
        var choices = new IdleLookChoices<String>();
        choices.offer(WOLF, "outside", 25.01);
        assertNull(choices.choose(draw(2, 0)));
        choices.offer(CAT, "edge", 25);
        assertEquals("edge", choices.choose(draw(3, 0)));
    }

    @Test void nearestOfEachKindGetsOneSlot() {
        var choices = new IdleLookChoices<String>();
        choices.offer(PLAYER, "far", 20);
        choices.offer(PLAYER, "near", 2);
        choices.offer(PLAYER, "middle", 10);
        choices.offer(MAID, "maid", 4);
        assertEquals("near", choices.choose(draw(4, 0)));
        assertEquals("maid", choices.choose(draw(4, 1)));
    }

    @Test void idleHasTwoSlotsEvenWithAllKindsPresent() {
        var choices = new IdleLookChoices<String>();
        for (var kind : IdleLookChoices.Kind.values()) choices.offer(kind, kind.name(), 1);
        assertEquals("PARROT", choices.choose(draw(7, 4)));
        assertNull(choices.choose(draw(7, 5)));
        assertNull(choices.choose(draw(7, 6)));
    }
}
