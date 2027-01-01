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
    static final long MISSING_TICKS=200,PRESENCE_GIVE_UP=6000;
    /** No virtualization within this many ticks of the last hit. */
    static final long QUIET_TICKS=200;
    /** How far a campaign-held helicopter keeps from a player it may not attack (m). */
    static final double HELI_STANDOFF=350;
    /** A gun run keeps going this long (ticks) after the gunship last saw its person. */
    static final long STRAFE_TRACK=120;
    /** A live hull this long out past twice dropRange is virtualized whatever pins it (ticks). */
    static final long FAR_FORCE=2*60*20;
    /** PERF2-S: spawn pacing, and the TAOV time of the spawn materialize() just made (0 = TAOV was not called). */
    private static long spawnNs;
    static boolean formationMate(CampaignSavedData d,CampaignUnit u){return u.task.equals("RAID")&&CampaignFront.formationSite(d,u)!=null;}
    static boolean mustBeReal(CampaignSavedData d,CampaignUnit u){return u.task.equals("SUPPLY")||u.task.equals("RAID")&&CampaignFront.formationSite(d,u)!=null||CampaignFront.nukeBomber(d,u)&&u.alive();} // CZ-1: the nuke bomber must be there to be shot down
    /** 最多等出生区块加载这么久（tick）。 */
    static final long SPAWN_HOLD=300;
    /** Campaign hulls are never snapshotted; every materialization spawns from the TAOV template. Kept for FullShipIO's guard. */
    public static boolean snapshotAllowed(){return false;}
    /** Hulls the campaign itself is removing right now (TAOV pool discard allowed for them). */
    static final Set<Long> TEARDOWN=java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Hulls TAOV has taken back into its pool: never re-bound by matches() (the pool keeps them underground with our team tag). */
    static final Set<Long> POOLED=java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Hulls inside TAOV's AIPool.discard right now: a kill settled from there must not discard/delete the same hull again (next schedule tick does). */
    static final Set<Long> DISCARDING=java.util.concurrent.ConcurrentHashMap.newKeySet();
    static boolean discarding(long id){return DISCARDING.contains(id);}
    /** Damage hooks must ignore both a pool callback and the campaign's administrative hull teardown. */
    public static boolean isRetiring(long id){return TEARDOWN.contains(id)||DISCARDING.contains(id);}
    /**
     * Called from TAOV's AIPool.discard (mixin). Never blocks (blocking left pooled hulls "live" underground holding every live slot):
     * the hull goes back to TAOV and the unit returns to the virtual layer at a sane altitude, with a spawn backoff so a repeated pooling
     * cannot loop. A unit hit recently is left to the destruction path. The usual cause (out of range right after a 1800-block spawn)
     * is prevented earlier by AiFarKeep.keepFromManager.
     */
    static final java.util.Map<java.util.UUID,Integer> REPOOL=new java.util.concurrent.ConcurrentHashMap<>();
    static final int REPOOL_FAST=2;static final long REPOOL_DELAY=20;
    /** A formation bomber / transport pooled in flight that may be rebuilt inside the no-spawn ring (see blocksPoolDiscard). */
    static boolean repooled(CampaignSavedData d,CampaignUnit u){Integer n=REPOOL.get(u.id);return n!=null&&n<=REPOOL_FAST&&mustBeReal(d,u);}
    /** Last TAOV destruction type per campaign hull (MixinAIManagerDestroyNote), for the pool log line. */
    static final java.util.Map<Long,String> TAOV_DESTROY=new java.util.concurrent.ConcurrentHashMap<>();
    public static void noteTaovDestroy(long id,String type){
        var server=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();if(server==null||id<=0)return;ServerLevel l=server.overworld();
        if(l==null)return;if(TAOV_DESTROY.size()>256)TAOV_DESTROY.clear();TAOV_DESTROY.put(id,String.valueOf(type)); // any hull: the pool line below names it
    }
    /** The TAOV frames that led to AIPool.discard (which check pooled the hull). */
    static String taovCaller(){
        StringBuilder b=new StringBuilder();
        for(StackTraceElement f:new Throwable().getStackTrace()){String c=f.getClassName();
            if(!c.startsWith("com.verr1.")||c.endsWith(".AIPool")&&f.getMethodName().equals("discard"))continue;
            if(b.length()>0)b.append(" < ");b.append(c.substring(c.lastIndexOf('.')+1)).append('.').append(f.getMethodName()).append(':').append(f.getLineNumber());
            if(b.length()>200)break;}
        return b.length()==0?"?":b.toString();
    }
    public static boolean blocksPoolDiscard(long id){
        var server=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();if(server==null)return false;ServerLevel l=server.overworld();
        // Any other AI hull TAOV takes back (user 10-25: noxes from /cai spawn "几秒就消失", no ship-remove line): say which and why. Log only.
        if(l!=null&&!member(l,id)){Object hull=VsPhysics.shipById(l,id);String why=TAOV_DESTROY.remove(id);
            com.yourname.radaraddon.RadarAddonMod.LOGGER.info("TAOV takes ship {} ({}) back into its pool: {} (via {})",id,
                    hull==null?"?":com.yourname.radaraddon.ai.AiInfoName.of(hull),why==null?"no TAOV destruction message":why,taovCaller());
            return false;}
        if(l==null||!CampaignRuntime.enabled(l)||TEARDOWN.contains(id))return false;
        // A weapon kill (fleet warhead air kill, nuke) discards the hull straight after noting its damage; the notes only reach the campaign
        // on the ledger flush. Settle them first so the kill counts instead of the unit going back to virtual at full health (log 10-22).
        if(CampaignRuntime.unit(l,id)!=null){DISCARDING.add(id);try{com.yourname.radaraddon.combat.ShipDamageEvents.flush(l);}finally{DISCARDING.remove(id);}}
        CampaignUnit u=CampaignRuntime.unit(l,id);var d=CampaignSavedData.get(l);
        if(u==null||u.shipId!=id||!u.kind.mobile())return false;
        if(CampaignConvoys.owns(u)){if(u.alive()&&d.clock-u.lastHit>QUIET_TICKS)return true;CampaignConvoys.damage(l,u,u.hp,null);return false;}
        if(!u.alive()||d.clock-u.lastHit<=QUIET_TICKS){release(l,id);return false;} // shot down: the hull goes back to TAOV clean
        // SP-1 (user 10-26 "你不删我的怪我也不删你的怪"): TAOV's own battle-end sweep, /cai resets and its surrender / return items take back
        // every isInBattle AI in reach, ours included. A live, healthy campaign hull is kept. The deferred pool reset at server start
        // still goes through: blocking it in 10-19 (b0ee944a) left already-pooled hulls holding live slots (441ff95a).
        String caller=taovCaller();
        if(u.live()&&TAOV_SWEEPS.stream().anyMatch(caller::contains)){
            com.yourname.radaraddon.RadarAddonMod.LOGGER.info("Campaign unit {} ({}): TAOV wanted hull {} back ({}); kept",u.id,u.blueprint,id,caller);
            return true;}
        POOLED.add(id);
        release(l,id);
        queuePurge(d,u,id);
        if(u.kind!=CampaignKind.SHIP)u.pos=new Vec3(u.pos.x,Math.max(u.pos.y,l.getSeaLevel()+180),u.pos.z); // a pooled hull sits underground
        else u.pos=new Vec3(u.pos.x,l.getSeaLevel(),u.pos.z);
        String why=TAOV_DESTROY.remove(id);
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info("Campaign unit {} ({} {}): TAOV pooled hull {} ({}; via {}; farKeep {}; {} blocks{}); unit back to virtual",
                u.id,u.blueprint,u.task,id,why==null?"no TAOV destruction message":why,caller,com.yourname.radaraddon.ai.AiFarKeep.lastKeep(id),u.hullBlocks,
                PURGE.containsKey(id)?", hull purged from the pool shortly":"");
        revert(l,d,u);u.diagnostic="taov_pooled";u.spawnFails++;u.spawnRetryAt=d.clock+Math.min(2400,100L<<Math.min(5,u.spawnFails));
        // A formation bomber or the stronghold transport pooled in flight vanished in front of the player and, inside SPAWN_MIN_AIR, could not
        // come back: the formation flew on with an invisible member (user 10-24 "轰炸机编队有时候会被TAOV刷掉"). It is rebuilt where it was
        // at once, inside the ring too, at most REPOOL_FAST times per unit so a hull TAOV keeps pooling cannot loop.
        if(mustBeReal(d,u)){if(REPOOL.size()>256)REPOOL.clear();int n=REPOOL.merge(u.id,1,Integer::sum);
            if(n<=REPOOL_FAST){u.spawnRetryAt=d.clock+REPOOL_DELAY;com.yourname.radaraddon.RadarAddonMod.LOGGER.info("Campaign unit {}: formation/transport rebuilt in {} ticks ({}/{})",u.id,REPOOL_DELAY,n,REPOOL_FAST);}}
        return false;
    }
    /** PERF-PHYS: pooled big campaign hulls (ship id -> clock queued), see CampaignPoolPurge. */
    static final java.util.Map<Long,Long> PURGE=new java.util.concurrent.ConcurrentHashMap<>();
    static void queuePurge(CampaignSavedData d,CampaignUnit u,long id){
        if(id<=0||!CampaignPoolPurge.worth(u.hullBlocks))return;if(PURGE.size()>64)PURGE.clear();PURGE.put(id,d.clock);
    }
    /** A big hull TAOV parked after taking it from a campaign unit is taken out of the pool and deleted (CampaignPoolPurge.judge). */
    static void purgePooled(ServerLevel l,CampaignSavedData d){
        if(PURGE.isEmpty())return;
        Set<Long> parked=com.yourname.radaraddon.arena.TaovAiBridge.availableNow();Set<Long> held=new HashSet<>();
        for(CampaignUnit x:d.units.values())if(x.shipId>0)held.add(x.shipId);
        for(var it=PURGE.entrySet().iterator();it.hasNext();){var e=it.next();long id=e.getKey();Object ship=VsPhysics.shipById(l,id);
            boolean aboard=ship!=null&&com.yourname.radaraddon.blueprint.BlueprintIO.hasPlayerOnShip(l,ship);
            int v=CampaignPoolPurge.judge(d.clock,e.getValue(),ship!=null,parked.contains(id),held.contains(id),aboard);
            if(v==CampaignPoolPurge.WAIT)continue;it.remove();if(v!=CampaignPoolPurge.PURGE)continue;
            TEARDOWN.add(id);boolean gone;try{gone=com.yourname.radaraddon.arena.TaovAiBridge.purge(l,id);}finally{TEARDOWN.remove(id);}
            POOLED.remove(id);
            com.yourname.radaraddon.RadarAddonMod.LOGGER.info("Campaign: pooled hull {} ({}) taken out of TAOV's pool and deleted: {}",id,
                    ship==null?"?":com.yourname.radaraddon.ai.AiInfoName.of(ship),gone?"done":"still there");}
    }
    /** TAOV callers (simple class.method, as taovCaller writes them) that sweep AI hulls and must leave live campaign hulls alone. */
    static final List<String> TAOV_SWEEPS=List.of("TaovBattleUtils.","AIServerCommands.","AIPool.resetEnemy","AIPool.resetAlive","InstrumentOfSurrenderItem.","ShipReturnTipItem.");
    /**
     * A hull TAOV took back is no longer ours (SP-1): drop what we hung on it (DeadlyStrike program, far-keep tickets) and give back TAOV's
     * own slug, so a wild AI TAOV later spawns on it is not flown, sent home and deleted as a campaign unit (log 10-25, ships 313/314).
     */
    static void release(ServerLevel l,long id){
        if(id<=0)return;
        com.yourname.radaraddon.ai.BvrAirGhost.detachCampaign(l,id);
        com.yourname.radaraddon.deadlystrike.DsAirPilotClaim.retire(id);
        com.yourname.radaraddon.deadlystrike.DsHooks.clear(id);com.yourname.radaraddon.ai.AiFarKeep.release(l,id);
        if(VsPhysics.shipById(l,id) instanceof org.valkyrienskies.core.api.ships.ServerShip vs&&vs.getSlug()!=null&&vs.getSlug().startsWith("ai_campaign_"))vs.setSlug("ai_"+id);
    }
    /**
     * SP-1: TAOV's natural spawner caps (ShipGenerator: 12 free AI in the world, a few within 1600 blocks Manhattan of a player) do not count
     * campaign hulls, so the campaign never stops TAOV spawning its own. Both are called by reflection from MixinTaovAiSpawnBoost.
     */
    public static List<Long> taovFreeAiWithoutCampaign(List<Long> free){
        var server=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();ServerLevel l=server==null?null:server.overworld();
        if(l==null||free==null||free.isEmpty()||!CampaignRuntime.enabled(l))return free;
        Set<Long> ours=new HashSet<>();for(CampaignUnit u:CampaignSavedData.get(l).units.values())if(u.shipId>0)ours.add(u.shipId);
        if(ours.isEmpty())return free;List<Long> out=new ArrayList<>(free.size());for(Long id:free)if(id!=null&&!ours.contains(id))out.add(id);return out;
    }
    public static int campaignHullsAround(ServerLevel level,double x,double z){
        if(level==null||level!=level.getServer().overworld()||!CampaignRuntime.enabled(level))return 0;
        int n=0;for(CampaignUnit u:CampaignSavedData.get(level).units.values()){if(u.shipId<=0||!u.alive())continue;
            Object ship=VsPhysics.shipById(level,u.shipId);Vec3 p=ship==null?null:VsPhysics.worldPos(ship);
            if(p!=null&&Math.abs(p.x-x)+Math.abs(p.z-z)<1600.0)n++;}
        return n;
    }
    /** Keep a persistent campaign hull under the airport scheduler. A pilot
     * can see zero slots for the first few seconds while VS is still binding. */
    public static void pilotReturn(ServerLevel l, long ship) {
        CampaignUnit u=CampaignRuntime.unit(l,ship);
        if(u==null || u.shipId!=ship || !u.alive() || u.air==null || !u.air.fighter()
                || !u.task.equals("ENGAGE") || AirRoute.runwayMotion(u))return;
        var d=CampaignSavedData.get(l);
        if(d.paused)return;
        long now=d.clock;
        if(u.pilotReturnFirst<0 || now<u.pilotReturnLast || now-u.pilotReturnLast>20)
            u.pilotReturnFirst=now;
        u.pilotReturnLast=now;
        // No categorical 'dry' verdict from the first report. Require repeated
        // requests; give an unconfirmed loadout the longer assembly window.
        if(now-u.pilotReturnFirst >= (u.loadoutKnown?100:300))AirRoute.recall(l,d,u);
    }

    public static boolean member(ServerLevel l,long ship){return ship>0&&CampaignRuntime.unit(l,ship)!=null;}
    // TAOV team strings also identify the individual hull for save recovery. Never
    // merge those strings. Use the live campaign bindings for faction comparisons.
    public static boolean airAllies(ServerLevel l,long a,long b){
        if(l.dimension()!=net.minecraft.world.level.Level.OVERWORLD||!l.getServer().isSameThread())return false;
        var d=CampaignSavedData.get(l);
        return AirRoute.allied(d.byShip(a),d.byShip(b));
    }
    /** -1 leaves ordinary pilots alone. Airport fighters only get their campaign contact. */
    public static long airportFocus(ServerLevel l,long id){
        var u=CampaignRuntime.unit(l,id);
        if(CampaignCitySiege.interceptor(u)){
            long idAir=focus(l,id);
            return permits(l,id,idAir)?idAir:0;
        }
        if(u==null||u.air==null||!u.air.fighter())return -1;
        long target=focus(l,id);
        return target>0&&permits(l,id,target)?target:0;
    }
    public static boolean permits(ServerLevel l,long ship,long target){
        if((CampaignFarShells.realFlags(l,ship)&1)!=0)return false;
        CampaignUnit u=CampaignRuntime.unit(l,ship);if(u==null)return true;
        CampaignSavedData d=CampaignSavedData.get(l);
        if(!(u.alive()&&u.live()&&!d.paused&&u.fuel>0))return false;
        if(CampaignCitySiege.interceptor(u))return target>0 && target==CampaignCitySiege.interceptTarget(l,u)
            && u.armed() && d.clock-u.trackSeen<=80;
        if(u.kind==CampaignKind.FIGHTER&&!d.air.fighterPermitted(l,d,u,u.hostile==null?null:l.getServer().getPlayerList().getPlayer(u.hostile)))return false;
        if(FrontHelicopters.controls(l,u))return FrontHelicopters.permits(u,target);
        long focus=focus(l,ship);
        if(u.air!=null&&focus>0&&(ship==focus||AirRoute.allied(u,d.byShip(focus))))return false;
        // A helicopter may hunt a person on foot / in a plain boat (user 10-20): it fires on them while it holds a fresh track,
        // with its own gun rounds (untagged); it never fires at a ship while doing so.
        if(personFocus(l,u)!=null)return target<=0&&u.task.equals("ENGAGE")&&d.clock-u.trackSeen<=80;
        // VS vehicles only, never a person on foot (user 10-19; helicopters excepted above, 10-20). Rounds without a target tag (IR AAM capture, native rockets) ride the current vehicle engagement.
        if(focus<=0||target>0&&target!=focus)return false;
        // Ordinary surface runs keep TAOV's gun/rack path. The low-air pilot owns aerial releases.
        if(u.kind==CampaignKind.HELI){
            ServerPlayer foe=u.hostile==null?null:l.getServer().getPlayerList().getPlayer(u.hostile);
            if(!FrontHelicopters.canEngage(l,d,foe)||!FrontHelicopters.hostile(l,d,u,foe))return false;
        }
        if(u.task.equals("ENGAGE")&&u.armed()&&d.clock-u.trackSeen<=80)return true;
        // Bomber defensive guns (user 10-19): the il-28's twin autocannon fires at its hostile's vehicle inside BOMBER_GUN_RANGE whatever the
        // bomber is doing (bombing run, raid, heading home after spotting an aircraft); the campaign keeps flying it, TAOV only aims the gun.
        if(u.kind==CampaignKind.BOMBER){Object foe=VsPhysics.shipById(l,focus);return foe!=null&&VsPhysics.worldPos(foe).distanceToSqr(u.pos)<=BOMBER_GUN_RANGE*BOMBER_GUN_RANGE;}
        return false;
    }
    static final double BOMBER_GUN_RANGE=600;
    /** Null means an unrelated native AI; empty means a campaign AI must withhold fire. */
    public static java.util.List<Object> nativeTargets(ServerLevel l,long id,boolean players){
        if(l==null||!member(l,id))return null;
        if((CampaignFarShells.realFlags(l,id)&1)!=0)return java.util.List.of();
        long target=focus(l,id);Object ship=VsPhysics.shipById(l,target);
        // Players list: only the focus player while they are aboard the focus vehicle (TAOV AIs that pick targets by player); never a person on foot.
        // A helicopter on a person: that player is its only target (TAOV's own gun aims at players); no ships.
        if(players){CampaignUnit hunter=CampaignRuntime.unit(l,id);ServerPlayer prey=hunter==null?null:personFocus(l,hunter);if(prey!=null)return CampaignIntel.inWorld(prey.position())&&permits(l,id,0)?java.util.List.of(prey):java.util.List.of();}
        else{CampaignUnit hunter=CampaignRuntime.unit(l,id);if(hunter!=null&&personFocus(l,hunter)!=null)return java.util.List.of();}
        // LOG-1 (server logs 10-30): a player seated on a VS vehicle stands in the shipyard (the seat lives there). TAOV paired that raw position
        // with its own world position and VS refused the box ("Collision box is too big", ~1650 times in five logs). That player is a target
        // through its hull (the ships list below); hand TAOV only players whose own position is in the world.
        if(players){if(target<=0||!permits(l,id,target))return java.util.List.of();CampaignUnit u=CampaignRuntime.unit(l,id);ServerPlayer p=u==null||u.hostile==null?null:l.getServer().getPlayerList().getPlayer(u.hostile);return p==null||!CampaignIntel.inWorld(p.position())?java.util.List.of():java.util.List.of(p);}
        return ship!=null&&permits(l,id,target)?java.util.List.of(ship):java.util.List.of();
    }
    /** /campaign debug: would holdsPilot keep the stick right now (no side effects). */
    public static boolean holdsPilotNow(ServerLevel l,CampaignUnit u){var d=CampaignSavedData.get(l);
        if(FrontHelicopters.controls(l,u))return true;
        return !(!d.paused&&u.alive()&&u.task.equals("ENGAGE")&&attacker(u.kind)&&attacking(l,u)&&d.clock-u.trackSeen<=80);}
    /** Aircraft TAOV flies on its own attack run while engaging (the campaign steers everything else). */
    static boolean attacker(CampaignKind k){return k==CampaignKind.FIGHTER||k==CampaignKind.BOMBER||k==CampaignKind.HELI;}
    /** An exposed player tracked directly, including on a neutral deck. */
    static ServerPlayer personFocus(ServerLevel l,CampaignUnit u){
        if(u==null||(u.kind!=CampaignKind.HELI&&u.kind!=CampaignKind.BOMBER)||u.hostile==null)return null;ServerPlayer p=l.getServer().getPlayerList().getPlayer(u.hostile);
        if(p==null||p.serverLevel()!=l)return null;
        var d=CampaignSavedData.get(l);
        return CampaignRuntime.personTarget(l,d,u,p)&&FrontHelicopters.hostile(l,d,u,p)?p:null;
    }
    /**
     * TAOV flies the attack run itself on a ship focus. A helicopter on a person on foot is not handed over: TAOV's AI hung about 2-3 km
     * out and never fired on one (10-24); the campaign flies the gun run itself (CampaignHeliSteer.strafe).
     */
    /** Why a helicopter with a hostile is not on a gun run (diagnostics). */
    static String noRun(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        ServerPlayer p=u.hostile==null?null:l.getServer().getPlayerList().getPlayer(u.hostile);
        if(p==null||p.serverLevel()!=l)return "hostile not in this world";
        if(CampaignIntel.exempt(d,p))return "hostile exempt (creative/spectator, engage_creative off)";
        if(CampaignIntel.airTargetShip(l,p)!=0)return "hostile aboard a VS vehicle (helicopters attack it as a ship)";
        if(CampaignIntel.airborne(l,p))return "hostile in the air";
        if(!u.task.equals("ENGAGE"))return "task "+u.task;
        return "track "+(d.clock-u.trackSeen)+" ticks old (over "+STRAFE_TRACK+")";
    }
    static boolean attacking(ServerLevel l,CampaignUnit u){return focus(l,u.shipId)>0||u.kind==CampaignKind.BOMBER&&personFocus(l,u)!=null;}
    public static boolean holdsPilot(ServerLevel l,Object ship,long id){
        CampaignUnit u=CampaignRuntime.unit(l,id);if(u==null)return false;
        if(CampaignWreck.falling(u))return true; // shot down: CampaignWreck flies the spiral; steering it here too fought it every tick
        if(CampaignAiPilots.flies(id))return true; // CZ-1: the new AI flies it (CampaignAiPilots): the old brains stand down and the campaign does not steer
        var d=CampaignSavedData.get(l);
        if(u.kind==CampaignKind.HELI&&FrontHelicopters.fly(l,d,u,ship))return true;
        if(!d.paused&&u.alive()&&u.task.equals("ENGAGE")&&attacker(u.kind)&&attacking(l,u)&&d.clock-u.trackSeen<=80)return false; // bombers attacking a ship fly TAOV's own attack run
        // Helicopters fly as helicopters (CampaignHeliSteer: nose round first, then forward). The transport comes in at cruise height, slows over
        // the stronghold, holds over its centre and settles to the drop height while the pallet goes down (user 10-24).
        if(u.kind==CampaignKind.HELI){
            if(u.task.equals("SUPPLY")&&CampaignFront.flat(u.pos,u.lastKnown)<CampaignFront.STATION_IN)CampaignHeliSteer.fly(l,ship,u,new Vec3(u.lastKnown.x,CampaignFront.dropHeight(l,u.lastKnown),u.lastKnown.z),true);
            else if(personFocus(l,u)!=null&&u.task.equals("ENGAGE")&&d.clock-u.trackSeen<=STRAFE_TRACK){ServerPlayer prey=personFocus(l,u);
                CampaignHeliSteer.strafe(l,ship,u,CampaignIntel.playerPos(prey),prey.getDeltaMovement());}
            else if(u.hostile!=null&&!u.task.equals("SUPPLY")&&!u.task.equals("RETURN")){
                CampaignHeliSteer.why(l,null,u,com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipId(ship),"holding off: "+noRun(l,d,u),-1);
                // No current release solution: keep separation on the last measured bearing.
                Vec3 g=liveGoal(d,u),off=new Vec3(u.pos.x-g.x,0,u.pos.z-g.z);double r=off.length();
                CampaignHeliSteer.fly(l,ship,u,r<1?g:new Vec3(g.x+off.x/r*HELI_STANDOFF,g.y,g.z+off.z/r*HELI_STANDOFF),false);
            }
            else CampaignHeliSteer.fly(l,ship,u,liveGoal(d,u),false);
            return true;
        }
        if(u.kind!=CampaignKind.SHIP){double[] st=CampaignSteer.steer(d,u,liveGoal(d,u)); // level orbits / bombing passes / formation slots instead of diving at a point (10-23)
            CampaignFlightClearance.steer(l,d,u,st);
            return com.yourname.radaraddon.compat.taov.TaovAirFlightBridge.tickTakeover(l,ship,com.yourname.radaraddon.compat.taov.TaovPilotOwner.CAMPAIGN,st[0],st[1],st[2],st[3]);}
        return true;
    }
    /** Where a live aircraft flies while the campaign holds its stick (same intent as the virtual mover; no stale lastKnown orbit). */
    static Vec3 liveGoal(CampaignSavedData d,CampaignUnit u){
        if(u.supportTown>=0)return PatrolAir.goal(u);
        if(u.air!=null)return AirRoute.goal(u);
        if(u.task.equals("RETURN"))return u.home;
        if(FrontHelicopters.managed(u))return u.lastKnown;
        if(u.task.equals("RAID"))return u.lastKnown.add(0,u.kind==CampaignKind.BOMBER?160:220,0);
        if(u.task.equals("RETAKE")||u.task.equals("SUPPLY"))return u.lastKnown.add(0,40,0);
        if(u.task.equals("EGRESS"))return new Vec3(u.lastKnown.x,u.pos.y,u.lastKnown.z);
        if(u.hostile!=null || CampaignCitySiege.directedFlight(u))return u.lastKnown.add(0,u.kind==CampaignKind.HELI?40:100,0);
        if(u.regionGoal!=null && RegionAir.available(u))return u.regionGoal;
        Vec3 wp=CampaignPatrol.point(d,u);if(wp!=null)return wp;
        double phase=d.clock/2400d+u.group*.9;return u.home.add(Math.cos(phase)*1400,0,Math.sin(phase)*1400);
    }
    public static long focus(ServerLevel l,long ship){
        CampaignUnit u=CampaignRuntime.unit(l,ship);if(CampaignCitySiege.interceptor(u))return CampaignCitySiege.interceptTarget(l,u);
        if(u==null||u.hostile==null)return 0;
        ServerPlayer p=l.getServer().getPlayerList().getPlayer(u.hostile);
        if(p==null||p.serverLevel()!=l)return 0;
        return CampaignRuntime.targetShip(l,u,p);
    }
    public static void schedule(ServerLevel l,CampaignSavedData d){
        schedule(l,d,null,false);
    }
    /** A pending slot may be reconsidered between passes. Only that unit, after
     * fresh range, runway, cap, template and physical checks. No second sweep. */
    static void schedule(ServerLevel l,CampaignSavedData d,CampaignUnit retry,boolean mate){
        CampaignSpawnPace paceGate = d.spawnPace;
        if(retry==null){
            exiles(l,d);
            reclaimHulls(l,d);
            purgePooled(l,d);
        } // PERF-PHYS: big campaign hulls TAOV parked in its pool
        // Physics budget (live_limit): shells are static and do not count (CampaignShell, shell_limit of their own).
        int live=CampaignShell.physics(d);
        // Live slots go to bombers attacking a player ship (or raiding) first (user 10-19), then everything else in saved order.
        List<CampaignUnit> order=retry==null?new ArrayList<>(d.units.values()):List.of(retry);
        if(retry==null)order.sort(Comparator.comparingInt(CampaignBodies::slotPriority));
        List<CampaignUnit> candidates=new ArrayList<>();
        for(CampaignUnit u:order){
            if(!u.alive()){if(CampaignWreck.falling(u))continue; // shot down, still falling (CampaignWreck deletes it on impact)
                if(u.shipId>0){if(u.destroyed&&VsPhysics.shipById(l,u.shipId)!=null){AiCombatMass.discardAi(l,u.shipId);VS2ShipOps.deleteShipById(l,u.shipId);}if(VsPhysics.shipById(l,u.shipId)==null){u.shipId=0;d.shipsChanged();d.setDirty();}}continue;}if(!u.kind.mobile())continue;
            if(!u.representation.equals("VIRTUAL")&&!u.live()){
                Object ship=VsPhysics.shipById(l,u.shipId);
                if(ship==null&&u.representation.equals("MATERIALIZING"))for(Object candidate:VsPhysics.allShips(l))if(candidate instanceof org.valkyrienskies.core.api.ships.ServerShip vs&&matches(vs,u)&&!VsPhysics.knownElsewhere(l,candidate)){ship=candidate;u.shipId=vs.getId();d.shipsChanged();break;}
                if(ship!=null){u.missingSince=-1;if(!u.representation.equals("MATERIALIZING")){u.representation="LIVE";d.setDirty();continue;}
                    try{bind(l,d,u,ship);}catch(RuntimeException ex){com.yourname.radaraddon.RadarAddonMod.LOGGER.error("Campaign bind failed for {}",u.id,ex);u.diagnostic="bind:"+ex.getClass().getSimpleName();}continue;}
                if(missing(l,d,u))live--;continue;
            }
            if(u.live()){
                if(VsPhysics.shipById(l,u.shipId)==null){if(missing(l,d,u))live--;continue;}
                if(u.kind==CampaignKind.SHIP&&!CampaignFarShells.resume(l,u,0))continue;
                u.missingSince=-1;if(u.kind!=CampaignKind.SHIP&&!u.shell&&!CampaignFlightRuntime.guarded(l,u))lease(l,u); // a shell holds no world-chunk lease
                double distance=CampaignRuntime.near(l,u.pos);
                // Flying home out past `materialize`: no player will meet it, so it gives its physics slot back now (10-23: six live aircraft going
                // home to a node 3300 blocks out sat inside dropRange 4100 for good, "实体上限 6/6", and nothing new became real near the player).
                if(u.task.equals("RETURN")&&!u.shell&&distance>d.config.get("materialize")&&d.clock-u.lastHit>=QUIET_TICKS&&!CampaignCombat.engagedNear(l,u.pos,256)){if(virtualize(l,d,u))live--;continue;}
                if(u.kind==CampaignKind.SHIP){
                    if(distance>=280&&virtualize(l,d,u))live--;
                    continue;
                }
                if(distance>CampaignShell.dropRange(d,u.kind)){if(u.farSince<0)u.farSince=d.clock;boolean wasShell=u.shell;
                    // Why it is still real goes in its diagnostic (/campaign debug shows it in brackets): 10-24 five hulls 16 km out held every slot, none marked.
                    // Out past twice dropRange for FAR_FORCE: nobody can see it, so a stale hit or a round index entry no longer pins it (10-24: five hulls 16-19 km out).
                    boolean forced=distance>2*CampaignShell.dropRange(d,u.kind)&&d.clock-u.farSince>=FAR_FORCE;
                    if(d.clock-u.farSince<d.config.ticks("virtualize_delay"))u.diagnostic="far_wait";else if(!forced&&d.clock-u.lastHit<QUIET_TICKS)u.diagnostic="far_recently_hit";else if(!forced&&CampaignCombat.engagedNear(l,u.pos,256))u.diagnostic="far_round_nearby";
                    else if(virtualize(l,d,u)&&!wasShell)live--;
                }else{u.farSince=-1;
                    // A physics aircraft that has left the fight back out past shell_near (+400 hysteresis) becomes a shell again.
                    if(!u.shell&&CampaignShell.wants(l,d,u)&&distance>d.config.get("shell_near")+400&&d.clock-u.lastHit>=QUIET_TICKS&&!CampaignCombat.engagedNear(l,u.pos,256)){
                        Object hull=VsPhysics.shipById(l,u.shipId);if(hull!=null&&!com.yourname.radaraddon.blueprint.BlueprintIO.hasPlayerOnShip(l,hull)){CampaignShell.enter(l,d,u,hull);live--;}}
                }
                continue;
            }
            // Any virtual aircraft/ship within `materialize` of a player becomes a real TAOV vehicle (/cai spawn path), hostile or not.
            // Fighters and bombers only become real once committed (engaging/reinforcing/raiding): a patrol passing a player stays virtual (caps, user 10-19).
            // Aircraft never pop up inside SPAWN_MIN_AIR of a player (in-face spawns); the virtual mover holds them out on the standoff ring meanwhile.
            double gap=CampaignRuntime.near(l,u.pos);
            if((!AirRoute.taxi(u)||d.clock>=u.air.departure&&AirRoute.runwayFree(d,u))&&d.clock>=u.spawnRetryAt&&gap<=(u.kind==CampaignKind.SHIP?220:CampaignShell.spawnRange(d,u.kind))&&(u.kind==CampaignKind.SHIP||gap>=CampaignRuntime.SPAWN_MIN_AIR||AirRoute.nearRunway(d,u,gap)||repooled(d,u))&&(!CampaignRuntime.capped(u.kind)||CampaignRuntime.committed(u)||u.task.equals("SUPPLY")))candidates.add(u); // the stronghold transport is not "committed" but must become real (10-23: it waited on the 0.9 km ring for good)
        }
        // Each class owns its combat seats. A returning hull can yield, a runway or active transport cannot.
        String capWhy="";
        for(CampaignKind k:new CampaignKind[]{CampaignKind.FIGHTER,CampaignKind.HELI,CampaignKind.BOMBER}){
            int cap=CampaignRuntime.cap(d,k),real=CampaignShell.mobile(d,k);
            if(real<cap||candidates.stream().noneMatch(u->u.kind==k))continue;
            boolean needsLift=k==CampaignKind.HELI&&candidates.stream().anyMatch(u->u.task.equals("SUPPLY"));
            CampaignUnit idle=d.units.values().stream().filter(x->x.alive()&&x.kind==k&&x.live()&&!x.shell
                    &&!AirRoute.runwayMotion(x)&&!mustBeReal(d,x)
                    &&(!CampaignRuntime.committed(x)||needsLift&&x.hostile==null&&!x.task.equals("RAID"))
                    &&d.clock-x.lastHit>=QUIET_TICKS&&CampaignRuntime.near(l,x.pos)>CampaignRuntime.SPAWN_MIN_AIR
                    &&!CampaignCombat.engagedNear(l,x.pos,256))
                .max(Comparator.comparingDouble(x->CampaignRuntime.near(l,x.pos))).orElse(null);
            if(idle!=null&&virtualize(l,d,idle))real--;
            if(real>=cap){
                candidates.removeIf(u->u.kind==k);
                capWhy=(k==CampaignKind.FIGHTER?"战斗机":k==CampaignKind.HELI?"直升机":"轰炸机")+"同场上限 "+real+"/"+cap;
            }
        }
        candidates.sort(Comparator.comparingInt(d.encounters::priority).thenComparingInt(CampaignBodies::slotPriority)
                .thenComparingDouble(u->CampaignRuntime.near(l,u.pos)));
        live=CampaignShell.physics(d);
        d.spawnWhy=candidates.isEmpty()?capWhy:d.clock<d.nextSpawn?"间隔中":live>=d.config.get("live_limit")?"实体上限 "+live+"/"+(int)d.config.get("live_limit"):"";
        // Slots full but a unit waits near a player: free the slot of the live unit farthest from every player (beyond `materialize`),
        // instead of waiting out its virtualize delay (units flying home or left behind used to hold all slots).
        boolean reserveGround=d.encounters.wantsArmor();
        if((reserveGround||!candidates.isEmpty())&&live>=d.config.get("live_limit")){
            boolean swap=reserveGround||d.encounters.priority(candidates.get(0))==0;
            // A waiting stronghold transport may take the slot of any quiet live unit (it must be real to be shot down); never evict the transport itself,
            // a formation on its bomb run, or one within SPAWN_MIN_AIR of a player (it vanished in front of them).
            boolean transportWaits=candidates.stream().anyMatch(u->mustBeReal(d,u));
            // CZ-3: a stronghold slot aircraft / escort / the ace waiting (it holds a stronghold slot, and the HUD only shows it once real) may
            // also take the slot of a quiet live aircraft (not a ship: seen from afar) that is out of the fight (patrol, heading home) and not a stronghold's own, beyond
            // SPAWN_MIN_AIR. Before, only one past `materialize` was freed, so a wave's slots sat virtual behind idle hulls near the players.
            boolean siegeWaits=!transportWaits&&candidates.stream().anyMatch(u->CampaignFront.capExempt(d,u));
            // Farthest first; one that cannot be torn down right now (a ship or entity touching it) no longer blocks the next.
            List<CampaignUnit> far=d.units.values().stream().filter(x->x.alive()&&x.kind.mobile()&&x.live()&&!x.shell&&!x.task.equals("SUPPLY")&&d.clock-x.lastHit>=QUIET_TICKS
                    &&!AirRoute.runwayMotion(x)&&!CampaignCombat.engagedNear(l,x.pos,256)
                    &&(swap&&d.encounters.yieldSlot(x)&&CampaignRuntime.near(l,x.pos)>CampaignRuntime.SPAWN_MIN_AIR
                      ||(transportWaits?!x.task.equals("RAID")&&!x.task.equals("EGRESS")&&CampaignRuntime.near(l,x.pos)>CampaignRuntime.SPAWN_MIN_AIR
                      :CampaignRuntime.near(l,x.pos)>d.config.get("materialize")||siegeWaits&&x.kind!=CampaignKind.SHIP&&!CampaignFront.capExempt(d,x)&&!CampaignRuntime.committed(x)&&CampaignRuntime.near(l,x.pos)>CampaignRuntime.SPAWN_MIN_AIR)))
                .sorted(Comparator.comparingDouble((CampaignUnit x)->CampaignRuntime.near(l,x.pos)).reversed()).limit(3).toList();
            for(CampaignUnit x:far)if(virtualize(l,d,x))break;
        }
        if(d.clock<d.nextSpawn&&!mate)return;
        int tries=0,formation=0;
        for(CampaignUnit u:candidates){
            if(formation!=0&&u.group!=formation)continue; // after a formation hull: only its mates this tick
            // Recount after every sibling: even a shell can require physical assembly before static binding.
            if(!CampaignShell.hasSlot(d,u.kind))continue;
            if(reserveGround&&d.encounters.priority(u)>0&&CampaignShell.physics(d)+1>=d.config.get("live_limit"))continue;
            // PERF2-S (log 10-30: one 9.1 Mt ship spawn 1384 ms inside TAOV, 41 ticks behind): a big hull only as the first heavy work of a fresh
            // tick, nothing after it this tick, the next spawn after the catch-up. Order and choice of hulls unchanged: a waiting one keeps its turn.
            int pace=paceGate.admit(d.clock,u.blueprint,u.kind==CampaignKind.SHIP,formation!=0,CampaignBudget.fresh(),u.contact);
            if(pace!=CampaignSpawnPace.OK){if(pace==CampaignSpawnPace.COOLDOWN)d.spawnWhy="大船生成后冷却";if(formation!=0)continue;break;}
            // Keep observing the same waiting hull, but never force a spawn during catch-up.
            if(CampaignBudget.catchingUp()||tries++>=3)break;
            if(formation==0&&!CampaignBudget.take())break; // tick budget spent: next round (a formation's mates still come in together)
            // Spawned (live, or awaiting its ack) uses the slot.
            // A stronghold formation comes in together: the rest of it may spawn this same tick (it used to be one hull per spawn_gap, the lead
            // real and its wingmen still virtual when it reached the site; 10-24 "one plane in the sky").
            spawnNs=0;boolean made=materialize(l,d,u,mate||formation!=0);
            if(!made && CampaignAssembly.WAIT.equals(u.diagnostic)){
                // Keep the existing slot through a brief shipyard warmup.
                // No failure/backoff, no second hull or reservation.
                u.spawnHoldUntil=u.assemblyUntil;
                u.spawnRetryAt=d.clock+1;
                return;
            }
            if(u.air!=null&&spawnNs>0)u.air.spawnMs=spawnNs/1e6;
            if(spawnNs>0){int hold=paceGate.spawned(d.clock,u.blueprint,spawnNs);if(hold>0){CampaignBudget.spike(hold);
                com.yourname.radaraddon.RadarAddonMod.LOGGER.info("Campaign spawn of {} {} took {} ms in assembly: other heavy campaign work waits {} ticks, the next spawn {} ticks",u.contact,u.blueprint,spawnNs/1_000_000L,hold,paceGate.coolUntil()-d.clock);}}
            if(made||!u.representation.equals("VIRTUAL")){u.spawnFails=0;u.spawnHoldUntil=-1;d.nextSpawn=d.clock+d.config.ticks("spawn_gap");
                if(!formationMate(d,u))return;formation=u.group;continue;}
            // Spawn chunk still loading (user 10-19: far units never appeared, only ones already over the player): the chunk lease lasts 2 s,
            // but the retry waited 10 s+ while the unit flew on into other unloaded chunks. Hold the unit still and retry every 0.5 s
            // (each try renews the lease); only a load that never completes within SPAWN_HOLD counts as a failure.
            if("spawn_chunk_not_ready".equals(u.diagnostic)){if(u.spawnHoldUntil<0)u.spawnHoldUntil=d.clock+SPAWN_HOLD;if(d.clock<u.spawnHoldUntil){u.spawnRetryAt=d.clock+10;continue;}}
            u.spawnHoldUntil=-1;u.spawnFails++;u.spawnRetryAt=d.clock+Math.min(2400,100L<<Math.min(5,u.spawnFails));
        }
    }
    /**
     * Count guided rounds/bombs only (gun belts are counted in the hundreds), and lock it in only once racks report something loaded:
     * a scan right after spawn with racks not yet loaded used to fix ammo at 0 for good (RETURN, never fires). Re-run from update() until known.
     */
    static void scanLoadout(ServerLevel l,CampaignUnit u){
        if(u.loadoutKnown)return;var loadout=com.yourname.radaraddon.deadlystrike.DsHooks.loadout(l,u.shipId);
        int rounds=loadout.slots.stream().filter(s->s.loaded&&!s.smoke()&&(s.airToAir()||s.agm()||s.arm()||s.pgm()||s.torpedo()||s.littleBomb()||s.surfaceStrike()||s.samLike()||s.airMine())).mapToInt(s->Math.max(1,s.ammunition)).sum();
        if(rounds>0){u.ammo=rounds;u.loadoutKnown=true;}
    }
    /** Slug keeps the blueprint name (airframe checks such as DsBomberAirframe read it). */
    static String slug(CampaignUnit u){String b=u.blueprint;int c=b.indexOf(':');return "ai_campaign_"+u.id+"_"+(c<0?b:b.substring(c+1));}
    static boolean matches(org.valkyrienskies.core.api.ships.ServerShip ship,CampaignUnit u){
        if(POOLED.contains(ship.getId()))return false;
        var network=ship.getAttachment(com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork.class);var info=network==null?null:network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
        if(info!=null&&("campaign_"+u.faction+"_"+u.id).equals(info.team))return true;
        // Our slug alone (AI_INFO is not saved, so after a restart that is all a hull has) only while nobody else's team is on it: a wild
        // AI TAOV spawned on a hull we used carries its own team (SP-1, not adopted or deleted by us).
        String slug=ship.getSlug();boolean ours=slug!=null&&(slug.equals("ai_campaign_"+u.id)||slug.startsWith("ai_campaign_"+u.id+"_"));
        return ours&&(info==null||info.team==null||info.team.isEmpty()||info.team.startsWith("campaign_"));
    }
    /** True when the unit was returned to the virtual layer. A vanished ship needs a confirmed ABSENT from the VS ship table. */
    static void reconcileFlight(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        if(u.shipId<=0 || u.missingSince<0 || d.clock-u.missingSince<MISSING_TICKS)return;
        if(VsPhysics.shipById(l,u.shipId)!=null){u.missingSince=-1;return;}
        missing(l,d,u);
    }
    private static boolean missing(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        if(u.missingSince<0||u.missingSince>d.clock){u.missingSince=d.clock;u.diagnostic=u.shipId>0?"ship_missing":"spawn_unconfirmed";return false;}
        if(d.clock-u.missingSince<MISSING_TICKS)return false;
        // A hull VS still lists but nobody can fetch must not hold a live slot forever: give up after 5 minutes.
        if(u.shipId>0&&VS2ShipOps.shipPresence(l.getServer(),u.shipId)!=ShipPresence.ABSENT&&d.clock-u.missingSince<PRESENCE_GIVE_UP){u.diagnostic="ship_presence_unconfirmed";return false;}
        // A hull that vanished right after being hit (TAOV's own crash/discard, another mod) was shot down: it must not come back at full health.
        if(u.shipId>0&&d.clock-u.lastHit<=QUIET_TICKS+MISSING_TICKS){com.yourname.radaraddon.RadarAddonMod.LOGGER.info("Campaign unit {} hull vanished after a hit; counted as destroyed",u.id);CampaignCombat.damage(l,u,u.hp,null);return true;}
        com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Campaign unit {} lost ship {} while {}; returning to virtual",u.id,u.shipId,u.representation);
        revert(l,d,u);
        if(u.air!=null&&!u.air.taxi()&&!u.task.equals("RETURN")&&CampaignRuntime.near(l,u.pos)>d.config.get("virtualize"))
            AirRoute.recall(l,d,u);
        return true;
    }
    /** Back to the virtual layer at the last known pose. hp/ammo/fuel stay on the unit. ownHull=false: another unit flies that hull now (its velocity stays). */
    private static void revert(ServerLevel l,CampaignSavedData d,CampaignUnit u,boolean ownHull){
        com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.release(l,u.id);
        if(u.shipId>0&&ownHull)com.yourname.radaraddon.vs2.KinematicShipVelocity.remove(u.shipId);u.shell=false;
        u.shipId=0;d.shipsChanged();u.representation="VIRTUAL";u.generation++;u.farSince=-1;u.missingSince=-1;u.pausedHeld=false;u.diagnostic="";d.setDirty();
    }
    private static void revert(ServerLevel l,CampaignSavedData d,CampaignUnit u){revert(l,d,u,true);}
    /** How often (campaign ticks) orphaned campaign hulls in other dimensions are looked for. */
    static final long SWEEP_TICKS=600;
    /**
     * DIM-1 (user 10-29 screenshot: a "CH-53 运输直升机" in radaraddon:industry). The campaign runs in the overworld only, but VS ship ids
     * are global: VsPhysics.shipById / allShips from the overworld also return hulls of other dimensions, and every campaign path (bind,
     * update, shells, the hover steer) used to take and fly such a hull. A unit whose hull is known to be elsewhere lets it go here; a
     * dead or virtual unit only forgets the id (CZ-2: never delete a hull another owner may fly). Unknown dimension is not elsewhere.
     */
    static void exiles(ServerLevel l,CampaignSavedData d){
        for(CampaignUnit u:new ArrayList<>(d.units.values())){
            if(u.shipId<=0)continue;Object ship=VsPhysics.shipById(l,u.shipId);if(ship==null||!VsPhysics.knownElsewhere(l,ship))continue;
            if(u.alive()&&!u.representation.equals("VIRTUAL"))exile(l,d,u,ship,"schedule");
            else{dimLog(l,u.shipId,ship,"forget",u);u.shipId=0;d.shipsChanged();d.setDirty();}
        }
        if(d.clock%SWEEP_TICKS==0)sweepForeign(l,d);
    }
    /** The unit lets go of a hull in another dimension: pilots and our tags off, the hull back to TAOV when it is ours, the unit virtual with a backoff. */
    static void exile(ServerLevel l,CampaignSavedData d,CampaignUnit u,Object ship,String source){
        long id=u.shipId;dimLog(l,id,ship,source,u);
        boolean ours=ship instanceof org.valkyrienskies.core.api.ships.ServerShip vs&&matches(vs,u);
        CampaignAiPilots.release(l,id,ship,"异维度");release(l,id);
        if(ours)giveBack(l,id,ship);
        revert(l,d,u,true);u.diagnostic="hull_other_dimension";u.spawnFails++;u.spawnRetryAt=d.clock+Math.min(2400,100L<<Math.min(5,u.spawnFails));
    }
    /** Hulls slugged ai_campaign_* in another dimension that no unit holds (left over from before DIM-1): our tags off, back to TAOV. */
    static void sweepForeign(ServerLevel l,CampaignSavedData d){
        Set<Long> held=new HashSet<>();for(CampaignUnit u:d.units.values())if(u.shipId>0)held.add(u.shipId);
        for(Object ship:VsPhysics.allShips(l)){
            if(!(ship instanceof org.valkyrienskies.core.api.ships.ServerShip vs)||vs.getSlug()==null||!vs.getSlug().startsWith("ai_campaign_"))continue;
            long id=vs.getId();if(held.contains(id)||POOLED.contains(id)||!VsPhysics.knownElsewhere(l,ship))continue;
            dimLog(l,id,ship,"orphan",null);release(l,id);giveBack(l,id,ship);
        }
    }
    /** TAOV's own recycle (AIPool.discard, as virtualize does) instead of deleting the VS ship; left where it is while a player is aboard. */
    static void giveBack(ServerLevel l,long id,Object ship){
        ServerLevel home=com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipyardLevel(ship);
        if(home==null||com.yourname.radaraddon.blueprint.BlueprintIO.hasPlayerOnShip(home,ship)){
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[DIM-1] hull {} left in {}: {}",id,VsPhysics.shipDimension(ship),home==null?"its level is unknown":"a player is aboard");return;}
        TEARDOWN.add(id);try{AiCombatMass.discardAi(l,id);}finally{TEARDOWN.remove(id);}
    }
    /** One [DIM-1] line per hull and source a minute: ship id, its dimension and position, where it was found, the unit. */
    static void dimLog(ServerLevel l,long id,Object ship,String source,CampaignUnit u){
        if(!com.yourname.radaraddon.vs2.ShipDimGuard.note(id,source,System.currentTimeMillis()))return;Vec3 p=VsPhysics.worldPos(ship);
        com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[DIM-1] campaign hull {} ({}, slug {}) is in {} at {}, campaign runs in {}; source {}; unit {}",id,
                com.yourname.radaraddon.ai.AiInfoName.of(ship),VsPhysics.shipName(ship),VsPhysics.shipDimension(ship),p==null?"?":Math.round(p.x)+","+Math.round(p.y)+","+Math.round(p.z),
                VsPhysics.levelDimension(l),source,u==null?"none":u.contact+" "+u.blueprint+" "+u.task+" "+u.representation);
    }
    /**
     * CZ-2 (user 10-27 "控制区…刷出错误类型的ai…战斗机能空投物资…是直升机的逻辑"; latest.log 14:02-14:12): one hull, two campaign units. The ch53-2
     * transport still held ship 689 after the restart although TAOV had it parked in its pool; TAOV built a jh17 (14:03:32), later a
     * noxes-FOX2 (14:09:53) on 689, and the transport flew that fighter as a helicopter over the stronghold until its pallet went down, while
     * the fighter's own pilot was released and re-taken every tick ("Ground-attack AI takes campaign ship 689" each tick). Now a unit never
     * keeps a hull TAOV lists as free, and one hull has one unit: the one its slug names (bind sets it), else the first met. A dead unit only
     * forgets such a hull (its cleanup would delete the hull from under the new owner). The rule itself is CampaignHullClaims.judge.
     */
    static void reclaimHulls(ServerLevel l,CampaignSavedData d){
        Set<Long> parked=com.yourname.radaraddon.arena.TaovAiBridge.availableNow();
        List<CampaignUnit> units=new ArrayList<>(d.units.values());int n=units.size();
        long[] ship=new long[n];boolean[] alive=new boolean[n],real=new boolean[n],slugged=new boolean[n];
        for(int i=0;i<n;i++){CampaignUnit u=units.get(i);ship[i]=u.shipId;alive[i]=u.alive();real[i]=!u.representation.equals("VIRTUAL");
            slugged[i]=u.shipId>0&&alive[i]&&real[i]&&!parked.contains(u.shipId)&&slugged(l,u.shipId,u);}
        int[] verdict=CampaignHullClaims.judge(ship,alive,real,slugged,parked);
        for(int i=0;i<n;i++){CampaignUnit u=units.get(i);
            if(verdict[i]==CampaignHullClaims.LOSE_POOLED)lose(l,d,u,"parked in TAOV's pool",true);
            else if(verdict[i]==CampaignHullClaims.LOSE_TAKEN)lose(l,d,u,"flown by unit "+keeper(units,verdict,u.shipId),false);
            else if(verdict[i]==CampaignHullClaims.FORGET){
                com.yourname.radaraddon.RadarAddonMod.LOGGER.info("Campaign unit {} (down) forgets ship {}: {}",u.contact,u.shipId,parked.contains(u.shipId)?"parked in TAOV's pool":"flown by unit "+keeper(units,verdict,u.shipId));
                u.shipId=0;d.shipsChanged();d.setDirty();}
        }
    }
    /** Contact of the live real unit that keeps hull id (a loser's shipId is already 0 once lose() ran). */
    private static String keeper(List<CampaignUnit> units,int[] verdict,long id){
        for(int i=0;i<units.size();i++){CampaignUnit k=units.get(i);if(verdict[i]==CampaignHullClaims.KEEP&&k.shipId==id&&k.alive()&&!k.representation.equals("VIRTUAL"))return String.valueOf(k.contact);}
        return "?";
    }
    /** The hull's slug is this unit's (bind wrote it). */
    private static boolean slugged(ServerLevel l,long id,CampaignUnit u){
        return VsPhysics.shipById(l,id) instanceof org.valkyrienskies.core.api.ships.ServerShip vs&&slug(u).equals(vs.getSlug());
    }
    /** The unit loses a hull that is not its (TAOV's pool, or another unit's): no teardown, back to virtual, rebuilt soon on its own hull. */
    private static void lose(ServerLevel l,CampaignSavedData d,CampaignUnit u,String why,boolean pooled){
        long id=u.shipId;
        if(u.kind==CampaignKind.ARMOR)CampaignGroundTanks.hullTaken(l,d,u,why); // 11-12 audit: the ground AI lets go of the hull too (else it drove it on while a second was built)
        com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Campaign unit {} ({} {}) no longer holds ship {} ({}); back to virtual",u.contact,u.blueprint,u.task,id,why);
        if(pooled){POOLED.add(id);CampaignAiPilots.release(l,id,null,"TAOV池");release(l,id);}
        if(pooled)queuePurge(d,u,id); // PERF-PHYS: a big parked hull is purged (CampaignPoolPurge)
        revert(l,d,u,pooled);u.diagnostic="hull_lost";u.spawnRetryAt=d.clock+REPOOL_DELAY;
    }
    /** Admin recovery: removes any bound or orphaned campaign hull and forces the unit virtual. Returns "" on success, else a reason. */
    public static String reconcile(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        if(!u.alive()||!u.kind.mobile())return "not_alive_mobile";
        if(u.representation.equals("VIRTUAL")&&u.shipId==0)return "already_virtual";
        List<Object> hulls=new ArrayList<>();Object bound=VsPhysics.shipById(l,u.shipId);
        if(bound!=null&&VsPhysics.knownElsewhere(l,bound)){exile(l,d,u,bound,"reconcile");return "";} // DIM-1: never deleted across dimensions
        if(bound!=null)hulls.add(bound);
        if(u.shipId==0)for(Object candidate:VsPhysics.allShips(l))if(candidate instanceof org.valkyrienskies.core.api.ships.ServerShip vs&&matches(vs,u)&&!VsPhysics.knownElsewhere(l,candidate))hulls.add(candidate);
        for(Object ship:hulls)if(com.yourname.radaraddon.blueprint.BlueprintIO.hasPlayerOnShip(l,ship))return "occupied_ship";
        if(bound!=null)CampaignShipState.capture(l,bound,u);
        for(Object ship:hulls){long id=VsPhysics.shipId(ship);TEARDOWN.add(id);try{AiCombatMass.discardAi(l,id);VS2ShipOps.deleteShipById(l,id);}finally{TEARDOWN.remove(id);}if(VsPhysics.shipById(l,id)!=null)return "teardown_pending";}
        com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Campaign unit {} reconciled by admin (ship {}, was {})",u.id,u.shipId,u.representation);
        revert(l,d,u);return "";
    }
    public static void holdAll(ServerLevel l,CampaignSavedData d,boolean hold){
        // A shell stays static when the campaign resumes (it is flown by teleport, not by physics).
        for(CampaignUnit u:d.units.values())if(u.live()&&u.pausedHeld!=hold){
            if(hold && FrontHelicopters.managed(u))CampaignAiPilots.release(l,u.shipId,null,"前线暂停");
            Object ship=VsPhysics.shipById(l,u.shipId);if(ship!=null){if(hold||!u.shell)VsPhysics.setStatic(ship,hold);u.pausedHeld=hold;d.setDirty();}
        }
    }
    static int slotPriority(CampaignUnit u){return u.task.equals("SUPPLY")||u.kind==CampaignKind.BOMBER&&(u.task.equals("ENGAGE")||u.task.equals("RAID"))?0:1;} // the stronghold transport must become real to be shot down
    public static void update(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        Object ship=VsPhysics.shipById(l,u.shipId);if(ship==null)return; // schedule() reconciles a vanished ship
        if(VsPhysics.knownElsewhere(l,ship))return; // DIM-1: never flown in another dimension; schedule() lets it go (exiles)
        Vec3 p=VsPhysics.worldPos(ship);if(p==null||!Double.isFinite(p.lengthSqr())){u.diagnostic="invalid_ship_pose";return;}
        if(ship instanceof org.valkyrienskies.core.api.ships.ServerShip vs&&d.clock%20==0)keepInfo(vs,u);
        u.pos=p;u.vel=VsPhysics.pointVelocity(ship,p);var hullRot=VsPhysics.rotation(ship);CampaignShell.learnNose(u,hullRot);u.rotation=CampaignShell.attitude(u,hullRot);if(u.supportTown<0)u.fuel=Math.max(0,u.fuel-.05);
        if(AirRoute.landing(u)){CampaignShell.enter(l,d,u,ship);return;}
        if(u.task.equals("REINFORCE")&&u.pos.distanceToSqr(u.lastKnown)<250*250)u.task="ENGAGE";
        if(d.clock%40==Math.floorMod(u.contact+11,40))scanLoadout(l,u);
        if(u.supportTown<0 && (u.fuel<=60||!u.armed()&&!u.task.equals("EGRESS")))u.task="RETURN"; // an emptied stronghold bomber flies its egress leg (CampaignFront.egress)
        // A live unit looks for players itself (same rule as the virtual mover, CampaignRuntime.acquire).
        if(u.supportTown<0 && d.clock%20==Math.floorMod(u.contact,20)){CampaignRuntime.acquire(l,d,u);
            if(u.air==null&&u.hostile!=null&&!u.task.equals("RAID")&&(l.getServer().getPlayerList().getPlayer(u.hostile)==null||d.clock-u.lastSeen>d.config.ticks("lost_contact")))CampaignRuntime.lostContact(u);}
        if(u.hostile==null&&u.task.equals("PATROL")){Vec3 wp=CampaignPatrol.point(d,u);if(wp!=null&&CampaignPatrol.arrived(u.pos,wp)){u.leg++;d.setDirty();}}
        // Hulls without a radaraddon ghost pilot (e.g. the il-28 without racks/radar) were never steered by the campaign: steer them here,
        // and hand them back to TAOV's own attack AI when the campaign releases the stick.
        CampaignAiPilots.tick(l,d,u,ship); // CZ-1: the stronghold's new attack types and the nuke bomber are flown by the new AI; SH-1: every warship by the ship AI
        CampaignFlightRuntime.advance(l,u,ship);
        boolean piloted = u.kind == CampaignKind.FIGHTER
                ? com.yourname.radaraddon.deadlystrike.DsAirPilotClaim.driven(u.shipId,l.getGameTime())
                : com.yourname.radaraddon.ai.BvrAirGhost.isPiloted(u.shipId);
        if(u.kind!=CampaignKind.SHIP&&!piloted&&!CampaignAiPilots.flies(u.shipId)){
            if(holdsPilot(l,ship,u.shipId))u.taovMuted=true;else if(u.taovMuted&&com.yourname.radaraddon.compat.taov.TaovAirFlightBridge.release(l,ship,com.yourname.radaraddon.compat.taov.TaovPilotOwner.CAMPAIGN))u.taovMuted=false;}
        // Keep the flight and physics-terrain tickets with a fast aircraft (lease() runs once a second with a 3-chunk radius).
        if(d.clock%5==0)com.yourname.radaraddon.ai.AiFarKeep.pulse(l,u.shipId,p.x,p.y,p.z);
        CampaignRaids.overTarget(l,d,u);
        if(u.ace)CampaignAce.tick(l,d,u,ship);
        CampaignFlightClearance.live(l,d,u,ship);
        if(u.air!=null&&u.air.fighter()&&u.vel.lengthSqr()>150*150){
            Vec3 capped=u.vel.normalize().scale(150);
            VsPhysics.applyDeltaV(ship,capped.subtract(u.vel));u.vel=capped;
        }
        CampaignFront.egressArrived(l,d,u);
    }
    /**
     * PERF-PHYS 11-06 (CampaignRuntime, every live unit, shells included, once a second): TAOV's managers on our hull keep the long
     * expire range even if the hasPlayersAround hook misses. It did: AiFarKeep.levelOf was null in the shipped jar and warships were
     * pooled OUT_OF_RANGE every couple of minutes, each cycle a fresh 7753-block hull.
     */
    static void keepFromTaov(ServerLevel l,CampaignUnit u){
        if(u.shipId<=0)return;Object ship=VsPhysics.shipById(l,u.shipId);if(ship==null||VsPhysics.knownElsewhere(l,ship))return;
        com.yourname.radaraddon.ai.AiFarKeep.keepCampaign(l,ship,u.shipId);
    }
    /** The hull keeps the campaign team (TAOV may rewrite its blackboard). */
    static void keepInfo(org.valkyrienskies.core.api.ships.ServerShip vs,CampaignUnit u){var network=com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork.getOrCreate(vs);var info=network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);if(info==null||!("campaign_"+u.faction+"_"+u.id).equals(info.team))network.getAttachedData().set(TaovAISpawningUtils.AI_INFO,info(u));}
    private static AIVehicleBlackboard info(CampaignUnit u){
        var info=AIVehicleBlackboard.getDefault();var template=find(u.blueprint);if(template!=null){info.namespace=template.namespace;info.name=template.name;info.type=template.vehicleType;info.profession=template.profession;info.strength=template.strengthReference;}
        info.team="campaign_"+u.faction+"_"+u.id;info.dropLoots=false;info.maxTime=-1;info.isInBattle=true;info.isFriendly=false;info.targetingType=AITargetingTypes.NORMAL;return info;
    }
    /** Fixed-wing aircraft use a prepared layout when supported; strategic damage stays on the unit. */
    private static boolean materialize(ServerLevel l,CampaignSavedData d,CampaignUnit u,boolean mate){
        CampaignCitySiege.beforeSpawn(l,u); // a town's siege jet/bomber: out of town and at cruise height first, and its spawn point logged (user 11-06)
        if(u.kind!=CampaignKind.SHIP)lease(l,u);
        // Missing chunks queue; a lease never grants invulnerability.
        // The whole leased square, not just the centre: TAOV/VS touch the chunks around the new hull at once, and one still loading
        // was then loaded on the server thread (hitch 10-23: CampaignRuntime.tick 1111 ms waiting in beforeAwaitChunk).
        if(!spawnChunksReady(l,u.pos)){u.diagnostic="spawn_chunk_not_ready";return false;}
        if(!CampaignFlightClearance.prepareSpawn(l,d,u))return false;
        if(!clearSpawn(l,u)){
            // An aircraft in trees/terrain climbs up to 64 blocks for a clear volume; a ship has nowhere to go.
            Vec3 at=u.pos;boolean clear=false;if(u.kind!=CampaignKind.SHIP)for(int up=16;up<=64&&!clear;up+=16){u.pos=at.add(0,up,0);clear=clearSpawn(l,u);}
            if(!clear){u.pos=at;u.diagnostic="spawn_volume_not_clear";return false;}
        }
        AIVehicleUnit template=spawnable(u.blueprint);
        if(template==null&&u.supportTown<0&&u.kind==CampaignKind.FIGHTER){String other=u.blueprint.endsWith("FOX3")?"default:noxes-FOX2":"default:noxes-FOX3";template=spawnable(other);if(template!=null)u.blueprint=other;}
        // Missing variant (an older bundle without the torpedo/mine/AGM il-28 or the AGM helicopter): fall back to the base airframe.
        if(template==null&&u.kind==CampaignKind.BOMBER&&!u.blueprint.equals(CampaignRuntime.BOMBER_RAID)){template=spawnable(CampaignRuntime.BOMBER_RAID);if(template!=null)u.blueprint=CampaignRuntime.BOMBER_RAID;}
        if(template==null && "default:ch53-lift".equals(u.blueprint)){
            u.blueprint=CampaignSiege.TRANSPORT;template=spawnable(u.blueprint);
        }
        if(template==null&&u.blueprint.equals(CampaignSiege.TRANSPORT)){template=spawnable(CampaignSiege.TRANSPORT_OLD);if(template!=null)u.blueprint=CampaignSiege.TRANSPORT_OLD;} // an older jar without ch53-2
        if(template==null&&u.kind==CampaignKind.HELI){template=spawnable(CampaignRuntime.HELI_FALLBACK);if(template!=null)u.blueprint=CampaignRuntime.HELI_FALLBACK;}
        if(template==null){u.diagnostic="missing_blueprint:"+u.blueprint;if(u.spawnFails==0)com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Campaign unit {}: TAOV blueprint {} not found",u.id,u.blueprint);return false;}
        // Consume only a ready slot. Blank creation and repair must run in separate turns.
        if(!CampaignAssembly.ready(l,d,u,mate))return false;
        u.representation="MATERIALIZING";u.missingSince=-1;d.setDirty();
        try{
            AIVehicleBlackboard bb=info(u);bb.generateDistance=4000;
            long t0=System.nanoTime();
            AISpawnResult result;
            CampaignAirframe frame=u.pendingFrame;
            u.pendingFrame=null;
            com.yourname.radaraddon.compat.taov.TaovBuildScope.enter(l);
            try {
                if(frame!=null) {
                    result=d.airframes.publish(l,frame,u.pos,bb);
                } else result=TaovAISpawningUtils.spawnVehicleFromUnit(template,u.pos,l,bb);
            } finally {
                com.yourname.radaraddon.compat.taov.TaovBuildScope.exit(l);
                spawnNs=Math.max(1,System.nanoTime()-t0);
            }
            if(result==null||result.status!=AISpawnResult.Status.SUCCESS||result.id<=0){u.diagnostic="spawn_rejected";u.representation="VIRTUAL";if(result!=null&&result.id>0)dropOrphan(l,result.id);return false;}
            u.shipId=result.id;d.shipsChanged();Object ship=VsPhysics.shipById(l,u.shipId);
            if(ship==null){u.diagnostic="awaiting_spawn_ack";return false;}
            long bindAt=System.nanoTime();
            try { return bind(l,d,u,ship); }
            finally {
                if (frame!=null) com.yourname.radaraddon.RadarAddonMod.LOGGER.info(
                    "[Assembly89] ship={} spawnUs={} bindUs={}",result.id,spawnNs/1000,(System.nanoTime()-bindAt)/1000);
            }
        }catch(RuntimeException ex){com.yourname.radaraddon.RadarAddonMod.LOGGER.error("Campaign spawn failed for {}",u.id,ex);u.diagnostic="spawn:"+ex.getClass().getSimpleName();if(u.shipId==0)u.representation="VIRTUAL";return false;}
    }
    /** Identity, pose and fire program for a spawned TAOV hull. */
    /**
     * Blocks in the hull (its shipyard box), for CampaignEvents' block-damage channel; 0 when unknown (box too big or not loaded).
     * hullBlocks used to stay at its default 100 for every hull: 100 blocks knocked off a 584-block ch53 counted as all its hit points
     * (10-24: "the bar barely moved and it was shot down"), and a missile ship of 7753 blocks died of the same 100.
     */
    static int countHull(ServerLevel l,Object ship){
        net.minecraft.world.phys.AABB box=com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipyardAABB(ship);if(box==null)return 0;
        ServerLevel yard=com.yourname.radaraddon.vs2.VS2ReflectionHelper.resolveShipyardLevel(ship,l);if(yard==null)yard=l;
        int x0=(int)Math.floor(box.minX),y0=(int)Math.floor(box.minY),z0=(int)Math.floor(box.minZ),x1=(int)Math.ceil(box.maxX)-1,y1=(int)Math.ceil(box.maxY)-1,z1=(int)Math.ceil(box.maxZ)-1;
        if((long)(x1-x0+1)*(y1-y0+1)*(z1-z0+1)>600_000L)return 0;
        return Math.max(0,CampaignHullVolume.scan(yard,x0,y0,z0,x1,y1,z1,false,false));
    }
    private static boolean bind(ServerLevel l,CampaignSavedData d,CampaignUnit u,Object ship){
        // DIM-1: TAOV built the unit on a pooled hull of another dimension (its pool spawn keeps the hull's own dimension, see TaovAiBridge.spawn):
        // no campaign tags, the hull goes back to TAOV, the unit stays virtual and retries later.
        if(VsPhysics.knownElsewhere(l,ship)){u.shipId=VsPhysics.shipId(ship);d.shipsChanged();exile(l,d,u,ship,"bind");return false;}
        u.shipId=VsPhysics.shipId(ship);d.shipsChanged();POOLED.remove(u.shipId); // TAOV may hand a pooled hull back out for a new spawn
        // CZ-2: TAOV built this unit on the hull, so whoever else still thinks it holds the hull lets go now (see reclaimHulls).
        for(CampaignUnit x:new ArrayList<>(d.units.values()))if(x!=u&&x.shipId==u.shipId){
            if(x.alive()&&!x.representation.equals("VIRTUAL"))lose(l,d,x,"TAOV built unit "+u.contact+" on it",false);else{x.shipId=0;d.shipsChanged();}}
        if(ship instanceof org.valkyrienskies.core.api.ships.ServerShip vs){
            var network=com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork.getOrCreate(vs);
            network.getAttachedData().set(TaovAISpawningUtils.AI_INFO,info(u));vs.setSlug(slug(u));
        }
        com.yourname.radaraddon.ai.BvrAirGhost.detachCampaign(l,u.shipId);
        com.yourname.radaraddon.deadlystrike.DsAirPilotClaim.retire(u.shipId);
        u.flightRuntime=null;
        u.pilotReturnFirst=u.pilotReturnLast=-1;
        if(u.kind==CampaignKind.SHIP&&!CampaignFarShells.bind(l,u,0)){
            u.representation="MATERIALIZING";u.diagnostic="awaiting_damage_cells";d.setDirty();
            return false;
        }
        u.representation="LIVE";u.generation++;u.farSince=-1;u.missingSince=-1;u.diagnostic="";d.setDirty();
        com.yourname.radaraddon.ai.AiFarKeep.keepCampaign(l,ship,u.shipId); // PERF-PHYS: long TAOV expire range before TAOV's first range check
        int blocks=countHull(l,ship);if(blocks>100)u.hullBlocks=blocks; // the block-damage channel's hull size (it stayed at its default 100)
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info("Campaign unit {} {} {} task {} is real: ship {} at ({}, {}, {})",u.contact,u.kind,u.blueprint,u.task,u.shipId,Math.round(u.pos.x),Math.round(u.pos.y),Math.round(u.pos.z));
        // TAOV already spawned the hull at u.pos: a failed pose restore only loses the heading. It used to abort the bind here, leaving a LIVE
        // fighter without its fire program, loadout or damage state (user 10-19 debug: pose_restore_failed, never attacked).
        org.joml.Quaterniond pose=CampaignShell.hull(u); // flight attitude x this blueprint's learned nose offset
        if(!VsPhysics.teleportPose(l,ship,u.pos,pose)&&!VsPhysics.teleportPose(l,ship,u.pos,new org.joml.Quaterniond()))u.diagnostic="pose_default";
        VsPhysics.wake(ship);VsPhysics.applyDeltaV(ship,u.vel.subtract(VsPhysics.pointVelocity(ship,VsPhysics.worldPos(ship))));
        // Bombers get the bombing program (they all used to get the air-to-air BVR program and never made a bombing run), the AGM il-28 and ships
        // the AGM program, fighters BVR, helicopters the helicopter program (AGM variant when it carries AGMs).
        boolean agm=u.blueprint.endsWith("AGM");
        com.yourname.radaraddon.deadlystrike.DsHooks.setProgram(u.shipId,u.kind==CampaignKind.HELI?com.yourname.radaraddon.deadlystrike.DsGraphProgram.airProgram(false,false,false,false,true,agm)
            :com.yourname.radaraddon.deadlystrike.DsGraphProgram.airProgram(u.kind==CampaignKind.BOMBER,u.kind==CampaignKind.SHIP||u.kind==CampaignKind.BOMBER&&agm,false,u.kind==CampaignKind.FIGHTER));
        scanLoadout(l,u);
        // Retain strategic damage as the campaign kill threshold, even for a fresh template hull.
        CampaignShipState.apply(l,ship,u);
        // Out in the shell band (shell_near..shell_far): static, flown by the campaign (CampaignShell).
        if(AirRoute.runwayMotion(u)||CampaignShell.wants(l,d,u))CampaignShell.enter(l,d,u,ship);
        d.setDirty();return true;
    }
    static void cancelFlight(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        long id=u.shipId;
        if(id>0 && slugged(l,id,u) && !com.yourname.radaraddon.arena.TaovAiBridge.availableNow().contains(id)){
            Object ship=VsPhysics.shipById(l,id);
            if(VsPhysics.knownElsewhere(l,ship) || com.yourname.radaraddon.blueprint.BlueprintIO.hasPlayerOnShip(l,ship))return;
            CampaignAiPilots.release(l,id,ship,"取消城区任务");
            TEARDOWN.add(id);
            try{AiCombatMass.discardAi(l,id);VS2ShipOps.deleteShipById(l,id);}
            finally{TEARDOWN.remove(id);}
            if(VsPhysics.shipById(l,id)!=null)return;
        }
        revert(l,d,u,false);
        u.retired=true;
    }


    static boolean virtualize(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        Object ship=VsPhysics.shipById(l,u.shipId);if(ship==null)return false;
        if(com.yourname.radaraddon.blueprint.BlueprintIO.hasPlayerOnShip(l,ship)){u.diagnostic="occupied_ship";return false;}
        var box=VsPhysics.worldBounds(ship);if(box!=null){
            // Seated crew/pilot entities, items and projectiles no longer pin a hull live forever; players and free-standing mobs still do.
            if(!l.getEntities((net.minecraft.world.entity.Entity)null,box.inflate(8),e->e.isAlive()&&(e instanceof net.minecraft.world.entity.player.Player||e instanceof net.minecraft.world.entity.LivingEntity&&!e.isPassenger())).isEmpty()){u.diagnostic="nearby_entity_contact";return false;}
            // Another campaign hull touching it does not pin it (10-23: returning aircraft parked together at their node all refused teardown).
            for(Object other:com.yourname.radaraddon.destruction.WeaponDestructionService.shipCandidates(l,box.inflate(8)))if(VsPhysics.shipId(other)!=u.shipId&&!member(l,VsPhysics.shipId(other))){var bounds=VsPhysics.worldBounds(other);if(bounds!=null&&bounds.intersects(box.inflate(8))){u.diagnostic="nearby_ship_contact";return false;}}
        }
        if(u.kind==CampaignKind.SHIP&&!CampaignFarShells.capture(l,u,0))return false;
        // No hull snapshot and no forced save: the marker plus schedule() reconciliation cover an interrupted teardown.
        CampaignAiPilots.release(l,u.shipId,ship,"战役虚化"); // CZ-1: hand the stick back before the hull goes
        u.representation="DEMATERIALIZING";d.setDirty();
        try{CampaignShipState.capture(l,ship,u);long old=u.shipId;
            // Our own teardown: without TEARDOWN the pool hook took it for TAOV pooling, reverted the unit mid-teardown (shipId 0) and the
            // "still listed" branch below then marked it LIVE with no ship, holding a live slot and backing off its next spawn (log 10-22).
            TEARDOWN.add(old);try{AiCombatMass.discardAi(l,old);VS2ShipOps.deleteShipById(l,old);}finally{TEARDOWN.remove(old);}
            if(VsPhysics.shipById(l,old)!=null){u.representation="LIVE";u.diagnostic="teardown_pending";return false;}
            revert(l,d,u);return true;
        }catch(RuntimeException ex){com.yourname.radaraddon.RadarAddonMod.LOGGER.error("Campaign teardown failed for {}",u.id,ex);u.representation="LIVE";u.diagnostic="teardown:"+ex.getClass().getSimpleName();return false;}
    }
    /** Chunks within SPAWN_READY of the spawn point all fully loaded (never loads one). */
    static boolean spawnChunksReady(ServerLevel l,Vec3 pos){
        int cx=net.minecraft.util.Mth.floor(pos.x)>>4,cz=net.minecraft.util.Mth.floor(pos.z)>>4;
        for(int x=-SPAWN_READY;x<=SPAWN_READY;x++)for(int z=-SPAWN_READY;z<=SPAWN_READY;z++)if(l.getChunkSource().getChunkNow(cx+x,cz+z)==null)return false;
        return true;
    }
    /** Inside the representation lease (radius 3 = fully loaded), with a chunk to spare for its border. */
    static final int SPAWN_READY=2;
    static void lease(ServerLevel l,CampaignUnit u){
        var cp=new net.minecraft.world.level.ChunkPos(BlockPos.containing(u.pos));
        com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.retain(l,u.id,com.yourname.radaraddon.munition.terrain.LeasePurpose.REPRESENTATION,Set.of(cp.toLong()));
        com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.request(l,u.id,cp,com.yourname.radaraddon.munition.terrain.LeasePurpose.REPRESENTATION,3);
    }
    private static boolean clearSpawn(ServerLevel l,CampaignUnit u){
        int x=(int)Math.ceil(u.kind.dx/2+4),y=(int)Math.ceil(u.kind.dy/2+4),z=(int)Math.ceil(u.kind.dz/2+4);
        var p=BlockPos.containing(u.pos);
        // A ship only needs the volume above the waterline clear (the seabed check is done when it is placed: CampaignTerrain.spawnShip).
        boolean ship=u.kind==CampaignKind.SHIP;
        int bottom=ship?Math.max(l.getSeaLevel()-1,p.getY()-y):p.getY()-y;
        return CampaignHullVolume.scan(l,p.getX()-x,bottom,p.getZ()-z,p.getX()+x,p.getY()+y,p.getZ()+z,true,ship)==0;
    }
    /**
     * find(), unless TAOV has no schematic for that row: spawning it anyway made TAOV abort halfway and leave the pool's one-block blank
     * hull flying as the aircraft (10-24: helicopters were default:rseji-AGM, whose bundled file is keyed default:rsAGM; "has no schematic
     * loaded", then a 100 kg hull under 7e7 N, its AI fake player generating chunks after it, TPS 1, out of memory). Null sends the
     * caller down its fallback chain.
     */
    static AIVehicleUnit spawnable(String key){
        AIVehicleUnit t=find(key);
        if(t!=null&&com.yourname.radaraddon.arena.TaovAiBridge.schematicMissing(t.namespace+"-"+t.name)){
            if(MISSING_LOGGED.add(key))com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Campaign: TAOV pool row {} has no loaded schematic; not spawning it",key);
            return null;
        }
        return t;
    }
    private static final java.util.Set<String> MISSING_LOGGED=new java.util.HashSet<>();
    /** A hull a failed TAOV spawn still handed back: take it out of the AI pool and delete it, so it cannot fly off as a husk. */
    static void dropOrphan(ServerLevel l,long id){
        TEARDOWN.add(id);
        try{com.yourname.radaraddon.munitions.AiCombatMass.discardAi(l,id);com.yourname.radaraddon.vs2.VS2ShipOps.deleteShipById(l,id);}
        catch(RuntimeException ex){com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Campaign: could not remove failed spawn hull {}: {}",id,ex.toString());}
        finally{TEARDOWN.remove(id);}
    }
    public static AIVehicleUnit find(String key){
        for(String cat:new String[]{AIVehicleUnitList.COMMON_AIRCRAFT,AIVehicleUnitList.RAIDS,"taov_core:common_ship","taov_core:riot","taov_core:common_island"}){
            var list=AIVehicleUnitList.get(cat);if(list==null)continue;for(AIVehicleUnit u:list)if(u!=null&&key.equals(u.namespace+":"+u.name))return u;
        }
        // This mod's own pool (data/radaraddon/ai_vehicles/bundled.json: noxes-FOX2/3, il-28 variants, rseji-AGM, xgetl) is a category of its
        // own, not one of TAOV's five above: "TAOV blueprint default:noxes-FOX2 not found" in the 10-21 logs, the fighter never became real.
        // Look through every list TAOV loaded (TaovNukeStrike does the same).
        try{var view=AIVehicleUnitList.view();if(view!=null)for(var list:view.values()){if(list==null)continue;for(AIVehicleUnit u:list)if(u!=null&&key.equals(u.namespace+":"+u.name))return u;}}
        catch(RuntimeException ignored){} // an older TAOV without view(): the five lists above stay the answer
        return null;
    }
}
