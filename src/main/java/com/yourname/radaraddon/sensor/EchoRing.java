package com.yourname.radaraddon.sensor;

/** 船体坐标系里的水平回波圈。36 个方位 × 5 个波段，另加 5 个机腹数。 */
public final class EchoRing {
    public static final int AZ = 36;
    public static final int BANDS = 5;

    public final float[] az = new float[AZ * BANDS];
    public final float[] plan = new float[BANDS];
    public final byte[] gloss = new byte[AZ * BANDS];
    /** 36 个方位最外那格相对船心的船坞水平偏移。五个波段共用这一圈外壳。没打到是 NaN。 */
    public final float[] hullX = nanAz();
    public final float[] hullZ = nanAz();
    public boolean complete;
    /** 有未过期涂层且峰值够大时，搜索才用这圈替换面回波。透视只要 complete 就画。 */
    public boolean radar;
    public int volumeHash;

    private static float[] nanAz() {
        float[] a = new float[AZ];
        java.util.Arrays.fill(a, Float.NaN);
        return a;
    }
}
