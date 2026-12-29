package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.logistics.AirSafePosts;
import com.yourname.radaraddon.radar.SensorScanOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** A decision for one player, shared by both aircraft. No active sensor query or new track. */
record Airspace(boolean safe, Vec3 battery) {
    boolean covered(){return battery!=null;}

    static boolean launcher(CampaignSavedData d,CampaignNode n,CampaignUnit u,Vec3 at){
        if(u==null||!u.alive()||u.ammo<=0||CampaignNuke.locked(d,n,u))return false;
        double range=d.config.get("threat_pac");
        return u.pos.distanceToSqr(at)<=range*range;
    }
    static boolean ready(CampaignSavedData d,CampaignNode n,Vec3 at){
        if(!CampaignPacCycle.manages(n)||!CampaignIff.armed(n)||n.radarOffline
                ||CampaignPacCycle.state(n)!=CampaignPacCycle.READY)return false;
        var radar=CampaignRuntime.component(d,n,CampaignKind.RADAR);
        return radar!=null&&radar.alive()&&radar.radiating
                &&(launcher(d,n,CampaignRuntime.component(d,n,CampaignKind.PAC2),at)
                   ||launcher(d,n,CampaignRuntime.component(d,n,CampaignKind.PAC3),at));
    }
    static boolean owned(CampaignSavedData d,Vec3 at){
        for(var site:d.sites)if(site.state==CampaignSite.CAPTURED
                &&CampaignFront.flat(at,site.pos)<=Math.max(600,site.radius))return true;
        for(var region:d.regions){
            for(Vec3 hole:region.exclusions)if(CampaignFront.flat(at,hole)<=hole.y)return true;
        }
        for(var base:d.air.bases.values())if(base.state==AirRules.TAKEN
                &&CampaignFront.flat(at,base.start())<=1200)return true;
        return false;
    }
    static boolean safe(ServerLevel l,CampaignSavedData d,ServerPlayer p,Vec3 at){
        if(owned(d,at))return true;
        var sd=CampaignSiegeData.get(l);
        var cd=CampaignCityData.get(l);
        for(int i:sd.taken)if(Math.hypot(at.x-cd.x[i],at.z-cd.z[i])<=cd.radius[i]+400)return true;
        // Allow combat over contested cells at the edge, even on the blue side of the line.
        if(!d.encounters.cap(p.getUUID())){
            for(var r:d.regions)if(sd.territory.ready(r.id)&&sd.territory.controls(r.id,r.id,at))return true;
        }
        return AirSafePosts.covers(l,p,at);
    }
    static Airspace assess(ServerLevel l,CampaignSavedData d,ServerPlayer p){
        Vec3 at=CampaignIntel.playerPos(p);
        if(safe(l,d,p,at))return new Airspace(true,null);
        long ship=CampaignIntel.playerShip(p);
        if(ship>0&&CampaignIff.protectedHull(l,d,new com.yourname.radaraddon.combat.TargetIff(0,0),ship))
            return new Airspace(true,null);
        if(ship<=0||!CampaignIntel.airborne(l,p))return new Airspace(false,null);
        // A round already guiding still owns the engagement when the last launcher just ran dry.
        for(var shot:CampaignCombat.shots(l))if(!shot.ended&&!shot.pacReleased&&shot.pacNode>=0&&ship==shot.target){
            var node=d.nodes.get(shot.pacNode);
            return new Airspace(false,node==null?at:node.pos);
        }
        Vec3 nearest=null;
        for(var n:d.nodes.values()){
            if(!ready(d,n,at))continue;
            var radar=CampaignRuntime.component(d,n,CampaignKind.RADAR);
            Vec3 eye=radar.pos.add(0,6,0);
            // Do not launch during a sweep gap. Only actual terrain masking opens a blind sector.
            if(n.lockShip!=ship||d.clock-n.lockSeen>20){
                if(!SensorScanOps.irClear(l,eye,at)||CampaignSight.terrainBlocks(l,eye,at))continue;
            }
            if(nearest==null||nearest.distanceToSqr(at)>radar.pos.distanceToSqr(at))nearest=radar.pos;
        }
        return new Airspace(false,nearest);
    }

    Vec3 orbit(CampaignSavedData d,CampaignUnit u){
        Vec3 radial=u.pos.subtract(battery).multiply(1,0,1);
        if(radial.lengthSqr()<1)radial=new Vec3(1,0,0);
        double r=d.config.get("threat_pac")+650;
        double turn=(u.air.index==0?1:-1)*.32;
        Vec3 point=battery.add(radial.normalize().yRot((float)turn).scale(r));
        return new Vec3(point.x,Math.max(220,battery.y+150),point.z);
    }
}
