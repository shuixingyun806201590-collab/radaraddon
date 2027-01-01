package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.road.*;
import com.yourname.radaraddon.worldgen.continent.ContinentGuide;
import com.yourname.radaraddon.worldgen.continent.ContinentTerrain;
import com.yourname.radaraddon.worldgen.continent.ContinentTrunkNet;
import net.minecraft.server.level.ServerLevel;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Detached indexing of native roads. Only a finished graph and its matching navigation masks are published. */
final class CampaignTrunkRoads {
    final RoadGraph graph;
    final CampaignRoadBuilder builder;
    private CampaignTrunkRoads(ContinentGuide guide,List<RoadVertex> sites,int[] y,List<RoadEdge> saved) {
        graph=TrunkRoadGraph.build(guide,sites,y);
        for(var old:saved) {
            RoadEdge next=graph.edge(old.id);
            if(next==null || !RoadVerifier.sameRoute(old,next)) continue;
            next.state=old.state; next.done=old.done; next.blockedSections=old.blockedSections;
        }
        builder=new CampaignRoadBuilder(0,CampaignRoads.PARAMS);
        builder.reset(graph);
        graph.warmBlockMask(CampaignRoads.PARAMS,builder::cachedLine,Integer.MAX_VALUE);
    }

    static ContinentTrunkNet net() {
        var guide=ContinentTerrain.guide();
        return guide==null ? ContinentTrunkNet.EMPTY : guide.trunks();
    }

    static boolean active() { return !net().lines().isEmpty(); }

    static CompletableFuture<CampaignTrunkRoads> prepare(ServerLevel level,CampaignSavedData d,RoadGraph old,List<RoadVertex> sites) {
        var guide=ContinentTerrain.guide();
        var cities=CampaignCityData.get(level);
        int[] y=new int[sites.size()];
        for(int i=0;i<y.length;i++) {
            var v=sites.get(i);
            if(v.kind==RoadVertex.CITY) y[i]=cities.ey[v.id-CampaignCities.CITY_ID];
            else {
                var node=d.nodes.get(v.id);
                if(node!=null) y[i]=(int)Math.floor(node.pos.y)-1;
                else if(v.kind==RoadVertex.SITE)
                    for(var s:d.sites) if(s.id+CampaignRoads.SITE_ID==v.id)y[i]=(int)Math.floor(s.pos.y)-1;
            }
        }
        var saved=new ArrayList<RoadEdge>();
        if(old!=null) for(var e:old.edges)
            if(e.id>=TrunkRoadGraph.SPUR && e.id<TrunkRoadGraph.NATIVE) saved.add(e.copyMeta());
        return CompletableFuture.supplyAsync(()->new CampaignTrunkRoads(guide,sites,y,saved),CampaignCityBuild.pool());
    }
}
