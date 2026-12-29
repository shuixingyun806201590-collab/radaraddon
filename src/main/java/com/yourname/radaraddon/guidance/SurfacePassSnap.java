package com.yourname.radaraddon.guidance;

/** 对地/对海过靶状态。顶层类，供制导 tick 读写，禁止做成内部类型。 */
public final class SurfacePassSnap {

    public static final int MID = 0;
    public static final int TERMINAL = 1;
    public static final int MISSED = 2;

    public int phase;
    /** 负值表示还没有最近接近记录。 */
    public double minDist = -1.0;
    public int recede;
    public double previousDist = -1;
    public long stamp = Long.MIN_VALUE;
    public long targetId;
}
