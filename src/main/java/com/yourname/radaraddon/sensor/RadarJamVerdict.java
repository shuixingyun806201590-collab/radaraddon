package com.yourname.radaraddon.sensor;

public final class RadarJamVerdict {
    public static final RadarJamVerdict NONE =
            new RadarJamVerdict(false, false, false, false, 0f, 0L);

    public final boolean inBeam;
    public final boolean hdn;
    public final boolean dome;
    public final boolean forcedBlind;
    public final float strength;
    public final long jammerShipId;
    /** Presence indicator only: each target's S/(N+J) and track state decide suppression. */
    public final boolean qualityBased;

    public RadarJamVerdict(boolean inBeam, boolean hdn, boolean dome, boolean forcedBlind,
                           float strength, long jammerShipId) {
        this(inBeam, hdn, dome, forcedBlind, strength, jammerShipId, false);
    }

    public RadarJamVerdict(boolean inBeam, boolean hdn, boolean dome, boolean forcedBlind,
                           float strength, long jammerShipId, boolean qualityBased) {
        this.inBeam = inBeam;
        this.hdn = hdn;
        this.dome = dome;
        this.forcedBlind = forcedBlind;
        this.strength = strength;
        this.jammerShipId = jammerShipId;
        this.qualityBased = qualityBased;
    }
}
