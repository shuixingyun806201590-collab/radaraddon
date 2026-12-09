package com.yourname.radaraddon.radar;

/** Values used by one air classification. Contains no world, player or ship references. */
public final class AirTargetDiagnostic {
    public String source = "未判定";
    public String taovType = "";
    public String campaignKind = "";
    public double bottom = Double.NaN;
    public double floor = Double.NaN;
    public double reportedBottom = Double.NaN;
    public boolean terrainLoaded;
    public boolean airborne;

    public void heightFrom(AirTargetDiagnostic measured) {
        source = measured.source;
        bottom = measured.bottom;
        floor = measured.floor;
        reportedBottom = measured.reportedBottom;
        terrainLoaded = measured.terrainLoaded;
        airborne = measured.airborne;
    }
}
