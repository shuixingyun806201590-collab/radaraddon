package com.yourname.radaraddon.campaign;

import java.util.List;
/** Stable pure layout, including the shared lane and an exit beyond every future module footprint. */
public record CampaignClusterPlan(String key,List<CampaignClusterPiece> pieces,int groups,int minX,int maxX,int minZ,int maxZ,int gateX,int gateZ) {
    public boolean reserved(int x,int z){for(CampaignClusterPiece p:pieces)if(x>=p.minX()&&x<=p.maxX()&&z>=p.minZ()&&z<=p.maxZ())return true;return false;}
}
