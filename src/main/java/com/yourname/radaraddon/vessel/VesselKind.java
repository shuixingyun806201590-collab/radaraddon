package com.yourname.radaraddon.vessel;

/** Low three bits identify the hull, followed by two quarter turns from local north and a dim flag. */
public enum VesselKind {
    UNKNOWN, AIRCRAFT_FIXED, AIRCRAFT_ROTOR, NAVAL_VESSEL, GROUND_ARMOR;

    public int signal(int heading,boolean dim) {
        return this==UNKNOWN ? 0 : ordinal() | ((heading&3)<<3) | (dim && this==GROUND_ARMOR ? 32 : 0);
    }

    public static VesselKind identify(boolean flight,boolean rotor,boolean wing,boolean drive,
            boolean marine,boolean chassis,int runningGear,boolean mount,
            double length,double beam,boolean water,double clearance,double speed) {
        if (!(length>=3 && beam>=1 && Double.isFinite(speed))) return UNKNOWN;
        boolean ground=chassis || runningGear>=2 || mount;
        if (water && length>=12 && (marine || !chassis && runningGear==0 && !flight && !rotor
                && length>=1.6*beam && (drive || speed>1.5))) return NAVAL_VESSEL;
        if (!water && clearance<=1.5 && ground && !flight && !rotor && !marine) return GROUND_ARMOR;
        if (marine || chassis) return UNKNOWN;
        if (rotor && (flight || length>=5 && beam>=2)) return AIRCRAFT_ROTOR;
        boolean flying=clearance>3 && Double.isFinite(clearance) && speed>12;
        if (!water && length>=4 && beam>=3 && (flight && (wing || drive || flying)
                || wing && drive && flying)) return AIRCRAFT_FIXED;
        return UNKNOWN;
    }
}
