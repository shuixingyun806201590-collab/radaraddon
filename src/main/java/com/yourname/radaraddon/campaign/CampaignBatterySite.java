package com.yourname.radaraddon.campaign;

/** Independent one-shot works around a real seated component; replacements at the same spot do not respawn materials. */
public final class CampaignBatterySite {
    public int node,quarter,cursor;
    public long anchor,root,retry;
    public String kind="";
    public boolean complete;
    public final java.util.Set<Long> owned=new java.util.HashSet<>();
    public final java.util.List<CampaignVillageWrite> writes=new java.util.ArrayList<>();
}
