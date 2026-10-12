package com.yourname.radaraddon;

/** IEEE 521 字母波段。频率由馈源设定，不再在搜索/火控 GUI 手点。 */
public enum RadarBand {
    L("L", "分米波", 0x00FF00, 8000, new int[]{85, 80, 75}),
    S("S", "厘米波", 0xFFFF00, 4500, new int[]{90, 85, 80}),
    C("C", "厘米波", 0xFFAA00, 2000,  new int[]{95, 90, 85}),
    X("X", "毫米波", 0xFF0000, 7000, new int[]{98, 95, 90}),
    KU("Ku", "毫米波", 0xFF66AA, 7000, new int[]{98, 96, 92});

    public final String code;
    public final String desc;
    public final int color;
    public final int range;
    public final int[] rcsChance;

    RadarBand(String code, String desc, int color, int range, int[] rcsChance) {
        this.code = code; this.desc = desc; this.color = color;
        this.range = range; this.rcsChance = rcsChance;
    }

    public int getRcsChance(boolean isLarge, boolean isMedium) {
        if (isLarge) return rcsChance[0];
        if (isMedium) return rcsChance[1];
        return rcsChance[2];
    }

    public static RadarBand fromString(String s) {
        if (s == null) return L;
        String u = s.trim().toUpperCase();
        if ("KU".equals(u) || "K".equals(u) || "KA".equals(u)) return KU;
        try { return valueOf(u); } catch (Exception e) { return L; }
    }

    /** IEEE 521：&lt;1 GHz 当 L，≥12 GHz 归 Ku。 */
    public static RadarBand fromGHz(float ghz) {
        float f = ghz;
        if (f < 1.0f) return L;
        if (f < 2.0f) return L;
        if (f < 4.0f) return S;
        if (f < 8.0f) return C;
        if (f < 12.0f) return X;
        return KU;
    }

    public static float bandCenterGhz(RadarBand band) {
        if (band == null) return 3.0f;
        return switch (band) {
            case L -> 1.3f;
            case S -> 3.0f;
            case C -> 6.0f;
            case X -> 9.5f;
            case KU -> 15.0f;
        };
    }

    /** 字母档差：0 同波段，1 邻档，≥2 隔档。 */
    public static int letterGap(RadarBand a, RadarBand b) {
        RadarBand x = a != null ? a : L;
        RadarBand y = b != null ? b : L;
        return Math.abs(x.ordinal() - y.ordinal());
    }
}
