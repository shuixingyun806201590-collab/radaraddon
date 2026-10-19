package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.vs2.*;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.verr1.taov.blocks.ai_spawner.*;
import com.verr1.taov.foundation.ai.targeting.AITargetingTypes;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.unstable.management.AISpawnResult;
import net.minecraft.server.level.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import java.util.*;

public final class CampaignBodies {
    private CampaignBodies(){}
    /** A unit whose ship cannot be found for this long returns to the virtual layer. */
    static final long MISSING_TICKS=200;
    /** No virtualization within this many ticks of the last hit. */
    static final long QUIET_TICKS=200;
    /** Campaign hulls are never snapshotted; every materialization spawns from the TAOV template. Kept for FullShipIO's guard. */
    public static boolean snapshotAllowed(){return false;}
    public static boolean member(ServerLevel l,long ship){return ship>0&&CampaignRuntime.unit(l,ship)!=null;}
    public static boolean permits(ServerLevel l,long ship,long target){
        CampaignUnit u=CampaignRuntime.unit(l,ship);if(u==null)return true;
        CampaignSavedData d=CampaignSavedData.get(l);
        if(!(u.alive()&&u.live()&&!d.paused&&u.ammo>0&&u.fuel>0&&u.task.equals("ENGAGE")&&d.clock-u.lastSeen<=80))return false;
        long focus=focus(l,ship);
        // A person not in a VS vehicle has no ship id: entity-targeted shots (target 0) are allowed against them.
        return target>0?target==focus:focus==0&&focusPlayer(l,ship)!=null;
    }
    /** The campaign unit's hostile player when that player is not aboard a VS vehicle (else null). */
    public static ServerPlayer focusPlayer(ServerLevel l,long ship){
        CampaignUnit u=CampaignRuntime.unit(l,ship);if(u==null||u.hostile==null)return null;
        ServerPlayer p=l.getServer().getPlayerList().getPlayer(u.hostile);
        return p!=null&&p.serverLevel()==l&&!CampaignIntel.exempt(CampaignSavedData.get(l),p)&&CampaignIntel.playerShip(p)==0?p:null;
    }
    /** Null means an unrelated native AI; empty means a campaign AI must withhold fire. */
    public static java.util.List<Object> nativeTargets(ServerLevel l,long id,boolean players){
        if(l==null||!member(l,id))return null;
        long target=focus(l,id);Object ship=VsPhysics.shipById(l,target);
        if(players){ServerPlayer person=focusPlayer(l,id);return person!=null&&permits(l,id,0)?java.util.List.of(person):java.util.List.of();}
        return ship!=null&&permits(l,id,target)?java.util.List.of(ship):java.util.List.of();
    }
    public static boolean holdsPilot(ServerLevel l,Object ship,long id){
        CampaignUnit u=CampaignRuntime.unit(l,id);if(u==null)return false;
        var d=CampaignSavedData.get(l);if(!d.paused&&u.alive()&&u.task.equals("ENGAGE")&&(u.kind==CampaignKind.FIGHTER||u.kind==CampaignKind.BOMBER)&&(focus(l,id)>0||focusPlayer(l,id)!=null)&&d.clock-u.lastSeen<=80)return false; // bombers attacking a ship fly TAOV's own attack run
        if(u.kind!=CampaignKind.SHIP){Vec3 to=liveGoal(d,u).subtract(u.pos).normalize();com.yourname.radaraddon.compat.taov.TaovAirFlightBridge.tickTakeover(l,ship,to.x,to.y,to.z,u.kind.speed);}
        return true;
    }
    /** Where a live aircraft flies while the campaign holds its stick (same intent as the virtual mover; no stale lastKnown orbit). */
    static Vec3 liveGoal(CampaignSavedData d,CampaignUnit u){
        if(u.task.equals("RETURN"))return u.home;
        if(u.task.equals("RAID"))return u.lastKnown.add(0,u.kind==CampaignKind.BOMBER?160:220,0);
        if(u.hostile!=null)return u.lastKnown.add(0,100,0);
        Vec3 wp=CampaignPatrol.point(d,u);if(wp!=null)return wp;
        double phase=d.clock/2400d+u.group*.9;return u.home.add(Math.cos(phase)*1400,0,Math.sin(phase)*1400);
    }
    public static long focus(ServerLevel l,long ship){CampaignUnit u=CampaignRuntime.unit(l,ship);if(u==null||u.hostile==null)return 0;ServerPlayer p=l.getServer().getPlayerList().getPlayer(u.hostile);return p!=null&&p.serverLevel()==l?CampaignIntel.playerShip(p):0;}
    public static void schedule(ServerLevel l,CampaignSavedData d){
        int live=(int)d.units.values().stream().filter(u->u.alive()&&u.kind.mobile()&&!u.representation.equals("VIRTUAL")).count();
        // Live slots go to bombers attacking a player ship (or raiding) first (user 10-19), then everything else in saved order.
        List<CampaignUnit> order=new ArrayList<>(d.units.values());order.sort(Comparator.comparingInt(CampaignBodies::slotPriority));
        for(CampaignUnit u:order){
            if(!u.alive()){if(u.shipId>0){if(u.destroyed&&VsPhysics.shipById(l,u.shipId)!=null){AiCombatMass.discardAi(l,u.shipId);VS2ShipOps.deleteShipById(l,u.shipId);}if(VsPhysics.shipById(l,u.shipId)==null){u.shipId=0;d.shipsChanged();d.setDirty();}}continue;}if(!u.kind.mobile())continue;
            if(!u.representation.equals("VIRTUAL")&&!u.live()){
                Object ship=VsPhysics.shipById(l,u.shipId);
                if(ship==null&&u.representation.equals("MATERIALIZING"))for(Object candidate:VsPhysics.allShips(l))if(candidate instanceof org.valkyrienskies.core.api.ships.ServerShip vs&&matches(vs,u)){ship=candidate;u.shipId=vs.getId();d.shipsChanged();break;}
                if(ship!=null){u.missingSince=-1;if(!u.representation.equals("MATERIALIZING")){u.representation="LIVE";d.setDirty();continue;}
                    try{bind(l,d,u,ship);}catch(RuntimeException ex){com.yourname.radaraddon.RadarAddonMod.LOGGER.error("Campaign bind failed for {}",u.id,ex);u.diagnostic="bind:"+ex.getClass().getSimpleName();}continue;}
                if(missing(l,d,u))live--;continue;
            }
            if(u.live()){
                if(VsPhysics.shipById(l,u.shipId)==null){if(missing(l,d,u))live--;continue;}
                u.missingSince=-1;lease(l,u);
                double distance=CampaignRuntime.near(l,u.pos);
                if(distance>d.config.get("virtualize")){if(u.farSince<0)u.farSince=d.clock;
                    if(d.clock-u.farSince>=d.config.ticks("virtualize_delay")&&d.clock-u.lastHit>=QUIET_TICKS&&!CampaignCombat.engagedNear(l,u.pos,256)&&virtualize(l,d,u))live--;
                }else u.farSince=-1;
                continue;
            }
            // Any virtual aircraft/ship within `materialize` of a player becomes a real TAOV vehicle (/cai spawn path), hostile or not.
            if(CampaignRuntime.near(l,u.pos)>d.config.get("materialize")||d.clock<d.nextSpawn||live>=d.config.get("live_limit"))continue;
            d.nextSpawn=d.clock+d.config.ticks("spawn_gap");if(materialize(l,d,u))live++;
        }
    }
    private static boolean matches(org.valkyrienskies.core.api.ships.ServerShip ship,CampaignUnit u){
        if(("ai_campaign_"+u.id).equals(ship.getSlug()))return true;
        var network=ship.getAttachment(com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork.class);if(network==null)return false;var info=network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
        return info!=null&&("campaign_"+u.faction+"_"+u.id).equals(info.team);
    }
    /** True when the unit was returned to the virtual layer. A vanished ship needs a confirmed ABSENT from the VS ship table. */
    private static boolean missing(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        if(u.missingSince<0||u.missingSince>d.clock){u.missingSince=d.clock;u.diagnostic=u.shipId>0?"ship_missing":"spawn_unconfirmed";return false;}
        if(d.clock-u.missingSince<MISSING_TICKS)return false;
        if(u.shipId>0&&VS2ShipOps.shipPresence(l.getServer(),u.shipId)!=ShipPresence.ABSENT){u.diagnostic="ship_presence_unconfirmed";return false;}
        com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Campaign unit {} lost ship {} while {}; returning to virtual",u.id,u.shipId,u.representation);
        revert(l,d,u);return true;
    }
    /** Back to the virtual layer at the last known pose. hp/ammo/fuel stay on the unit. */
    private static void revert(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.release(l,u.id);
        u.shipId=0;d.shipsChanged();u.representation="VIRTUAL";u.generation++;u.farSince=-1;u.missingSince=-1;u.pausedHeld=false;u.diagnostic="";d.setDirty();
    }
    /** Admin recovery: removes any bound or orphaned campaign hull and forces the unit virtual. Returns "" on success, else a reason. */
    public static String reconcile(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        if(!u.alive()||!u.kind.mobile())return "not_alive_mobile";
        if(u.representation.equals("VIRTUAL")&&u.shipId==0)return "already_virtual";
        List<Object> hulls=new ArrayList<>();Object bound=VsPhysics.shipById(l,u.shipId);if(bound!=null)hulls.add(bound);
        if(u.shipId==0)for(Object candidate:VsPhysics.allShips(l))if(candidate instanceof org.valkyrienskies.core.api.ships.ServerShip vs&&matches(vs,u))hulls.add(candidate);
        for(Object ship:hulls)if(com.yourname.radaraddon.blueprint.BlueprintIO.hasPlayerOnShip(l,ship))return "occupied_ship";
        if(bound!=null)CampaignShipState.capture(l,bound,u);
        for(Object ship:hulls){long id=VsPhysics.shipId(ship);AiCombatMass.discardAi(l,id);VS2ShipOps.deleteShipById(l,id);if(VsPhysics.shipById(l,id)!=null)return "teardown_pending";}
        com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Campaign unit {} reconciled by admin (ship {}, was {})",u.id,u.shipId,u.representation);
        revert(l,d,u);return "";
    }
    public static void holdAll(ServerLevel l,CampaignSavedData d,boolean hold){
        for(CampaignUnit u:d.units.values())if(u.live()&&u.pausedHeld!=hold){Object ship=VsPhysics.shipById(l,u.shipId);if(ship!=null){VsPhysics.setStatic(ship,hold);u.pausedHeld=hold;d.setDirty();}}
    }
    static int slotPriority(CampaignUnit u){return u.kind==CampaignKind.BOMBER&&(u.task.equals("ENGAGE")||u.task.equals("RAID"))?0:1;}
    public static void update(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        Object ship=VsPhysics.shipById(l,u.shipId);if(ship==null)return; // schedule() reconciles a vanished ship
        Vec3 p=VsPhysics.worldPos(ship);if(p==null||!Double.isFinite(p.lengthSqr())){u.diagnostic="invalid_ship_pose";return;}
        if(ship instanceof org.valkyrienskies.core.api.ships.ServerShip vs&&d.clock%20==0){var network=com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork.getOrCreate(vs);var info=network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);if(info==null||!("campaign_"+u.faction+"_"+u.id).equals(info.team))network.getAttachedData().set(TaovAISpawningUtils.AI_INFO,info(u));}
        u.pos=p;u.rotation=VsPhysics.rotation(ship);u.vel=VsPhysics.pointVelocity(ship,p);u.fuel=Math.max(0,u.fuel-.05);
        if(u.task.equals("REINFORCE")&&u.pos.distanceToSqr(u.lastKnown)<250*250)u.task="ENGAGE";
        if(u.fuel<=60||u.ammo<=0)u.task="RETURN";
        // A live unit looks for players itself (it used to wait for the node radar to hand it a hostile): same rule as the virtual mover.
        if(d.clock%20==Math.floorMod(u.contact,20)&&u.hostile==null&&!u.task.equals("RETURN"))for(ServerPlayer player:l.players()){
            if(CampaignIntel.exempt(d,player))continue;Vec3 pp=CampaignIntel.playerPos(player);int zone=CampaignRuntime.zoneOf(d,u.node);
            boolean close=u.pos.distanceToSqr(pp)<64*64&&CampaignIntel.armed(l,player),inZone=zone>=0&&zone<d.regions.size()&&d.regions.get(zone).contains(pp.x,pp.z);
            if((close||inZone)&&CampaignIntel.enemySees(l,u,player,5000)){CampaignRuntime.engage(l,d,u,player,true);break;}
        }
        if(u.hostile==null&&u.task.equals("PATROL")){Vec3 wp=CampaignPatrol.point(d,u);if(wp!=null&&CampaignPatrol.arrived(u.pos,wp)){u.leg++;d.setDirty();}}
        if(d.clock%20==0&&u.hostile!=null){ServerPlayer player=l.getServer().getPlayerList().getPlayer(u.hostile);
            if(player!=null&&player.serverLevel()==l&&CampaignIntel.enemySees(l,u,player,5000))CampaignRuntime.engage(l,d,u,player,true);
            if(!u.task.equals("RAID")&&(player==null||d.clock-u.lastSeen>d.config.ticks("lost_contact")))u.task="RETURN";
        }
        CampaignRaids.overTarget(l,d,u);
    }
    private static AIVehicleBlackboard info(CampaignUnit u){
        var info=AIVehicleBlackboard.getDefault();var template=find(u.blueprint);if(template!=null){info.namespace=template.namespace;info.name=template.name;info.type=template.vehicleType;info.profession=template.profession;info.strength=template.strengthReference;}
        info.team="campaign_"+u.faction+"_"+u.id;info.dropLoots=false;info.maxTime=-1;info.isInBattle=true;info.isFriendly=false;info.targetingType=AITargetingTypes.NORMAL;return info;
    }
    /** Spawning always goes through TAOV's own API (same path as /cai spawn); strategic damage stays on the unit. */
    private static boolean materialize(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        lease(l,u);
        // Missing chunks queue; a lease never grants invulnerability.
        if(!l.hasChunkAt(BlockPos.containing(u.pos))){u.diagnostic="spawn_chunk_not_ready";return false;}
        if(!clearSpawn(l,u)){u.diagnostic="spawn_volume_not_clear";return false;}
        AIVehicleUnit template=find(u.blueprint);if(template==null){u.diagnostic="missing_blueprint:"+u.blueprint;return false;}
        u.representation="MATERIALIZING";u.generation++;u.missingSince=-1;d.setDirty();
        try{
            AIVehicleBlackboard bb=info(u);bb.generateDistance=4000;
            AISpawnResult result=TaovAISpawningUtils.spawnVehicleFromUnit(template,u.pos,l,bb);
            if(result==null||result.status!=AISpawnResult.Status.SUCCESS||result.id<=0){u.diagnostic="spawn_rejected";u.representation="VIRTUAL";return false;}
            u.shipId=result.id;d.shipsChanged();Object ship=VsPhysics.shipById(l,u.shipId);
            if(ship==null){u.diagnostic="awaiting_spawn_ack";return false;}
            return bind(l,d,u,ship);
        }catch(RuntimeException ex){com.yourname.radaraddon.RadarAddonMod.LOGGER.error("Campaign spawn failed for {}",u.id,ex);u.diagnostic="spawn:"+ex.getClass().getSimpleName();if(u.shipId==0)u.representation="VIRTUAL";return false;}
    }
    /** Identity, pose and fire program for a spawned TAOV hull. */
    private static boolean bind(ServerLevel l,CampaignSavedData d,CampaignUnit u,Object ship){
        u.shipId=VsPhysics.shipId(ship);d.shipsChanged();
        if(ship instanceof org.valkyrienskies.core.api.ships.ServerShip vs){
            var network=com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork.getOrCreate(vs);
            network.getAttachedData().set(TaovAISpawningUtils.AI_INFO,info(u));vs.setSlug("ai_campaign_"+u.id);
        }
        u.representation="LIVE";u.farSince=-1;u.missingSince=-1;u.diagnostic="";d.setDirty();
        if(!VsPhysics.teleportPose(l,ship,u.pos,u.rotation)){u.diagnostic="pose_restore_failed";return false;}
        VsPhysics.wake(ship);VsPhysics.applyDeltaV(ship,u.vel.subtract(VsPhysics.pointVelocity(ship,VsPhysics.worldPos(ship))));
        com.yourname.radaraddon.deadlystrike.DsHooks.setProgram(u.shipId,com.yourname.radaraddon.deadlystrike.DsGraphProgram.airProgram(false,u.kind==CampaignKind.SHIP,false,true));
        if(!u.loadoutKnown){var loadout=com.yourname.radaraddon.deadlystrike.DsHooks.loadout(l,u.shipId);if(!loadout.slots.isEmpty()){u.ammo=loadout.slots.stream().filter(s->s.loaded&&!s.smoke()).mapToInt(s->Math.max(1,s.ammunition)).sum();u.loadoutKnown=true;}}
        // Retain strategic damage as the campaign kill threshold, even for a fresh template hull.
        CampaignShipState.apply(l,ship,u);d.setDirty();return true;
    }
    private static boolean virtualize(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        Object ship=VsPhysics.shipById(l,u.shipId);if(ship==null)return false;
        if(com.yourname.radaraddon.blueprint.BlueprintIO.hasPlayerOnShip(l,ship)){u.diagnostic="occupied_ship";return false;}
        var box=VsPhysics.worldBounds(ship);if(box!=null){
            if(!l.getEntities((net.minecraft.world.entity.Entity)null,box.inflate(8),e->e.isAlive()).isEmpty()){u.diagnostic="nearby_entity_contact";return false;}
            for(Object other:com.yourname.radaraddon.destruction.WeaponDestructionService.shipCandidates(l,box.inflate(8)))if(VsPhysics.shipId(other)!=u.shipId){var bounds=VsPhysics.worldBounds(other);if(bounds!=null&&bounds.intersects(box.inflate(8))){u.diagnostic="nearby_ship_contact";return false;}}
        }
        // No hull snapshot and no forced save: the marker plus schedule() reconciliation cover an interrupted teardown.
        u.representation="DEMATERIALIZING";d.setDirty();
        try{CampaignShipState.capture(l,ship,u);long old=u.shipId;
            AiCombatMass.discardAi(l,old);VS2ShipOps.deleteShipById(l,old);
            if(VsPhysics.shipById(l,old)!=null){u.representation="LIVE";u.diagnostic="teardown_pending";return false;}
            revert(l,d,u);return true;
        }catch(RuntimeException ex){com.yourname.radaraddon.RadarAddonMod.LOGGER.error("Campaign teardown failed for {}",u.id,ex);u.representation="LIVE";u.diagnostic="teardown:"+ex.getClass().getSimpleName();return false;}
    }
    private static void lease(ServerLevel l,CampaignUnit u){
        var cp=new net.minecraft.world.level.ChunkPos(BlockPos.containing(u.pos));
        com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.retain(l,u.id,com.yourname.radaraddon.munition.terrain.LeasePurpose.REPRESENTATION,Set.of(cp.toLong()));
        com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.request(l,u.id,cp,com.yourname.radaraddon.munition.terrain.LeasePurpose.REPRESENTATION,3);
    }
    private static boolean clearSpawn(ServerLevel l,CampaignUnit u){
        int x=(int)Math.ceil(u.kind.dx/2+4),y=(int)Math.ceil(u.kind.dy/2+4),z=(int)Math.ceil(u.kind.dz/2+4);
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
