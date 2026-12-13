package com.yourname.radaraddon.campaign;

final class ArmorDropRules {
    private ArmorDropRules() {}

    static boolean inZone(double x,double z,double targetX,double targetZ) {
        return Math.hypot(x-targetX,z-targetZ)<=36;
    }

    static boolean clear(double dx,double dz,double bottom,double floor,int ceiling) {
        return Math.hypot(dx,dz)<=9 && bottom-floor>=40 && bottom+10<ceiling;
    }
}
