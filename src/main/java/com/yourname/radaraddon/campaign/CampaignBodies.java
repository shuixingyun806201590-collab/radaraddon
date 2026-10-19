package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.vs2.*;
import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.shipyard.FullShipIO;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.verr1.taov.blocks.ai_spawner.*;
import com.verr1.taov.foundation.ai.targeting.AITargetingTypes;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.unstable.management.AISpawnResult;
import net.minecraft.server.level.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;
import java.util.*;

public final class CampaignBodies {
    private CampaignBodies(){}
    private static boolean snapshotting;
    public static boolean snapshotAllowed(){return snapshotting;}
    private static AircraftBlueprint snapshot(ServerLevel l,Object ship,CampaignUnit u){snapshotting=true;try{return FullShipIO.snapshotKeepItems(l,ship,"campaign:"+u.id);}finally{snapshotting=false;}}
    public static boolean member(ServerLevel l,long ship){return ship>0&&CampaignRuntime.unit(l,ship)!=null;}
    public static boolean permits(ServerLevel l,long ship,long target){
        CampaignUnit u=CampaignRuntime.unit(l,ship);if(u==null)return true;
        CampaignSavedData d=CampaignSavedData.get(l);
        return u.alive()&&u.live()&&!d.paused&&u.ammo>0&&u.fuel>0&&u.task.equals("ENGAGE")&&d.clock-u.lastSeen<=80&&target>0&&target==focus(l,ship);
    }
    /** Null means an unrelated native AI; empty means a campaign AI must withhold fire. */
    public static java.util.List<Object> nativeTargets(ServerLevel l,long id,boolean players){
        if(l==null||!member(l,id))return null;
        long target=focus(l,id);Object ship=VsPhysics.shipById(l,target);
        return !players&&ship!=null&&permits(l,id,target)?java.util.List.of(ship):java.util.List.of();
    }
    public static boolean holdsPilot(ServerLevel l,Object ship,long id){
        CampaignUnit u=CampaignRuntime.unit(l,id);if(u==null)return false;
        var d=CampaignSavedData.get(l);if(!d.paused&&u.alive()&&u.task.equals("ENGAGE")&&u.kind==CampaignKind.FIGHTER&&focus(l,id)>0&&d.clock-u.lastSeen<=80)return false;
        if(u.kind!=CampaignKind.SHIP){Vec3 to=(u.task.equals("RETURN")?u.home:u.lastKnown.add(0,100,0)).subtract(u.pos).normalize();com.yourname.radaraddon.compat.taov.TaovAirFlightBridge.tickTakeover(l,ship,to.x,to.y,to.z,u.kind.speed);}
        return true;
    }
    public static long focus(ServerLevel l,long ship){CampaignUnit u=CampaignRuntime.unit(l,ship);if(u==null||u.hostile==null)return 0;ServerPlayer p=l.getServer().getPlayerList().getPlayer(u.hostile);return p!=null&&p.serverLevel()==l?CampaignIntel.playerShip(p):0;}
    public static void schedule(ServerLevel l,CampaignSavedData d){
        int live=(int)d.units.values().stream().filter(u->u.alive()&&u.kind.mobile()&&!u.representation.equals("VIRTUAL")).count();
        for(CampaignUnit u:d.units.values()){
            if(!u.alive()){if(u.shipId>0&&u.destroyed){Object wreck=VsPhysics.shipById(l,u.shipId);if(wreck!=null){AiCombatMass.discardAi(l,u.shipId);VS2ShipOps.deleteShipById(l,u.shipId);}if(VsPhysics.shipById(l,u.shipId)==null)u.shipId=0;}continue;}if(!u.kind.mobile())continue;
            if(!u.representation.equals("VIRTUAL")&&!u.live()){
                Object ship=VsPhysics.shipById(l,u.shipId);
                if(ship==null&&u.representation.equals("MATERIALIZING"))for(Object candidate:VsPhysics.allShips(l))if(candidate instanceof org.valkyrienskies.core.api.ships.ServerShip vs&&matches(vs,u)){ship=candidate;u.shipId=vs.getId();break;}
                if(ship!=null){u.representation="LIVE";continue;}
                if(u.shipId>0){if(u.representation.equals("DEMATERIALIZING")&&!u.hull.isEmpty()){u.shipId=0;u.representation="VIRTUAL";}else{u.diagnostic="awaiting_saved_ship";continue;}}
                if(u.representation.equals("MATERIALIZING")){u.diagnostic="interrupted_spawn_needs_reconcile";continue;}u.representation="VIRTUAL";
            }
            if(u.live()){
                lease(l,u);
                double distance=CampaignRuntime.near(l,u.pos);
                if(distance>d.config.get("virtualize")){if(u.farSince<0)u.farSince=d.clock;
                    if(d.clock-u.farSince>=d.config.ticks("virtualize_delay")&&!CampaignCombat.engagedNear(l,u.pos,256))virtualize(l,d,u);
                }else u.farSince=-1;
                continue;
            }
            if(u.hostile==null||CampaignRuntime.near(l,u.pos)>d.config.get("materialize")||d.clock<d.nextSpawn||live>=d.config.get("live_limit"))continue;
            d.nextSpawn=d.clock+d.config.ticks("spawn_gap");if(materialize(l,d,u))live++;
        }
    }
    private static boolean matches(org.valkyrienskies.core.api.ships.ServerShip ship,CampaignUnit u){
        if(("ai_campaign_"+u.id).equals(ship.getSlug()))return true;
        var network=ship.getAttachment(com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork.class);if(network==null)return false;var info=network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
        return info!=null&&("campaign_"+u.faction+"_"+u.id).equals(info.team);
    }
    public static void holdAll(ServerLevel l,CampaignSavedData d,boolean hold){
        for(CampaignUnit u:d.units.values())if(u.live()&&u.pausedHeld!=hold){Object ship=VsPhysics.shipById(l,u.shipId);if(ship!=null){VsPhysics.setStatic(ship,hold);u.pausedHeld=hold;d.setDirty();}}
    }
    public static void update(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        Object ship=VsPhysics.shipById(l,u.shipId);if(ship==null){u.diagnostic="ship_unloaded_not_destroyed";return;}
        Vec3 p=VsPhysics.worldPos(ship);if(p==null||!Double.isFinite(p.lengthSqr())){u.diagnostic="invalid_ship_pose";return;}
        if(ship instanceof org.valkyrienskies.core.api.ships.ServerShip vs&&d.clock%20==0){var network=com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork.getOrCreate(vs);var info=network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);if(info==null||!("campaign_"+u.faction+"_"+u.id).equals(info.team)){info=AIVehicleBlackboard.getDefault();var template=find(u.blueprint);if(template!=null){info.namespace=template.namespace;info.name=template.name;info.type=template.vehicleType;info.profession=template.profession;info.strength=template.strengthReference;}info.team="campaign_"+u.faction+"_"+u.id;info.dropLoots=false;info.maxTime=-1;info.isInBattle=true;info.isFriendly=false;info.targetingType=AITargetingTypes.NORMAL;network.getAttachedData().set(TaovAISpawningUtils.AI_INFO,info);}}
        u.pos=p;u.rotation=VsPhysics.rotation(ship);u.vel=VsPhysics.pointVelocity(ship,p);u.fuel=Math.max(0,u.fuel-.05);
        if(u.task.equals("REINFORCE")&&u.pos.distanceToSqr(u.lastKnown)<250*250)u.task="ENGAGE";
        if(u.fuel<=60||u.ammo<=0)u.task="RETURN";
        if(d.clock%20==0&&u.hostile!=null){ServerPlayer player=l.getServer().getPlayerList().getPlayer(u.hostile);
            if(player!=null&&player.serverLevel()==l&&CampaignIntel.enemySees(l,u,player,5000))CampaignRuntime.engage(l,d,u,player,true);
            if(player==null||d.clock-u.lastSeen>d.config.ticks("lost_contact"))u.task="RETURN";
        }
    }
    private static boolean materialize(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        lease(l,u);
        // Missing chunks queue; a lease never grants invulnerability.
        if(!l.hasChunkAt(BlockPos.containing(u.pos))){u.diagnostic="spawn_chunk_not_ready";return false;}
        if(!clearSpawn(l,u)){u.diagnostic="spawn_volume_not_clear";return false;}
        u.representation="MATERIALIZING";u.generation++;d.setDirty();l.getDataStorage().save();
        try{
            Object ship;
            if(!u.hull.isEmpty()){
                AircraftBlueprint bp=AircraftBlueprint.load(u.hull.copy());bp.captureWorldX=u.pos.x;bp.captureWorldY=u.pos.y;bp.captureWorldZ=u.pos.z;bp.yawRad=Math.atan2(-u.vel.x,u.vel.z);
                ship=FullShipIO.deployKeepItems(l,bp,BlockPos.containing(u.pos).offset(-bp.sizeX/2,-bp.sizeY/2,-bp.sizeZ/2),Rotation.NONE);
                if(ship!=null){com.verr1.taov.unstable.AIServer.MANAGER.markAsAI(VsPhysics.shipId(ship));}
            }else{
                AIVehicleUnit template=find(u.blueprint);if(template==null){u.diagnostic="missing_blueprint:"+u.blueprint;u.representation="VIRTUAL";return false;}
                AIVehicleBlackboard bb=AIVehicleBlackboard.getDefault();bb.namespace=template.namespace;bb.name=template.name;bb.type=template.vehicleType;bb.profession=template.profession;bb.strength=template.strengthReference;
                bb.generateDistance=4000;bb.team="campaign_"+u.faction+"_"+u.id;bb.targetingType=AITargetingTypes.NORMAL;bb.isInBattle=true;bb.isFriendly=false;bb.dropLoots=false;bb.maxTime=-1;
                AISpawnResult result=TaovAISpawningUtils.spawnVehicleFromUnit(template,u.pos,l,bb);
                if(result==null||result.status!=AISpawnResult.Status.SUCCESS||result.id<=0){u.diagnostic="spawn_rejected";u.representation="VIRTUAL";return false;}
                u.shipId=result.id;ship=VsPhysics.shipById(l,u.shipId);
            }
            if(ship==null){u.diagnostic="awaiting_spawn_ack";return false;}
            u.shipId=VsPhysics.shipId(ship);
            if(ship instanceof org.valkyrienskies.core.api.ships.ServerShip vs){
                var network=com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork.getOrCreate(vs);
                var info=AIVehicleBlackboard.getDefault();var template=find(u.blueprint);if(template!=null){info.namespace=template.namespace;info.name=template.name;info.type=template.vehicleType;info.profession=template.profession;info.strength=template.strengthReference;}info.team="campaign_"+u.faction+"_"+u.id;info.dropLoots=false;info.maxTime=-1;info.isInBattle=true;info.isFriendly=false;info.targetingType=AITargetingTypes.NORMAL;
                network.getAttachedData().set(TaovAISpawningUtils.AI_INFO,info);vs.setSlug("ai_campaign_"+u.id);
            }
            u.representation="LIVE";u.farSince=-1;u.diagnostic="";
            if(!VsPhysics.teleportPose(l,ship,u.pos,u.rotation)){u.diagnostic="pose_restore_failed";return false;}
            VsPhysics.wake(ship);VsPhysics.applyDeltaV(ship,u.vel.subtract(VsPhysics.pointVelocity(ship,VsPhysics.worldPos(ship))));
            com.yourname.radaraddon.deadlystrike.DsHooks.setProgram(u.shipId,com.yourname.radaraddon.deadlystrike.DsGraphProgram.airProgram(false,u.kind==CampaignKind.SHIP,false,true));
            if(!u.loadoutKnown){var loadout=com.yourname.radaraddon.deadlystrike.DsHooks.loadout(l,u.shipId);if(!loadout.slots.isEmpty()){u.ammo=loadout.slots.stream().filter(s->s.loaded&&!s.smoke()).mapToInt(s->Math.max(1,s.ammunition)).sum();u.loadoutKnown=true;}}
            // Retain strategic damage as the campaign kill threshold, even for a first-time physical hull.
            CampaignShipState.apply(l,ship,u);d.setDirty();return true;
        }catch(RuntimeException ex){com.yourname.radaraddon.RadarAddonMod.LOGGER.error("Campaign spawn failed for {}",u.id,ex);u.diagnostic="spawn:"+ex.getClass().getSimpleName();if(u.shipId==0)u.representation="VIRTUAL";return false;}
    }
    private static void virtualize(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        Object ship=VsPhysics.shipById(l,u.shipId);if(ship==null)return;
        if(com.yourname.radaraddon.blueprint.BlueprintIO.hasPlayerOnShip(l,ship)){u.diagnostic="occupied_ship";return;}
        var box=VsPhysics.worldBounds(ship);if(box!=null){
            if(!l.getEntities((net.minecraft.world.entity.Entity)null,box.inflate(8),e->e.isAlive()).isEmpty()){u.diagnostic="nearby_entity_contact";return;}
            for(Object other:com.yourname.radaraddon.destruction.WeaponDestructionService.shipCandidates(l,box.inflate(8)))if(VsPhysics.shipId(other)!=u.shipId){var bounds=VsPhysics.worldBounds(other);if(bounds!=null&&bounds.intersects(box.inflate(8))){u.diagnostic="nearby_ship_contact";return;}}
        }
        u.representation="DEMATERIALIZING";d.setDirty();
        try{AircraftBlueprint bp=snapshot(l,ship,u);if(bp==null||bp.blockCount==0){u.representation="LIVE";u.diagnostic="snapshot_failed";return;}
            u.hullBlocks=bp.blockCount;u.hull=bp.save();CampaignShipState.capture(l,ship,u);d.setDirty();
            // Save before teardown. An interrupted transfer retains the old ship binding for reconciliation.
            l.getDataStorage().save();long old=u.shipId;
            AiCombatMass.discardAi(l,old);VS2ShipOps.deleteShipById(l,old);
            if(VsPhysics.shipById(l,old)!=null){u.representation="LIVE";u.diagnostic="teardown_pending";return;}
            com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.release(l,u.id);u.shipId=0;u.representation="VIRTUAL";u.generation++;u.farSince=-1;u.diagnostic="";d.setDirty();
        }catch(RuntimeException ex){com.yourname.radaraddon.RadarAddonMod.LOGGER.error("Campaign snapshot failed for {}",u.id,ex);u.representation="LIVE";u.diagnostic="snapshot:"+ex.getClass().getSimpleName();}
    }
    private static void lease(ServerLevel l,CampaignUnit u){
        var cp=new net.minecraft.world.level.ChunkPos(BlockPos.containing(u.pos));
        com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.retain(l,u.id,com.yourname.radaraddon.munition.terrain.LeasePurpose.REPRESENTATION,Set.of(cp.toLong()));
        com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.request(l,u.id,cp,com.yourname.radaraddon.munition.terrain.LeasePurpose.REPRESENTATION,3);
    }
    private static boolean clearSpawn(ServerLevel l,CampaignUnit u){
        int x=(int)Math.ceil(u.kind.dx/2+4),y=(int)Math.ceil(u.kind.dy/2+4),z=(int)Math.ceil(u.kind.dz/2+4);
        if(!u.hull.isEmpty()){AircraftBlueprint bp=AircraftBlueprint.load(u.hull);x=Math.max(x,bp.sizeX/2+2);y=Math.max(y,bp.sizeY/2+2);z=Math.max(z,bp.sizeZ/2+2);}
        if(x>64||y>64||z>96)return false;
        var p=BlockPos.containing(u.pos);
        for(BlockPos b:BlockPos.betweenClosed(p.offset(-x,-y,-z),p.offset(x,y,z))){var chunk=l.getChunkSource().getChunkNow(b.getX()>>4,b.getZ()>>4);if(chunk==null)return false;var state=chunk.getBlockState(b);if(!state.isAir()&&!(u.kind==CampaignKind.SHIP&&!state.getFluidState().isEmpty()))return false;}
        return true;
    }
    public static AIVehicleUnit find(String key){
        for(String cat:new String[]{AIVehicleUnitList.COMMON_AIRCRAFT,AIVehicleUnitList.RAIDS,"taov_core:common_ship","taov_core:riot","taov_core:common_island"}){
            var list=AIVehicleUnitList.get(cat);if(list==null)continue;for(AIVehicleUnit u:list)if(u!=null&&key.equals(u.namespace+":"+u.name))return u;
        }return null;
    }
}
