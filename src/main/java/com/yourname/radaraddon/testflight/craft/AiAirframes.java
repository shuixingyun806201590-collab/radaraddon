package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.ai.AiInfoName;
import com.yourname.radaraddon.ai.tac.*;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.campaign.*;
import com.yourname.radaraddon.combat.HitMarkerServer;
import com.yourname.radaraddon.combat.ShipDamageKind;
import com.yourname.radaraddon.compat.taov.*;
import com.yourname.radaraddon.deadlystrike.DsAirPilotClaim;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.radionet.AirSupportCatalog;
import com.yourname.radaraddon.radionet.AirdropCatalog;
import com.yourname.radaraddon.vehicle.wheel.AircraftLanding;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Loaded airframes only. Track roster members and previously hit aircraft without enumerating the shipyard. */
public final class AiAirframes {
    private static final ConcurrentHashMap<Long,AiAirframes> ACTIVE=new ConcurrentHashMap<>();
    private static final String LIFT=AirSupportCatalog.model(AirSupportCatalog.SHUTTLE);
    private static final String LIFT_ALT=LIFT+"-2";
    private static final String SHUTTLE=AirSupportCatalog.BLUEPRINTS.get(AirSupportCatalog.SHUTTLE);
    private static final Set<Long> DOWN=ConcurrentHashMap.newKeySet();
    static {VsPhysics.onShipPooled(id->{ACTIVE.remove(id);DOWN.remove(id);});}
    private final AircraftLanding landing=new AircraftLanding();
    private final ServerLevel level;
    private final long id;
    private long seen,fall=-1;
    private AirframeHealth health;
    private Vec3 trail;
    private UUID owner;
    private long source;

    private AiAirframes(ServerLevel level,long id){this.level=level;this.id=id;}
    public static boolean down(long id){return DOWN.contains(id);}
    static void clear(){ACTIVE.clear();DOWN.clear();}

    static boolean driven(ServerLevel level,long id){
        if(id<=0 || down(id))return false;
        var lease=TaovPilotAuthority.holder(TaovAirFlightBridge.worldKey(level),id);
        if(lease!=null && lease.owner==TaovPilotOwner.SHIP)return false;
        long t=level.getGameTime();
        return (lease!=null || DsAirPilotClaim.driven(id,t) || DsAirPilotClaim.driven(id,t-1)
                || TacRoster.flies(id) || TaovAllyIff.isAircraft(level,id)) && !TaovAiBridge.pooled(id);
    }

    private static AiAirframes state(ServerLevel level,long id){
        var a=ACTIVE.get(id);
        if(a==null || a.level!=level)ACTIVE.put(id,a=new AiAirframes(level,id));
        a.seen=level.getGameTime();
        return a;
    }

    public static boolean campaign(ServerLevel level,CampaignUnit unit){
        if(!AircraftLanding.campaignAircraft(unit))return false;
        Object hull=VsPhysics.loadedShipById(level,unit.shipId);
        if(hull==null)return false;
        var a=state(level,unit.shipId);
        if(a.landing.tickFlight(level,hull,unit.shipId))return true;
        // Supply flights already spawn with extra HP. Normalize smoke only, not damage a second time.
        double full=unit.kind.hp;
        if(unit.kind==CampaignKind.HELI && "SUPPLY".equals(unit.task))full*=CampaignSiege.TRANSPORT_HP;
        a.smoke(hull,unit.hp/full);
        return false;
    }

    private AirframeHealth health(Object ship){
        if(health==null)health=AirframeHealth.board(id,VsPhysics.inertiaMassOrNaN(ship));
        return health;
    }

    static double cannonScale(String blueprint){
        if(blueprint==null || blueprint.isEmpty())return 1;
        String name=blueprint.startsWith("default:")?blueprint.substring(8):blueprint;
        return AirdropCatalog.BLUEPRINT.equalsIgnoreCase(name) || LIFT.equalsIgnoreCase(name)
                || LIFT_ALT.equalsIgnoreCase(name) || SHUTTLE.equalsIgnoreCase(name)
                ? 1.0/CampaignSiege.TRANSPORT_HP : 1;
    }

    static void hit(ServerLevel level,long id,long now,ShipDamageKind kind,double amount,UUID owner,long source){
        Object hull=VsPhysics.loadedShipById(level,id);
        if(hull==null || down(id))return;
        var a=state(level,id);
        var hp=a.health(hull);
        if(kind==null)hp.cannonHit(now,amount*cannonScale(AiInfoName.of(hull)));
        else hp.damage(now,kind==ShipDamageKind.MASS_FRACTION,amount);
        a.owner=owner;
        a.source=source;
        if(hp.destroyed())destroy(level,id,hull,null);
    }

    static void tick(MinecraftServer server){
        for(var level:server.getAllLevels()){
            long now=level.getGameTime();
            // Adopted aircraft are in the same active rosters. CampaignRuntime owns their updates.
            var ids=new HashSet<>(TacRoster.active());
            ids.addAll(GaRoster.active());
            ids.addAll(HeliRoster.active());
            DsAirPilotClaim.collect(now,ids);
            // Native flights have no roster entry between hits. Recheck ownership and loading below.
            for(var a:ACTIVE.values())if(a.level==level)ids.add(a.id);
            for(var lease:TaovPilotAuthority.leases(TaovAirFlightBridge.worldKey(level)))
                if(lease.owner!=TaovPilotOwner.SHIP)ids.add(lease.shipId);
            for(long id:ids){
                if(down(id) || CraftSessions.crewed(level,id))continue;
                Object hull=VsPhysics.loadedShipById(level,id);
                if(hull==null || CampaignRuntime.unit(level,id)!=null || !driven(level,id))continue;
                var a=state(level,id);
                if(a.landing.tickFlight(level,hull,id))continue;
                var hp=a.health(hull);
                hp.sample(now,VsPhysics.inertiaMassOrNaN(hull),false);
                if(hp.destroyed())destroy(level,id,hull,null);
                else a.smoke(hull,hp.hp());
            }
        }
        ACTIVE.forEach((id,a)->{
            if(a.fall>=0 ? !a.falling() : a.level.getGameTime()-a.seen>2)ACTIVE.remove(id,a);
        });
    }

    private void smoke(Object hull,double fraction){
        if(fraction>.70+1e-9 || fraction<=0){trail=null;return;}
        boolean heavy=fraction<=.40+1e-9;
        int period=heavy?FlightEffect.SMOKE_PERIOD:FlightEffect.LIGHT_SMOKE_PERIOD;
        if(trail!=null && (seen+id)%period!=0)return;
        var pos=VsPhysics.worldPos(hull);
        if(pos==null)return;
        if(trail==null || trail.distanceToSqr(pos)>128*128)trail=pos;
        FlightEffect.send(level,heavy?FlightEffect.SMOKE:FlightEffect.LIGHT_SMOKE,trail,pos);
        if(heavy && (seen+id)%6==0)level.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME,
                pos.x,pos.y,pos.z,2,.2,.2,.2,.025);
        trail=pos;
    }

    static void destroy(ServerLevel level,long id,Object hull,Vec3 contact){
        if(!DOWN.add(id))return;
        var a=state(level,id);
        if(contact==null && (a.owner!=null || a.source>0))HitMarkerServer.vehicle(level,a.owner,a.source,id,true);
        if(a.health!=null)a.health.destroy();
        DsAirPilotClaim.retire(id);
        CampaignAiPilots.release(level,id,hull,"机体损毁");
        if(HeliRoster.flies(id))HeliDriver.stop(level,id);
        if(GaRoster.flies(id))GaDriver.stop(level,id);
        if(TacRoster.flies(id))TacDriver.stop(level,id);
        TaovAirFlightBridge.disableFlight(level,hull);
        a.trail=VsPhysics.worldPos(hull);
        if(contact!=null)FlightEffect.send(level,FlightEffect.IMPACT,contact,contact);
        else if(a.trail!=null)a.fall=level.getGameTime();
        // Let the existing owner handle wreck disposal and attribution. Never delete an arbitrary hull.
        AiCombatMass.sinkExact(level,id,VsPhysics.inertiaMassOrNaN(hull));
    }

    private boolean falling(){
        Object hull=VsPhysics.loadedShipById(level,id);
        if(hull==null || !down(id) || CraftSessions.crewed(level,id) || CampaignRuntime.unit(level,id)!=null)return false;
        var pos=VsPhysics.worldPos(hull);
        var box=VsPhysics.worldBounds(hull);
        if(pos==null || box==null)return false;
        var v=VsPhysics.linearVelocity(hull);
        if(level.getGameTime()-fall>=200 || CrashRules.contact(box.minY,CrashFlight.surface(level,pos),v.y<=0)){
            FlightEffect.send(level,FlightEffect.IMPACT,pos,pos);
            return false;
        }
        FlightEffect.send(level,FlightEffect.FALL,trail,pos);
        trail=pos;
        double kg=VsPhysics.inertiaMassOrNaN(hull);
        if(kg>0 && Double.isFinite(kg))CrashFlight.slow(hull,v,kg);
        return true;
    }
}
