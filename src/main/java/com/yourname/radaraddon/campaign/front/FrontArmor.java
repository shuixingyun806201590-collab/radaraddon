package com.yourname.radaraddon.campaign.front;

/** N-54 integration seam. No spawning until a real provider is registered.
 * A sector's stable roll can be met by escalating pressure. Survivors are not
 * culled by a falling curve, and re-entry cannot reroll the composition. */
public final class FrontArmor {
    public static final String MODEL="N-54";
    public static final long RESPAWN=6000;
    private final long[] due=new long[3];
    public int requested(FrontSector section,FrontPressure pressure,boolean home){
        return section.tanks(home,pressure.tankChance());
    }
    public void destroyed(int slot,long now){due[slot]=now+RESPAWN;}
    public boolean ready(int slot,long now){return now>=due[slot];}
}
