package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.ai.ship.core.ShipCores;
import com.yourname.radaraddon.campaign.CampaignBodies;
import com.yourname.radaraddon.shipyard.ShipYardSavedData;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** Player losses share one persisted tracker. A routine ejection never starts a crash. */
final class CrashFlight {
    static {VsPhysics.onShipPooled(CrashLedger::pooled);}
    private CrashFlight(){}
    static void repaired(ServerLevel level,long id) {
        CrashLedger.repaired(level,id);
    }
    static boolean record(ServerPlayer p,CraftLease s){
        return s.health.crashed() && CrashLedger.record(p,s);
    }
    static boolean protectedHull(ServerLevel level,long id,UUID pilot){
        try {
            return !authorized(level,id,pilot,true);
        } catch(RuntimeException unavailable){
            return true;
        }
    }
    static boolean authorized(ServerLevel level,long id,UUID pilot,boolean allowUnclaimed){
        if(CampaignBodies.member(level,id))return false;
        var data=ShipYardSavedData.get(level);
        UUID claim=data.worldClaims.get(id),insured=data.insuredLive.get(id),core=ShipCores.ownerOf(level,id);
        return CrashRules.owner(pilot,allowUnclaimed,claim,insured,core);
    }
    static boolean vacant(ServerLevel level,long id){
        for(var rider:level.players()){
            var vehicle=rider.getVehicle();
            if(vehicle==null || vehicle.isRemoved() || vehicle instanceof EscapeSeat)continue;
            if(VsPhysics.shipId(VsPhysics.seatedShip(rider))==id
                    || VsPhysics.isShipyardBlock(level,vehicle.blockPosition())
                    && VsPhysics.shipId(VsPhysics.shipAt(level,vehicle.blockPosition()))==id)return false;
        }
        return true;
    }
    static double surface(ServerLevel level,Vec3 p){
        BlockPos pos=BlockPos.containing(p);
        var chunk=level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        if(chunk==null)return Double.NaN;
        int y=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,pos.getX()&15,pos.getZ()&15);
        return y<level.getMinBuildHeight()?Double.NaN:y+1;
    }
    static void slow(Object ship,Vec3 velocity,double kg){
        var force=new Vec3(-velocity.x*.6,-FlightLaw.clamp(13+velocity.y*.32,-20,40),-velocity.z*.6);
        VsPhysics.applyForce(ship,force.scale(kg));
    }
    static void tick(net.minecraft.server.MinecraftServer server){
        CrashLedger.tick(server);
    }
    static void clear(){CrashLedger.clear();}
}
