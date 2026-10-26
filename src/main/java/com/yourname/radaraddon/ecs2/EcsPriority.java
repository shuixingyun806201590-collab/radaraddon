package com.yourname.radaraddon.ecs2;

/** Engagement order. Wire codes, append only. */
public enum EcsPriority {
    TTI(0, "按到达时间"),
    DISTANCE(1, "按距离"),
    VALUE(2, "按威胁值");

    public final int code;
    public final String label;

    EcsPriority(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public EcsPriority next() {
        return values()[(ordinal() + 1) % values().length];
    }

    public static EcsPriority fromCode(int code) {
        for (EcsPriority p : values()) if (p.code == code) return p;
        return TTI;
    }
}
