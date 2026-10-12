package com.yourname.radaraddon.sensor;

public final class IlluminatePulse {
    public final long targetId;
    public final long sourceId;
    public final IlluminateKind kind;
    public final double headingDeg;
    public final float power;
    public final long tick;

    public IlluminatePulse(long targetId, long sourceId, IlluminateKind kind,
                           double headingDeg, float power, long tick) {
        this.targetId = targetId;
        this.sourceId = sourceId;
        this.kind = kind != null ? kind : IlluminateKind.SEARCH;
        this.headingDeg = headingDeg;
        this.power = power;
        this.tick = tick;
    }

    public int rank() {
        return switch (kind) {
            case PITBULL -> 4;
            case SARH -> 3;
            case TRACK -> 2;
            case SEARCH -> 1;
            default -> 0;
        };
    }
}
