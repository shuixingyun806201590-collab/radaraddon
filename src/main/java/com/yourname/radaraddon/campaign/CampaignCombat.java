package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.debug.CombatPerfProbe;

import com.yourname.radaraddon.*;
import com.yourname.radaraddon.fleet.*;
import com.yourname.radaraddon.flight.*;
import com.yourname.radaraddon.munition.terrain.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.worldgen.continent.ContinentTrunkNet;
import com.yourname.radaraddon.worldgen.continent.TrunkFlightEnvelope;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.*;
import java.util.*;

public final class CampaignCombat {
    private static final Map<ServerLevel,Map<UUID,CampaignShot>> SHOTS=new IdentityHashMap<>();
    private CampaignCombat(){}
    public static boolean canDetectMissile(ServerLevel l,CampaignUnit radar,Entity e){
        if (radar != null && radar.kind != CampaignKind.RADAR && radar.kind != CampaignKind.TOR)
            return missileSeen(l,radar.pos.add(0,6,0),(l.getGameTime()*1.8)%360,65,3000,60,e,null,0);
        return incomingEcho(l,radar,e,false)!=null;
    }
    static boolean confirmIncoming(ServerLevel l, CampaignUnit radar, Entity e) {
        return incomingEcho(l,radar,e,true)!=null;
    }
    private static CampaignSamRadar.Channel incomingEcho(ServerLevel l,CampaignUnit radar,Entity e,boolean track) {
        if (e==null || radar==null || !radar.alive() || !radar.radiating) return null;
        long key = e.getUUID().getLeastSignificantBits() | Long.MIN_VALUE;
        var ch = CampaignSamRadar.channel(radar,key);
        long now = CampaignSavedData.get(l).clock;
        if (now-ch.checked < CampaignSamRules.SAMPLE) return ch.fresh(now) ? ch : null;
        double heading = track ? bearing(radar.pos,ch.measured>=0 ? ch.position : MunitionKinematics.worldPos(e))
                : (l.getGameTime()*1.8)%360;
        return missileSeen(l,radar.pos.add(0,6,0),heading,65,3000,60,e,ch,radar.contact) ? ch : null;
    }
    private static boolean missileSeen(ServerLevel l,Vec3 origin,double heading,double cone,double range,int aperture,Entity e,CampaignSamRadar.Channel ch,long receiver){
        Vec3 p=MunitionKinematics.worldPos(e),v=MunitionKinematics.worldDelta(e).scale(20);if(p.distanceToSqr(origin)>range*range)return false;
        var q=new com.yourname.radaraddon.sensor.RadarQuery();q.dimKey=com.yourname.radaraddon.radar.SensorPlatform.dimKey(l);q.ox=origin.x;q.oy=origin.y;q.oz=origin.z;q.headingDeg=heading;q.halfAzDeg=cone;q.halfElDeg=80;q.elBelowDeg=80;q.maxRange=range;q.peakPower=com.yourname.radaraddon.radar.RadarAperture.peakPower(aperture);q.gain=com.yourname.radaraddon.radar.RadarAperture.gainDb(aperture);q.worldTick=l.getGameTime();q.worldSeed=l.getSeed();q.minRange=0;q.lambda=.1;q.rayBudget=24;
        q.overlay=new com.yourname.radaraddon.sensor.SensorBody[]{new com.yourname.radaraddon.sensor.SensorBody(-31,p.x,p.y,p.z,v.x,v.y,v.z,1,1,4,l.getGameTime(),null,false,false,true,"MISSILE")};
        if (ch == null) { // Existing aircraft self-defence is not a campaign SAM receiver.
            com.yourname.radaraddon.radar.SensorPlatform.ingest(l,origin,range);
            var hit=com.yourname.radaraddon.sensor.SensorCore.query(q).spanOf(-31);
            return hit!=null && (hit.pdPass||hit.pd>=.28);
        }
        var d=CampaignSavedData.get(l);
        double burn=aperture==4 ? range*d.config.get("tor_burn_ratio") : CampaignSamRules.burn(d.config,false);
        q.receiverJamScale=com.yourname.radaraddon.ew.EwBurnThrough.radarNoise(origin,p,v,burn);
        com.yourname.radaraddon.radar.SensorPlatform.ingest(l,origin,range);
        long originShip=com.yourname.radaraddon.combat.IncomingMunitionFilter.resolveLaunchShip(l,e);
        return CampaignSamRadar.receive(l,d,ch,receiver,0,-31,originShip,origin,
                com.yourname.radaraddon.sensor.SensorCore.query(q),range,q.receiverJamScale,false,aperture==4);
    }
    public static void clear(ServerLevel l){SHOTS.remove(l);}
    /** Cancel hostile saved shots even before the runtime map has been hydrated. Player shots (source 0) survive. */
    public static Set<UUID> cancelSavedEnemyShots(CampaignSavedData d){
        Set<UUID> ids=new HashSet<>();
        for(var it=d.shots.entrySet().iterator();it.hasNext();){var row=it.next();if(row.getValue().getLong("source")==0)continue;
            ids.add(row.getKey());it.remove();d.impacts.put(row.getKey(),d.clock);}
        if(!ids.isEmpty())d.setDirty();return ids;
    }
    static void cancelEnemyShots(ServerLevel l,CampaignSavedData d){
        Set<UUID> ids=cancelSavedEnemyShots(d);Map<UUID,CampaignShot> map=SHOTS.get(l);
        if(map!=null)for(var it=map.entrySet().iterator();it.hasNext();){var row=it.next();if(row.getValue().source==0)continue;
            CampaignShot shot=row.getValue();ids.add(row.getKey());shot.ended=true;if(shot.shell!=null)shot.shell.discard();it.remove();}
        for(UUID id:ids){d.shots.remove(id);d.impacts.put(id,d.clock);ActiveMissileIndex.remove(l,id);AmmoChunkLeases.release(l,id);WeaponFlightChunkSupport.forget(l,id);}
        if(!ids.isEmpty())d.setDirty();
    }
    public static Collection<CampaignShot> shots(ServerLevel l){return SHOTS.getOrDefault(l,Map.of()).values();}
    public static Entity resolve(ServerLevel l,UUID id){CampaignShot s=SHOTS.getOrDefault(l,Map.of()).get(id);if(s==null||s.ended||s.shell==null||s.shell.isRemoved())return null;
        CampaignSavedData d=CampaignSavedData.get(l);return d.enabled&&!d.paused?s.shell:null;} // a frozen (paused/disabled) shot is not an inbound threat
    /** Logical campaign shots plus any indexed real missile (player or native) near the point. */
    public static boolean engagedNear(ServerLevel l,Vec3 p,double radius){return shots(l).stream().anyMatch(s->!s.ended&&s.pos.distanceToSqr(p)<radius*radius)||ActiveMissileIndex.anyWithin(l,p,radius);}
    public static boolean adopt(ServerLevel l,Entity e){
        var map=loadShots(l);if(map.containsKey(e.getUUID())||CampaignSavedData.get(l).impacts.containsKey(e.getUUID())){if(e.isAddedToWorld())e.discard();WeaponFlightChunkSupport.forget(l,e.getUUID());return true;}if(map.size()>=256)return false;
        // Launch point must be in the snapshot: NavalWarhead's safety check otherwise records the impact point as the launch point and never detonates.
        if(!e.isAddedToWorld())BreadMissileVsSafety.rememberLaunchContext(e); // campaign-created rounds only; a player missile adopted mid-flight already has its own
        CampaignSavedData d=CampaignSavedData.get(l);CampaignShot s=new CampaignShot(e);
        CampaignUnit shooter=CampaignRuntime.unit(l,s.source);
        if(shooter!=null&&CampaignPacCycle.launcher(shooter.kind)&&CampaignPacCycle.manages(d.nodes.get(shooter.node)))s.pacNode=shooter.node;
        if(shooter!=null&&shooter.kind==CampaignKind.TOR)s.torShot=true;
        if (shooter!=null && CampaignPacCycle.launcher(shooter.kind) && s.target!=0) {
            var radar=CampaignRuntime.component(d,d.nodes.get(shooter.node),CampaignKind.RADAR);
            if (radar!=null) {
                var echo=CampaignSamRadar.channel(radar,s.target);
                if(echo.fresh(d.clock))echo.remember(s);
            }
        }
        CampaignUnit victim=CampaignRuntime.unit(l,s.target);if(victim!=null){s.target=victim.contact;s.entityData.getCompound("ForgeData").putLong("target_ship",s.target);}s.shell=EntityType.loadEntityRecursive(s.entityData.copy(),l,x->x);if(s.shell==null)return false;s.shell.setUUID(s.id);
        s.shell.getPersistentData().putBoolean("CampaignLogical",true);map.put(s.id,s);d.shots.put(s.id,s.save());d.setDirty();
        // Count only a new entry. Duplicate adoptions and restored saves are not launches.
        CombatPerfProbe.count(e.isAddedToWorld() ? CombatPerfProbe.CAMPAIGN_MOVED : CombatPerfProbe.CAMPAIGN_NEW);
        if(e.isAddedToWorld()){e.getPersistentData().putBoolean("CampaignTransfer",true);e.discard();}WeaponFlightChunkSupport.forget(l,e.getUUID());return true;
    }
    static boolean isOurs(Entity e){return FleetRound.of(e)!=null||BreadMissileVsSafety.isRadaraddonEntity(e);}
    /** Preserve the receiving station’s timestamp even on the first flight tick. */
    static void seedTrack(ServerLevel l,UUID id,CampaignSamRadar.Channel echo) {
        CampaignShot shot=loadShots(l).get(id);
        if(shot!=null)echo.remember(shot);
    }
    static void seedTrack(ServerLevel l,UUID id,Vec3 aim,long clock){CampaignShot s=loadShots(l).get(id);if(s!=null&&aim!=null){s.track=aim;s.trackAt=clock;}}
    /** 制导丢失超过这么多 tick：战役防空弹空中自毁（只有特效，不炸方块）。 */
    static final int BLIND_LIMIT=60,ASM_BLIND_LIMIT=400,INTERCEPT_GRACE=10;
    private static Map<UUID,CampaignShot> loadShots(ServerLevel l){
        Map<UUID,CampaignShot> map=SHOTS.get(l);if(map!=null)return map;
        CampaignSavedData d=CampaignSavedData.get(l);map=new LinkedHashMap<>();
        for(var row:new ArrayList<>(d.shots.entrySet()))try{
            CampaignShot shot=CampaignShot.load(l,row.getValue());
            // An in-flight missile from an older save had no explicit PAC node ID.
            CampaignUnit shooter=CampaignRuntime.unit(l,shot.source);
            if(shot.pacNode<0&&shooter!=null&&CampaignPacCycle.launcher(shooter.kind)&&CampaignPacCycle.manages(d.nodes.get(shooter.node)))shot.pacNode=shooter.node;
            if(shooter!=null&&shooter.kind==CampaignKind.TOR)shot.torShot=true;
            map.put(row.getKey(),shot);
        }catch(RuntimeException bad){d.unread.add(row.getValue().copy());d.shots.remove(row.getKey());d.setDirty();com.yourname.radaraddon.RadarAddonMod.LOGGER.error("Campaign shot {} quarantined",row.getKey(),bad);}
        SHOTS.put(l,map);return map;
    }
    public static void tick(ServerLevel l,CampaignSavedData d){
        Map<UUID,CampaignShot> map=loadShots(l);
        // Adopt only missiles actually launched at a campaign identity. Ordinary combat keeps its existing owner.
        List<Entity> transfers=new ArrayList<>();WeaponFlightChunkSupport.forEachAlive(l,e->{long id=e.getPersistentData().getLong("target_ship");CampaignUnit victim=CampaignRuntime.unit(l,id);
            // Only rounds at a virtual unit (a live one is a real VS ship and takes real hits); only this mod's munitions (forEntity never returns null).
            if(victim!=null&&victim.alive()&&!victim.live()&&!com.yourname.radaraddon.guidance.ir.IrSeekerFlight.owns(e)&&!com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(e)&&e instanceof Projectile&&isOurs(e))transfers.add(e);});transfers.forEach(e->adopt(l,e));
        if(map.isEmpty())return;
        long started=CombatPerfProbe.start();
        int steps=0;
        AmmoBaseHeightService.setEnabled(true);AmmoBaseHeightService.prepare(l);AmmoBaseHeightService.drain(l);
        for(CampaignShot s:new ArrayList<>(map.values()))if(!s.ended){steps++;step(l,d,s);}
        for(CampaignShot s:new ArrayList<>(map.values()))if(s.ended){map.remove(s.id);d.shots.remove(s.id);d.setDirty();ActiveMissileIndex.remove(l,s.id);AmmoChunkLeases.release(l,s.id);}
        else if(d.clock%20==0){d.shots.put(s.id,s.save());d.setDirty();}
        if(started!=0L){
            CombatPerfProbe.add(CombatPerfProbe.CAMPAIGN_STEPS,steps);
            CombatPerfProbe.end(CombatPerfProbe.CAMPAIGN_NS,started);
        }
    }
    private static void step(ServerLevel l,CampaignSavedData d,CampaignShot s){
        Entity e=s.shell;if(s.impactPending){worldImpact(l,d,s);return;}
        if(e.isRemoved()){s.ended=true;return;} // killed by CIWS/APS/airburst (they discard the resolved shell)
        e.setPos(s.pos);e.setDeltaMovement(s.vel);e.tickCount=(int)s.age;
        var profile=MissileFlightProfiles.forEntity(e);if(profile==null||s.age>profile.burnTicks()+600){s.ended=true;return;}
        Vec3 aim=null,targetVelocity=Vec3.ZERO;CampaignUnit target=CampaignRuntime.unit(l,s.target);
        LiftFlight lift=target==null && s.source!=0?CampaignLift.track(l,s.target):null;
        // BAL1: a player's round at a virtual campaign aircraft uses the pm_* feel (decoy roll, body fuze); everything else stays LEGACY.
        PlayerAirFeel feel=s.source==0&&target!=null&&PlayerAirFeel.aircraft(target.kind)?d.config.playerAirFeel():PlayerAirFeel.LEGACY;
        CampaignUnit launcher=CampaignRuntime.unit(l,s.source);CampaignNode node=launcher==null?null:d.nodes.get(launcher.node);CampaignUnit radar=CampaignRuntime.component(d,node,CampaignKind.RADAR);
        // Do not carry a queued/intercepting shot through a capture, IFF change or beaching.
        if (launcher != null && (CampaignPacCycle.launcher(launcher.kind) || launcher.kind == CampaignKind.TOR
                || launcher.kind == CampaignKind.ASM)) {
            CampaignUnit sensor = launcher.kind == CampaignKind.TOR || radar == null ? launcher : radar;
            if (node == null || node.occupied >= 0 || s.target != 0 &&
                    (CampaignIff.protectedHull(l,d,CampaignIff.station(l,sensor),s.target)
                    || launcher.kind == CampaignKind.ASM && !com.yourname.radaraddon.combat.NavalTargets.surface(l,s.target))) {
                s.ended=true;return;
            }
        }
        if(s.source==0&&s.target!=0&&target!=null&&!target.alive()){s.ended=true;return;} // adopted player round whose virtual target already died
        boolean sam=CampaignSamRadar.sam(s,launcher);
        if(s.intercept!=null){Entity incoming=ActiveMissileIndex.resolve(l,s.intercept);
            // Target gone (hit by another interceptor, impacted): free the launcher. A few ticks of grace for a missile crossing into an unloaded chunk.
            boolean incomingAlive=incoming!=null&&incoming.isAlive()&&!incoming.isRemoved();
            if (incomingAlive && radar != null && !CampaignIff.interceptable(l,radar,incoming)) {s.ended=true;return;}
            if(!incomingAlive){if(++s.lostIncoming>INTERCEPT_GRACE){selfDestruct(l,s);return;}}else s.lostIncoming=0;
            if(incomingAlive && !s.pacReleased && d.clock>=s.nextSamCheck){
                s.nextSamCheck=d.clock+CampaignSamRules.SAMPLE;
                if(CampaignSamRules.canGoActive(s.torShot,FleetRound.of(e)==FleetRound.PAC3_MSE,
                        s.pos.distanceToSqr(MunitionKinematics.worldPos(incoming)))){
                    if(s.seeker==null)s.seeker=new CampaignSamRadar.Channel();
                    if(missileSeen(l,s.pos,Math.toDegrees(Math.atan2(s.body.z,s.body.x)),40,
                            CampaignSamRules.TERMINAL,4,incoming,s.seeker,s.id.getLeastSignificantBits())){
                        s.samActive=true;
                        s.seeker.remember(s);
                    }
                }
                if(!s.samActive){
                    var echo=incomingEcho(l,radar,incoming,CampaignSamRules.coast(d.clock,s.trackAt,d.config.ticks("sam_coast_seconds")));
                    if(echo!=null)echo.remember(s);
                }
            }
            aim=CampaignSamRadar.extrapolate(s,d.clock,d.config.ticks("sam_coast_seconds"));
            targetVelocity=s.trackVelocity;
        }
        else if(sam){
            // SAMs never fall through to air-to-air, lift, IR, or true VS position guidance.
            aim=CampaignSamRadar.guide(l,d,s,launcher,node,radar,lift);
            targetVelocity=s.trackVelocity;
        }
        else if(lift!=null && launcher!=null){
            boolean illuminated=node!=null && node.lockShip==lift.contact && radar!=null && radar.alive() && radar.radiating;
            boolean fighter=launcher.alive() && launcher.kind==CampaignKind.FIGHTER && launcher.radiating;
            boolean terminal=FleetRound.of(e)==CampaignShell.AAM
                    && s.pos.distanceToSqr(lift.position)<AAM_SEEKER*AAM_SEEKER;
            if(illuminated || fighter || terminal){aim=lift.position;targetVelocity=lift.velocity;}
        }
        else if(target!=null&&target.alive()){
            if(AntiRadiationHelper.isArm(e)){
                var arm=com.yourname.radaraddon.guidance.EmitterWatch.ensureArm(l,e,com.yourname.radaraddon.guidance.GuidanceContract.fromEntity(e));
                var emitter=AntiRadiationHelper.getEmitterBlockPos(e);
                if(arm.guiding()&&emitter!=null)aim=com.yourname.radaraddon.guidance.ArmSeeker.perceivedAim(l,e,emitter);
            }
            else{aim=CampaignIntel.observedAim(l,s.owner,target.contact);if(s.pos.distanceToSqr(target.pos)<1200*1200&&com.yourname.radaraddon.radar.SensorScanOps.pitbullSees(l,s.pos,s.body,60,1400,target.contact,e))aim=target.pos;}
            if(!AntiRadiationHelper.isArm(e)||!com.yourname.radaraddon.guidance.ArmSeeker.frozen(e))
                targetVelocity=CampaignIntel.observedVelocity(l,s.owner,target.contact);
            // Evasion and decoys need the target's own sensor to have detected this missile.
            if(s.pos.distanceToSqr(target.pos)<1800*1800&&d.clock%20==0&&target.radiating&&canDetectMissile(l,target,e)){target.lastThreat=d.clock;if(target.decoys>0&&target.skill>.45&&d.clock%80==0){target.decoys--;if(feel.decoyBreaks(s.id.getLeastSignificantBits(),d.clock)){s.decoyUntil=d.clock+Math.round(20+target.skill*30);aim=null;}}}
            ServerPlayer owner=s.owner==null?null:l.getServer().getPlayerList().getPlayer(s.owner);if(owner!=null&&target.hostile==null)CampaignRuntime.engage(l,d,target,owner,false);
        }else if(s.target!=0&&s.source!=0){
            Object ship=VsPhysics.shipById(l,s.target);Vec3 actual=ship==null?null:VsPhysics.worldPos(ship);
            // Air-launched by a campaign shell (user 10-22): midcourse on the launching aircraft's own fresh track (datalink),
            // then the round's active seeker; fire-and-forget once it has seen the hull.
            if(actual!=null&&launcher!=null&&launcher.kind.mobile()&&FleetRound.of(e)!=null&&FleetRound.of(e).airToAir()){
                if(launcher.alive()&&d.clock-launcher.trackSeen<=80){aim=actual;targetVelocity=VsPhysics.pointVelocity(ship,actual);}
                if(s.pos.distanceToSqr(actual)<AAM_SEEKER*AAM_SEEKER&&com.yourname.radaraddon.radar.SensorScanOps.pitbullSees(l,s.pos,s.body,60,AAM_SEEKER,s.target,e)){aim=actual;targetVelocity=VsPhysics.pointVelocity(ship,actual);}
            }
            // Anti-ship midcourse: the battery's fire-control track, fed by any campaign sensor in its zone (datalink), refreshed every 10 ticks.
            // The seeker aims at the hull above the waterline: the ship's centre of mass sits at/below the sea, and a dive at it hit the water ~40 m short.
            if(FleetRound.of(e)==FleetRound.ONIKS)aim=antiShipAim(l,d,s,e,d.clock%10==0?CampaignBases.track(l,d,node,s.target):null,ship,hullPoint(l,ship,actual));
        }else if(s.targetPlayer!=null&&s.source!=0){ // a person in the air (elytra / flying), not aboard a VS vehicle
            ServerPlayer p=l.getServer().getPlayerList().getPlayer(s.targetPlayer);
            if(p!=null&&p.serverLevel()==l&&p.isAlive()){Vec3 actual=CampaignIntel.playerPos(p).add(0,1,0);
                if(!s.torShot && FleetRound.of(e)==CampaignShell.AAM && s.pos.distanceToSqr(actual)<AAM_SEEKER*AAM_SEEKER
                        && com.yourname.radaraddon.radar.SensorScanOps.irClear(l,s.pos,actual)){
                    aim=actual;
                    targetVelocity=p.getDeltaMovement().scale(20);
                }
            }
        }
        if(!sam&&d.clock<s.decoyUntil)aim=null;
        // A PAC missile is released from its node's one-shot slot only after 200 consecutive unguided ticks.
        // Once released, it may not reacquire guidance and become a second guided round alongside the next shot.
        if(s.pacNode>=0){
            if(s.pacReleased)aim=null;
            else{
                s.pacUnguidedTicks=CampaignSamRules.lostTicks(s.pacUnguidedTicks,d.clock,s.trackAt);
                if(s.pacUnguidedTicks>=CampaignPacCycle.UNGUIDED_RELEASE_TICKS)s.pacReleased=true;
            }
        }
        // Tor shares the 200-tick uninterrupted guidance-loss rule, but its slot is per launch VEHICLE.
        if(s.torShot){
            if(s.torReleased)aim=null; // a released, unguided round cannot reacquire and overlap the next guided shot
            else{
                s.torUnguidedTicks=CampaignSamRules.lostTicks(s.torUnguidedTicks,d.clock,s.trackAt);
                if(s.torUnguidedTicks>=CampaignPacCycle.UNGUIDED_RELEASE_TICKS)s.torReleased=true;
            }
        }
        // The generic 3-second blind self-destruct must not bypass the 10-second PAC/Tor fire gates.
        if(s.source!=0&&s.age>40){
            s.blind=aim==null?s.blind+1:0;
            int limit=s.pacNode>=0||s.torShot?CampaignPacCycle.UNGUIDED_RELEASE_TICKS+20:FleetRound.of(e)==FleetRound.ONIKS?ASM_BLIND_LIMIT:BLIND_LIMIT;
            if(s.blind>limit){selfDestruct(l,s);return;}
        }
        double distance=aim==null?1e9:s.pos.distanceTo(aim);
        Vec3 desired;
        if(aim!=null && AntiRadiationHelper.isArm(e) && com.yourname.radaraddon.guidance.ArmSeeker.modern(e)) {
            // Detached shell owns no tick. Use only the same course command as the live fleet entity.
            desired=com.yourname.radaraddon.fleet.FleetRadarGuidance.direction(e,aim,targetVelocity);
            if(desired==null)desired=s.body;
        } else desired=aim==null?s.body:MissileGuidanceSystem.computeInterceptPoint(s.pos,Math.max(15,s.vel.length()*20),aim,targetVelocity).subtract(s.pos).normalize();
        if(aim!=null&&FleetRound.of(e)==FleetRound.ONIKS){desired=asmSteer(s,desired);if(s.missed>=0&&s.age-s.missed>ASM_MISS_FUSE){selfDestruct(l,s);return;}}
        FlightSample f=new FlightSample();f.uuidMost=s.id.getMostSignificantBits();f.uuidLeast=s.id.getLeastSignificantBits();f.gameTime=l.getGameTime();f.px=s.pos.x;f.py=s.pos.y;f.pz=s.pos.z;f.vx=s.vel.x;f.vy=s.vel.y;f.vz=s.vel.z;f.bodyX=s.body.x;f.bodyY=s.body.y;f.bodyZ=s.body.z;f.desiredX=desired.x;f.desiredY=desired.y;f.desiredZ=desired.z;
        f.engineTicks=(int)s.age;f.powered=s.age<profile.burnTicks();f.thrustPerTick=profile.thrustPerTick();f.boostTicks=profile.boostTicks();f.burnTicks=profile.burnTicks();f.boostThrustMultiplier=profile.boostThrustMultiplier();f.maxSpeed=profile.maxSpeed();f.minSpeed=profile.minSpeed();f.poweredDrag=profile.poweredDrag();f.coastDrag=profile.coastDrag();f.turnEnergyLoss=profile.turnEnergyLoss();f.structG=profile.structG(distance<120);f.minControlSpeed=profile.minControlSpeed();f.maxTurnDegPerTick=profile.maxTurnDegPerTick();f.turnScale=1;f.maxDiveAngleDeg=profile.maxDiveAngleDeg();f.overshootRad=Math.PI;f.terminal=distance<120;f.aam=true;f.ai=s.source!=0;f.gravity=profile.useGravity()||!f.powered;f.distAim=distance;f.aero=true;f.maxAoADeg=20;f.dragCoeff=profile.dragCoeff();f.inducedCoeff=profile.inducedCoeff();
        // Campaign P-800 (user 10-19: chased forever, pulled 180° reversals): slower actuator, lower g, more turn drag. Real kernel sim: a 180°
        // reversal took 2.2 s at full speed, now 4.2 s ending near half speed; still hits a 1 b/t ship from 18° off, misses a crossing/passed
        // aircraft. Campaign rounds only: the player's ship-launched P-800 keeps its profile (short-range VLS shots need the agility).
        if(s.source!=0&&FleetRound.of(e)==FleetRound.ONIKS){f.maxTurnDegPerTick=ASM_TURN_DEG;f.structG=distance<120?ASM_G_TERMINAL:ASM_G;f.turnEnergyLoss=ASM_TURN_LOSS;f.inducedCoeff=ASM_INDUCED;}
        FlightWrite w=FlightCore.integrateNow(MissileTuning.sample(e,f));Vec3 v=new Vec3(w.vx,w.vy,w.vz),next=s.pos.add(v);
        // v is blocks/tick. Prefetch once in blocks/second; the compatibility query assumes 1/80s substeps.
        AmmoBaseHeightService.prefetch(l,s.pos,v.scale(20));TerrainResult terrain=AmmoTerrainProvider.queryFlightPrepared(l,s.pos,next,BreadMissileVsSafety.launchShipId(e),true,null);
        if(terrain.confidence()==TerrainConfidence.UNKNOWN||terrain.waitReason()!=TerrainWaitReason.NONE){
            for(var cp:terrain.requiredChunks())AmmoChunkLeases.request(l,s.id,cp,LeasePurpose.COLLISION);if(++s.waitTicks>200)s.ended=true;return;
        }

        // The first ticks off the rail ignore the node's own launcher structure (a round leaving a canister starts inside its collision box).
        boolean terrainHit=terrain.hasHit()&&terrain.exact()&&!(s.age<OWN_GRACE&&ownBlock(l,terrain.hit().location(),v));
        // Campaign rounds never collide with campaign units (no fratricide); player rounds hit virtual units.
        CampaignContact contact=s.source!=0?null:CampaignCollision.trace(l,s.pos,next,s.source);
        if(contact!=null&&(!terrainHit||s.pos.distanceToSqr(contact.point())<s.pos.distanceToSqr(terrain.hit().location()))){
            TerrainResult exact=AmmoTerrainProvider.queryFlightPrepared(l,s.pos,contact.point(),BreadMissileVsSafety.launchShipId(e),false,null);
            if(!exact.exact()){for(var cp:exact.requiredChunks())AmmoChunkLeases.request(l,s.id,cp,LeasePurpose.COLLISION);if(++s.waitTicks>200)s.ended=true;return;}
            if(exact.hasHit()){s.pos=exact.hit().location();impact(l,d,s,null);return;} // terrain in front of the unit: the hill takes it
            s.pos=contact.point();impact(l,d,s,contact.unit());return;
        }
        // Swept segment, not an endpoint test: high speed tuning must not tunnel through aircraft or missiles.
        Vec3 physicalTarget=target!=null&&target.alive()?target.pos:null,fuzeVelocity=targetVelocity;
        if(s.intercept!=null){Entity incoming=ActiveMissileIndex.resolve(l,s.intercept);if(incoming!=null&&!incoming.isRemoved()){physicalTarget=MunitionKinematics.worldPos(incoming);fuzeVelocity=MunitionKinematics.worldDelta(incoming).scale(20);}}
        else if(s.targetPlayer!=null){ServerPlayer p=l.getServer().getPlayerList().getPlayer(s.targetPlayer);if(p!=null&&p.serverLevel()==l&&p.isAlive())physicalTarget=CampaignIntel.playerPos(p).add(0,1,0);}
        else if(lift!=null){physicalTarget=lift.position;fuzeVelocity=lift.velocity;}
        else if(target==null&&s.target!=0){Object ship=VsPhysics.shipById(l,s.target);if(ship!=null)physicalTarget=VsPhysics.worldPos(ship);}
        if(physicalTarget!=null){Vec3 actual=physicalTarget;double radius=s.intercept!=null?4:s.targetPlayer!=null?PERSON_FUSE:target==null?5:Math.max(3,target.kind.dy*.55);
            // Proximity fuse against a player vehicle measures to its hull box, not its centre (a wing-tip pass used to be a clean miss).
            long physicalShip=lift==null?s.target:lift.plane==null?0:lift.plane.id();
            net.minecraft.world.phys.AABB hull=null;if(s.intercept==null&&s.targetPlayer==null&&target==null&&physicalShip!=0){Object ts=VsPhysics.shipById(l,physicalShip);hull=ts==null?null:VsPhysics.worldBounds(ts);}
            double tHit=hull!=null?segmentToBox(s.pos,next,hull,FleetRound.of(e)==FleetRound.ONIKS?ASM_FUSE:SHIP_FUSE)
                // BAL1: the old player fuze measured 3 blocks to the aircraft's centre (a 12x4x15 airframe) on the player's intel velocity;
                // now the whole tick is swept in the unit's frame with its true motion and measured to the same body box contact uses.
                :feel.on&&s.intercept==null&&s.targetPlayer==null?CampaignAirFuze.bodyPass(s.pos,next,actual,target.vel.scale(.05),target.kind.dx,target.kind.dy,target.kind.dz,feel.fuze)
                :segmentT(s.pos.subtract(actual),next.subtract(actual.add(fuzeVelocity.scale(.05))),radius);
            // MF-1 (user 10-25 "ai的导弹总是提前引爆 导致伤害不了玩家载具"): the box test burst every round on the 6-block shell round the ship's
            // world AABB (mostly air on a turned hull), out of reach of its 5-10 power warhead. Inside that shell, go off on the real hull
            // (direct voxel hit, or the hull within SHIP_FUSE of the shell point / segment end); no hull in reach: keep flying.
            Vec3 hullAt=null;
            if(hull!=null&&tHit>=0&&FleetRound.of(e)!=FleetRound.ONIKS){
                var direct=com.yourname.radaraddon.vs2.ShipAimContact.raycast(l,physicalShip,s.pos,next);
                hullAt=direct!=null?direct.worldLocation():null;
                for(double tq:new double[]{tHit,1}){if(hullAt!=null)break;
                    Vec3 q=s.pos.add(next.subtract(s.pos).scale(tq));hullAt=com.yourname.radaraddon.vs2.ShipHullRange.contactToward(l,physicalShip,q,SHIP_FUSE);}
                if(hullAt==null)tHit=-1;
                else{Vec3 seg=next.subtract(s.pos);double len2=seg.lengthSqr();tHit=len2<1e-9?0:Math.max(0,Math.min(1,hullAt.subtract(s.pos).dot(seg)/len2));
                    Vec3 back=s.pos.subtract(hullAt);if(back.lengthSqr()>1e-6)hullAt=hullAt.add(back.normalize().scale(.5));} // just outside the plating
            }
            // The earlier of fuze and terrain wins (a low pass used to hit the ground first even with the target right there).
            double tTerrain=terrainHit?s.pos.distanceTo(terrain.hit().location())/Math.max(1e-6,v.length()):2;
            if(tHit>=0&&tHit<=tTerrain){Vec3 burst=hullAt!=null?hullAt:s.pos.add(next.subtract(s.pos).scale(tHit)); // burst at the point of closest approach (on the hull for a player ship)
                TerrainResult confirmation=AmmoTerrainProvider.queryFlightPrepared(l,s.pos,burst,BreadMissileVsSafety.launchShipId(e),false,null);
                if(!confirmation.exact()){for(var cp:confirmation.requiredChunks())AmmoChunkLeases.request(l,s.id,cp,LeasePurpose.COLLISION);if(++s.waitTicks>200)s.ended=true;return;}
                if(confirmation.hasHit()&&!(s.age<OWN_GRACE&&ownBlock(l,confirmation.hit().location(),v))){s.pos=confirmation.hit().location();impact(l,d,s,null);return;}
                s.pos=burst;if(FleetRound.of(e)==FleetRound.ONIKS&&v.lengthSqr()>1e-6)s.pos=burst.add(v.normalize().scale(1.5)); // anti-ship: the warhead goes off in the hull
                if(s.intercept!=null){killIncoming(l,s.intercept);proximityKill(l,s,actual,radar);s.ended=true;
                }else if(lift!=null && lift.plane==null){
                    s.ended=true;
                    if(d.impacts.putIfAbsent(s.id,d.clock)==null){
                        lift.destroy(l);d.setDirty();
                        com.yourname.radaraddon.munitions.WeaponSpectacle.broadcast(l,s.pos.x,s.pos.y,s.pos.z,
                                com.yourname.radaraddon.munitions.WeaponSpectacle.SMALL,1f);
                    }
                }else impact(l,d,s,target);return;
            }
        }
        if(terrainHit){s.pos=terrain.hit().location();impact(l,d,s,null);return;}
        s.waitTicks=0;s.age++;s.vel=v;s.body=new Vec3(w.bodyX,w.bodyY,w.bodyZ).normalize();s.pos=next;e.setPos(next);e.setDeltaMovement(v);e.setYRot((float)Math.toDegrees(Math.atan2(v.x,v.z)));e.setXRot((float)Math.toDegrees(Math.atan2(v.y,Math.hypot(v.x,v.z))));ActiveMissileIndex.put(l,s.id,next);
    }
    /** 离轨后这么多 tick 内忽略自家节点的结构方块。 */
    static final int OWN_GRACE=20;
    static boolean ownBlock(ServerLevel l,Vec3 hit,Vec3 v){Vec3 into=v.lengthSqr()<1e-9?hit:hit.add(v.normalize().scale(.05));return CampaignBases.at(l,net.minecraft.core.BlockPos.containing(into))!=null;}
    static double bearing(Vec3 from,Vec3 to){return Math.toDegrees(Math.atan2(to.z-from.z,to.x-from.x));}
    /** 空中自毁：只放特效、不炸方块、不算命中。 */
    static void selfDestruct(ServerLevel l,CampaignShot s){
        if(s.pacNode>=0)com.yourname.radaraddon.debug.CombatPerfProbe.count(com.yourname.radaraddon.debug.CombatPerfProbe.PAC_SELF_DESTRUCTS);
        s.ended=true;com.yourname.radaraddon.munitions.WeaponSpectacle.broadcast(l,s.pos.x,s.pos.y,s.pos.z,com.yourname.radaraddon.munitions.WeaponSpectacle.SMALL,1f);}
    /** Proximity fuze: a second incoming missile flying close to the intercepted one can die in the same blast (at most one extra). */
    public static final double PROXIMITY_KILL=12;
    public static double proximityKillChance(double distance){return distance>=PROXIMITY_KILL||!Double.isFinite(distance)?0:1-Math.max(0,distance)/PROXIMITY_KILL;}
    private static void proximityKill(ServerLevel l,CampaignShot s,Vec3 at,CampaignUnit radar){
        for(var snap:ActiveMissileIndex.query(l,at,PROXIMITY_KILL)){
            if(snap.id().equals(s.intercept)||snap.id().equals(s.id))continue;
            Entity e=ActiveMissileIndex.resolve(l,snap.id());if(!CampaignIff.interceptable(l,radar,e))continue;
            double chance=proximityKillChance(MunitionKinematics.worldPos(e).distanceTo(at));
            if(new Random(s.id.getLeastSignificantBits()^snap.id().getMostSignificantBits()).nextDouble()<chance){killIncoming(l,snap.id());return;}
        }
    }
    private static void killIncoming(ServerLevel l,UUID id){
        CampaignShot other=SHOTS.getOrDefault(l,Map.of()).get(id);if(other!=null){other.ended=true;return;}
        Entity incoming=ActiveMissileIndex.resolve(l,id);if(incoming==null)return;
        var rt=com.yourname.radaraddon.munition.runtime.MunitionRuntime.find(l);if(rt!=null&&com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(incoming))rt.campaignIntercept(id);
        else{MissileChaseChunkSupport.notifyDestroyed(l,incoming.getId());incoming.discard();ActiveMissileIndex.remove(l,id);}
    }
    /** 岸舰导弹：雷达有更新就记下目标位置（中段惯导飞向最后已知点），末段 2500 格内弹上雷达自己找船；巡航段贴海飞行。 */
    public static final double ASM_SEEKER_RANGE=2500,ASM_SEEKER_CONE=45,ASM_SKIM_ABOVE_SEA=8,ASM_TERMINAL=1200;
    /** 末段跃升（用户 10-19：末端贴海冲向水线时坠海）：进入末段先爬到目标点上方 ASM_POPUP 格，水平距离 ASM_DIVE 内再俯冲扎进船体。 */
    public static final double ASM_POPUP=60,ASM_DIVE=320;
    private static Vec3 antiShipAim(ServerLevel l,CampaignSavedData d,CampaignShot s,Entity e,Vec3 radarAim,Object ship,Vec3 actual){
        Vec3 aim=radarAim;
        if(aim!=null){s.track=aim;s.trackAt=d.clock;}
        else if(s.trackAt>-1000)aim=s.track;
        if(actual!=null&&s.pos.distanceToSqr(actual)<ASM_SEEKER_RANGE*ASM_SEEKER_RANGE&&com.yourname.radaraddon.radar.SensorScanOps.pitbullSees(l,s.pos,s.body,ASM_SEEKER_CONE,ASM_SEEKER_RANGE,s.target,e)){
            aim=actual;s.track=actual;s.trackAt=d.clock;
        }
        if(aim==null)return null;
        // Over chunks nobody has loaded the terrain provider has no usable approximation at skim height and would load every chunk on the way:
        // cruise ASM_UNLOADED_LIFT higher there and only drop to the sea where chunks are loaded (near players and the target).
        if(Double.isNaN(s.cruiseFloor)||d.clock-s.cruiseAt>=10){Vec3 to=aim.subtract(s.pos);double floor=CampaignTerrain.floorAhead(l,s.pos,to);
            s.cruiseFloor=floor;s.cruiseLift=CampaignTerrain.loadedAhead(l,s.pos,to)?0:ASM_UNLOADED_LIFT;s.cruiseAt=d.clock;}
        Vec3 point=skim(aim,s.pos,l.getSeaLevel(),s.age,s.cruiseFloor,e.getPersistentData().getInt("CampaignLane"),TrunkFlightEnvelope.net(l));
        return Math.hypot(aim.x-s.pos.x,aim.z-s.pos.z)<=ASM_TERMINAL?point:point.add(0,s.cruiseLift,0); // cruise gets the unloaded-chunk lift once
    }
    /** 战役 P-800 机动：舵速（°/tick）、中段/末段可用过载、转弯速度损失、诱导阻力（用户 10-19：转弯阻力）。 */
    public static final double ASM_TURN_DEG=1.2,ASM_G=45,ASM_G_TERMINAL=50,ASM_TURN_LOSS=.03,ASM_INDUCED=.006;
    /** 过头角：离轨 ASM_OVERSHOOT_AGE（8 秒，垂直发射已改平）后目标偏出这么多度就不再掉头，ASM_MISS_FUSE 后自毁。 */
    public static final double ASM_OVERSHOOT_DEG=60,ASM_TRIM_GAIN=.05,ASM_TRIM_MAX_DEG=15;public static final long ASM_OVERSHOOT_AGE=160,ASM_MISS_FUSE=60;
    /**
     * P-800 转向：①过头——目标偏出 ASM_OVERSHOOT_DEG 就保持直飞，3 秒内没回到视场就空中自毁，不再 180° 拧回来；
     * ②积分俯仰配平——按"想要的俯仰 − 实际速度俯仰"累积抬头量，抵消内核动力段的重力下沉（模拟：原来巡航比瞄准点低约 20 格）。
     */
    static Vec3 asmSteer(CampaignShot s,Vec3 desired){
        double speed=s.vel.length();if(speed<1e-6||s.age<=40)return desired;Vec3 heading=s.vel.scale(1/speed);
        if(s.age>ASM_OVERSHOOT_AGE&&Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,heading.dot(desired)))))>ASM_OVERSHOOT_DEG){if(s.missed<0)s.missed=s.age;return heading;}
        s.missed=-1;
        double want=Math.asin(Math.max(-1,Math.min(1,desired.y))),have=Math.asin(Math.max(-1,Math.min(1,heading.y)));
        s.pitchTrim=Math.max(0,Math.min(Math.toRadians(ASM_TRIM_MAX_DEG),s.pitchTrim+(want-have)*ASM_TRIM_GAIN));
        double flat=Math.hypot(desired.x,desired.z);if(flat<1e-6)return desired;double pitch=Math.min(Math.toRadians(89),want+s.pitchTrim);
        return new Vec3(desired.x/flat*Math.cos(pitch),Math.sin(pitch),desired.z/flat*Math.cos(pitch));
    }
    /** 船体水线以上的中点（世界包围盒）；取不到包围盒时用船心但不低于海面 +2。 */
    static Vec3 hullPoint(ServerLevel l,Object ship,Vec3 actual){
        if(actual==null)return null;var box=VsPhysics.worldBounds(ship);double sea=l.getSeaLevel();
        if(box==null||!Double.isFinite(box.maxY))return new Vec3(actual.x,Math.max(actual.y,sea+2),actual.z);
        double low=Math.max(box.minY,sea+1),y=box.maxY>low?(low+box.maxY)/2:Math.max(actual.y,sea+2);
        return new Vec3(actual.x,y,actual.z);
    }
    /** 陆地上空巡航留的离地高度；前视点距离（中段瞄前方这么远的巡航高度点，而不是几千格外的目标）。 */
    public static final double ASM_TERRAIN_CLEAR=25,ASM_LOOKAHEAD=500,ASM_UNLOADED_LIFT=16;
    /**
     * 中段（离目标水平距离超过 ASM_TERMINAL）：瞄前方 ASM_LOOKAHEAD 处的巡航高度点 —— 海上贴海 8 格，前方有陆地就按最高地表 +25 越过；
     * 爬升段（前 40 tick）不往下压。原来全程瞄"海面 +6"，从内陆阵地发射时一头撞上海岸山体（10-19）。
     * 末段：跃升到目标点上方 ASM_POPUP，ASM_DIVE 内俯冲瞄船体 —— 从上方下来，航迹在命中点之前始终高于海面（原来贴海平飞瞄水线，稍一过冲就入水）。
     */
    public static Vec3 skim(Vec3 aim,Vec3 pos,double seaLevel,long age,double floor){return skim(aim,pos,seaLevel,age,floor,0);}
    /**
     * 齐射分道（用户 10-19：两发一前一后走同一条线，"卡在一起飞"）：lane ±1 的弹瞄目标左/右 ASM_LANE 格的虚拟点，
     * 左道巡航再高 ASM_LANE_RISE、跃升再高 ASM_LANE_POP；偏移在末段线性收拢，俯冲段两发都瞄船体。lane 0 = 单发直飞。
     */
    public static Vec3 skim(Vec3 aim,Vec3 pos,double seaLevel,long age,double floor,int lane){
        return skim(aim,pos,seaLevel,age,floor,lane,ContinentTrunkNet.EMPTY);
    }
    public static Vec3 skim(Vec3 aim,Vec3 pos,double seaLevel,long age,double floor,int lane,ContinentTrunkNet net){
        double dx=aim.x-pos.x,dz=aim.z-pos.z,h=Math.hypot(dx,dz);
        Vec3 hull=aim.y>=seaLevel+2?aim:new Vec3(aim.x,seaLevel+2,aim.z);
        if(h<1)return hull;
        double spread=Integer.signum(lane)*ASM_LANE*Math.max(0,Math.min(1,(h-ASM_DIVE)/(ASM_TERMINAL-ASM_DIVE)));
        double tx=dx-dz/h*spread,tz=dz+dx/h*spread,th=Math.hypot(tx,tz);
        // Look along this missile's own offset lane. A ten-tick terrain memo can skip an entire
        // crossing, so use only the guide's bounded spatial index between terrain updates.
        int top=TrunkFlightEnvelope.ahead(net,pos.x,pos.z,tx,tz,Math.min(1280,th));
        if(h<=ASM_DIVE){
            if(top<=seaLevel+1||h<=40)return hull;
            double ahead=Math.min(96,h);
            return new Vec3(pos.x+tx/th*ahead,Math.max(hull.y,top+1+ASM_TERRAIN_CLEAR),pos.z+tz/th*ahead);
        }
        if(top!=Integer.MIN_VALUE)floor=Double.isFinite(floor)?Math.max(floor,top+1):top+1;
        double cruise=(Double.isFinite(floor)&&floor>seaLevel+1?floor+ASM_TERRAIN_CLEAR:seaLevel+ASM_SKIM_ABOVE_SEA)+(lane<0?ASM_LANE_RISE:0);
        if(h<=ASM_TERMINAL){double ahead=Math.min(ASM_LOOKAHEAD,Math.max(80,h-ASM_DIVE));return new Vec3(pos.x+tx/th*ahead,Math.max(cruise,hull.y+ASM_POPUP+(lane<0?ASM_LANE_POP:0)),pos.z+tz/th*ahead);}
        if(age<40)cruise=Math.max(cruise,pos.y);
        double ahead=Math.min(ASM_LOOKAHEAD,h-ASM_TERMINAL*.5);
        return new Vec3(pos.x+tx/th*ahead,cruise,pos.z+tz/th*ahead);
    }
    public static final double ASM_LANE=150,ASM_LANE_RISE=4,ASM_LANE_POP=15;
    /** 近炸半径：对人 8 格；对玩家载具：进入船体包围盒外 6 格后，真实船体在 6 格内才起爆，爆点贴船（MF-1）。 */
    public static final double PERSON_FUSE=8,SHIP_FUSE=6;
    /** Active seeker reach of a shell-launched air-to-air round (blocks). */
    static final double AAM_SEEKER=1200;
    /** 反舰弹是触发引信：贴到船体（1.5 格内）才爆，爆点在船上而不是 6 格外的水面上（用户 10-19：威力小、提前爆）。 */
    public static final double ASM_FUSE=1.5;
    /** Parameter t in [0,1] of closest approach when the relative segment comes within radius of the origin, else -1. */
    static double segmentT(Vec3 a,Vec3 b,double radius){Vec3 delta=b.subtract(a);double t=delta.lengthSqr()<1e-12?0:Math.max(0,Math.min(1,-a.dot(delta)/delta.lengthSqr()));return a.add(delta.scale(t)).length()<=radius?t:-1;}
    /** First sampled point of the segment within fuse of the box, as t in [0,1], else -1. */
    static double segmentToBox(Vec3 from,Vec3 to,net.minecraft.world.phys.AABB box,double fuse){
        int n=Math.max(2,(int)Math.ceil(from.distanceTo(to)/2));
        for(int i=0;i<=n;i++){double t=i/(double)n;Vec3 q=from.add(to.subtract(from).scale(t));
            double dx=Math.max(Math.max(box.minX-q.x,0),q.x-box.maxX),dy=Math.max(Math.max(box.minY-q.y,0),q.y-box.maxY),dz=Math.max(Math.max(box.minZ-q.z,0),q.z-box.maxZ);
            if(dx*dx+dy*dy+dz*dz<=fuse*fuse)return t;}
        return -1;
    }
    static double segmentDistance(Vec3 a,Vec3 b){Vec3 delta=b.subtract(a);double t=delta.lengthSqr()<1e-12?0:Math.max(0,Math.min(1,-a.dot(delta)/delta.lengthSqr()));return a.add(delta.scale(t)).length();}
    private static void impact(ServerLevel l,CampaignSavedData d,CampaignShot s,CampaignUnit target){
        if(s.ended)return;Entity e=s.shell;e.setPos(s.pos);FleetRound r=FleetRound.of(e);float power=r==null?6:r.power;
        if(target!=null){s.ended=true;
            RegionOrders.splash(l,s.pos,power*2,com.yourname.radaraddon.destruction.WeaponDestruction.mainBlastId(s.id),true);
            if(AntiRadiationHelper.isArm(e))CampaignEmcon.armHit(d,target);CampaignCollision.commit(l,s.id,target,power*12,s.owner,s.pos);
            return;}
        s.impactPending=true;s.waitTicks=0;d.shots.put(s.id,s.save());d.setDirty();worldImpact(l,d,s);
    }
    private static void worldImpact(ServerLevel l,CampaignSavedData d,CampaignShot s){
        int radius=32;var cp=new net.minecraft.world.level.ChunkPos(net.minecraft.core.BlockPos.containing(s.pos));AmmoChunkLeases.request(l,s.id,cp,LeasePurpose.EVENT,3);
        boolean ready=true;for(int x=(int)Math.floor(s.pos.x-radius)>>4;x<=((int)Math.floor(s.pos.x+radius)>>4);x++)for(int z=(int)Math.floor(s.pos.z-radius)>>4;z<=((int)Math.floor(s.pos.z+radius)>>4);z++)if(l.getChunkSource().getChunkNow(x,z)==null)ready=false;
        if(!ready){if(++s.waitTicks>200)s.ended=true;return;}
        s.ended=true;if(d.impacts.putIfAbsent(s.id,d.clock)!=null)return;
        s.shell.setPos(s.pos);s.shell.tickCount=(int)s.age;s.shell.getPersistentData().putInt("radar_eng_on",(int)s.age);FleetRound r=FleetRound.of(s.shell);NavalWarhead.explode(s.shell,s.pos,r==null?6:r.power);d.setDirty();
    }
    public static void damage(ServerLevel l,CampaignUnit u,double amount,UUID owner){
        if(u==null||!u.alive()||u.awaitingLift||!Double.isFinite(amount)||amount<=0)return;
        if(CampaignConvoys.owns(u)){CampaignConvoys.damage(l,u,amount,owner);return;}
        CampaignSavedData d=CampaignSavedData.get(l);
        if(!u.kind.mobile()&&!CampaignFront.sideVehicle(u)){CampaignNode home=d.nodes.get(u.node);if(home!=null&&d.clock<home.invulnUntil)return;} // repaired after a lost stronghold: 10 minutes untouchable (not the side-mission vehicles hung on it)
        double dealt=Math.min(u.hp,amount);u.hp-=dealt;u.lastHit=d.clock;
        if(owner!=null){
            u.damage.merge(owner,dealt,Double::sum);
            if(u.kind==CampaignKind.HELI)FrontHelicopters.attacked(u,d.clock,owner);
            ServerPlayer p=l.getServer().getPlayerList().getPlayer(owner);if(p!=null)CampaignRuntime.engage(l,d,u,p,false);
        }
        if(u.hp<=0){CampaignRewards.destroyed(l,d,u);CampaignPacCycle.tick(d,d.nodes.get(u.node));
            var home=d.nodes.get(u.node);
            if(home!=null&&u.kind==CampaignKind.RADAR&&"RADAR".equals(home.type)){
                home.radarKiller=owner;
                NodeSites.radarDown(d,home);
            }
            d.air.losses.observe(d,home,owner);
            CampaignCookoff.start(l,u);if(u.kind==CampaignKind.ARMOR&&u.shipId>0)CampaignGroundTanks.died(l,d,u); // Ground hull cleanup and model-specific wreck handling.
            if(u.shipId>0&&!CampaignBodies.discarding(u.shipId)&&!CampaignWreck.start(l,d,u)){com.yourname.radaraddon.munitions.AiCombatMass.discardAi(l,u.shipId);com.yourname.radaraddon.vs2.VS2ShipOps.deleteShipById(l,u.shipId);if(VsPhysics.shipById(l,u.shipId)==null){u.shipId=0;d.shipsChanged();}}CampaignBases.destroy(l,d,u);}d.setDirty();
    }
    /** Hull damage with no player owner (rack-launched rounds carry none): the player aboard the launching ship, as {@link #owner} falls back to. */
    public static UUID crew(ServerLevel l,long ship){if(l==null||ship<=0)return null;for(ServerPlayer p:l.players())if(CampaignIntel.playerShip(p)==ship)return p.getUUID();return null;}
    /** attackerShipId is empty for a player's rack rounds (they carry only the rack launch tag): fall back to the ship that launched
     *  the round that just hit (ShipDamageEvents.recentLaunchShip). The 10-22 fix read attackerShipId alone and never found the crew. */
    public static UUID crew(ServerLevel l,long attackerShip,long target,long tick){UUID u=crew(l,attackerShip);return u!=null?u:crew(l,com.yourname.radaraddon.combat.ShipDamageEvents.recentLaunchShip(target,tick));}
    /** Credit goes to the launch-time owner (projectile owner, then loader tag); "a player aboard the launching ship" is only a fallback. Non-player owners earn nothing. */
    public static UUID owner(Entity e){if(e==null)return null;if(e instanceof ServerPlayer player)return player.getUUID();
        if(e instanceof Projectile p&&p.getOwner() instanceof net.minecraft.world.entity.player.Player player)return player.getUUID();
        if(e.getPersistentData().hasUUID("NavalLoader"))return e.getPersistentData().getUUID("NavalLoader");
        if(e.getPersistentData().hasUUID(CampaignCbcHits.SHOOTER))return e.getPersistentData().getUUID(CampaignCbcHits.SHOOTER); // CBC rounds carry no owner
        if(e.level() instanceof ServerLevel l){long ship=BreadMissileVsSafety.launchShipId(e);if(ship!=0)for(ServerPlayer p:l.players())if(CampaignIntel.playerShip(p)==ship)return p.getUUID();}
        return null;}
}
