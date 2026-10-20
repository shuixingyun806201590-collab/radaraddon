package com.yourname.radaraddon.guidance;

/** 空空/舰空真正错过后的状态。顶层类，禁止做成内部类型。 */
public final class AamPassSnap {

    public static final int APPROACH = 0;
    public static final int MISSED = 2;

    public int phase;
    public double minDist = -1.0;
    public int recede;
    public long stamp = Long.MIN_VALUE;
    public long targetId;
}
