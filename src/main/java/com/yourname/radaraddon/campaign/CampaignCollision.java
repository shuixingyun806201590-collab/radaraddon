package com.yourname.radaraddon.campaign;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;
import com.yourname.radaraddon.farshell.*;

public final class CampaignCollision {
    private CampaignCollision() {}
    public static boolean nearby(ServerLevel l,AABB sweep){
        for(var t:FarTargets.all(l)){
            double r=Math.sqrt(t.hx*t.hx+t.hy*t.hy+t.hz*t.hz);
            if(sweep.inflate(r).contains(t.center))return true;
        }
        if(!CampaignRuntime.enabled(l))return false;
        for(CampaignUnit u:CampaignSavedData.get(l).units.values())
            if(u.alive()&&!u.awaitingLift&&!u.live()&&bounds(u).intersects(sweep))return true;
        return false;
    }
    public static CampaignContact trace(ServerLevel l,Vec3 from,Vec3 to){return trace(l,from,to,0);}
    public static CampaignContact trace(ServerLevel l,Vec3 from,Vec3 to,long source){
        if(!CampaignRuntime.enabled(l))return null;
        CampaignContact best=null;double distance=Double.POSITIVE_INFINITY;
        for(var proxy:FarTargets.all(l)){
            if(proxy.id==source||proxy.faction<0)continue;
            double hit=proxy.entry(from,to);
            if(!Double.isFinite(hit))continue;
            CampaignUnit u=CampaignRuntime.unit(l,proxy.id);
            if(u==null||!u.alive()||u.live()||u.awaitingLift)continue;
            Vec3 point=from.lerp(to,hit);
            if(from.distanceToSqr(point)<distance){distance=from.distanceToSqr(point);best=new CampaignContact(u,point);}
        }
        for(CampaignUnit u:CampaignSavedData.get(l).units.values()){
            if(!u.alive()||u.awaitingLift||u.live()||u.contact==source||FarTargets.get(l,u.contact)!=null)continue;
            AABB box=bounds(u);Vec3 p=box.contains(from)?from:box.clip(from,to).orElse(null);
            if(p!=null&&from.distanceToSqr(p)<distance){distance=from.distanceToSqr(p);best=new CampaignContact(u,p);}
        }
        return best;
    }
    /** 点到部件包围盒的距离（在盒内为 0）。 */
    static double distance(CampaignUnit u,Vec3 at){AABB b=bounds(u);return new Vec3(Math.max(b.minX,Math.min(at.x,b.maxX)),Math.max(b.minY,Math.min(at.y,b.maxY)),Math.max(b.minZ,Math.min(at.z,b.maxZ))).distanceTo(at);}
    private static AABB bounds(CampaignUnit u){return AABB.ofSize(u.kind.mobile()?u.pos:u.pos.add(0,u.kind.dy/2,0),u.kind.dx,u.kind.dy,u.kind.dz).inflate(.25);}
    public static void blast(ServerLevel l,UUID event,Vec3 at,double power,UUID owner){
        blast(l,event,at,power,owner,null);
    }
    public static void blast(ServerLevel l,UUID event,Vec3 at,double power,UUID owner,UUID shot){
        if(!CampaignRuntime.enabled(l))return;
        CampaignSavedData d=CampaignSavedData.get(l);double radius=Math.max(2,power*2);
        RegionOrders.splash(l,at,radius,event,true);
        var targets=new java.util.ArrayList<>(d.units.values());
        var convoys=CampaignConvoyData.get(l);
        if(!convoys.readOnly())for(var convoy:convoys.convoys)for(var v:convoy.vehicles)
            if(v.build==null && "VIRTUAL".equals(v.phase) && v.unit.shipId==0)targets.add(v.unit);
        boolean miss=DispatchCombat.bomb(l,shot);
        for(CampaignUnit u:targets){
            if(!u.alive() || u.awaitingLift)continue;
            if(miss && u.pos.distanceToSqr(at)<=100*100 && distance(u,at)<=64) miss=false;
            if(u.live()){
                double before=u.hp;
                untracked(l,d,event,u,at,power,owner);
                if(u.hp<before) DispatchCombat.hit(l,shot);
                continue;
            }
            boolean remote=u.shipId==0 && !u.shell && "VIRTUAL".equals(u.representation)
                    && (CampaignGroundTanks.owns(d,u) || u.kind==CampaignKind.HELI || CampaignConvoys.owns(u));
            CampaignNode n=d.nodes.get(u.node);boolean placed=!remote&&!u.kind.mobile()&&n!=null&&n.placed;
            AABB b=bounds(u);Vec3 closest=new Vec3(Math.max(b.minX,Math.min(at.x,b.maxX)),Math.max(b.minY,Math.min(at.y,b.maxY)),Math.max(b.minZ,Math.min(at.z,b.maxZ)));
            var proxy=FarTargets.get(l,u.contact);
            if(proxy!=null)closest=proxy.closest(at);
            double distance=closest.distanceTo(at);if(distance>radius)continue;
            // A placed component dies when the blast takes its block (CampaignBases.tick), which carries no shooter: record the shooter's
            // share here (no hp change) so that kill pays the player who blew it up.
            if(placed){if(owner!=null){u.damage.merge(owner,Math.max(1,power*12*(1-distance/radius)),Double::sum);u.lastHit=d.clock;d.setDirty();DispatchCombat.hit(l,shot);}continue;}
            var terrain=com.yourname.radaraddon.munition.terrain.AmmoTerrainProvider.queryFlight(l,at.add(0,.15,0),closest.add(0,.15,0),0,false,null);
            if(terrain.hasHit() || (!terrain.exact() && !remote))continue;
            UUID receipt=UUID.nameUUIDFromBytes((event+":campaign:"+u.id).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            double before=u.hp;
            commit(l,receipt,u,Math.max(1,power*12*(1-distance/radius)),owner,at);
            if(u.hp<before) DispatchCombat.hit(l,shot);
        }
        if(miss) DispatchCombat.checkMiss(l,at);
    }
    /**
     * A live campaign hull TAOV does not count as one of its AI ships gets no mass-fraction channel (AiCombatMass.onBurst skips it), so a
     * near burst that breaks no blocks did nothing (10-24 log: a ch53-2 in a recycled pool hull took five power-16 hits, "broken=0", no
     * damage). The campaign charges such a hull the same share a TAOV AI hull would lose, falling off to half at the burst's edge; hulls
     * TAOV does count keep their native channels only. Logged once per hull.
     */
    private static void untracked(ServerLevel l,CampaignSavedData d,UUID event,CampaignUnit u,Vec3 at,double power,UUID owner){
        if(!u.kind.mobile()||u.shipId<=0||com.yourname.radaraddon.munitions.AiCombatMass.isTaovAi(u.shipId))return;
        Object ship=com.yourname.radaraddon.vs2.VsPhysics.shipById(l,u.shipId);AABB box=ship==null?null:com.yourname.radaraddon.vs2.VsPhysics.worldBounds(ship);if(box==null)return;
        double r=Math.max(4,power*.75),dist=new Vec3(Math.max(box.minX,Math.min(at.x,box.maxX)),Math.max(box.minY,Math.min(at.y,box.maxY)),Math.max(box.minZ,Math.min(at.z,box.maxZ))).distanceTo(at);
        if(dist>r || com.yourname.radaraddon.destruction.WeaponDestructionService.airframeSettled(l,event,u.shipId))return;
        UUID receipt=UUID.nameUUIDFromBytes((event+":campaign:"+u.id).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if(d.impacts.putIfAbsent(receipt,d.clock)!=null)return;
        if(UNTRACKED.add(u.shipId))com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Campaign unit {} ship {} is not a TAOV AI hull: blast damage charged by the campaign",u.blueprint,u.shipId);
        CampaignCombat.damage(l,u,com.yourname.radaraddon.munitions.AiCombatMass.fractionForPower((float)power)*u.kind.hp*(1-.5*dist/r),owner);d.setDirty();
    }
    private static final java.util.Set<Long> UNTRACKED=java.util.concurrent.ConcurrentHashMap.newKeySet();
    public static void commit(ServerLevel l,UUID shot,CampaignUnit u,double damage,UUID owner){
        commit(l,shot,u,damage,owner,null);
    }
    public static void commit(ServerLevel l,UUID shot,CampaignUnit u,double damage,UUID owner,Vec3 at){
        CampaignSavedData d=CampaignSavedData.get(l);
        if(d.impacts.putIfAbsent(shot,d.clock)!=null)return;
        double before=u.hp;
        if(at!=null&&!u.live()&&FarTargets.get(l,u.contact)!=null){
            int flags=ShellServer.impact(l,u.contact,at,(float)(damage/12));
            CampaignFarShells.hit(l,u,flags);
            if((flags&FarUnits.DESTROYED)!=0)damage=Math.max(damage,u.hp);
        }
        CampaignCombat.damage(l,u,damage,owner);d.setDirty();
        if(!u.alive()&&FarTargets.get(l,u.contact)!=null)CampaignFarShells.retire(l,u);
        if(at==null)at=u.pos;
        if(u.hp<before) DispatchCombat.hit(l,shot);
        com.yourname.radaraddon.munitions.WeaponSpectacle.broadcast(l,at.x,at.y,at.z,com.yourname.radaraddon.munitions.WeaponSpectacle.SMALL,(float)Math.max(2,damage/12));
    }
}
