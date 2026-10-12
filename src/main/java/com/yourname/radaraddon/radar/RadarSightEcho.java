package com.yourname.radaraddon.radar;

/** 一艘船的水平回波圈，长度已经压成 0–255。方位 0 是船头。 */
public final class RadarSightEcho {
    public static final int AZ = 36;
    public static final int BANDS = 5;

    public final float x, y, z;
    public final float fx, fy, fz;
    public final float ux, uy, uz;
    public final byte[] gloss;
    /** 36 个方位最外那格相对船心的水平偏移。船头是 +Z。 */
    public final float[] hullX;
    public final float[] hullZ;
    /** 每个波段、每个方位，参考雷达能发现的距离（格）。波段优先，和 gloss 一样。 */
    public final int[] rangeM;

    public RadarSightEcho(float x, float y, float z,
                          float fx, float fy, float fz,
                          float ux, float uy, float uz,
                          byte[] gloss, float[] hullX, float[] hullZ, int[] rangeM) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.fx = fx;
        this.fy = fy;
        this.fz = fz;
        this.ux = ux;
        this.uy = uy;
        this.uz = uz;
        this.gloss = gloss != null && gloss.length == AZ * BANDS ? gloss : new byte[AZ * BANDS];
        this.hullX = hullX != null && hullX.length == AZ ? hullX : new float[AZ];
        this.hullZ = hullZ != null && hullZ.length == AZ ? hullZ : new float[AZ];
        this.rangeM = rangeM != null && rangeM.length == AZ * BANDS ? rangeM : new int[AZ * BANDS];
    }
}
