package com.yourname.radaraddon.block;

import com.yourname.radaraddon.radar.AirborneRadarProfile;

import java.util.List;

/** Approved mounting bounds in model units; RF behavior remains in the radar profile. */
public final class AirborneRadarHardware {
    public static final AirborneRadarHardware ZHUK_ME = new AirborneRadarHardware(
            "zhuk_me", AirborneRadarProfile.ZHUK_ME, 7.437629, 0.55, 15.787629, -11.34, 12.66);
    public static final AirborneRadarHardware N011M_BARS = new AirborneRadarHardware(
            "n011m_bars", AirborneRadarProfile.N011M_BARS, 7.453968, 0.55, 15.753968, -12.0, 12.0);
    public static final AirborneRadarHardware N035_IRBIS = new AirborneRadarHardware(
            "n035_irbis", AirborneRadarProfile.N035_IRBIS, 7.453968, 0.55, 15.753968, -12.0, 12.0);
    public static final AirborneRadarHardware N036_BYELKA = new AirborneRadarHardware(
            "n036_byelka", AirborneRadarProfile.N036_BYELKA, 7.503007, 0.55, 15.907695, -12.0, 12.0);
    public static final List<AirborneRadarHardware> ALL = List.of(ZHUK_ME, N011M_BARS, N035_IRBIS, N036_BYELKA);

    public final String id;
    public final AirborneRadarProfile profile;
    public final double halfWidth;
    public final double minY;
    public final double maxY;
    public final double front;
    public final double back;

    private AirborneRadarHardware(String id, AirborneRadarProfile profile, double halfWidth,
                                  double minY, double maxY, double front, double back) {
        this.id = id;
        this.profile = profile;
        this.halfWidth = halfWidth;
        this.minY = minY;
        this.maxY = maxY;
        this.front = front;
        this.back = back;
    }
}
