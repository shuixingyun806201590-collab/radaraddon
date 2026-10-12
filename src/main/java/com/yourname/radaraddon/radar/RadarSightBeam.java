package com.yourname.radaraddon.radar;

/** One searchlight / STT stare in world space. Top-level: not nested on EventBus. */
public final class RadarSightBeam {
    public static final byte KIND_SEARCH = 0;
    public static final byte KIND_TWS = 1;
    public static final byte KIND_AIR = 2;
    public static final byte KIND_STT = 3;
    /** EA / ground_ew 干扰锥。新取值，不改包形。 */
    public static final byte KIND_JAM = 4;
    /** EP/GST 欺骗指向。新取值，不改包形。 */
    public static final byte KIND_DECOY = 5;

    public final float ox, oy, oz;
    public final float headingDeg;
    public final float prevHeadingDeg;
    public final float halfDeg;
    public final float range;
    public final byte kind;
    public final boolean lookDown;
    public final boolean dwell;
    /** VS / feed / AESA boresight elevation, +up. */
    public final float pitchDeg;
    public final float halfElDeg;
    public final float elBelowDeg;
    /** {@link com.yourname.radaraddon.sensor.RadarQuery#EL_FAN} or pencil. */
    public final byte elPattern;
    /** PRF unambiguous range (game c/2). 0 = omit rings. */
    public final float unambRange;
    /** First sea-multipath null for a ~12m skimmer. 0 = omit. */
    public final float mpNullR;
    /** Feed GHz / HPBW / aperture. Packed on wire. */
    public final float freqGhz;
    public final float feedHpbw;
    public final int apW;
    public final int apH;
    public final float apertureEff;

    public RadarSightBeam(float ox, float oy, float oz, float headingDeg, float prevHeadingDeg,
                          float halfDeg, float range, byte kind, boolean lookDown, boolean dwell) {
        this(ox, oy, oz, headingDeg, prevHeadingDeg, halfDeg, range, kind, lookDown, dwell,
                0f, 12f, 8f, (byte) 0, 0f, 0f);
    }

    public RadarSightBeam(float ox, float oy, float oz, float headingDeg, float prevHeadingDeg,
                          float halfDeg, float range, byte kind, boolean lookDown, boolean dwell,
                          float pitchDeg, float halfElDeg, float elBelowDeg, byte elPattern) {
        this(ox, oy, oz, headingDeg, prevHeadingDeg, halfDeg, range, kind, lookDown, dwell,
                pitchDeg, halfElDeg, elBelowDeg, elPattern, 0f, 0f);
    }

    public RadarSightBeam(float ox, float oy, float oz, float headingDeg, float prevHeadingDeg,
                          float halfDeg, float range, byte kind, boolean lookDown, boolean dwell,
                          float pitchDeg, float halfElDeg, float elBelowDeg, byte elPattern,
                          float unambRange, float mpNullR) {
        this(ox, oy, oz, headingDeg, prevHeadingDeg, halfDeg, range, kind, lookDown, dwell,
                pitchDeg, halfElDeg, elBelowDeg, elPattern, unambRange, mpNullR,
                0f, 0f, 0, 0, 0f);
    }

    public RadarSightBeam(float ox, float oy, float oz, float headingDeg, float prevHeadingDeg,
                          float halfDeg, float range, byte kind, boolean lookDown, boolean dwell,
                          float pitchDeg, float halfElDeg, float elBelowDeg, byte elPattern,
                          float unambRange, float mpNullR,
                          float freqGhz, float feedHpbw, int apW, int apH, float apertureEff) {
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
        this.headingDeg = headingDeg;
        this.prevHeadingDeg = prevHeadingDeg;
        this.halfDeg = halfDeg;
        this.range = range;
        this.kind = kind;
        this.lookDown = lookDown;
        this.dwell = dwell;
        this.pitchDeg = pitchDeg;
        this.halfElDeg = halfElDeg;
        this.elBelowDeg = elBelowDeg;
        this.elPattern = elPattern;
        this.unambRange = unambRange;
        this.mpNullR = mpNullR;
        this.freqGhz = freqGhz;
        this.feedHpbw = feedHpbw;
        this.apW = apW;
        this.apH = apH;
        this.apertureEff = apertureEff;
    }
}
