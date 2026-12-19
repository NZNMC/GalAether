package com.winlator;

import org.junit.Test;
import static org.junit.Assert.*;

public class GalGamepadTest {
    @Test public void stickIgnoresDriftAndSupportsFinePointerMovement() {
        assertEquals(0f, GalGamepad.velocity(-0.14f), 0f);
        float half = GalGamepad.velocity(0.5f);
        assertTrue(half > 0 && half < GalGamepad.velocity(1f) / 2);
        assertEquals(-half, GalGamepad.velocity(-0.5f), 0.01f);
        assertEquals(GalGamepad.velocity(1f), GalGamepad.velocity(1.3f), 0.01f);
    }
}
