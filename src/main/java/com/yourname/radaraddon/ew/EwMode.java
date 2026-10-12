package com.yourname.radaraddon.ew;

public enum EwMode {
    OFF,
    EA,
    EP,
    GST;

    public static EwMode byOrd(int ord) {
        EwMode[] v = values();
        if (ord < 0 || ord >= v.length) return OFF;
        return v[ord];
    }

    public EwMode next() {
        return byOrd((ordinal() + 1) % values().length);
    }

    public int fePerTick() {
        return switch (this) {
            case OFF -> 0;
            case EA -> 45;
            case EP -> 48;
            case GST -> 72;
        };
    }

    public String hudTag() {
        return switch (this) {
            case OFF -> "STBY";
            case EA -> "EA";
            case EP -> "EP";
            case GST -> "GST";
        };
    }
}
