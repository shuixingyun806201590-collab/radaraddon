package com.yourname.radaraddon.mixin.dh;

import org.junit.Test;
import static org.junit.Assert.*;

public class DhBridgeGlassTest {
    private static boolean apply(boolean fake, short height, short bottom, int colour, long above) {
        try {
            var method = MixinDhBridgeGlass.class.getDeclaredMethod("radaraddon$keepAir",
                    boolean.class, short.class, short.class, int.class, long.class);
            method.setAccessible(true);
            return (boolean) method.invoke(null, fake, height, bottom, colour, above);
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError(ex);
        }
    }

    private static long above(int material, int opacity, int bottom) {
        return (long) material << 60 | (long) opacity << 56 | (long) (bottom + 1) << 20 | (long) bottom << 8;
    }

    @Test public void anAirGapUnderEachSuspendedPaneSurvives() {
        // Three real columns from a deck at 178 in a dimension with minimum height -64.
        for (int y : new int[]{201,202,204}) {
            assertFalse(apply(true, (short)1, (short)242, 0xff404040,
                    above(0, 6, y + 64)));
        }
    }

    @Test public void preserveWaterAndOtherTransparencyModes() {
        assertTrue(apply(true,(short)2,(short)100,-1,above(12,8,120)));
        assertTrue(apply(true,(short)2,(short)100,-1,above(0,8,102)));
        assertTrue(apply(true,(short)2,(short)100,-1,above(0,15,120)));
        assertTrue(apply(true,(short)2,(short)100,0x7fffffff,above(0,8,120)));
        assertTrue(apply(true,(short)2,(short)100,-1,0));
        assertFalse(apply(false,(short)2,(short)100,-1,above(12,8,120)));
    }
}
