package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ship.core.ShipCores;
import com.yourname.radaraddon.campaign.CampaignBodies;
import com.yourname.radaraddon.combat.ShipLostReason;
import com.yourname.radaraddon.shipyard.ShipYardSavedData;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Transient, by instance. Never chase a hull through unloading, recycling, dimension changes or a new pilot. */
final class CrashFlight {
    private static final ConcurrentHashMap<Long,CrashFlight> ACTIVE=new ConcurrentHashMap<>();
    static {VsPhysics.onShipPooled(id->{ACTIVE.remove(id);CrashLedger.pooled(id);});}
    private final Object ship;
    private final long id,start;
    private final UUID pilot;
    private final boolean localOwner;
    private final ServerLevel level;
    private Vec3 last;
    private long impact=-1;
    static void repaired(ServerLevel level,long id) {
        var f=ACTIVE.get(id);
        if(f!=null && f.level==level)ACTIVE.remove(id,f);
        CrashLedger.repaired(level,id);
    }
    static long impactTime(long id){
        var flight=ACTIVE.get(id);
        return flight==null?-1:flight.impact;
    }
    private CrashFlight(ServerPlayer p,CraftLease s,Vec3 centre){
        level=p.serverLevel();start=level.getGameTime();
        ship=s.ship;id=s.shipId;pilot=s.player;last=centre;
        localOwner=level.getServer().isSingleplayerOwner(p.getGameProfile());
    }
    static boolean record(ServerPlayer p,CraftLease s){
        if(!s.health.destroyed() || !s.flightSeat || s.plane==null || s.shipId<=0 || p.serverLevel()!=s.origin)return false;
        boolean accepted=CrashLedger.record(p,s);
        if(accepted)ACTIVE.remove(s.shipId);
        return accepted;
    }
    static void abandon(ServerPlayer p,CraftLease s,AABB box){
        if(s.health.destroyed()){record(p,s);return;}
        if(box==null || !s.flightSeat || !s.automaticSeat && !s.plane.legacy)return;
        var wreck=new CrashFlight(p,s,box.getCenter());
        if(!wreck.safe() || !wreck.authorized())return;
        double floor=wreck.surface(box.getCenter());
        if(!Double.isFinite(floor))floor=VsPhysics.groundAhead(wreck.level,box.getCenter().x,box.getCenter().z);
        if(!Double.isFinite(floor) || box.minY-floor<.75)return;
        ACTIVE.put(s.shipId,wreck);
    }
    private boolean authorized(){
        return authorized(level,id,pilot,localOwner);
    }
    static boolean authorized(ServerLevel level,long id,UUID pilot,boolean localOwner){
        var data=ShipYardSavedData.get(level);
        UUID claim=data.worldClaims.get(id),insured=data.insuredLive.get(id),core=ShipCores.ownerOf(level,id);
        if(CampaignBodies.member(level,id))return false;
        // On multiplayer, sitting in somebody else's unclaimed build cannot grant deletion rights.
        return CrashRules.owner(pilot,localOwner,claim,insured,core);
    }
    private boolean safe(){
        if(!VsPhysics.isLiveLevel(level) || VsPhysics.loadedShipById(level,id)!=ship
                || VsPhysics.isStaticHeld(id) || VsPhysics.isStaticNow(ship)
                || VsPhysics.testFlightActive(id) || VsPhysics.cruiseStepsPerSecond(ship)>=0)return false;
        return vacant(level,id);
    }
    static boolean vacant(ServerLevel level,long id){
        for(var rider:level.players()){
            if(rider.getVehicle()==null || rider.getVehicle() instanceof EscapeSeat)continue;
            if(VsPhysics.shipId(VsPhysics.seatedShip(rider))==id
                    || VsPhysics.shipId(VsPhysics.shipAt(level,rider.getVehicle().blockPosition()))==id)return false;
        }
        return true;
    }
    private double surface(Vec3 p){return surface(level,p);}
    static double surface(ServerLevel level,Vec3 p){
        BlockPos pos=BlockPos.containing(p);
        var chunk=level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        if(chunk==null)return Double.NaN;
        int y=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,pos.getX()&15,pos.getZ()&15);
        return y<level.getMinBuildHeight()?Double.NaN:y+1;
    }
    private boolean advance(){
        long age=level.getGameTime()-start;
        if(age<0 || age>2400 || !safe())return false;
        var box=VsPhysics.worldBounds(ship);
        if(box==null)return false;
        var pos=box.getCenter();
        if(!(pos.distanceToSqr(last)<128*128) || VsPhysics.isShipyardBlock(level,BlockPos.containing(pos)))return false;
        var velocity=VsPhysics.linearVelocity(ship);
        double kg=VsPhysics.inertiaMassOrNaN(ship);
        if(!Double.isFinite(kg) || !Double.isFinite(velocity.lengthSqr()))return false;
        if((age%10==0 || age==1) && !authorized())return false;
        if(impact>=0){
            if(level.getGameTime()-impact<54)return true;
            if(!safe() || !authorized() || ACTIVE.get(id)!=this)return false;
            if(!VS2ShipOps.deleteShipConfirmed(level,ship,ShipLostReason.DISCARDED))
                RadarAddonMod.LOGGER.warn("[CraftFly] crash cleanup refused for hull {}",id);
            return false;
        }
        FlightEffect.send(level,FlightEffect.FALL,last,pos);
        double floor=surface(pos);
        boolean descending=pos.y<=last.y+.15 || velocity.y<=0;
        last=pos;
        if(CrashRules.contact(box.minY,floor,descending)){
            if(!safe() || !authorized() || ACTIVE.get(id)!=this)return false;
            Vec3 contact=new Vec3(pos.x,floor+.6,pos.z);
            FlightEffect.send(level,FlightEffect.IMPACT,contact,contact);
            impact=level.getGameTime();
            return true;
        }
        // Let the actual hull fall under VS gravity. Drag bleeds residual speed and limits the dive.
        slow(ship,velocity,kg);
        return true;
    }
    static void slow(Object ship,Vec3 velocity,double kg){
        var force=new Vec3(-velocity.x*.6,-FlightLaw.clamp(13+velocity.y*.32,-20,40),-velocity.z*.6);
        VsPhysics.applyForce(ship,force.scale(kg));
    }
    static void tick(net.minecraft.server.MinecraftServer server){
        CrashLedger.tick(server);
        ACTIVE.forEach((id,flight)->{
            try {if(!flight.advance())ACTIVE.remove(id,flight);}
            catch(RuntimeException ex){
                ACTIVE.remove(id,flight);
                RadarAddonMod.LOGGER.warn("[CraftFly] stopped crash tracking for {}",id,ex);
            }
        });
    }
    static void clear(){ACTIVE.clear();CrashLedger.clear();}
}
