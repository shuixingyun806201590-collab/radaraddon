package com.yourname.radaraddon.client.eo;

import java.util.Locale;

/** Text rules for the warhead view. Pure, testable without Minecraft. */
public final class EoWeaponViewText {
    private EoWeaponViewText() {}

    public static String authority(int mode) {
        return mode == 3 ? "MITL  TV" : mode >= 0 ? "VIEW ONLY" : "MITL  LEGACY";
    }

    public static String clock(int ticks) {
        int s = Math.max(0, ticks) / 20;
        return String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60);
    }

    /** Remaining command time as a 0..1 fraction. */
    public static double remain(int remainTicks, int maxTicks) {
        if (maxTicks <= 0) return 0.0;
        return Math.max(0.0, Math.min(1.0, remainTicks / (double) maxTicks));
    }

    /** Below a fifth of the command budget the link line turns to a caution. */
    public static boolean low(double remain) {
        return remain < 0.2;
    }

    public static String speedAlt(double kmh, double altM) {
        return String.format(Locale.ROOT, "V %d   ALT %d", Math.max(0, (int) Math.round(kmh)), (int) Math.round(altM));
    }
}
