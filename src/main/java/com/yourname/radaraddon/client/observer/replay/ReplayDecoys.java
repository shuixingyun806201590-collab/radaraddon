package com.yourname.radaraddon.client.observer.replay;

/**
 * Countermeasure decoys in a recording (OBS-05; user 10-27 "能显示干扰物就更好了"): the server feed records the entity-less flare /
 * chaff clouds as rounds of kind {@code radaraddon:decoy_flare}, {@code decoy_chaff} or {@code decoy_both} (ObserverFeedShot.DECOY_PREFIX).
 * The player draws them apart from munitions (own colours and glyphs, own toggle) and never follows one as a munition. Pure. Top-level class.
 */
public final class ReplayDecoys {
    /** Same text as ObserverFeedShot.DECOY_PREFIX (the server side; kept apart so the client replay compiles alone). */
    public static final String PREFIX = "radaraddon:decoy_";
    public static final int FLARE_COLOR = 0xFFE27A, CHAFF_COLOR = 0xC9D6E3, BOTH_COLOR = 0xFFC8A0, MUNITION_COLOR = 0xFFB174;

    private ReplayDecoys() {
    }

    public static boolean is(String kind) {
        return kind != null && kind.startsWith(PREFIX);
    }

    public static boolean flare(String kind) {
        return is(kind) && kind.endsWith("flare");
    }

    public static boolean chaff(String kind) {
        return is(kind) && kind.endsWith("chaff");
    }

    /** Trail / glyph colour (0xRRGGBB) of a recorded round: decoys by type, munitions the common munition orange. */
    public static int color(String kind) {
        if (!is(kind)) return MUNITION_COLOR;
        return flare(kind) ? FLARE_COLOR : chaff(kind) ? CHAFF_COLOR : BOTH_COLOR;
    }

    /** Readable name for hover labels. */
    public static String label(String kind) {
        if (!is(kind)) return kind;
        return flare(kind) ? "热诱饵弹" : chaff(kind) ? "箔条" : "干扰弹（红外+雷达）";
    }
}
