package com.yourname.radaraddon.crew;

/** Read-only head indication. No target identity or range is exposed. */
public record CrewWeaponSensorState(int family,boolean enabled,int state,float signal,int contacts) {
    public static final int NONE=0,IR=1,ARM=2;
    public static final CrewWeaponSensorState EMPTY=new CrewWeaponSensorState(NONE,false,0,0,0);
}
