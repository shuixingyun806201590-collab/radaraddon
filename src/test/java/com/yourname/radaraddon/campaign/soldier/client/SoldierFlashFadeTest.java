package com.yourname.radaraddon.campaign.soldier.client;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SoldierFlashFadeTest {
    @Test void strongExposureIsWhiteOnceAndDecaysContinuously() {
        var fade = new SoldierFlashFade();
        assertEquals(0, fade.alpha(0));
        assertTrue(fade.expose(1.25, 1, 120));
        float last = fade.alpha(1.25);
        assertEquals(1, last);
        for (int i=1; i<=960; i++) {
            double now = 1.25 + i / 8.0;
            if (i==60) assertFalse(fade.expose(now, 1, 120));
            float alpha = fade.alpha(now);
            assertTrue(alpha >= 0 && alpha < last && last-alpha < .01f);
            last = alpha;
        }
        assertEquals(0, last);
    }

    @Test void turnedAwayKeepsVisionAndNeverSuppressesAStrongerExposure() {
        var fade = new SoldierFlashFade();
        assertTrue(fade.expose(0, .18f, 87));
        assertTrue(fade.alpha(0) < .04f);
        assertFalse(fade.expose(1, 1, 120));
        assertTrue(fade.alpha(1) > .9f);
        assertTrue(fade.expose(110, .18f, 87));
    }
}
