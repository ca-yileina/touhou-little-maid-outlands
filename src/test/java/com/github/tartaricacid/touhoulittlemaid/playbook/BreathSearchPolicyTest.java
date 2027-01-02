package com.github.tartaricacid.touhoulittlemaid.playbook;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BreathSearchPolicyTest {

    @Test
    void swimCanDescendAndRiseWithoutOverspeed() {
        assertEquals(-0.16D, BreathSearchPolicy.swimVerticalSpeed(-4.0D));
        assertEquals(0.16D, BreathSearchPolicy.swimVerticalSpeed(4.0D));
        assertEquals(0.025D, BreathSearchPolicy.swimVerticalSpeed(0.0D));
    }

    @Test
    void waypointRequiresHorizontalAndVerticalArrival() {
        assertTrue(BreathSearchPolicy.reachedWaypoint(0.1D, 0.2D, -0.1D));
        assertFalse(BreathSearchPolicy.reachedWaypoint(0.3D, 0.0D, 0.3D));
        assertFalse(BreathSearchPolicy.reachedWaypoint(0.0D, 0.5D, 0.0D));
        assertFalse(BreathSearchPolicy.reachedWaypoint(0.0D, -0.5D, 0.0D));
    }

    @Test
    void waypointResidualMotionOpposesVerticalDrift() {
        assertTrue(BreathSearchPolicy.swimVerticalSpeed(-0.2D) < 0.0D);
        assertTrue(BreathSearchPolicy.swimVerticalSpeed(0.2D) > 0.025D);
    }

    @Test
    void horizontalSteeringCanHoldTheCenterOfAShaft() {
        assertEquals(0.0D, BreathSearchPolicy.swimHorizontalSpeed(0.0D));
        assertEquals(-0.18D, BreathSearchPolicy.swimHorizontalSpeed(-2.0D));
        assertEquals(0.18D, BreathSearchPolicy.swimHorizontalSpeed(2.0D));
    }
}
