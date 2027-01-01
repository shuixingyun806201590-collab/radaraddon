package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.destruction.LegacyBlastShield;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import org.junit.Test;

import static org.junit.Assert.*;

public class LegacyBlastFalloffTest {
    @Test public void fullCoreSmoothTransitionAndFiniteEdge() {
        double radius = 14;
        assertEquals(1, LegacyBlastFalloff.factor(0, radius), 0);
        assertEquals(1, LegacyBlastFalloff.factor(1.5, radius), 0);
        assertEquals(0.8828125, LegacyBlastFalloff.factor(4.625, radius), 0);
        assertEquals(0.625, LegacyBlastFalloff.factor(7.75, radius), 0);
        assertEquals(0.3671875, LegacyBlastFalloff.factor(10.875, radius), 0);
        assertEquals(0.25, LegacyBlastFalloff.factor(radius, radius), 0);
        assertEquals(0, LegacyBlastFalloff.factor(Math.nextUp(radius), radius), 0);
        assertEquals(0, LegacyBlastFalloff.factor(Math.hypot(12, 12), radius), 0);
    }

    @Test public void damageDecreasesAcrossEveryLegacyRadius() {
        for (double radius : new double[]{8.5, 10, 10.5, 12, 14, 20.5, TaovHeBlast.bombHurtRadius(20)}) {
            double previous = 1;
            for (int i = 1; i <= 100; i++) {
                double factor = LegacyBlastFalloff.factor(radius * (i / 100.0), radius);
                assertTrue(factor <= previous && factor >= 0.25);
                previous = factor;
            }
            assertEquals(0.25, previous, 0);
        }
    }

    @Test public void ordinaryBombUsesHeDamageBeforeCover() {
        double radius = TaovHeBlast.bombHurtRadius(20);
        double peak = TaovHeBlast.bombHurt(20);
        assertEquals(14.4, radius, 1e-9);
        assertEquals(42, peak, 0);
        double edge = peak * LegacyBlastFalloff.factor(radius, radius);
        assertEquals(10.5, LegacyBlastShield.scale(edge, 1), 0);
        assertEquals(5.25, LegacyBlastShield.scale(edge, 0.5f), 0);
        assertEquals(0, LegacyBlastShield.scale(peak, 0), 0);
    }

    @Test public void invalidDistancesAndRadiiDealNothing() {
        for (double invalid : new double[]{-1, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertEquals(0, LegacyBlastFalloff.factor(invalid, 10), 0);
            assertEquals(0, LegacyBlastFalloff.factor(0, invalid), 0);
        }
        assertEquals(0, LegacyBlastFalloff.factor(0, 0), 0);
        assertEquals(1, LegacyBlastFalloff.factor(1.5, 1.5), 0);
        assertEquals(0, LegacyBlastFalloff.factor(1.5, 1), 0);
    }
}
