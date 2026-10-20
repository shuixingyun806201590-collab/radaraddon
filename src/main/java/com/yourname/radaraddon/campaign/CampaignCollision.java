package com.yourname.radaraddon.campaign;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

public final class CampaignCollision {
    private CampaignCollision() {}
    public static boolean nearby(ServerLevel l,AABB sweep){
        if(!CampaignRuntime.enabled(l))return false;
        for(CampaignUnit u:CampaignSavedData.get(l).units.values())
            if(u.alive()&&!u.live()&&bounds(u).intersects(sweep))return true;
        return false;
    }
    public static CampaignContact trace(ServerLevel l,Vec3 from,Vec3 to){return trace(l,from,to,0);}
    public static CampaignContact trace(ServerLevel l,Vec3 from,Vec3 to,long source){
        if(!CampaignRuntime.enabled(l))return null;
        CampaignContact best=null;double distance=Double.POSITIVE_INFINITY;
        for(CampaignUnit u:CampaignSavedData.get(l).units.values()){
            if(!u.alive()||u.live()||u.contact==source)continue;
            AABB box=bounds(u);Vec3 p=box.contains(from)?from:box.clip(from,to).orElse(null);
            if(p!=null&&from.distanceToSqr(p)<distance){distance=from.distanceToSqr(p);best=new CampaignContact(u,p);}
        }
        return best;
    }
    /** 点到部件包围盒的距离（在盒内为 0）。 */
    static double distance(CampaignUnit u,Vec3 at){AABB b=bounds(u);return new Vec3(Math.max(b.minX,Math.min(at.x,b.maxX)),Math.max(b.minY,Math.min(at.y,b.maxY)),Math.max(b.minZ,Math.min(at.z,b.maxZ))).distanceTo(at);}
    private static AABB bounds(CampaignUnit u){return AABB.ofSize(u.kind.mobile()?u.pos:u.pos.add(0,u.kind.dy/2,0),u.kind.dx,u.kind.dy,u.kind.dz).inflate(.25);}
    public static void blast(ServerLevel l,UUID event,Vec3 at,double power,UUID owner){
        if(!CampaignRuntime.enabled(l))return;
        CampaignSavedData d=CampaignSavedData.get(l);double radius=Math.max(2,power*2);
        for(CampaignUnit u:new java.util.ArrayList<>(d.units.values())){
            if(!u.alive()||u.live())continue;CampaignNode n=d.nodes.get(u.node);boolean placed=!u.kind.mobile()&&n!=null&&n.placed;
            AABB b=bounds(u);Vec3 closest=new Vec3(Math.max(b.minX,Math.min(at.x,b.maxX)),Math.max(b.minY,Math.min(at.y,b.maxY)),Math.max(b.minZ,Math.min(at.z,b.maxZ)));
            double distance=closest.distanceTo(at);if(distance>radius)continue;
            // A placed component dies when the blast takes its block (CampaignBases.tick), which carries no shooter: record the shooter's
            // share here (no hp change) so that kill pays the player who blew it up.
            if(placed){if(owner!=null){u.damage.merge(owner,Math.max(1,power*12*(1-distance/radius)),Double::sum);u.lastHit=d.clock;d.setDirty();}continue;}
            var terrain=com.yourname.radaraddon.munition.terrain.AmmoTerrainProvider.queryFlight(l,at.add(0,.15,0),closest.add(0,.15,0),0,false,null);
            if(!terrain.exact()||terrain.hasHit())continue;
            UUID receipt=UUID.nameUUIDFromBytes((event+":campaign:"+u.id).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            commit(l,receipt,u,Math.max(1,power*12*(1-distance/radius)),owner);
        }
    }
    public static void commit(ServerLevel l,UUID shot,CampaignUnit u,double damage,UUID owner){
        CampaignSavedData d=CampaignSavedData.get(l);
        if(d.impacts.putIfAbsent(shot,d.clock)!=null)return;
        CampaignCombat.damage(l,u,damage,owner);d.setDirty();
        com.yourname.radaraddon.munitions.WeaponSpectacle.broadcast(l,u.pos.x,u.pos.y,u.pos.z,com.yourname.radaraddon.munitions.WeaponSpectacle.SMALL,(float)Math.max(2,damage/12));
    }
}
