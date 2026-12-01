package com.yourname.radaraddon.crew;

/** Capabilities and confirmed states of the selected physical weapon. Actions never mean fire. */
public record CrewWeaponTools(int supported,int enabled) {
    public static final int LOCK=1,LASER=2,STABILIZER=4,PROXIMITY=8,GPS=16,PROFILE=32,OPTICAL=64,IR=128,ARM=256,ALL=511;
    public static final CrewWeaponTools NONE=new CrewWeaponTools(0,0);
    public CrewWeaponTools { supported&=ALL;enabled&=supported; }
    public boolean supports(int action) { return action>0 && (action&(action-1))==0 && (supported&action)!=0; }
    public boolean on(int action) { return supports(action) && (enabled&action)!=0; }
}
