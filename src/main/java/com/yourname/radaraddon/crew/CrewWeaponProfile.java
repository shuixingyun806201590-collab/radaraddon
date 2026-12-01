package com.yourname.radaraddon.crew;

/** Server-confirmed physical-weapon flight choices. These ids are protocol values, not a seeker replacement. */
public record CrewWeaponProfile(int supported,int selected) {
    public static final int AUTO=0,LOW=1,HIGH=2,SAM=3,ALBM=4,ALL=31;
    public static final CrewWeaponProfile NONE=new CrewWeaponProfile(0,-1);
    public CrewWeaponProfile {
        supported&=ALL;
        if(!valid(selected) || (supported&(1<<selected))==0) selected=(supported&1)!=0?AUTO:-1;
    }
    public static boolean valid(int choice) { return choice>=AUTO && choice<=ALBM; }
    public boolean supports(int choice) { return valid(choice) && (supported&(1<<choice))!=0; }
}
