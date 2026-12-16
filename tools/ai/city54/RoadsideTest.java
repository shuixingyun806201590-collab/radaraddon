package com.yourname.radaraddon.campaign;

import java.util.*;
import com.yourname.radaraddon.campaign.road.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;

/** Uses the real survey, placement loop, village serialization, and a flat GameTestServer.
 * Only campaign/Forge context is stubbed below. */
class RoadsideTest {
    static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
    static void run(ServerLevel level) {
        int flags=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE;
        var campaign=new CampaignSavedData();
        for(int k=0;k<4;k++){
            int x=(k%2)*128-64,z=(k/2)*128-64;
            int dx=new int[]{1,-1,0,0}[k],dz=new int[]{0,0,1,-1}[k];
            for(int u=-19;u<=19;u++)for(int v=0;v<=80;v++){
                BlockPos at=new BlockPos(x+dx*v-u*dz,70,z+dz*v+u*dx);
                level.getChunkAt(at);
                level.setBlock(at,Blocks.GRASS_BLOCK.defaultBlockState(),flags);
            }
            int seed=0;
            while(new RoadsidePlan(seed).type!=k)seed++;
            var missing=new RoadsideSurvey(1000000,70,1000000,dx,dz,seed);
            missing.step(level,campaign,Long.MAX_VALUE);
            check(missing.done() && missing.finish()==null && level.getChunkSource().getChunkNow(62500,62500)==null,"unloaded");
            BlockPos wall=new BlockPos(x+dx*10,70,z+dz*10);
            level.setBlock(wall,Blocks.DIAMOND_BLOCK.defaultBlockState(),flags);
            var bad=new RoadsideSurvey(x,70,z,dx,dz,seed);
            while(!bad.done())bad.step(level,campaign,Long.MAX_VALUE);
            check(bad.finish()==null,"player block on lane");
            level.setBlock(wall,Blocks.GRASS_BLOCK.defaultBlockState(),flags);
            var s=new RoadsideSurvey(x,70,z,dx,dz,seed);
            while(!s.done())s.step(level,campaign,Long.MAX_VALUE);
            var site=s.finish();
            check(site!=null && site.slot==s.plan.plots.size(),"survey "+k);
            var data=CampaignVillageData.get(level);
            String key="roadside:"+site.anchor;
            data.sites.put(key,site);
            CampaignVillages.place(level,campaign,null,data,site,Long.MAX_VALUE);
            check(site.cursor==64,"budget");
            CompoundTag saved = data.save(new CompoundTag());
            int n=site.writes.size();
            // Two warm-ups and two paired repetitions. Replay the exact same unbuilt suffix
            // and edited cell, alternating the fixed 64-cell and adaptive local budgets.
            for (int pass=0; pass<6;pass++) {
                var restored=CampaignVillageData.load(level,saved);
                site=restored.sites.get(key);
                check(site.cursor==64 && site.layoutSeed==seed && site.type.equals(s.plan.NAMES[k]),"journal");
                if (pass>0) for (int i=n-1;i>=64;i--) {
                    var w=site.writes.get(i);
                    level.setBlock(w.pos(),w.expected(),flags);
                }
                BlockPos changed=site.writes.get(site.cursor).pos();
                level.setBlock(changed,Blocks.DIAMOND_BLOCK.defaultBlockState(),flags);
                boolean fast = pass==1 || pass==2 || pass==5;
                CampaignConstruction.spare = fast;
                int rounds = 0;
                List<Long> costs=new ArrayList<>();
                while(site.cursor<n){
                    int before=site.cursor;
                    long start = System.nanoTime();
                    if (fast) VillageContinuation.place(level,campaign,null,restored,site,3_000_000L);
                    else CampaignVillages.place(level,campaign,null,restored,site,Long.MAX_VALUE);
                    costs.add(System.nanoTime()-start);
                    rounds++;
                    check(site.cursor>before && site.cursor-before<=(fast ? 1280 : 64),"stalled journal");
                }
                Collections.sort(costs);
                if(pass>=2)System.out.println("CITY62 restored="+k+" fast="+fast+" rounds="+rounds
                    +" p95Ns="+costs.get((95*rounds-1)/100)+" maxNs="+costs.get(rounds-1));
                check(level.getBlockState(changed).is(Blocks.DIAMOND_BLOCK),"player edit lost");
                for(var w:site.writes){
                    if(w.pos().equals(changed))continue;
                    BlockState got=level.getBlockState(w.pos());
                    check(got.getBlock()==w.placed().getBlock(),"missing "+w.pos()+" "+got+" wanted "+w.placed());
                    check(got.canSurvive(level,w.pos()),"unstable "+got);
                }
                CampaignVillages.compact(site);
                var end=CampaignVillageData.load(level,restored.save(new CompoundTag())).sites.get(key);
                check(end.compacted && end.writes.isEmpty() && end.owned.size()==n-1,"compact");
            }
            System.out.println("CITY54 roadside="+k+" plots="+site.slot+" writes="+n+" ok");
        }
        // Use a cached straight road, real graph/mask, real dispatcher and loaded terrain.
        RoadsideSettlements planner=new RoadsideSettlements();
        RoadEdge e=new RoadEdge();e.id=1;
        CampaignRoadData.data.graphs[0].edges.add(e);
        RoadLine line=CampaignRoadBuilder.line;
        line.n=243;line.x=new int[line.n];line.y=new int[line.n];line.z=new int[line.n];
        line.dx=new float[line.n];line.dz=new float[line.n];line.kind=new byte[line.n];
        for(int i=0;i<line.n;i++){line.x[i]=i-82;line.y[i]=71;line.dx[i]=1;}
        for(int x=-20;x<=20;x++)for(int z=-80;z<=80;z++){
            BlockPos at=new BlockPos(x,70,z);
            level.getChunkAt(at);
            level.setBlock(at,Math.abs(z)<=4?Blocks.STONE.defaultBlockState():Blocks.GRASS_BLOCK.defaultBlockState(),flags);
        }
        var sites=new CampaignVillageData();
        for(int i=0;i<3000;i++){
            campaign.clock++;
            planner.tick(level,campaign,sites);
            if(!sites.sites.isEmpty() && sites.sites.values().iterator().next().compacted)break;
        }
        check(sites.sites.size()==1 && sites.sites.values().iterator().next().compacted,"scheduler completion");
        for(int i=0;i<100;i++){campaign.clock++;planner.tick(level,campaign,sites);}
        check(sites.sites.size()==1,"duplicate");
        System.out.println("CITY54 scheduler passed");

    }
}
class CampaignNode {}
class CampaignSavedData { boolean paused; long clock; Map<Integer,Node> nodes=Map.of(); List<Region> regions=List.of(new Region()); }
class Region {boolean contains(int x,int z){return true;}}
class Node {net.minecraft.world.phys.Vec3 pos;}
class CampaignBudget {static boolean take(){return true;}static long remaining(){return 6_000_000L;}}
class CampaignConstruction { static boolean spare; static boolean spareConstruction(ServerLevel level){return spare;} }
class CampaignRoadData {
    static final CampaignRoadData data=new CampaignRoadData();
    static CampaignRoadData get(ServerLevel level){return data;}
    boolean[] build={true};RoadGraph[] graphs={new RoadGraph()};
}
class CampaignRoadBuilder {
    static final RoadLine line=new RoadLine();
    RoadLine cachedLine(RoadEdge e){return line;}
    static boolean isDone(RoadEdge e,int section){return true;}
}
class CampaignCityData {
    static CampaignCityData get(ServerLevel l){return new CampaignCityData();}
    static final int SLOTS=0;int[] x,z,radius;boolean vertex(int k){return false;}
}
class CampaignRailData {
    static final int BUILDING=3,BUILT=4;
    static CampaignRailData get(ServerLevel l){return new CampaignRailData();}
    List<Rail> lines=List.of();
}
class Rail {int state; int[] nodes;}

class CampaignProtection {static boolean locked(ServerLevel l,BlockPos p){return false;}}
class CampaignRoads {
    static final RoadParams PARAMS=new RoadParams();
    static CampaignRoadBuilder builder(int zone){return new CampaignRoadBuilder();}
    static boolean retained(int z,int id){return true;}
    static boolean placedByRoads(ServerLevel l,BlockPos p,BlockState b){return false;}}
class CampaignRoadQuery {
    static final int ROAD=1;
    static int builtClass(ServerLevel l,int x,int z){return z==0?1:0;}
    static boolean planningReady(ServerLevel l){return true;}
    static boolean isPlanned(ServerLevel l,int x,int z){return Math.abs(z)<=2 && Math.abs(x)<=20;}
}
class CampaignTerrain {static boolean protectedArea(ServerLevel l,int x,int z){return false;}}
class CampaignFarPreparation {static void changed(ServerLevel l,int x,int z){}}
class VS2ReflectionHelper {static boolean isShipyardClaimChunk(ServerLevel l,int x,int z){return false;}}
class CampaignCityBuild {
    static BlockState state(String id) {
        try {return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(),id,false).blockState();}
        catch(Exception e){throw new IllegalArgumentException(id,e);}
    }
}
