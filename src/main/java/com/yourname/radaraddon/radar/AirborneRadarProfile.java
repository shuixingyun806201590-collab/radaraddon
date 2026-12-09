package com.yourname.radaraddon.radar;

/** Gameplay radar fits. These values describe this mod, not real-world guaranteed performance. */
public final class AirborneRadarProfile {
    public static final int MAX_ID = 8;
    public static final int MAX_CANDIDATES = 12;
    public static final AirborneRadarProfile MECHANICAL_PD = new AirborneRadarProfile(
            1, "普通机载脉冲多普勒", 200.0, false, 8000.0, 2700.0, 4, 10,
            60f, 30f, 60f, 20f, false, 1.00, 2, 15);
    public static final AirborneRadarProfile AESA = new AirborneRadarProfile(
            2, "机载 AESA", 900.0, true, 8000.0, 4500.0, 8, 10,
            60f, 30f, 60f, 20f, true, 1.40, 2, 5);
    public static final AirborneRadarProfile SAPFIR_23 = new AirborneRadarProfile(
            3, "机载雷达", 120.0, false, 6000.0, 2000.0, 2, 20,
            45f, 20f, 45f, 20f, false, 0.65, 2, 15);
    public static final AirborneRadarProfile N001 = new AirborneRadarProfile(
            4, "倒卡雷达", 360.0, false, 8000.0, 3300.0, 4, 15,
            60f, 25f, 60f, 25f, false, 0.85, 2, 10);
    public static final AirborneRadarProfile ZHUK_ME = new AirborneRadarProfile(
            5, "机械扫描雷达", 520.0, false, 8000.0, 3800.0, 6, 12,
            75f, 30f, 75f, 30f, false, 1.05, 2, 8);
    public static final AirborneRadarProfile N011M_BARS = new AirborneRadarProfile(
            6, "无源相控阵雷达", 800.0, true, 12000.0, 4800.0, 8, 12,
            90f, 35f, 90f, 35f, true, 1.25, 2, 5);
    public static final AirborneRadarProfile N035_IRBIS = new AirborneRadarProfile(
            7, "高性能无源相控阵雷达", 1300.0, true, 16000.0, 6000.0, 10, 10,
            105f, 45f, 105f, 45f, true, 1.55, 2, 3);
    public static final AirborneRadarProfile N036_BYELKA = new AirborneRadarProfile(
            8, "有源相控阵雷达", 1600.0, true, 16000.0, 7000.0, 12, 8,
            120f, 60f, 120f, 60f, true, 1.80, 2, 2);

    public final int id;
    public final String name;
    public final double procGain;
    public final boolean multiPrf;
    /** Legacy compatibility metadata; the unified receiver never uses this as a physics cap. */
    @Deprecated public final double searchCap;
    /** Legacy compatibility metadata; unified capture is decided by confirmed echo quality. */
    @Deprecated public final double lockRange;
    public final int candidates;
    public final int dwellTicks;
    public final float maxAzHalf;
    public final float maxElHalf;
    public final float defaultAzHalf;
    public final float defaultElHalf;
    /** Shares the existing single query stream between broad search and its one followed track. */
    public final boolean interleavedTws;
    public final double precision;
    /** At least two distinct, reliable receiver measurements; repeated packets never count. */
    public final int captureSamples;
    /** Minimum evidence span, not a promised lock time: the fit's real dwell cadence still applies. */
    public final int captureMinTicks;

    private AirborneRadarProfile(int id, String name, double procGain, boolean multiPrf,
                                double searchCap, double lockRange, int candidates, int dwellTicks,
                                float maxAzHalf, float maxElHalf, float defaultAzHalf, float defaultElHalf,
                                boolean interleavedTws, double precision, int captureSamples, int captureMinTicks) {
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
        this.interleavedTws = interleavedTws;
        this.precision = precision;
        this.captureSamples = captureSamples;
        this.captureMinTicks = captureMinTicks;
    }

    public static boolean isKnownId(int id) {
        return id >= MECHANICAL_PD.id && id <= MAX_ID;
    }

    public static AirborneRadarProfile fromId(int id) {
        if (id == AESA.id) return AESA;
        if (id == SAPFIR_23.id) return SAPFIR_23;
        if (id == N001.id) return N001;
        if (id == ZHUK_ME.id) return ZHUK_ME;
        if (id == N011M_BARS.id) return N011M_BARS;
        if (id == N035_IRBIS.id) return N035_IRBIS;
        if (id == N036_BYELKA.id) return N036_BYELKA;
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
        if (id == ZHUK_ME.id) return "ZHUK-ME";
        if (id == N011M_BARS.id) return "BARS";
        if (id == N035_IRBIS.id) return "N035";
        if (id == N036_BYELKA.id) return "N036";
        return "PD";
    }
}
