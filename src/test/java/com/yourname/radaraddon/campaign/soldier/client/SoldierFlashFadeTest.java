package com.yourname.radaraddon.campaign.soldier.client;

import org.junit.Test;
import static org.junit.Assert.*;

public class SoldierFlashFadeTest {
    @Test public void strongExposureIsWhiteOnceAndDecaysContinuously() {
        var fade = new SoldierFlashFade();
        assertEquals(0, fade.alpha(0), 0f);
        assertTrue(fade.expose(1.25, 1, 80));
        float last = fade.alpha(1.25);
        assertEquals(1, last, 0f);
        for (int i=1; i<=640; i++) {
            double now = 1.25 + i / 8.0;
            if (i==60) assertFalse(fade.expose(now, 1, 80));
            float alpha = fade.alpha(now);
            if (i <= 80) assertEquals(1, alpha, 0);
            else assertTrue(alpha >= 0 && alpha < last && last-alpha < .003f);
            if (i == 360) assertEquals(.5f, alpha, .00001f);
            last = alpha;
        }
        assertEquals(0, last, 0f);
    }

    @Test public void turnedAwayKeepsVisionAndNeverSuppressesAStrongerExposure() {
        var fade = new SoldierFlashFade();
        assertTrue(fade.expose(0, .18f, 87));
        assertTrue(fade.alpha(0) < .04f);
        assertTrue(fade.expose(1, 1, 80));
        assertTrue(fade.alpha(1) > .9f);
        assertTrue(fade.expose(110, .18f, 87));
    }
}
