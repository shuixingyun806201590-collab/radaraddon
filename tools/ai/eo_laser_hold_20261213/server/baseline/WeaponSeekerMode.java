package com.yourname.radaraddon.eo;

/** A sensor choice, independent from radar steering laws and trajectory shape. */
public enum WeaponSeekerMode {
    VISIBLE, INFRARED, LASER, TV, GPS;

    public OpticalChannel channel() {
        return this == INFRARED ? OpticalChannel.THERMAL : this == LASER ? OpticalChannel.LASER : OpticalChannel.TV;
    }
    public static WeaponSeekerMode parse(String value) {
        try { return valueOf(value); } catch (RuntimeException ex) { return VISIBLE; }
    }
}

