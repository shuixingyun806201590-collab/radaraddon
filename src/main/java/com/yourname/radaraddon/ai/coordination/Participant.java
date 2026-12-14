package com.yourname.radaraddon.ai.coordination;

import java.util.UUID;

/** One commandable game group, never an individual passenger. Null owner means campaign. */
public record Participant(String key, UUID owner, int town, int type, double x, double z,
                          int size, boolean available, boolean real) {
    public static final int FOOT=1, VEHICLE=2, HELI=4, FIGHTER=8, BOMBER=16, ALL=31;
    public boolean air() { return type > VEHICLE; }
    public double speed() { return switch(type) {
        case FOOT -> 4; case VEHICLE -> 6; case HELI -> 30; default -> 80;
    }; }
    public String label() { return switch(type) {
        case FOOT -> "步兵班"; case VEHICLE -> "车辆"; case HELI -> "直升机";
        case FIGHTER -> "战斗机"; default -> "轰炸机";
    }; }
}
