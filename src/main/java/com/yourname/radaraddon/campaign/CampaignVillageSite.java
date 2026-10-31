package com.yourname.radaraddon.campaign;

import java.util.ArrayList;
import java.util.List;
/** Server-side journal entry; completed structures are never respawned because a block went missing. */
public final class CampaignVillageSite {
    public long anchor;
    public String type="PAC";
    public int node, variant, slot, attempt, cursor;
    public int layoutRevision=3;
    public long layoutSeed;
    public String combinationKey="";
    public boolean clusterChosen;
    public int clusterX,clusterZ,clusterQuarter;
    public long retry, roadWait=-1;
    public boolean compacted;
    public final java.util.Set<Long> owned=new java.util.HashSet<>();
    public final List<CampaignVillageLink> links=new ArrayList<>();
    public final List<CampaignVillageWrite> writes=new ArrayList<>();
}
