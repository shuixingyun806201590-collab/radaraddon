package com.yourname.radaraddon.crew;

/** Current group metadata, not an unbounded list of every saved group. */
public record CrewWeaponGroupInfo(String id,String name,int index,int total,int members,int available,boolean sequential,long revision) {
    public static final CrewWeaponGroupInfo EMPTY=new CrewWeaponGroupInfo("","",0,1,0,0,false,0);
    public CrewWeaponGroupInfo {
        if(id.length()>64 || name.length()>64 || total<1 || index<0 || index>=total || members<0 || available<0 || available>members)
            throw new IllegalArgumentException("Invalid weapon group metadata");
    }
}
