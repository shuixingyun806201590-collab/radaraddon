package com.yourname.radaraddon.dhground.client;

import java.lang.reflect.Field;

/** Actual scene boundaries come from Forge. The optional presentation thread
 * counts successful presents (including synthetic ones) on its own clock. */
final class DhGroundFrameEvidence {
    private Field shown, generated;
    private int lastShown, lastGenerated;

    void begin() {
        shown = generated = null;
        try {
            Class<?> pulse = Class.forName("haihou.frame.continuity.FramePulse", false,
                    DhGroundFrameEvidence.class.getClassLoader());
            Field present = counter(pulse, "shown"), synthetic = counter(pulse, "generated");
            if (present != null && synthetic != null) {
                shown = present;
                generated = synthetic;
                sample(null, 0);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            // No dependency on a specific presentation provider.
            shown = generated = null;
        }
    }

    private static Field counter(Class<?> owner, String name) throws NoSuchFieldException {
        Field f = owner.getDeclaredField(name);
        int flags = f.getModifiers();
        return f.getType() == int.class && java.lang.reflect.Modifier.isStatic(flags)
                && java.lang.reflect.Modifier.isVolatile(flags) && f.trySetAccessible() ? f : null;
    }

    void sample(long[] row, int offset) {
        if (row != null) row[offset] = row[offset+1] = -1;
        if (shown == null) return;
        try {
            int total = shown.getInt(null), synthetic = generated.getInt(null);
            int presents = total - lastShown, inserts = synthetic - lastGenerated;
            lastShown = total;
            lastGenerated = synthetic;
            if (row != null && presents >= 0 && inserts >= 0) {
                // Independent deltas. A present can straddle two reads.
                row[offset] = presents;
                row[offset+1] = inserts;
            }
        } catch (IllegalAccessException | RuntimeException | LinkageError unavailable) {
            shown = generated = null;
        }
    }

    /** 1 = single flip and poll, 2 = flip bypass verified from one world
     * render + ordered Forge end/start boundaries, 0 = ambiguous. */
    static int classify(long[] a, int off, int starts, int ends) {
        long flips = a[off+7], polls = a[off+8];
        if (polls != 1 || a[off+10] != 1 || starts != 1 || ends != 1) return 0;
        if (a[off] < 0 || a[off] > a[off+1] || a[off+1] > a[off+2]
                || a[off+2] > a[off+3] || a[off+3] > a[off+4]) return 0;
        return flips == 1 ? 1 : flips == 0 ? 2 : 0;
    }
}
