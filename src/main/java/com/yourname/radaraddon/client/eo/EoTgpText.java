package com.yourname.radaraddon.client.eo;

import java.util.Locale;

/** Pure text and timing rules for the pod display, kept free of Minecraft so they can be tested. */
public final class EoTgpText {
    private EoTgpText() {}

    /** Track state as a pod abbreviation. A world point is an area track; anything named is a point track. */
    public static String track(String state, boolean worldPoint) {
        if (state == null) return "----";
        return switch (state) {
            case "TRACKING" -> worldPoint ? "AREA" : "PT";
            case "ACQUIRING" -> "ACQ";
            case "MEMORY" -> "MEM";
            case "LOST" -> "LOST";
            default -> "SRCH";
        };
    }

    public static String channel(boolean thermal, boolean blackHot) {
        return thermal ? (blackHot ? "IR BHT" : "IR WHT") : "TV";
    }

    public static String fov(int level, double fovDeg) {
        int i = Math.max(0, Math.min(EoCameraMath.POD_FOV_NAME.length - 1, level));
        return String.format(Locale.ROOT, "%s %.1f°", EoCameraMath.POD_FOV_NAME[i], fovDeg);
    }

    /** Magnification relative to the widest step, as players read it ("x5.7"). */
    public static String magnification(double fovDeg) {
        if (!(fovDeg > 0.0)) return "x-";
        return String.format(Locale.ROOT, "x%.1f", EoCameraMath.screenGain(EoCameraMath.POD_FOV[0], fovDeg));
    }

    /** "R 640" below a kilometre, "R 2.43" (km) above, "R ----" when unknown. */
    public static String range(double metres) {
        if (!(metres > 0.5) || !Double.isFinite(metres)) return "R ----";
        if (metres < 1000.0) return String.format(Locale.ROOT, "R %.0f", metres);
        return String.format(Locale.ROOT, "R %.2fK", metres / 1000.0);
    }

    /** Acquire gate shrinks from 1.6x to 1x over the server's acquire time, then repeats while acquiring. */
    public static double acquireScale(long nanos) {
        double period = 0.30;
        double phase = (nanos * 1.0e-9 % period) / period;
        return 1.6 - 0.6 * phase;
    }

    /** 2 Hz on/off for memory and lasing cues. */
    public static boolean blink(long nanos, double hertz) {
        return ((long) Math.floor(nanos * 1.0e-9 * hertz * 2.0) & 1L) == 0L;
    }

    /** Hints stay for the first eight seconds after entering, then only in the full display. */
    public static boolean showHints(long enteredNanos, long nowNanos, boolean full) {
        return full || nowNanos - enteredNanos < 8_000_000_000L;
    }

    /** Status-line laser code. Seconds are appended only while the laser is on. */
    public static String laserLine(int code, boolean on, int seconds) {
        String base = String.format(Locale.ROOT, "LSR %04d", Math.floorMod(code, 10000));
        if (!on) return base;
        return base + "  LASE  " + Math.max(0, seconds) + "s";
    }

    public static int laserElapsedSeconds(long startedNanos, long nowNanos) {
        if (startedNanos <= 0L || nowNanos < startedNanos) return 0;
        return (int) Math.min(Integer.MAX_VALUE, (nowNanos - startedNanos) / 1_000_000_000L);
    }
}
