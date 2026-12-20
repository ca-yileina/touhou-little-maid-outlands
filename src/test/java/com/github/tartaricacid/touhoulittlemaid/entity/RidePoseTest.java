package com.github.tartaricacid.touhoulittlemaid.entity;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RidePoseTest {
    @Test void seatsUseSyncedJoyName() {
        for (String clip : new String[]{"gomoku", "computer", "keyboard", "bookshelf"}) {
            assertEquals(clip, RidePose.select(JoyType.byName(switch (clip) {
                case "bookshelf" -> "BookShelf";
                default -> Character.toUpperCase(clip.charAt(0)) + clip.substring(1);
            }), false, false, name -> true));
        }
        assertEquals("picnic", RidePose.select(JoyType.ON_HOME_MEAL, false, false, name -> true));
    }

    @Test void vehiclesUseOwnClip() {
        assertEquals("boat", RidePose.select(null, true, false, name -> true));
        assertEquals("vehicle$minecraft:player", RidePose.select(null, false, true, name -> true));
    }

    @Test void unknownSeatFallsBackToChair() {
        assertEquals("chair", RidePose.select(null, false, false, name -> true));
        assertEquals("chair", RidePose.select(JoyType.KEYBOARD, false, false, name -> !name.equals("keyboard")));
    }

    @Test void minimalPack() {
        assertEquals("sit", RidePose.select(null, true, false, "sit"::equals));
        assertNull(RidePose.select(null, false, true, "idle"::equals));
    }
}
