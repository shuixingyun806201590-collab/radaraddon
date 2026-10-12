package com.yourname.radaraddon.ship;

import net.minecraft.util.StringRepresentable;

/** 车钟车速指令（映射到 TAOV 战舰船舵归一化 thrust -1..+1）。 */
public enum EngineOrder implements StringRepresentable {
    FULL_AHEAD(1.0f, "full_ahead", "全速前进"),
    HALF_AHEAD(0.5f, "half_ahead", "半速前进"),
    SLOW_AHEAD(0.25f, "slow_ahead", "微速前进"),
    STOP(0.0f, "stop", "停车"),
    SLOW_ASTERN(-0.25f, "slow_astern", "微速后退"),
    HALF_ASTERN(-0.5f, "half_astern", "半速后退"),
    FULL_ASTERN(-1.0f, "full_astern", "全速后退");

    private final float thrust;
    private final String name;
    private final String labelZh;

    EngineOrder(float thrust, String name, String labelZh) {
        this.thrust = thrust;
        this.name = name;
        this.labelZh = labelZh;
    }

    public float thrust() {
        return thrust;
    }

    public String labelZh() {
        return labelZh;
    }

    public EngineOrder next() {
        EngineOrder[] v = values();
        return v[(ordinal() + 1) % v.length];
    }

    public EngineOrder prev() {
        EngineOrder[] v = values();
        return v[(ordinal() + v.length - 1) % v.length];
    }

    public static EngineOrder byIndex(int i) {
        EngineOrder[] v = values();
        if (i < 0) i = 0;
        if (i >= v.length) i = v.length - 1;
        return v[i];
    }

    public static EngineOrder nearestThrust(double thrust) {
        EngineOrder best = STOP;
        double bestErr = Double.MAX_VALUE;
        for (EngineOrder o : values()) {
            double err = Math.abs(o.thrust - thrust);
            if (err < bestErr) {
                bestErr = err;
                best = o;
            }
        }
        return best;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
