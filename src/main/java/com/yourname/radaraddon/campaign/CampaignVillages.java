package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import java.util.*;

/** Independently founded military clusters at new nodes; revision-1/2 journals remain intact. Loaded chunks only, bounded construction. */
public final class CampaignVillages {
    public static final int BLOCKS_PER_TICK=64, MAX_RISE=3, MAX_ACTIVE_SITES=128, ROAD_WAIT_TICKS=1200;
    private CampaignVillages() {}
    public static boolean owns(ServerLevel l,BlockPos pos){return VS2ReflectionHelper.isLiveMinecraftLevel(l)&&l.dimension()==Level.OVERWORLD&&CampaignVillageData.get(l).owned.contains(pos.asLong());}
    private static String key(CampaignNode n){return n.id+":"+BlockPos.containing(n.pos).asLong()+":"+n.type;}
    public static void tick(ServerLevel l,CampaignSavedData campaign){
        if(!VS2ReflectionHelper.isLiveMinecraftLevel(l)||l.dimension()!=Level.OVERWORLD)return;
        if(!campaign.enabled||campaign.paused){CampaignVillageFarWork.clear(l);VillageContinuation.clear(l);return;}
        CampaignVillageFarWork.maintain(l,campaign);
        CampaignVillageData data=CampaignVillageData.get(l);
        VillageContinuation.maintain(l,campaign);
        if(CampaignFortifications.tick(l,campaign,data)){CampaignVillageFarWork.pause(l);return;} // only one scenery writer per turn
        // A partially built compound gets the next available bounded turn before a fresh plot.
        if (VillageContinuation.tick(l,campaign,data)) return;
        // One full synchronous plot preflight per second globally for legacy or first-time siting.
        List<CampaignNode> nodes=new ArrayList<>(campaign.nodes.values());if(nodes.isEmpty())return;
        int start=(int)Math.floorMod(campaign.clock/200,nodes.size());
        for(int i=0;i<nodes.size();i++){
            CampaignNode n=nodes.get((start+i)%nodes.size());if(n.disabled||n.placing||!n.placed||CampaignBases.nearFlat(l,n.pos)>320)continue;
            CampaignVillageSite site=site(l,data,n);if(site==null)continue;
            if(site.cursor<site.writes.size()){
                if (state(l,site.writes.get(site.cursor).pos()) == null) {
                    VillageContinuation.request(l,campaign,site);
                    continue; // leave the cursor on the missing cell, let another loaded site work
                }
                CampaignVillageFarWork.pause(l);if(!CampaignBudget.take())return;
                VillageContinuation.place(l,campaign,n,data,site,3_000_000L);return;
            }
            if (VillageContinuation.planning()) continue;
            String[] buildings=site.layoutRevision>=3?CampaignVillageClusters.plan(site.type,site.layoutSeed).pieces().stream().map(CampaignClusterPiece::id).toArray(String[]::new):CampaignVillageLayout.buildings(site.type,site.variant,site.layoutRevision);
            if(site.slot>=buildings.length){
                if(!site.compacted){compact(site);data.setDirty();}
                if(!site.links.isEmpty()&&campaign.clock>=site.retry&&campaign.clock%200==0&&campaign.config.get("roads")>0&&CampaignBudget.take()){CampaignVillageFarWork.pause(l);connect(l,campaign,n,data,site);return;}
                continue;
            }
            if (campaign.clock<site.retry)continue;
            if (site.layoutRevision == 3 && site.clusterChosen && VillageContinuation.start(l,campaign,data,n,site)) return;
            if(campaign.clock%20!=0)continue;
            CampaignVillageFarWork.pause(l);if(!CampaignBudget.take())return;
            if(site.layoutRevision>=3)planCluster(l,campaign,n,data,site);else plan(l,campaign,n,data,site,buildings[site.slot]);return;
        }
        if (VillageContinuation.planning()) return;
        // Share the village turn. No chunk tickets for civilian scenery.
        if (campaign.zoneCount()==1 && !l.players().isEmpty() && campaign.config.get("cities")>0
                && campaign.config.get("roads")>0 && !CampaignRoads.undoing(0)
                && CampaignBudget.room() && CampaignConstruction.roadsideTurn(l)
                && CampaignRoads.builder(0).settlements.tick(l,campaign,data)) return;
        CampaignVillageFarWork.tick(l,campaign,data);
    }
    /** Same persistent identity for near activation and native far scenery, including node-role changes. */
    static CampaignVillageSite site(ServerLevel l,CampaignVillageData data,CampaignNode n){
        String key=key(n);CampaignVillageSite site=data.sites.get(key);
        // A role change at the same physical site must not mint another compound or change a half-built old village.
        if(site==null)for(CampaignVillageSite prior:data.sites.values())if(prior.node==n.id&&prior.anchor==BlockPos.containing(n.pos).asLong()){site=prior;break;}
        if(site==null){
            for(CampaignVillageSite old:data.sites.values())if(old.node==n.id){if(!old.compacted)compact(old);old.slot=99;old.links.clear();}
            if(data.sites.values().stream().filter(old->!old.compacted).count()>=MAX_ACTIVE_SITES)return null; // completed history never blocks new villages
            site=new CampaignVillageSite();site.node=n.id;site.anchor=BlockPos.containing(n.pos).asLong();site.type=n.type;site.layoutSeed=CampaignVillageLayout.seed(l.getSeed(),n.id,(int)n.pos.x,(int)n.pos.z);site.variant=CampaignVillageLayout.variant(site.layoutSeed);site.combinationKey=CampaignVillageClusters.plan(site.type,site.layoutSeed).key();data.sites.put(key,site);data.setDirty();
        }
        return site;
    }
    /** Lock a single common site before any module writes; later failures can only skip a local module. */
    private static boolean chooseCluster(ServerLevel l,CampaignSavedData campaign,CampaignNode n,CampaignVillageData data,CampaignVillageSite site,CampaignClusterPlan layout)throws Exception{
        int[] offset=CampaignVillageClusters.offset(site.layoutSeed,site.attempt);
        int cx=(int)Math.floor(n.pos.x)+offset[0],cz=(int)Math.floor(n.pos.z)+offset[1];
        int[] road=roadTarget(l,n.zone,cx,cz);
        if(campaign.config.get("roads")>0&&(road==null||CampaignRoadQuery.builtClass(l,road[0],road[2])!=CampaignRoadQuery.ROAD)){
            if(site.roadWait<0)site.roadWait=campaign.clock;
            if(campaign.clock-site.roadWait<ROAD_WAIT_TICKS){site.retry=campaign.clock+100;data.setDirty();return false;}
            road=null;
        }
        int q=CampaignVillageLayout.facing((road==null?(int)n.pos.x:road[0])-cx,(road==null?(int)n.pos.z:road[2])-cz),suitable=0;
        Map<CampaignClusterPiece,Integer> floors=new LinkedHashMap<>();
        // Every plot is checked independently, including its own terrain level. No compound-wide flattening.
        for(CampaignClusterPiece piece:layout.pieces()){
            CampaignVillageTemplate t=new CampaignVillageTemplate(l,piece.id());int[] local=CampaignVillageLayout.rotate(piece.x(),piece.z(),q);
            int floor=plotFloor(l,campaign,n,t,cx+local[0],cz+local[1],(q+piece.quarter())&3,new int[t.width][t.depth]);
            if(floor==Integer.MIN_VALUE){site.retry=campaign.clock+100;data.setDirty();return false;}
            if(floor!=Integer.MAX_VALUE){suitable++;floors.put(piece,floor);}
        }
        if(suitable==layout.pieces().size()||site.attempt==8&&suitable>0){
            // A common exit is part of the candidate, not a post-lock reason to skip every building.
            // Probe with a temporary transform; actual persisted coordinates are set only after all routes pass.
            CampaignVillageSite candidate=new CampaignVillageSite();candidate.clusterX=cx;candidate.clusterZ=cz;candidate.clusterQuarter=q;
            int access=clusterAccess(l,campaign,n,data,candidate,layout,floors);
            if(access<0){site.retry=campaign.clock+100;data.setDirty();return false;}
            if(access==0){if(++site.attempt>=9){site.slot=layout.pieces().size();site.attempt=0;}site.retry=campaign.clock+20;data.setDirty();return false;}
            site.clusterX=cx;site.clusterZ=cz;site.clusterQuarter=q;site.clusterChosen=true;site.combinationKey=layout.key();site.attempt=0;data.setDirty();return true;
        }
        if(++site.attempt>=9){site.slot=layout.pieces().size();site.attempt=0;}site.retry=campaign.clock+20;data.setDirty();return false;
    }
    /** Loaded-only dry run of every doorway and the full common access route before a candidate is locked. */
    private static int clusterAccess(ServerLevel l,CampaignSavedData campaign,CampaignNode n,CampaignVillageData data,CampaignVillageSite candidate,CampaignClusterPlan layout,Map<CampaignClusterPiece,Integer> floors){
        Map<BlockPos,BlockState> planned=new LinkedHashMap<>();Set<BlockPos> paths=new HashSet<>();
        for(var entry:floors.entrySet()){
            CampaignClusterPiece piece=entry.getKey();int[] entrance=clusterXZ(candidate,piece.entranceX(),piece.entranceZ());
            BlockPos door=new BlockPos(entrance[0],entry.getValue(),entrance[1]);
            int result=clusterRoute(l,campaign,n,data,planned,paths,door,(candidate.clusterQuarter+piece.quarter())&3,piece,layout,candidate,true);
            if(result<=0)return result;
        }
        int[] gateXZ=clusterXZ(candidate,layout.gateX(),layout.gateZ());BlockPos gate=pathFloor(l,planned,gateXZ[0],gateXZ[1]);
        int[] road=campaign.config.get("roads")>0?roadTarget(l,n.zone,gate.getX(),gate.getZ()):null;
        if(road!=null&&CampaignRoadQuery.builtClass(l,road[0],road[2])==CampaignRoadQuery.ROAD)
            return path(l,campaign,n,data,planned,paths,gate,candidate.clusterQuarter,road[0],road[1],road[2],true,1,layout,candidate);
        return 1; // roads disabled/not built: the intact local gate is persisted for a later connection
    }
    private static int clusterRoute(ServerLevel l,CampaignSavedData campaign,CampaignNode n,CampaignVillageData data,Map<BlockPos,BlockState> planned,Set<BlockPos> paths,BlockPos door,int q,CampaignClusterPiece piece,CampaignClusterPlan layout,CampaignVillageSite site,boolean followOwned){
        int[][] waypoints={{piece.entranceX(),0},{layout.gateX(),0},{layout.gateX(),layout.gateZ()}};BlockPos start=door;
        for(int i=0;i<waypoints.length;i++){
            int[] target=clusterXZ(site,waypoints[i][0],waypoints[i][1]);int heading=i==0?q:i==1?(site.clusterQuarter+3)&3:site.clusterQuarter;
            int result=path(l,campaign,n,data,planned,paths,start,heading,target[0],Integer.MIN_VALUE,target[1],followOwned,1,layout,site);
            if(result<=0||result==2)return result;
            start=pathFloor(l,planned,target[0],target[1]);
        }
        return 1;
    }
    private static void planCluster(ServerLevel l,CampaignSavedData campaign,CampaignNode n,CampaignVillageData data,CampaignVillageSite site){
        CampaignClusterPlan layout=CampaignVillageClusters.plan(site.type,site.layoutSeed);
        // The saved key makes accidental future changes to this grammar fail closed for unfinished sites.
        if(!site.combinationKey.isEmpty()&&!site.combinationKey.equals(layout.key())){site.retry=campaign.clock+1200;data.setDirty();return;}
        try{
            if(!site.clusterChosen&&!chooseCluster(l,campaign,n,data,site,layout))return;
            CampaignClusterPiece piece=layout.pieces().get(site.slot);CampaignVillageTemplate t=new CampaignVillageTemplate(l,piece.id());
            int[] local=CampaignVillageLayout.rotate(piece.x(),piece.z(),site.clusterQuarter);int cx=site.clusterX+local[0],cz=site.clusterZ+local[1],q=(site.clusterQuarter+piece.quarter())&3;
            int[][] heights=new int[t.width][t.depth];int floor=plotFloor(l,campaign,n,t,cx,cz,q,heights);
            if(floor==Integer.MIN_VALUE){site.retry=campaign.clock+100;data.setDirty();return;}
            if(floor==Integer.MAX_VALUE){skipCluster(campaign,data,site);return;}
            Map<BlockPos,BlockState> planned=new LinkedHashMap<>();Set<BlockPos> paths=new HashSet<>();
            for(int x=0;x<t.width;x++)for(int z=0;z<t.depth;z++){
                BlockPos at=world(cx,floor,cz,t,x,0,z,q);int ground=heights[x][z]-1;
                for(int y=ground+1;y<floor;y++)planned.put(new BlockPos(at.getX(),y,at.getZ()),Blocks.COBBLESTONE.defaultBlockState());
                for(int y=1;y<=t.clearance(x,z);y++){BlockPos p=world(cx,floor,cz,t,x,y,z,q);BlockState old=state(l,p);if(!old.isAir())planned.put(p,Blocks.AIR.defaultBlockState());}
            }
            for(int[] b:t.blocks)planned.put(world(cx,floor,cz,t,b[0],b[1],b[2],q),t.palette.get(b[3]).rotate(Rotation.values()[q]));
            BlockPos door=world(cx,floor,cz,t,t.entrance[0],0,t.entrance[2],q);
            int result=clusterRoute(l,campaign,n,data,planned,paths,door,q,piece,layout,site,false);boolean joined=result==2;
            int[] gateXZ=clusterXZ(site,layout.gateX(),layout.gateZ());
            boolean pending=false;BlockPos gate=result==1?pathFloor(l,planned,gateXZ[0],gateXZ[1]):door;
            if(result>0&&!joined){
                int[] road=campaign.config.get("roads")>0?roadTarget(l,n.zone,gate.getX(),gate.getZ()):null;
                if(road!=null&&CampaignRoadQuery.builtClass(l,road[0],road[2])==CampaignRoadQuery.ROAD){
                    // A failed external spur must not leave its partial cells in the local journal.
                    Map<BlockPos,BlockState> external=new LinkedHashMap<>();Set<BlockPos> externalPaths=new HashSet<>();
                    int externalResult=path(l,campaign,n,data,external,externalPaths,gate,site.clusterQuarter,road[0],road[1],road[2],false,1,layout,site);
                    if(externalResult<0){site.retry=campaign.clock+100;data.setDirty();return;}
                    if(externalResult>0){planned.putAll(external);paths.addAll(externalPaths);}else pending=true;
                }else pending=campaign.config.get("roads")>0;
            }
            if(result<0){site.retry=campaign.clock+100;data.setDirty();return;}
            if(result==0){skipCluster(campaign,data,site);return;}
            List<CampaignVillageWrite> journal=new ArrayList<>();
            for(var e:planned.entrySet()){
                BlockState old=state(l,e.getKey());if(old==null){site.retry=campaign.clock+100;data.setDirty();return;}
                if(old.equals(e.getValue()))continue;
                if(!replaceable(l,campaign,e.getKey(),old)){skipCluster(campaign,data,site);return;}
                journal.add(new CampaignVillageWrite(e.getKey(),old,e.getValue(),paths.contains(e.getKey())));
            }
            site.writes.addAll(journal);if(pending)site.links.add(new CampaignVillageLink(gate,site.clusterQuarter));
            site.slot++;site.attempt=0;data.setDirty();
        }catch(Exception failure){site.retry=campaign.clock+1200;data.setDirty();RadarAddonMod.LOGGER.error("Campaign module layout {} for node {} failed; retry in 60 seconds",site.combinationKey,n.id,failure);}
    }
    private static void skipCluster(CampaignSavedData campaign,CampaignVillageData data,CampaignVillageSite site){site.slot++;site.attempt=0;site.retry=campaign.clock+20;data.setDirty();}
    static int[] clusterXZ(CampaignVillageSite site,int x,int z){int[] p=CampaignVillageLayout.rotate(x,z,site.clusterQuarter);return new int[]{site.clusterX+p[0],site.clusterZ+p[1]};}
    static boolean reserved(CampaignClusterPlan layout,CampaignVillageSite site,int x,int z){int[] p=CampaignVillageLayout.rotate(x-site.clusterX,z-site.clusterZ,4-site.clusterQuarter);return layout.reserved(p[0],p[1]);}
    private static BlockPos pathFloor(ServerLevel l,Map<BlockPos,BlockState> planned,int x,int z){
        int y=surface(l,x,z)-1;for(var e:planned.entrySet())if(e.getKey().getX()==x&&e.getKey().getZ()==z&&!e.getValue().isAir())y=Math.max(y,e.getKey().getY());return new BlockPos(x,y,z);
    }
    static void compact(CampaignVillageSite site){
        // Keep only successfully processed path ownership. A completion/old-site marker prevents resource respawns forever.
        List<CampaignVillageWrite> paths=new ArrayList<>();for(int i=0;i<site.cursor;i++)if(site.writes.get(i).path()&&site.owned.contains(site.writes.get(i).pos().asLong()))paths.add(site.writes.get(i));
        site.writes.clear();site.writes.addAll(paths);site.cursor=paths.size();site.compacted=true;
    }
    private static void plan(ServerLevel l,CampaignSavedData campaign,CampaignNode n,CampaignVillageData data,CampaignVillageSite site,String id){
        try{
            CampaignVillageTemplate t=new CampaignVillageTemplate(l,id);
            int[] offset=CampaignVillageLayout.offset(site.slot,site.variant,site.attempt,site.layoutRevision);int cx=(int)Math.floor(n.pos.x)+offset[0],cz=(int)Math.floor(n.pos.z)+offset[1];
            int[] road=roadTarget(l,n.zone,cx,cz);boolean pendingLink=false;
            if(campaign.config.get("roads")>0&&(road==null||CampaignRoadQuery.builtClass(l,road[0],road[2])!=CampaignRoadQuery.ROAD)){
                if(site.roadWait<0)site.roadWait=campaign.clock;
                if(campaign.clock-site.roadWait<ROAD_WAIT_TICKS){site.retry=campaign.clock+100;data.setDirty();return;}
                // A blocked approach must not keep a depot empty forever: build a short local porch path.
                // The same planned-road envelope still protects RD-3's future ring and approaches.
                road=null;pendingLink=true;
            }
            int targetX=road==null?(int)n.pos.x:road[0],targetZ=road==null?(int)n.pos.z:road[2];
            int q=CampaignVillageLayout.facing(targetX-cx,targetZ-cz);
            LinkedHashMap<BlockPos,BlockState> planned=new LinkedHashMap<>();Set<BlockPos> paths=new HashSet<>();
            int[][] heights=new int[t.width][t.depth];int floor=plotFloor(l,campaign,n,t,cx,cz,q,heights);
            if(floor==Integer.MIN_VALUE){site.retry=campaign.clock+100;data.setDirty();return;} // unloaded, not a bad plot
            if(floor==Integer.MAX_VALUE){reject(campaign,data,site);return;}
            Rotation rotation=Rotation.values()[q];
            // Every footprint column is a shallow, solid foundation. No cutting into a hillside.
            for(int x=0;x<t.width;x++)for(int z=0;z<t.depth;z++){
                BlockPos at=world(cx,floor,cz,t,x,0,z,q);int ground=heights[x][z]-1;
                for(int y=ground+1;y<floor;y++)planned.put(new BlockPos(at.getX(),y,at.getZ()),Blocks.COBBLESTONE.defaultBlockState());
            }
            // Clear only replaceable vegetation inside this plot, never logs, leaves, rock or a house.
            for(int x=0;x<t.width;x++)for(int z=0;z<t.depth;z++)for(int y=1;y<=t.clearance(x,z);y++){
                BlockPos p=world(cx,floor,cz,t,x,y,z,q);BlockState old=state(l,p);if(!old.isAir())planned.put(p,Blocks.AIR.defaultBlockState());
            }
            for(int[] b:t.blocks){BlockPos p=world(cx,floor,cz,t,b[0],b[1],b[2],q);planned.put(p,t.palette.get(b[3]).rotate(rotation));}
            BlockPos door=world(cx,floor,cz,t,t.entrance[0],0,t.entrance[2],q);
            // The new compound has a five-wide entrance drive; revision-1 villages retain three-wide footpaths.
            if(road==null){int[] front=CampaignVillageLayout.rotate(0,-8,q);targetX=door.getX()+front[0];targetZ=door.getZ()+front[1];}
            int pathResult=path(l,campaign,n,data,planned,paths,door,q,targetX,road==null?Integer.MIN_VALUE:road[1],targetZ,false,site.layoutRevision==2?2:1);
            if(pathResult==-2){
                if(site.roadWait<0)site.roadWait=campaign.clock;
                if(campaign.clock-site.roadWait>=ROAD_WAIT_TICKS){
                    pendingLink=true;for(BlockPos p:paths)planned.remove(p);paths.clear();
                    int[] front=CampaignVillageLayout.rotate(0,-8,q);
                    pathResult=path(l,campaign,n,data,planned,paths,door,q,door.getX()+front[0],Integer.MIN_VALUE,door.getZ()+front[1],false,site.layoutRevision==2?2:1);
                }
            }
            if(pathResult<0){site.retry=campaign.clock+100;data.setDirty();return;}
            if(pathResult==0){reject(campaign,data,site);return;}
            List<CampaignVillageWrite> journal=new ArrayList<>();
            for(var e:planned.entrySet()){
                BlockState old=state(l,e.getKey());if(old==null){site.retry=campaign.clock+100;data.setDirty();return;}
                if(old.equals(e.getValue()))continue;
                if(!replaceable(l,campaign,e.getKey(),old)){reject(campaign,data,site);return;}
                journal.add(new CampaignVillageWrite(e.getKey(),old,e.getValue(),paths.contains(e.getKey())));
            }
            site.writes.addAll(journal);
            if(pendingLink)site.links.add(new CampaignVillageLink(door,q));
            site.slot++;site.attempt=0;data.setDirty();
        }catch(Exception failure){site.retry=campaign.clock+1200;data.setDirty();RadarAddonMod.LOGGER.error("Campaign village template {} for node {} failed; retry in 60 seconds",id,n.id,failure);}
    }
    /** Only adds an unfinished entrance spur; never revisits a house journal or respawns its blocks. */
    private static void connect(ServerLevel l,CampaignSavedData campaign,CampaignNode n,CampaignVillageData data,CampaignVillageSite site){
        site.retry=campaign.clock+200;data.setDirty();CampaignVillageLink link=site.links.get(0);
        BlockState floor=state(l,link.door());if(floor==null)return;
        if(floor.isAir()||!data.owned.contains(link.door().asLong())){site.links.remove(0);return;}
        int[] road=roadTarget(l,n.zone,link.door().getX(),link.door().getZ());
        if(road==null||CampaignRoadQuery.builtClass(l,road[0],road[2])!=CampaignRoadQuery.ROAD)return;
        Map<BlockPos,BlockState> planned=new LinkedHashMap<>();Set<BlockPos> paths=new HashSet<>();
        int result=path(l,campaign,n,data,planned,paths,link.door(),link.facing(),road[0],road[1],road[2],true,site.layoutRevision==2?2:1,site.layoutRevision>=3?CampaignVillageClusters.plan(site.type,site.layoutSeed):null,site);
        if(result<0)return;
        if(result==0){site.links.add(site.links.remove(0));return;} // one awkward entrance cannot starve the other houses
        for(var e:planned.entrySet()){BlockState old=state(l,e.getKey());if(old==null)return;if(!old.equals(e.getValue())&&!replaceable(l,campaign,e.getKey(),old))return;}
        for(var e:planned.entrySet()){BlockState old=state(l,e.getKey());if(!old.equals(e.getValue()))site.writes.add(new CampaignVillageWrite(e.getKey(),old,e.getValue(),true));}
        site.links.remove(0);site.compacted=false;data.setDirty();
    }
    private static int[] roadTarget(ServerLevel l,int zone,int x,int z){
        var graph=CampaignRoadQuery.graph(l,zone);if(graph==null)return null;
        double best=96*96,plannedBest=96*96;int[] result=null,planned=null;
        for(var edge:graph.edges){if(!edge.usable())continue;var line=CampaignRoads.builder(zone).line(edge);
            for(int i=0;i<line.n;i++){
                byte kind=line.kind[i];if(!com.yourname.radaraddon.campaign.road.RoadKind.built(kind)||com.yourname.radaraddon.campaign.road.RoadKind.elevated(kind))continue;
                double d=(double)(line.x[i]-x)*(line.x[i]-x)+(double)(line.z[i]-z)*(line.z[i]-z);
                if(d<plannedBest){plannedBest=d;planned=new int[]{line.x[i],line.y[i],line.z[i]};}
                if(d<best&&CampaignRoadQuery.builtClass(l,line.x[i],line.z[i])==CampaignRoadQuery.ROAD){best=d;result=new int[]{line.x[i],line.y[i],line.z[i]};}
            }
        }
        return result!=null?result:planned;
    }
    private static void reject(CampaignSavedData campaign,CampaignVillageData data,CampaignVillageSite s){
        // Bounded alternate plots: no endless terrain probes; awkward cliffs keep their landscape.
        if(++s.attempt>=9){s.slot++;s.attempt=0;}s.retry=campaign.clock+20;data.setDirty();
    }
    /** MIN=wait for chunks, MAX=unsuitable; floor is the top surface block, not the first free block. */
    private static int plotFloor(ServerLevel l,CampaignSavedData campaign,CampaignNode n,CampaignVillageTemplate t,int cx,int cz,int q,int[][] heights){
        int min=Integer.MAX_VALUE,max=Integer.MIN_VALUE;
        var params=CampaignRoadQuery.params();int clear=1+params.verge+Math.max(params.cutWiden+params.batter,params.treeReach);
        for(int x=-clear;x<t.width+clear;x++)for(int z=-clear;z<t.depth+clear;z++){
            BlockPos p=world(cx,0,cz,t,x,0,z,q);if(CampaignRoadQuery.isPlanned(l,p.getX(),p.getZ())||CampaignRoadQuery.isRoad(l,p.getX(),p.getZ()))return Integer.MAX_VALUE;
        }
        for(int x=-1;x<=t.width;x++)for(int z=-1;z<=t.depth;z++){
            BlockPos p=world(cx,0,cz,t,x,0,z,q);LevelChunk c=chunk(l,p.getX(),p.getZ());if(c==null)return Integer.MIN_VALUE;
            if(forbidden(l,campaign,p.getX(),p.getZ())||CampaignTerrain.protectedArea(l,p.getX(),p.getZ()))return Integer.MAX_VALUE;
            int y=surface(l,p.getX(),p.getZ());BlockPos ground=new BlockPos(p.getX(),y-1,p.getZ());BlockState s=c.getBlockState(ground);
            if(!naturalGround(s)||!s.getFluidState().isEmpty()||c.getBlockEntity(ground)!=null)return Integer.MAX_VALUE;
            min=Math.min(min,y);max=Math.max(max,y);if(x>=0&&z>=0&&x<t.width&&z<t.depth)heights[x][z]=y;
        }
        int floor=max-1;if(!CampaignVillageLayout.suitable(min,max,floor,MAX_RISE)||floor+t.height+2>=l.getMaxBuildHeight())return Integer.MAX_VALUE;
        for(int x=-1;x<=t.width;x++)for(int z=-1;z<=t.depth;z++)for(int y=1;y<=t.clearance(x,z);y++){
            BlockPos p=world(cx,floor,cz,t,x,y,z,q);BlockState old=state(l,p);if(old==null)return Integer.MIN_VALUE;
            if(!soft(old)||old.hasBlockEntity())return Integer.MAX_VALUE;
        }
        return floor;
    }
    private static int path(ServerLevel l,CampaignSavedData campaign,CampaignNode n,CampaignVillageData data,Map<BlockPos,BlockState> out,Set<BlockPos> paths,BlockPos door,int q,int tx,int roadY,int tz,boolean followOwned,int halfWidth){
        return path(l,campaign,n,data,out,paths,door,q,tx,roadY,tz,followOwned,halfWidth,null,null);
    }
    private static int path(ServerLevel l,CampaignSavedData campaign,CampaignNode n,CampaignVillageData data,Map<BlockPos,BlockState> out,Set<BlockPos> paths,BlockPos door,int q,int tx,int roadY,int tz,boolean followOwned,int halfWidth,CampaignClusterPlan layout,CampaignVillageSite site){
        int[] forward=CampaignVillageLayout.rotate(0,-1,q);int x=door.getX(),z=door.getZ(),y=door.getY();
        // First leave the porch normally, then choose a cardinal stair-step route to the ring.
        int total=Math.abs(tx-x)+Math.abs(tz-z);if(total>128)return 0;
        for(int step=0;step<=total+4;step++){
            int previousX=x,previousZ=z;
            if(step>0){if(step<=2){x+=forward[0];z+=forward[1];}else if(x!=tx)x+=Integer.signum(tx-x);else if(z!=tz)z+=Integer.signum(tz-z);else return 1;}
            if(step==0)continue; // template owns its doorway floor
            if(chunk(l,x,z)==null)return -1;
            if(CampaignRoadQuery.isPlanned(l,x,z)||CampaignRoadQuery.isRoad(l,x,z)){
                // The road's saved y is the first free block. A high deck cannot be joined from its shadow below.
                if(CampaignRoadQuery.builtClass(l,x,z)!=CampaignRoadQuery.ROAD)return -2;
                return roadY!=Integer.MIN_VALUE&&Math.abs((roadY-1)-y)<=1&&CampaignRoadQuery.builtClass(l,x,z)==CampaignRoadQuery.ROAD
                        && Math.abs(surface(l,x,z)-roadY)<=1?1:0;
            }
            int existingY=surface(l,x,z)-1;BlockPos existing=new BlockPos(x,existingY,z);
            BlockState owned=data.paths.get(existing.asLong());if(!followOwned&&owned!=null&&owned.equals(state(l,existing)))return Math.abs(existingY-y)<=1?(layout!=null?2:1):0;
            int dx=x-previousX,dz=z-previousZ,ground=surface(l,x,z)-1;
            // Revision 3 adapts the whole three-wide cross-section to a gentle transverse slope.
            // Raise the lane to the highest natural column; never cut a side column or exceed one step longitudinally.
            if(layout!=null)for(int width=-halfWidth;width<=halfWidth;width++){
                int px=x+(dx==0?width:0),pz=z+(dx==0?0:width);if(chunk(l,px,pz)==null)return -1;
                if(!CampaignRoadQuery.isPlanned(l,px,pz)&&!CampaignRoadQuery.isRoad(l,px,pz))ground=Math.max(ground,surface(l,px,pz)-1);
            }
            int next=Math.max(ground,y-1);if(next>y+1||next-ground>MAX_RISE)return 0;
            BlockState path=Blocks.COBBLESTONE.defaultBlockState();
            if(next!=y){int sx=next>y?dx:-dx,sz=next>y?dz:-dz;net.minecraft.core.Direction face=net.minecraft.core.Direction.getNearest(sx,0,sz);path=Blocks.COBBLESTONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING,face);}
            for(int width=-halfWidth;width<=halfWidth;width++){
                int px=x+(dx==0?width:0),pz=z+(dx==0?0:width);if(chunk(l,px,pz)==null)return -1;
                if(CampaignRoadQuery.isPlanned(l,px,pz)||CampaignRoadQuery.isRoad(l,px,pz))continue;
                if(forbidden(l,campaign,px,pz)||layout!=null&&reserved(layout,site,px,pz))return 0;
                int gy=surface(l,px,pz)-1;if(next-gy>MAX_RISE||gy>next)return 0;
                if(followOwned)for(int h=next-MAX_RISE;h<=next+MAX_RISE;h++){
                    BlockPos p=new BlockPos(px,h,pz);BlockState prior=data.paths.get(p.asLong());
                    if(prior!=null&&!prior.equals(state(l,p)))return 0; // a demolished/edited spur is never repaired to finish a late connection
                }
                for(int h=1;h<=3;h++){BlockState s=state(l,new BlockPos(px,next+h,pz));if(s==null)return -1;if(!soft(s))return 0;}
                for(int fy=gy;fy<=next;fy++){BlockPos p=new BlockPos(px,fy,pz);BlockState s=state(l,p);if(s==null)return -1;if((followOwned||layout!=null)&&s.equals(data.paths.get(p.asLong())))continue;if(!replaceable(l,campaign,p,s))return 0;
                    out.putIfAbsent(p,fy==next?path:Blocks.COBBLESTONE.defaultBlockState());paths.add(p);}
            }
            y=next;
        }
        return 0;
    }
    static void place(ServerLevel l,CampaignSavedData campaign,CampaignNode n,CampaignVillageData data,CampaignVillageSite site,long sliceNanos){
        place(l,campaign,n,data,site,sliceNanos,BLOCKS_PER_TICK);
    }
    static void place(ServerLevel l,CampaignSavedData campaign,CampaignNode n,CampaignVillageData data,CampaignVillageSite site,long sliceNanos,int maximum){
        int remaining=maximum;long started=System.nanoTime();Set<Long> changed=new HashSet<>();
        try{
            while(site.cursor<site.writes.size()&&remaining-->0&&(remaining==maximum-1||System.nanoTime()-started<sliceNanos)){
                CampaignVillageWrite w=site.writes.get(site.cursor);BlockState current=state(l,w.pos());if(current==null)return;
                // Advance regardless of mismatch: a player edit/destruction never triggers an auto-repair or clearing retry.
                site.cursor++;data.setDirty();
                if(!current.equals(w.expected())||!replaceable(l,campaign,w.pos(),current))continue;
                if(l.setBlock(w.pos(),w.placed(),2)){
                    site.owned.add(w.pos().asLong());data.owned.add(w.pos().asLong());
                    if(w.path())data.paths.put(w.pos().asLong(),w.placed());
                    changed.add(net.minecraft.world.level.ChunkPos.asLong(w.pos().getX()>>4,w.pos().getZ()>>4));
                }
            }
        }finally{for(long chunk:changed)CampaignFarPreparation.changed(l,net.minecraft.world.level.ChunkPos.getX(chunk),net.minecraft.world.level.ChunkPos.getZ(chunk));}
    }
    static BlockPos world(int cx,int y,int cz,CampaignVillageTemplate t,int x,int dy,int z,int q){int[] r=CampaignVillageLayout.rotate(x-t.width/2,z-t.depth/2,q);return new BlockPos(cx+r[0],y+dy,cz+r[1]);}
    static LevelChunk chunk(ServerLevel l,int x,int z){if(VS2ReflectionHelper.isShipyardClaimChunk(l,x>>4,z>>4))return null;return l.getChunkSource().getChunkNow(x>>4,z>>4);}
    static BlockState state(ServerLevel l,BlockPos p){LevelChunk c=chunk(l,p.getX(),p.getZ());return c==null?null:c.getBlockState(p);}
    static int surface(ServerLevel l,int x,int z){LevelChunk c=chunk(l,x,z);return c==null?Integer.MIN_VALUE:c.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15)+1;}
    static boolean forbidden(ServerLevel l,CampaignSavedData d,int x,int z){
        if(NodeSites.reserved(d,x,z)||CampaignRoadQuery.isPlanned(l,x,z)||CampaignRoadQuery.isRoad(l,x,z))return true;
        for(CampaignUnit u:d.units.values())if(!u.retired&&u.alive()&&!u.kind.mobile()&&!CampaignVehicles.vehicle(u.kind)){
            int radius=CampaignBases.extent(u.kind)+3;if(Math.abs(u.pos.x-x)<=radius&&Math.abs(u.pos.z-z)<=radius)return true;
        }
        return false;
    }
    static boolean naturalGround(BlockState s){return s.is(BlockTags.DIRT)||s.is(BlockTags.SAND)||s.is(Blocks.STONE)||s.is(Blocks.GRAVEL)||s.is(Blocks.CLAY)||s.is(Blocks.SNOW_BLOCK)||s.is(Blocks.TERRACOTTA)||s.is(Blocks.DEEPSLATE);}
    static boolean soft(BlockState s){return s.getFluidState().isEmpty()&&(s.isAir()||s.canBeReplaced()&&!s.is(BlockTags.LEAVES));}
    static boolean replaceable(ServerLevel l,CampaignSavedData d,BlockPos p,BlockState s){
        return replaceable(l,d,p,s,false);
    }
    static boolean replaceable(ServerLevel l,CampaignSavedData d,BlockPos p,BlockState s,boolean drill){
        return !CampaignVillageData.get(l).owned.contains(p.asLong())&&!s.hasBlockEntity()&&!CampaignProtection.locked(l,p)
                &&!(drill?CampaignTerrain.drillProtected(l,p.getX(),p.getZ()):CampaignTerrain.protectedArea(l,p.getX(),p.getZ()))
                &&!forbidden(l,d,p.getX(),p.getZ())&&s.getFluidState().isEmpty()&&(soft(s)||naturalGround(s));
    }
}
