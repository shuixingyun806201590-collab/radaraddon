package com.yourname.radaraddon.guidance;

/**
 * 出站弹灯语。必须顶层类。
 * bit0 DL 中制导、bit1 STT 照射、bit2 PB pitbull、bit3 G 过载饱和。
 */
public final class SeekerLampSnap {
    public static final int DL = 1;
    public static final int STT = 2;
    public static final int PB = 4;
    public static final int G = 8;

    public final int entityId;
    public final byte flags;

    public SeekerLampSnap(int entityId, byte flags) {
        this.entityId = entityId;
        this.flags = flags;
    }

    public boolean dl() {
        return (flags & DL) != 0;
    }

    public boolean stt() {
        return (flags & STT) != 0;
    }

    public boolean pb() {
        return (flags & PB) != 0;
    }

    public boolean gSat() {
        return (flags & G) != 0;
    }

    public static byte pack(boolean dl, boolean stt, boolean pb, boolean g) {
        byte f = 0;
        if (dl) f |= DL;
        if (stt) f |= STT;
        if (pb) f |= PB;
        if (g) f |= G;
        return f;
    }
}
