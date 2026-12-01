package com.yourname.radaraddon.crew;

import net.minecraft.network.chat.Component;

/** One physical member's current native readout, not a virtual inventory. */
public record CrewWeaponMember(String id,Component name,int flags,int reason,int ap,int he,int cartridges,
                               CrewWeaponSensorState sensor) {
    public static final int PRESENT=1,READY=2,LOADED=4,PENDING=8,SIMPLE=16,ROUNDS=32,AMMO_LOCKED=64,SHARED=128,CONTROL=256;
    public boolean has(int flag) { return (flags&flag)!=0; }
}
