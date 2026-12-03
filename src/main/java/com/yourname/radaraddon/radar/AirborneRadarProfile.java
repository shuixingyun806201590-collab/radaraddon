package com.yourname.radaraddon.radar;

/** Gameplay radar fits. These values describe this mod, not real-world guaranteed performance. */
public final class AirborneRadarProfile {
    public static final AirborneRadarProfile MECHANICAL_PD = new AirborneRadarProfile(
            1, "普通机载脉冲多普勒", 200.0, false, 8000.0, 2700.0, 4, 10,
            60f, 30f, 60f, 20f);
    public static final AirborneRadarProfile AESA = new AirborneRadarProfile(
            2, "机载 AESA", 900.0, true, 8000.0, 4500.0, 8, 10,
            60f, 30f, 60f, 20f);
    public static final AirborneRadarProfile SAPFIR_23 = new AirborneRadarProfile(
            3, "蓝宝石-23", 120.0, false, 6000.0, 2000.0, 2, 20,
            45f, 20f, 45f, 15f);
    public static final AirborneRadarProfile N001 = new AirborneRadarProfile(
            4, "N001 倒卡雷达", 360.0, false, 8000.0, 3300.0, 4, 15,
            60f, 25f, 60f, 20f);

    public final int id;
    public final String name;
    public final double procGain;
    public final boolean multiPrf;
    public final double searchCap;
    public final double lockRange;
    public final int candidates;
    public final int dwellTicks;
    public final float maxAzHalf;
    public final float maxElHalf;
    public final float defaultAzHalf;
    public final float defaultElHalf;

    private AirborneRadarProfile(int id, String name, double procGain, boolean multiPrf,
                                double searchCap, double lockRange, int candidates, int dwellTicks,
                                float maxAzHalf, float maxElHalf, float defaultAzHalf, float defaultElHalf) {
        this.id = id;
        this.name = name;
        this.procGain = procGain;
        this.multiPrf = multiPrf;
        this.searchCap = searchCap;
        this.lockRange = lockRange;
        this.candidates = candidates;
        this.dwellTicks = dwellTicks;
        this.maxAzHalf = maxAzHalf;
        this.maxElHalf = maxElHalf;
        this.defaultAzHalf = defaultAzHalf;
        this.defaultElHalf = defaultElHalf;
    }

    public static AirborneRadarProfile fromId(int id) {
        if (id == AESA.id) return AESA;
        if (id == SAPFIR_23.id) return SAPFIR_23;
        if (id == N001.id) return N001;
        return MECHANICAL_PD;
    }

    public static String labelOf(int id) {
        if (id == 0) return "未识别射频天线";
        return fromId(id).name;
    }

    public static String shortLabelOf(int id) {
        if (id == 0) return "RF ?";
        if (id == AESA.id) return "AESA";
        if (id == SAPFIR_23.id) return "SAPFIR-23";
        if (id == N001.id) return "N001";
        return "PD";
    }
}
