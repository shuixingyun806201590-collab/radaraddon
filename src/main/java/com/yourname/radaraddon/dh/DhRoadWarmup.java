package com.yourname.radaraddon.dh;

import com.yourname.radaraddon.campaign.CampaignFarPreparation;
import com.yourname.radaraddon.campaign.CampaignTrunkRails;
import com.yourname.radaraddon.dhground.DhGroundObjectServer;
import com.yourname.radaraddon.worldgen.continent.ContinentTerrain;
import java.util.Collection;
import java.util.UUID;

/** One road column, one curve partner and at most one temporary support block neighbour. */
final class DhRoadWarmup {
    private static final UUID OWNER = new UUID(0x7669727475616c39L,0x726f616473000001L);
    private static final long NONE = DhRoadCursor.NONE;
    private DhRoadProgress progress;
    private long key=NONE, partner=NONE, support=NONE, deadline;
    private boolean announced;
    private int viewer;

    boolean owns(int x,int z) {
        long at=DhPoiUpdates.key(x,z);
        return at!=NONE && (at==key || at==partner || at==support);
    }

    boolean preparing(int x,int z) {
        return !announced && key!=NONE && key==DhPoiUpdates.key(x,z);
    }

    private static long missing(DhPoiWorld world,int x,int z,long[] partners) {
        for(long other:partners)
            if(!CampaignTrunkRails.linked(world.level,x,z,other)) return other;
        return NONE;
    }

    private void accepted(DhPoiWorld world,long at) {
        if(at==key && !announced) return;
        int x=DhPoiUpdates.x(at), z=DhPoiUpdates.z(at);
        if(!CampaignTrunkRails.ready(world.level,x,z)) return;
        long[] partners=CampaignTrunkRails.partners(world.level,x,z);
        if(partners!=null && missing(world,x,z,partners)==NONE) progress.mark(at);
    }

    private static boolean inside(DhPoiWorld world,int x,int z) {
        var border=world.level.getWorldBorder();
        return border.isWithinBounds(x*16,z*16) && border.isWithinBounds(x*16+15,z*16+15);
    }

    void tick(DhPoiWorld world,Collection<DhPoiWatch> watches,long now,boolean idle) {
        if(key==NONE && (!idle || (now&3)!=0 || watches.isEmpty())) return;
        var guide=ContinentTerrain.guide();
        if(guide==null || !guide.v9() || guide.trunks().lines().isEmpty()
                || !CampaignFarPreparation.hasBudget(world.level,true)
                || world.level.getServer().getAverageTickTime()>30 || world.level.players().isEmpty()) {
            stop(world);
            return;
        }
        if(progress==null) {
            progress=world.level.getDataStorage().computeIfAbsent(DhRoadProgress::load,DhRoadProgress::new,
                    "radaraddon_v9_road_submissions");
            world.updates.acceptedRoad=at -> accepted(world,at);
        }
        if(key==NONE) {
            if(progress.size()>=DhRoadProgress.CAP) return;
            int skip=Math.floorMod(viewer++,watches.size());
            for(var watch:watches) {
                if(skip--!=0) continue;
                if(watch.world!=world) return;
                long next=watch.roads.next(watch.x,watch.z,watch.radius,now,guide.trunks(),progress);
                if(next==NONE) return;
                int x=DhPoiUpdates.x(next),z=DhPoiUpdates.z(next);
                if(!inside(world,x,z)) return;
                key=next; deadline=now+600; break;
            }
        }
        if(key==NONE) return;
        int x=DhPoiUpdates.x(key),z=DhPoiUpdates.z(key);
        if(progress.has(key) || now>=deadline || !DhPoiServer.wanted(world,x,z)) {
            stop(world);
            return;
        }
        if(!announced && DhPoiServer.roadLease(world,x,z,OWNER,true)) {
            if(!CampaignTrunkRails.ready(world.level,x,z)) {
                support(world,x,z,now,idle);
                return;
            }
            if(partner==NONE && support!=NONE) releaseSupport(world);
            long[] partners=CampaignTrunkRails.partners(world.level,x,z);
            if(partners==null) return;
            long next=missing(world,x,z,partners);
            if(partner!=next) {
                releasePartner(world);
                if(next!=NONE && (!idle || (now&3)!=0)) return;
                partner=next;
            }
            if(partner!=NONE) {
                int a=DhPoiUpdates.x(partner), b=DhPoiUpdates.z(partner);
                if(!inside(world,a,b) || !DhPoiServer.wanted(world,a,b)) stop(world);
                else if(DhPoiServer.roadLease(world,a,b,OWNER,true)) {
                    // A removed turn flag may also need side support during endpoint binding.
                    if(CampaignTrunkRails.support(world.level,x,z)!=NONE) support(world,x,z,now,idle);
                    else support(world,a,b,now,idle);
                }
                return;
            }
            // FULL alone may have announced ballast. Submit only the final linked revision.
            if(!world.updates.road(x,z,now,true)) { stop(world); return; }
            DhGroundObjectServer.changed(world.level,x,z);
            DhPoiServer.roadLease(world,x,z,OWNER,false);
            announced=true;
            deadline=now+200;
        }
    }

    private void support(DhPoiWorld world,int x,int z,long now,boolean idle) {
        long next=CampaignTrunkRails.support(world.level,x,z);
        // Keep the temporary neighbour until the placing cursor moves past the boundary.
        if(next!=NONE && next!=key && next!=partner && next!=support) {
            releaseSupport(world);
            if(!idle || (now&3)!=0) return;
            support=next;
        }
        if(support==NONE) return;
        int a=DhPoiUpdates.x(support),b=DhPoiUpdates.z(support);
        if(!inside(world,a,b) || !DhPoiServer.wanted(world,a,b)) stop(world);
        else DhPoiServer.roadLease(world,a,b,OWNER,true);
    }

    private void releaseSupport(DhPoiWorld world) {
        if(support==NONE) return;
        DhPoiServer.roadLease(world,DhPoiUpdates.x(support),DhPoiUpdates.z(support),OWNER,false);
        support=NONE;
    }

    private void releasePartner(DhPoiWorld world) {
        releaseSupport(world);
        if(partner==NONE) return;
        DhPoiServer.roadLease(world,DhPoiUpdates.x(partner),DhPoiUpdates.z(partner),OWNER,false);
        partner=NONE;
    }

    void stop(DhPoiWorld world) {
        releasePartner(world);
        if(key!=NONE && !announced)
            DhPoiServer.roadLease(world,DhPoiUpdates.x(key),DhPoiUpdates.z(key),OWNER,false);
        key=NONE;
        announced=false;
    }

    void close(DhPoiWorld world) {
        stop(world);
        world.updates.acceptedRoad=null;
        progress=null;
    }

    String status() {
        return (progress==null?0:progress.size()) + "/" + (key==NONE?"idle":announced?"publishing":"preparing");
    }
}
