package com.yourname.radaraddon.campaign.soldier;

public final class RemoteRules {
    public static double readiness(double stress){return stress>=65?.3:stress>=25?.5:1;}
    public static double strength(int role,int kit,double d){
        if(kit==1 || kit==2)return d>75?0:Math.max(.3,(kit==1?15:11)-.23*d);
        if(kit==3)return d<=250?6:0;
        if(kit==5)return d<=170?10:0;
        if(role==SoldierKind.SNIPER)return d<=140?7:0;
        if(role==SoldierKind.LMG)return d<=96?8:0;
        return role==SoldierKind.RIFLE && d<=72?5:0;
    }
}
