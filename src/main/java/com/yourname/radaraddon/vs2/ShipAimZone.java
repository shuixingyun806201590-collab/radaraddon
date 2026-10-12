package com.yourname.radaraddon.vs2;

/** 稳定舰体锚点的战术区域。 */
public enum ShipAimZone {
    WATERLINE,
    SIDE,
    DECK,
    SUPERSTRUCTURE,
    CENTER_MASS;

    public static ShipAimZone fromOrdinal(int ordinal) {
        ShipAimZone[] all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : CENTER_MASS;
    }
}
