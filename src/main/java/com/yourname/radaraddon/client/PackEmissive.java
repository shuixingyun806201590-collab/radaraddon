package com.yourname.radaraddon.client;

import java.util.Locale;

/**
 * Colour sent to a BSL unlit program (gbuffers_spidereyes, gbuffers_beaconbeam) so that the finished frame
 * shows about the colour the mesh shows without a pack.
 * <p>
 * Those programs output {@code pow(rgb, 2.2) * 4}; the pack's tonemap multiplies by {@code exp2(2 + EXPOSURE)},
 * applies {@code x / sqrt(x * x + 1)} and encodes with {@code pow(1 / 2.2)}. Unchanged colours therefore
 * saturate: a 25% grey is shown at about 80%. The numbers are BSL v8.4 defaults.
 */
final class PackEmissive {
    /** EMISSIVE_INTENSITY in gbuffers_spidereyes and the literal 4.0 in gbuffers_beaconbeam. */
    static final float PROGRAM_GAIN = 4f;
    /** exp2(2.0 + EXPOSURE) in BSLTonemap, EXPOSURE 0. */
    static final float EXPOSURE = 4f;
    /**
     * Linear ceiling for marks (0.95 on the display scale). The tonemap only reaches 1.0 at infinity, and its
     * white path bleeds very bright channels into the dark ones: at 0.98 a pure cyan is shown with 43% red,
     * at this level with about a third.
     */
    static final float WHITE = 0.9f;
    /**
     * Constant tint for texture times vertex colour, where the texel is not known per vertex. Exact for dark
     * tones at 16^(-1/2.2) = 0.2836; this value is near the least worst-case error over the whole range
     * (middle tones about 0.08 brighter, white about 0.09 darker on the display scale).
     */
    static final float TEXTURE_TINT = 0.33f;

    private static final int[] MARK = new int[256];

    static {
        for (int i = 0; i < 256; i++) MARK[i] = Math.round(mark(i / 255f) * 255f);
    }

    private PackEmissive() {}

    /** Shown value (0..1, display encoding) for a colour channel sent to the unlit program. */
    static float displayed(float sent) {
        double x = EXPOSURE * PROGRAM_GAIN * Math.pow(Math.max(0f, sent), 2.2);
        return (float) Math.pow(x / Math.sqrt(x * x + 1.0), 1.0 / 2.2);
    }

    /** Channel to send so that {@link #displayed} returns {@code wanted}; exact up to {@link #WHITE}. */
    static float mark(float wanted) {
        double linear = Math.min(Math.pow(Math.max(0f, Math.min(1f, wanted)), 2.2), WHITE);
        double x = linear / Math.sqrt(1.0 - linear * linear);
        return (float) Math.pow(x / (EXPOSURE * PROGRAM_GAIN), 1.0 / 2.2);
    }

    /** {@link #mark(float)} for an 8-bit channel. */
    static int mark(int channel) {
        return MARK[Math.max(0, Math.min(255, channel))];
    }

    /** An 8-bit channel multiplied by {@link #TEXTURE_TINT}. */
    static int tint(int channel) {
        return Math.round(Math.max(0, Math.min(255, channel)) * TEXTURE_TINT);
    }

    /** gbuffers_beaconbeam writes sqrt(alpha); send the square so coverage stays as authored. */
    static int beaconAlpha(int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        return a == 0 ? 0 : Math.max(1, Math.round(a * a / 255f));
    }

    /** The inversion above is only known to hold for BSL; any other pack keeps the lit route. */
    static boolean supports(String packName) {
        return packName != null && packName.toLowerCase(Locale.ROOT).contains("bsl");
    }
}
