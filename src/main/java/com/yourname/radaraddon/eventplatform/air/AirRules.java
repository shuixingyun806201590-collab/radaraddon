package com.yourname.radaraddon.eventplatform.air;

final class AirRules {
    private AirRules() {}

    static final int CAPACITY = 4, LONG_RANGE = 1200, CLOSE_RANGE = 180;
    static final int REFRESH = 6, MAX_NODES = 32, MAX_CONTACTS = 128;

    static int code(String side) {
        return "red".equals(side) ? 6131 : "blue".equals(side) ? 7426 : 0;
    }

    static boolean hostile(String side, String other) {
        return code(side) != 0 && code(other) != 0 && !side.equals(other);
    }

    static boolean visible(String side, String other) {
        return code(side) != 0 && side.equals(other);
    }

    static int speedLimit(boolean active, String side, int limit) {
        return active && code(side) != 0 && limit > 0 ? Math.min(1000, limit) : 1000;
    }

    static boolean reloadDue(long now, long since, int seconds, int ammo) {
        return ammo < CAPACITY && since >= 0 && now - since >= Math.max(1, seconds) * 20L;
    }
}
